package my.fgestudio.chargelink.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.monitor.MonitorRuntime

class ChargeMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(8_000L) {
                PushTokenRegistrar.registerSuspend(this@ChargeMessagingService, token)
            }
        }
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
                val eventId = data["eventId"] ?: message.messageId ?: return
                val isTest = data["testAlert"] == "true" || eventId.startsWith("test-")
                val level = data["batteryLevel"]?.toIntOrNull()
                if (!isTest && (level == null || level !in 0..100)) return
                if (!isTest) {
                    RemoteAlertTracker.noteThresholdPush(sourceId)
                }
                val revision = data["observedAt"]?.toLongOrNull()
                    ?: eventId.substringAfterLast(':').toLongOrNull()
                    ?: message.sentTime
                RemoteAlertTracker.show(
                    context = this,
                    sourceId = sourceId,
                    sourceName = data["sourceDeviceName"]?.takeIf { it.isNotBlank() }
                        ?: getString(R.string.fallback_other_device),
                    level = (level ?: 0).coerceIn(0, 100),
                    threshold = (data["threshold"]?.toIntOrNull() ?: 95).coerceIn(50, 100),
                    sessionId = data["sessionId"]?.takeIf { it.isNotBlank() },
                    revision = revision,
                    eventId = eventId,
                    sentAt = message.sentTime,
                    test = isTest,
                )
            }
            "charge_stopped" -> RemoteAlertTracker.stopped(
                context = this,
                sourceId = sourceId,
                sessionId = data["sessionId"]?.takeIf { it.isNotBlank() },
                revision = data["observedAt"]?.toLongOrNull() ?: message.sentTime,
            )
            "status_request" -> reportCurrentStatus(preferences)
        }
        // Receiving a push must not restart the foreground service or add another network poll.
    }

    private fun reportCurrentStatus(preferences: AppPreferences) {
        if (!preferences.isBackendConfigured) return
        val raw = BatteryReader.read(this)
        val safeBattery = if (!preferences.monitorEnabled || MonitorRuntime.isInDisconnectGuard()) {
            raw.copy(charging = false)
        } else {
            raw
        }
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(6_000L) {
                BackendClient.from(preferences, requestTimeoutMs = 3_500)
                    .updateDevice(preferences, battery = safeBattery)
            }
        }
    }
}
