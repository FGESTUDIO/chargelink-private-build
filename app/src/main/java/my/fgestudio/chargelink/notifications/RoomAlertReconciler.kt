package my.fgestudio.chargelink.notifications

import android.content.Context
import my.fgestudio.chargelink.BuildConfig
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.data.RoomStatus

data class ReconcileResult(
    val hasActiveThresholdPeer: Boolean,
    val modernBackend: Boolean,
)

/**
 * Single source of truth for turning a [RoomStatus] snapshot into local notifications,
 * unplug cancellations, and push-token health recovery. Shared across [BatteryMonitorService],
 * [WatchdogAlarmReceiver], and foreground UI refreshes so all paths obey identical clock-skew
 * and reminder-interval rules.
 */
object RoomAlertReconciler {
    private const val REMOTE_STATUS_MAX_AGE_MS = 10 * 60_000L
    private const val DIRECT_ALERT_MAX_AGE_MS = 15 * 60_000L
    private const val DIRECT_TEST_ALERT_MAX_AGE_MS = 2 * 60_000L

    fun reconcile(
        context: Context,
        preferences: AppPreferences,
        status: RoomStatus,
    ): ReconcileResult {
        val modernBackend = status.protocolVersion >= 2
        val serverNow = status.serverNow
        val localNow = System.currentTimeMillis()
        val deviceById = status.devices.associateBy { it.id }

        // If Firebase is bundled in this build and the server reports our push token missing
        // (e.g. after a transient UNREGISTERED cleanup or in-place Worker upgrade), re-register now.
        if (BuildConfig.FIREBASE_CONFIGURED) {
            val self = deviceById[preferences.deviceId]
            if (self != null && !self.pushReady) {
                PushTokenRegistrar.invalidateCache(context)
                PushTokenRegistrar.refresh(context)
            }
        }

        // 1. Direct-poll alerts from Worker (clock-skew-safe relative age via serverNow - createdAt).
        // Track EVERY source present in activeAlerts (whether newly shown or already shown) so Step 2
        // fallback does not override the sender's multi-minute reminderIntervalMinutes with 60s spam.
        val activeAlertSourceIds = mutableSetOf<String>()
        status.activeAlerts.forEach { alert ->
            if (alert.sourceDeviceId == preferences.deviceId) return@forEach
            if (!alert.testAlert) {
                activeAlertSourceIds += alert.sourceDeviceId
            }
            val relativeAgeMs = if (alert.createdAt > 0L && serverNow > 0L) {
                (serverNow - alert.createdAt).coerceAtLeast(0L)
            } else {
                0L
            }
            val normalizedSentAt = localNow - relativeAgeMs
            val maxAgeMs = if (alert.testAlert) DIRECT_TEST_ALERT_MAX_AGE_MS else DIRECT_ALERT_MAX_AGE_MS
            val peerIntervalMin = deviceById[alert.sourceDeviceId]?.reminderIntervalMinutes?.coerceIn(1, 60) ?: 1
            val minGapMs = maxOf(AlertDeliveryPolicy.MIN_REMINDER_GAP_MS, peerIntervalMin * 60_000L - 5_000L)
            RemoteAlertTracker.show(
                context = context,
                sourceId = alert.sourceDeviceId,
                sourceName = alert.sourceDeviceName,
                level = alert.batteryLevel,
                threshold = alert.threshold,
                sessionId = alert.sessionId,
                revision = alert.observedAt,
                eventId = alert.eventId,
                sentAt = normalizedSentAt,
                test = alert.testAlert,
                maxAgeMs = maxAgeMs,
                minReminderGapMs = minGapMs,
            )
        }

        // 2. Reconcile charging state & clear notifications immediately upon unplug.
        var hasActiveThresholdPeer = false
        status.devices.filter { it.id != preferences.deviceId }.forEach { device ->
            if (!device.charging) {
                RemoteAlertTracker.stopped(context, device.id, device.sessionId, device.observedAt)
            } else if (device.batteryLevel >= device.threshold) {
                hasActiveThresholdPeer = true
                val intervalMin = device.reminderIntervalMinutes.coerceIn(1, 60)
                val intervalMs = intervalMin * 60_000L
                val recentPushWindowMs = maxOf(90_000L, intervalMs + 30_000L)
                if (device.id in activeAlertSourceIds || RemoteAlertTracker.hasRecentThresholdPush(device.id, recentPushWindowMs)) {
                    return@forEach
                }
                val age = (serverNow - device.lastSeen).coerceAtLeast(0L)
                if (age <= REMOTE_STATUS_MAX_AGE_MS) {
                    val bucket = localNow / intervalMs
                    val minGapMs = maxOf(AlertDeliveryPolicy.MIN_REMINDER_GAP_MS, intervalMs - 5_000L)
                    RemoteAlertTracker.show(
                        context = context,
                        sourceId = device.id,
                        sourceName = device.name,
                        level = device.batteryLevel,
                        threshold = device.threshold,
                        sessionId = device.sessionId,
                        revision = device.observedAt,
                        eventId = "fallback:${device.observedAt}:$bucket",
                        sentAt = localNow,
                        isFallback = true,
                        minReminderGapMs = minGapMs,
                    )
                }
            }
        }

        return ReconcileResult(
            hasActiveThresholdPeer = hasActiveThresholdPeer,
            modernBackend = modernBackend,
        )
    }
}
