package my.fgestudio.chargelink.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.monitor.MonitorRuntime

class ChargeMessagingService : FirebaseMessagingService() {
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        registerTokenSync(token)
    }

    override fun onRegistered(token: String) {
        registerTokenSync(token)
    }

    private fun registerTokenSync(token: String) {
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
                // Rely on FCM's server-enforced 45s TTL rather than raw local-vs-server clock diff
                // so a receiver phone whose clock is >90s ahead never silently drops 100% of alerts.
                val eventId = data["eventId"] ?: message.messageId ?: return
                val isTest = data["testAlert"] == "true" || eventId.startsWith("test-")
                val level = data["batteryLevel"]?.toIntOrNull()
                if (!isTest && (level == null || level !in 0..100)) return
                if (!isTest) {
                    RemoteAlertTracker.noteThresholdPush(sourceId)
                }
                val revision = data["observedAt"]?.toLongOrNull()
                    ?: eventId.substringAfterLast(':').toLongOrNull()
                    ?: 0L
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
                    sentAt = 0L,
                    test = isTest,
                )
                MonitorRuntime.requestUiRefresh()
            }
            "charge_overheat" -> {
                val eventId = data["eventId"] ?: message.messageId ?: return
                val level = (data["batteryLevel"]?.toIntOrNull() ?: 0).coerceIn(0, 100)
                val tempC = data["temperatureC"]?.toFloatOrNull()
                val revision = data["observedAt"]?.toLongOrNull() ?: 0L
                RemoteAlertTracker.showOverheat(
                    context = this,
                    sourceId = sourceId,
                    sourceName = data["sourceDeviceName"]?.takeIf { it.isNotBlank() }
                        ?: getString(R.string.fallback_other_device),
                    level = level,
                    temperatureC = tempC,
                    sessionId = data["sessionId"]?.takeIf { it.isNotBlank() },
                    revision = revision,
                    eventId = eventId,
                )
                MonitorRuntime.requestUiRefresh()
            }
            "charge_stopped" -> {
                RemoteAlertTracker.stopped(
                    context = this,
                    sourceId = sourceId,
                    sessionId = data["sessionId"]?.takeIf { it.isNotBlank() },
                    revision = data["observedAt"]?.toLongOrNull() ?: 0L,
                )
                MonitorRuntime.requestUiRefresh()
            }
            "status_request" -> reportCurrentStatus(preferences)
        }
        // Receiving a push must not restart the foreground service or add another network poll when backgrounded.
    }

    private fun reportCurrentStatus(preferences: AppPreferences) {
        if (!preferences.isBackendConfigured) return
        val raw = BatteryReader.read(this)
        val safeBattery = if (!preferences.monitorEnabled || MonitorRuntime.isInDisconnectGuard()) {
            raw.copy(charging = false)
        } else {
            raw
        }
        // Reconcile chargeSessionId in case BatteryMonitorService was killed while plugging/unplugging.
        if (!safeBattery.charging && preferences.chargeSessionId != null) {
            preferences.endChargingSession()
        } else if (safeBattery.charging && preferences.chargeSessionId == null) {
            preferences.chargeSessionId = java.util.UUID.randomUUID().toString()
        }
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(6_000L) {
                MonitorRuntime.syncMutex.withLock {
                    BackendClient.from(preferences, requestTimeoutMs = 3_500)
                        .updateDevice(
                            preferences = preferences,
                            battery = safeBattery,
                            etaMinutes = MonitorRuntime.localEtaMinutes.value,
                        )
                }
            }
        }
    }
}
