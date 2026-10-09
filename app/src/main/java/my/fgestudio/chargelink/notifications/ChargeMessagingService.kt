package my.fgestudio.chargelink.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.PushTokenRegistrar

class ChargeMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushTokenRegistrar.register(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val preferences = AppPreferences(this)
        if (!preferences.isPaired) return
        val sourceId = data["sourceDeviceId"] ?: return
        if (sourceId == preferences.deviceId) return
        if (data["roomCode"] != null && data["roomCode"] != preferences.roomCode) return

        when (data["type"]) {
            "charge_threshold" -> {
                if (message.sentTime > 0L && System.currentTimeMillis() - message.sentTime > AlertDeliveryPolicy.MAX_MESSAGE_AGE_MS) return
                RemoteAlertTracker.noteThresholdPush()
                val eventId = data["eventId"] ?: message.messageId ?: return
                val revision = data["observedAt"]?.toLongOrNull()
                    ?: eventId.substringAfterLast(':').toLongOrNull() ?: message.sentTime
                RemoteAlertTracker.show(
                    this, sourceId, data["sourceDeviceName"] ?: "另一台设备",
                    data["batteryLevel"]?.toIntOrNull() ?: 0,
                    data["threshold"]?.toIntOrNull() ?: 95,
                    data["sessionId"]?.takeIf { it.isNotBlank() },
                    revision, eventId, message.sentTime,
                    data["testAlert"] == "true" || eventId.startsWith("test-"),
                )
            }
            "charge_stopped" -> RemoteAlertTracker.stopped(
                this, sourceId, data["sessionId"]?.takeIf { it.isNotBlank() },
                data["observedAt"]?.toLongOrNull() ?: message.sentTime,
            )
            "status_request" -> reportCurrentStatus(preferences)
        }
        // Receiving a push must not restart the foreground service or add another network poll.
    }

    private fun reportCurrentStatus(preferences: AppPreferences) {
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(8_000L) {
                BackendClient(requestTimeoutMs = 3_000).updateDevice(preferences, battery = BatteryReader.read(this@ChargeMessagingService))
            }
        }
    }
}

