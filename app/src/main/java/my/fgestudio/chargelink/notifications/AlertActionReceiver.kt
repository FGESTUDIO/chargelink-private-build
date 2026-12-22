package my.fgestudio.chargelink.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlertActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sourceId = intent.getStringExtra(EXTRA_SOURCE_ID) ?: return
        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
        when (intent.action) {
            ACTION_SNOOZE_10M -> RemoteAlertTracker.snooze(context, sourceId, SNOOZE_DURATION_MS)
            ACTION_MUTE_SESSION -> RemoteAlertTracker.muteSession(context, sourceId, sessionId)
        }
    }

    companion object {
        const val ACTION_SNOOZE_10M = "my.fgestudio.chargelink.ACTION_SNOOZE_10M"
        const val ACTION_MUTE_SESSION = "my.fgestudio.chargelink.ACTION_MUTE_SESSION"
        const val EXTRA_SOURCE_ID = "extra_source_id"
        const val EXTRA_SESSION_ID = "extra_session_id"
        private const val SNOOZE_DURATION_MS = 10 * 60_000L
    }
}
