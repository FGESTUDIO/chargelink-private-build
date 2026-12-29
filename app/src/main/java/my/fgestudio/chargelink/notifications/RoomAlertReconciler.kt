package my.fgestudio.chargelink.notifications

import android.content.Context
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.data.RoomStatus
import my.fgestudio.chargelink.monitor.MonitorRuntime

data class ReconcileResult(
    val hasActiveThresholdPeer: Boolean,
    val modernBackend: Boolean,
    val shownCount: Int = 0,
    val shownTestAlert: Boolean = false,
    val selfPushReady: Boolean = false,
    val hasNearThresholdPeer: Boolean = false,
    val hasChargingPeer: Boolean = false,
    val reachedPeerName: String? = null,
    val reachedPeerLevel: Int? = null,
)

interface AlertStateStore {
    fun read(sourceId: String): AlertDeliveryState
    fun write(sourceId: String, state: AlertDeliveryState)
    fun hasRecentThresholdPush(sourceId: String, windowMs: Long): Boolean
}

interface AlertNotifierSink {
    fun onShowAlert(
        sourceId: String,
        sourceName: String,
        level: Int,
        threshold: Int,
        sessionId: String?,
        test: Boolean,
    )

    fun onShowOverheatAlert(
        sourceId: String,
        sourceName: String,
        level: Int,
        temperatureC: Float?,
        sessionId: String?,
    ) {}

    fun onCancelChargingAlert(sourceId: String)

    fun onSkipped(sourceId: String, sourceName: String, reason: String) {}
}

/**
 * Single source of truth for turning a [RoomStatus] snapshot into local notifications,
 * unplug cancellations, and push-token health recovery. Shared across [BatteryMonitorService],
 * [WatchdogAlarmReceiver], and foreground UI refreshes so all paths obey identical clock-skew
 * and reminder-interval rules.
 */
object RoomAlertReconciler {
    private const val REMOTE_STATUS_MAX_AGE_MS = 15 * 60_000L
    private const val DIRECT_ALERT_MAX_AGE_MS = 15 * 60_000L
    private const val DIRECT_OVERHEAT_MAX_AGE_MS = 5 * 60_000L
    private const val DIRECT_TEST_ALERT_MAX_AGE_MS = 2 * 60_000L

    fun reconcile(
        context: Context,
        preferences: AppPreferences,
        status: RoomStatus,
    ): ReconcileResult = synchronized(RemoteAlertTracker) {
        val store = object : AlertStateStore {
            override fun read(sourceId: String): AlertDeliveryState = RemoteAlertTracker.readState(context, sourceId)
            override fun write(sourceId: String, state: AlertDeliveryState) = RemoteAlertTracker.writeState(context, sourceId, state)
            override fun hasRecentThresholdPush(sourceId: String, windowMs: Long): Boolean =
                RemoteAlertTracker.hasRecentThresholdPush(sourceId, windowMs)
        }
        val sink = object : AlertNotifierSink {
            private fun recordChannelOutcome(label: String) {
                NotificationChannels.create(context)
                val notificationsEnabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
                val channelImportance = context.getSystemService(android.app.NotificationManager::class.java)
                    ?.getNotificationChannel(NotificationChannels.ALERTS)?.importance
                val outcome = when {
                    !notificationsEnabled || channelImportance == android.app.NotificationManager.IMPORTANCE_NONE -> "NOTIF_BLOCKED"
                    channelImportance != null && channelImportance < android.app.NotificationManager.IMPORTANCE_HIGH -> "CHANNEL_NO_BANNER"
                    else -> "SHOWN"
                }
                MonitorRuntime.recordAlertOutcome(outcome, label)
            }

            override fun onShowAlert(
                sourceId: String,
                sourceName: String,
                level: Int,
                threshold: Int,
                sessionId: String?,
                test: Boolean,
            ) {
                recordChannelOutcome(if (test) "test:$sourceName" else "$sourceName $level%")
                if (test) {
                    ChargeAlertNotifier.show(
                        context = context,
                        title = context.getString(my.fgestudio.chargelink.R.string.alert_test_title, sourceName),
                        body = context.getString(my.fgestudio.chargelink.R.string.alert_test_body),
                        notificationId = ChargeAlertNotifier.testAlertId(sourceId),
                        sourceId = sourceId,
                        sessionId = sessionId,
                        includeSilenceActions = false,
                        playAlarmCue = true,
                        forceUrgent = true,
                    )
                } else {
                    ChargeAlertNotifier.showChargingAlert(
                        context = context,
                        title = context.getString(my.fgestudio.chargelink.R.string.alert_threshold_title, sourceName, level),
                        body = context.getString(my.fgestudio.chargelink.R.string.alert_threshold_body, threshold),
                        sourceId = sourceId,
                        sessionId = sessionId,
                    )
                }
            }

            override fun onShowOverheatAlert(
                sourceId: String,
                sourceName: String,
                level: Int,
                temperatureC: Float?,
                sessionId: String?,
            ) {
                val tempLabel = if (temperatureC != null) {
                    String.format(java.util.Locale.US, "%.1f°C", temperatureC)
                } else {
                    "42°C+"
                }
                recordChannelOutcome("overheat:$sourceName $tempLabel")
                ChargeAlertNotifier.showOverheatAlert(
                    context = context,
                    title = context.getString(my.fgestudio.chargelink.R.string.alert_overheat_title, sourceName, tempLabel),
                    body = context.getString(my.fgestudio.chargelink.R.string.alert_overheat_body, level),
                    sourceId = sourceId,
                    sessionId = sessionId,
                )
            }

            override fun onCancelChargingAlert(sourceId: String) {
                ChargeAlertNotifier.cancelAllForSource(context, sourceId)
            }

            override fun onSkipped(sourceId: String, sourceName: String, reason: String) {
                MonitorRuntime.recordAlertOutcome(reason, sourceName)
            }
        }
        reconcileCore(
            status = status,
            selfDeviceId = preferences.deviceId,
            firebaseConfigured = BuildConfig.FIREBASE_CONFIGURED,
            nowMs = System.currentTimeMillis(),
            store = store,
            sink = sink,
            onMissingPushToken = {
                PushTokenRegistrar.invalidateCache(context)
                PushTokenRegistrar.refresh(context)
            },
        )
    }

    /** Pure JVM reconciliation core shared by production Android & deterministic E2E unit tests. */
    fun reconcileCore(
        status: RoomStatus,
        selfDeviceId: String,
        firebaseConfigured: Boolean,
        nowMs: Long,
        store: AlertStateStore,
        sink: AlertNotifierSink,
        onMissingPushToken: () -> Unit = {},
    ): ReconcileResult {
        val modernBackend = status.protocolVersion >= 2
        val serverNow = status.serverNow
        val deviceById = status.devices.associateBy { it.id }
        val self = deviceById[selfDeviceId]
        val selfPushReady = self?.pushReady == true

        if (firebaseConfigured && self != null && !self.pushReady) {
            onMissingPushToken()
        }

        // 1. Direct-poll alerts from Worker (clock-skew-safe relative age via serverNow - createdAt).
        // Only suppress Step-2 fallback for a source if Step 1 ACTUALLY displayed a charging alert on THIS pass;
        // never let a stale 15-min activeAlert (DUPLICATE_EVENT / EXPIRED / STALE) starve Step-2 repeat reminders!
        val shownInStep1 = mutableSetOf<String>()
        var shownCount = 0
        var shownTestAlert = false

        status.activeAlerts.forEach { alert ->
            if (alert.sourceDeviceId == selfDeviceId) return@forEach
            val relativeAgeMs = if (alert.createdAt > 0L && serverNow > 0L) {
                (serverNow - alert.createdAt).coerceAtLeast(0L)
            } else {
                0L
            }
            val normalizedSentAt = nowMs - relativeAgeMs

            if (alert.alertKind == "overheat") {
                val state = store.read(alert.sourceDeviceId)
                val decision = AlertDeliveryPolicy.evaluateOverheat(
                    state = state,
                    sessionId = alert.sessionId,
                    revision = alert.observedAt,
                    eventId = alert.eventId,
                    now = nowMs,
                    relativeAgeMs = relativeAgeMs,
                    maxAgeMs = DIRECT_OVERHEAT_MAX_AGE_MS,
                )
                if (decision == AlertDecision.ALLOW) {
                    store.write(alert.sourceDeviceId, state)
                    sink.onShowOverheatAlert(
                        sourceId = alert.sourceDeviceId,
                        sourceName = alert.sourceDeviceName,
                        level = alert.batteryLevel,
                        temperatureC = alert.temperatureC,
                        sessionId = alert.sessionId,
                    )
                    shownCount += 1
                } else if (decision != AlertDecision.DUPLICATE_EVENT) {
                    sink.onSkipped(alert.sourceDeviceId, alert.sourceDeviceName, decision.name)
                }
                return@forEach
            }

            val maxAgeMs = if (alert.testAlert) DIRECT_TEST_ALERT_MAX_AGE_MS else DIRECT_ALERT_MAX_AGE_MS
            val peerIntervalMin = deviceById[alert.sourceDeviceId]?.reminderIntervalMinutes?.coerceIn(1, 60) ?: 1
            val minGapMs = maxOf(AlertDeliveryPolicy.MIN_REMINDER_GAP_MS, peerIntervalMin * 60_000L - 5_000L)

            val state = store.read(alert.sourceDeviceId)
            val decision = AlertDeliveryPolicy.evaluateThreshold(
                state = state,
                sessionId = alert.sessionId,
                revision = alert.observedAt,
                eventId = alert.eventId,
                sentAt = normalizedSentAt,
                now = nowMs,
                test = alert.testAlert,
                isFallback = false,
                maxAgeMs = maxAgeMs,
                minReminderGapMs = minGapMs,
            )
            if (decision == AlertDecision.ALLOW) {
                store.write(alert.sourceDeviceId, state)
                sink.onShowAlert(
                    sourceId = alert.sourceDeviceId,
                    sourceName = alert.sourceDeviceName,
                    level = alert.batteryLevel,
                    threshold = alert.threshold,
                    sessionId = alert.sessionId,
                    test = alert.testAlert,
                )
                shownCount += 1
                if (alert.testAlert) {
                    shownTestAlert = true
                } else {
                    shownInStep1 += alert.sourceDeviceId
                }
            } else if (decision != AlertDecision.DUPLICATE_EVENT && decision != AlertDecision.REMINDER_GAP) {
                sink.onSkipped(alert.sourceDeviceId, alert.sourceDeviceName, decision.name)
            }
        }

        // 2. Reconcile charging state, clear notifications immediately upon unplug, and run Step-2 fallback.
        var hasActiveThresholdPeer = false
        var hasNearThresholdPeer = false
        var hasChargingPeer = false
        var reachedPeerName: String? = null
        var reachedPeerLevel: Int? = null
        status.devices.filter { it.id != selfDeviceId }.forEach { device ->
            if (!device.charging) {
                val state = store.read(device.id)
                val shouldCancel = AlertDeliveryPolicy.stopped(state, device.sessionId, device.observedAt, nowMs)
                store.write(device.id, state)
                if (shouldCancel) {
                    sink.onCancelChargingAlert(device.id)
                }
            } else {
                hasChargingPeer = true
                if (device.batteryLevel >= device.threshold - 10) {
                    hasNearThresholdPeer = true
                }
                if (device.batteryLevel >= device.threshold) {
                    hasActiveThresholdPeer = true
                    // Only compute server-side status age when serverNow is explicitly provided (prevents client clock skew on legacy Workers).
                    val age = if (serverNow > 0L && device.lastSeen > 0L) {
                        (serverNow - device.lastSeen).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    if (age <= REMOTE_STATUS_MAX_AGE_MS && reachedPeerName == null) {
                        reachedPeerName = device.name
                        reachedPeerLevel = device.batteryLevel
                    }
                    val intervalMin = device.reminderIntervalMinutes.coerceIn(1, 60)
                    val intervalMs = intervalMin * 60_000L
                    val recentPushWindowMs = maxOf(90_000L, intervalMs + 30_000L)
                    if (device.id in shownInStep1 || store.hasRecentThresholdPush(device.id, recentPushWindowMs)) {
                        return@forEach
                    }
                    if (age <= REMOTE_STATUS_MAX_AGE_MS) {
                        val bucket = nowMs / intervalMs
                        val minGapMs = maxOf(AlertDeliveryPolicy.MIN_REMINDER_GAP_MS, intervalMs - 5_000L)
                        val state = store.read(device.id)
                        val decision = AlertDeliveryPolicy.evaluateThreshold(
                            state = state,
                            sessionId = device.sessionId,
                            revision = device.observedAt,
                            eventId = "fallback:${device.sessionId ?: device.observedAt}:$bucket",
                            sentAt = nowMs,
                            now = nowMs,
                            test = false,
                            isFallback = true,
                            minReminderGapMs = minGapMs,
                        )
                        if (decision == AlertDecision.ALLOW) {
                            store.write(device.id, state)
                            sink.onShowAlert(
                                sourceId = device.id,
                                sourceName = device.name,
                                level = device.batteryLevel,
                                threshold = device.threshold,
                                sessionId = device.sessionId,
                                test = false,
                            )
                            shownCount += 1
                        } else if (decision != AlertDecision.DUPLICATE_EVENT && decision != AlertDecision.REMINDER_GAP) {
                            sink.onSkipped(device.id, device.name, decision.name)
                        }
                    } else {
                        sink.onSkipped(device.id, device.name, "STATUS_STALE")
                    }
                }
            }
        }

        return ReconcileResult(
            hasActiveThresholdPeer = hasActiveThresholdPeer,
            modernBackend = modernBackend,
            shownCount = shownCount,
            shownTestAlert = shownTestAlert,
            selfPushReady = selfPushReady,
            hasNearThresholdPeer = hasNearThresholdPeer,
            hasChargingPeer = hasChargingPeer,
            reachedPeerName = reachedPeerName,
            reachedPeerLevel = reachedPeerLevel,
        )
    }
}
