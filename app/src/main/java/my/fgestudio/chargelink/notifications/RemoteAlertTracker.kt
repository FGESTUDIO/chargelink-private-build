package my.fgestudio.chargelink.notifications

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

object RemoteAlertTracker {
    @Volatile private var lastThresholdPushAt = 0L

    fun noteThresholdPush() { lastThresholdPushAt = SystemClock.elapsedRealtime() }

    fun hasRecentThresholdPush(): Boolean = lastThresholdPushAt > 0L &&
        SystemClock.elapsedRealtime() - lastThresholdPushAt < 90_000L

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
    ) {
        val state = read(context, sourceId)
        if (!AlertDeliveryPolicy.threshold(state, sessionId, revision, eventId, sentAt, System.currentTimeMillis(), test)) return
        write(context, sourceId, state)
        ChargeAlertNotifier.show(
            context,
            if (test) "$sourceName 发来测试提醒" else "$sourceName 已充到 $level%",
            if (test) "跨设备通知连接正常。" else "已达到 $threshold% · 请拔掉充电器，断电后提醒会停止。",
            ChargeAlertNotifier.cloudFallbackId(sourceId),
        )
    }

    @Synchronized
    fun stopped(context: Context, sourceId: String, sessionId: String?, revision: Long) {
        val state = read(context, sourceId)
        val cancel = AlertDeliveryPolicy.stopped(state, sessionId, revision)
        write(context, sourceId, state)
        if (cancel) ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.cloudFallbackId(sourceId))
    }

    @Synchronized
    fun clear(context: Context) {
        lastThresholdPushAt = 0L
        val values = context.getSharedPreferences("charge_alert_delivery", Context.MODE_PRIVATE)
        values.all.keys.forEach { ChargeAlertNotifier.cancel(context, ChargeAlertNotifier.cloudFallbackId(it)) }
        values.edit().clear().apply()
    }

    private fun read(context: Context, sourceId: String): AlertDeliveryState {
        val values = context.getSharedPreferences("charge_alert_delivery", Context.MODE_PRIVATE)
        val json = runCatching { JSONObject(values.getString(sourceId, "{}")!!) }.getOrElse { JSONObject() }
        val closed = json.optJSONArray("closed") ?: JSONArray()
        return AlertDeliveryState(
            revision = json.optLong("revision"),
            sessionId = json.optString("sessionId").takeIf { it.isNotBlank() && it != "null" },
            lastEventId = json.optString("eventId").takeIf { it.isNotBlank() },
            lastShownAt = json.optLong("shownAt"),
            closedSessions = (0 until closed.length()).map { closed.getString(it) }.toSet(),
            stoppedRevision = json.optLong("stoppedRevision"),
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
        context.getSharedPreferences("charge_alert_delivery", Context.MODE_PRIVATE)
            .edit().putString(sourceId, json.toString()).apply()
    }
}
