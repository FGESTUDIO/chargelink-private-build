package my.fgestudio.chargelink.notifications

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.monitor.MonitorRuntime
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

object RemoteAlertTracker {
    private val lastThresholdPushAtBySource = ConcurrentHashMap<String, Long>()

    fun noteThresholdPush(sourceId: String) {
        lastThresholdPushAtBySource[sourceId] = SystemClock.elapsedRealtime()
    }

    fun hasRecentThresholdPush(sourceId: String, windowMs: Long = 90_000L): Boolean {
        val last = lastThresholdPushAtBySource[sourceId] ?: return false
        return SystemClock.elapsedRealtime() - last < windowMs
    }

    @Synchronized
    fun show(
        context: Context,
        sourceId: String,
        sourceName: String,
        level: Int,
        threshold: Int,
        sessionId: String?,
        revision: Long,
        eventId: String,
        sentAt: Long,
        test: Boolean = false,
        isFallback: Boolean = false,
        maxAgeMs: Long = AlertDeliveryPolicy.MAX_MESSAGE_AGE_MS,
        minReminderGapMs: Long = AlertDeliveryPolicy.MIN_REMINDER_GAP_MS,
    ): Boolean {
        val state = read(context, sourceId)
        val decision = AlertDeliveryPolicy.evaluateThreshold(
            state = state,
            sessionId = sessionId,
            revision = revision,
            eventId = eventId,
            sentAt = sentAt,
            now = System.currentTimeMillis(),
            test = test,
            isFallback = isFallback,
            maxAgeMs = maxAgeMs,
            minReminderGapMs = minReminderGapMs,
        )
        if (decision != AlertDecision.ALLOW) {
            if (decision != AlertDecision.DUPLICATE_EVENT && decision != AlertDecision.REMINDER_GAP) {
                MonitorRuntime.recordAlertOutcome(decision.name, sourceName)
            }
            return false
        }
        write(context, sourceId, state)
        NotificationChannels.create(context)
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val channelImportance = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(NotificationChannels.ALERTS)?.importance
        val outcome = when {
            !notificationsEnabled || channelImportance == NotificationManager.IMPORTANCE_NONE -> "NOTIF_BLOCKED"
            channelImportance != null && channelImportance < NotificationManager.IMPORTANCE_HIGH -> "CHANNEL_NO_BANNER"
            else -> "SHOWN"
        }
        MonitorRuntime.recordAlertOutcome(outcome, if (test) "test:$sourceName" else "$sourceName $level%")
        if (test) {
            ChargeAlertNotifier.show(
                context = context,
                title = context.getString(R.string.alert_test_title, sourceName),
                body = context.getString(R.string.alert_test_body),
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
                title = context.getString(R.string.alert_threshold_title, sourceName, level),
                body = context.getString(R.string.alert_threshold_body, threshold),
                sourceId = sourceId,
                sessionId = sessionId,
            )
        }
        return true
    }

    @Synchronized
    fun showOverheat(
        context: Context,
        sourceId: String,
        sourceName: String,
        level: Int,
        temperatureC: Float?,
        sessionId: String?,
        revision: Long,
        eventId: String,
    ): Boolean {
        val state = read(context, sourceId)
        val decision = AlertDeliveryPolicy.evaluateOverheat(
            state = state,
            sessionId = sessionId,
            revision = revision,
            eventId = eventId,
            now = System.currentTimeMillis(),
        )
        if (decision != AlertDecision.ALLOW) {
            if (decision != AlertDecision.DUPLICATE_EVENT) {
                MonitorRuntime.recordAlertOutcome(decision.name, "overheat:$sourceName")
            }
            return false
        }
        write(context, sourceId, state)

        val tempLabel = if (temperatureC != null) {
            String.format(java.util.Locale.US, "%.1f°C", temperatureC)
        } else {
            "42°C+"
        }
        NotificationChannels.create(context)
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val channelImportance = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(NotificationChannels.ALERTS)?.importance
        val outcome = when {
            !notificationsEnabled || channelImportance == NotificationManager.IMPORTANCE_NONE -> "NOTIF_BLOCKED"
            channelImportance != null && channelImportance < NotificationManager.IMPORTANCE_HIGH -> "CHANNEL_NO_BANNER"
            else -> "SHOWN"
        }
        MonitorRuntime.recordAlertOutcome(outcome, "overheat:$sourceName $tempLabel")
        ChargeAlertNotifier.showOverheatAlert(
            context = context,
            title = context.getString(R.string.alert_overheat_title, sourceName, tempLabel),
            body = context.getString(R.string.alert_overheat_body, level),
            sourceId = sourceId,
            sessionId = sessionId,
        )
        return true
    }

    @Synchronized
    fun nextAlertSlot(context: Context, sourceId: String): Int {
        val state = read(context, sourceId)
        val next = if (state.lastAlertSlot == 0) 1 else 0
        state.lastAlertSlot = next
        write(context, sourceId, state)
        return next
    }

    @Synchronized
    fun stopped(context: Context, sourceId: String, sessionId: String?, revision: Long): Boolean {
        val state = read(context, sourceId)
        val cancel = AlertDeliveryPolicy.stopped(state, sessionId, revision, System.currentTimeMillis())
        write(context, sourceId, state)
        if (cancel) {
            ChargeAlertNotifier.cancelAllForSource(context, sourceId)
        }
        return cancel
    }

    @Synchronized
    fun snooze(context: Context, sourceId: String, durationMs: Long) {
        val state = read(context, sourceId)
        AlertDeliveryPolicy.snooze(state, System.currentTimeMillis() + durationMs)
        write(context, sourceId, state)
        ChargeAlertNotifier.cancelAllForSource(context, sourceId)
    }

    @Synchronized
    fun muteSession(context: Context, sourceId: String, sessionId: String?) {
        val state = read(context, sourceId)
        val effectiveSession = sessionId ?: state.sessionId
        AlertDeliveryPolicy.muteSession(
            state = state,
            sessionId = effectiveSession,
            fallbackUntilMs = System.currentTimeMillis() + 60 * 60_000L,
        )
        write(context, sourceId, state)
        ChargeAlertNotifier.cancelAllForSource(context, sourceId)
    }

    @Synchronized
    fun clear(context: Context) {
        lastThresholdPushAtBySource.clear()
        val values = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        values.all.keys.forEach {
            ChargeAlertNotifier.cancelAllForSource(context, it)
            ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.testAlertId(it))
        }
        values.edit().clear().apply()
    }

    internal fun readState(context: Context, sourceId: String): AlertDeliveryState = read(context, sourceId)

    internal fun writeState(context: Context, sourceId: String, state: AlertDeliveryState) = write(context, sourceId, state)

    private fun read(context: Context, sourceId: String): AlertDeliveryState {
        val values = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return deserializeState(values.getString(sourceId, "{}") ?: "{}")
    }

    private fun write(context: Context, sourceId: String, state: AlertDeliveryState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(sourceId, serializeState(state))
            .apply()
    }

    internal fun deserializeState(raw: String): AlertDeliveryState {
        val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        val closed = json.optJSONArray("closed") ?: JSONArray()
        val muted = json.optJSONArray("muted") ?: JSONArray()
        val recentArr = json.optJSONArray("recentEvents") ?: JSONArray()
        val lastEventId = json.optString("eventId").takeIf { it.isNotBlank() }
        val recentSet = buildSet {
            for (i in 0 until recentArr.length()) {
                recentArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
            lastEventId?.let(::add)
        }
        return AlertDeliveryState(
            revision = json.optLong("revision"),
            sessionId = json.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
            lastEventId = lastEventId,
            recentEventIds = recentSet,
            lastShownAt = json.optLong("shownAt"),
            closedSessions = (0 until closed.length()).mapNotNull { closed.optString(it).takeIf { s -> s.isNotBlank() } }.toSet(),
            stoppedRevision = json.optLong("stoppedRevision"),
            stoppedAtMs = json.optLong("stoppedAtMs"),
            mutedUntil = json.optLong("mutedUntil"),
            mutedSessions = (0 until muted.length()).mapNotNull { muted.optString(it).takeIf { s -> s.isNotBlank() } }.toSet(),
            lastAlertSlot = json.optInt("slot", 0).coerceIn(0, 1),
        )
    }

    internal fun serializeState(state: AlertDeliveryState): String = JSONObject()
        .put("revision", state.revision)
        .put("sessionId", state.sessionId ?: JSONObject.NULL)
        .put("eventId", state.lastEventId ?: "")
        .put("recentEvents", JSONArray(state.recentEventIds.toList()))
        .put("shownAt", state.lastShownAt)
        .put("closed", JSONArray(state.closedSessions.toList()))
        .put("stoppedRevision", state.stoppedRevision)
        .put("stoppedAtMs", state.stoppedAtMs)
        .put("mutedUntil", state.mutedUntil)
        .put("muted", JSONArray(state.mutedSessions.toList()))
        .put("slot", state.lastAlertSlot)
        .toString()

    private const val PREFS_NAME = "charge_alert_delivery"
}
