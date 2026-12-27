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
                MonitorRuntime.recordAlertOutcome(decision.name)
            }
            return false
        }
        write(context, sourceId, state)
        val notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val channelImportance = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(NotificationChannels.ALERTS)?.importance
        val channelBlocked = channelImportance == NotificationManager.IMPORTANCE_NONE
        MonitorRuntime.recordAlertOutcome(
            if (!notificationsEnabled || channelBlocked) "NOTIF_BLOCKED" else "SHOWN",
        )
        ChargeAlertNotifier.show(
            context = context,
            title = if (test) {
                context.getString(R.string.alert_test_title, sourceName)
            } else {
                context.getString(R.string.alert_threshold_title, sourceName, level)
            },
            body = if (test) {
                context.getString(R.string.alert_test_body)
            } else {
                context.getString(R.string.alert_threshold_body, threshold)
            },
            notificationId = ChargeAlertNotifier.cloudFallbackId(sourceId),
            sourceId = sourceId,
            sessionId = sessionId,
            includeSilenceActions = !test,
        )
        return true
    }

    @Synchronized
    fun stopped(context: Context, sourceId: String, sessionId: String?, revision: Long) {
        val state = read(context, sourceId)
        val cancel = AlertDeliveryPolicy.stopped(state, sessionId, revision, System.currentTimeMillis())
        write(context, sourceId, state)
        if (cancel) ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.cloudFallbackId(sourceId))
    }

    @Synchronized
    fun snooze(context: Context, sourceId: String, durationMs: Long) {
        val state = read(context, sourceId)
        AlertDeliveryPolicy.snooze(state, System.currentTimeMillis() + durationMs)
        write(context, sourceId, state)
        ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.cloudFallbackId(sourceId))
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
        ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.cloudFallbackId(sourceId))
    }

    @Synchronized
    fun clear(context: Context) {
        lastThresholdPushAtBySource.clear()
        val values = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        values.all.keys.forEach { ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.cloudFallbackId(it)) }
        values.edit().clear().apply()
    }

    private fun read(context: Context, sourceId: String): AlertDeliveryState {
        val values = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = runCatching { JSONObject(values.getString(sourceId, "{}")!!) }.getOrElse { JSONObject() }
        val closed = json.optJSONArray("closed") ?: JSONArray()
        val muted = json.optJSONArray("muted") ?: JSONArray()
        return AlertDeliveryState(
            revision = json.optLong("revision"),
            sessionId = json.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
            lastEventId = json.optString("eventId").takeIf { it.isNotBlank() },
            lastShownAt = json.optLong("shownAt"),
            closedSessions = (0 until closed.length()).map { closed.getString(it) }.toSet(),
            stoppedRevision = json.optLong("stoppedRevision"),
            stoppedAtMs = json.optLong("stoppedAtMs"),
            mutedUntil = json.optLong("mutedUntil"),
            mutedSessions = (0 until muted.length()).map { muted.getString(it) }.toSet(),
        )
    }

    private fun write(context: Context, sourceId: String, state: AlertDeliveryState) {
        val json = JSONObject()
            .put("revision", state.revision)
            .put("sessionId", state.sessionId ?: JSONObject.NULL)
            .put("eventId", state.lastEventId)
            .put("shownAt", state.lastShownAt)
            .put("closed", JSONArray(state.closedSessions.toList()))
            .put("stoppedRevision", state.stoppedRevision)
            .put("stoppedAtMs", state.stoppedAtMs)
            .put("mutedUntil", state.mutedUntil)
            .put("muted", JSONArray(state.mutedSessions.toList()))
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(sourceId, json.toString())
            .apply()
    }

    private const val PREFS_NAME = "charge_alert_delivery"
}
