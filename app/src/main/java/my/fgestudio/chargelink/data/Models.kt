package my.fgestudio.chargelink.data

data class PairingResult(
    val roomCode: String,
    val authToken: String,
    val maxDevices: Int = 5,
    val expiresAt: Long = 0L,
    val lanKey: String? = null,
)

data class InviteCodeResult(
    val inviteCode: String,
    val roomCode: String,
    val expiresAt: Long,
    val maxDevices: Int = 5,
)

data class HealthStatus(
    val ok: Boolean,
    val service: String,
    val protocolVersion: Int,
    val firebaseConfigured: Boolean,
    val accessKeyRequired: Boolean,
    val webhookConfigured: Boolean = false,
    val workerVersion: String = "",
)

data class RemoteDevice(
    val id: String,
    val name: String,
    val icon: String = "phone",
    val platform: String = "android",
    val threshold: Int,
    val batteryLevel: Int,
    val charging: Boolean,
    val lastSeen: Long,
    val pushReady: Boolean,
    val observedAt: Long = 0L,
    val sessionId: String? = null,
    val reminderIntervalMinutes: Int = 1,
    val temperatureC: Float? = null,
    val etaMinutes: Int? = null,
    val powerWatts: Float? = null,
)

data class DirectAlert(
    val eventId: String,
    val sourceDeviceId: String,
    val sourceDeviceName: String,
    val batteryLevel: Int,
    val threshold: Int,
    val sessionId: String? = null,
    val observedAt: Long = 0L,
    val testAlert: Boolean = false,
    val createdAt: Long = 0L,
    val alertKind: String = if (testAlert) "test" else "threshold",
    val temperatureC: Float? = null,
)

data class RoomStatus(
    val devices: List<RemoteDevice>,
    val activeAlerts: List<DirectAlert> = emptyList(),
    val maxDevices: Int = 5,
    val protocolVersion: Int = 1,
    val pairingExpiresAt: Long = 0L,
    val pairLocked: Boolean = false,
    val serverNow: Long = 0L,
    val webhookConfigured: Boolean = false,
    val workerVersion: String = "",
    val lanKey: String? = null,
)

enum class ChargeSource {
    NONE,
    AC,
    USB,
    WIRELESS,
}

data class BatterySnapshot(
    val level: Int,
    val charging: Boolean,
    val chargeSource: ChargeSource = if (charging) ChargeSource.AC else ChargeSource.NONE,
    val temperatureC: Float? = null,
    val powerWatts: Float? = null,
    val plugged: Int = 0,
    val status: Int = 0,
)

data class AlertResult(
    val sent: Int,
    val queuedForPoll: Int = 0,
    val duplicate: Boolean,
    val reason: String?,
    val webhookDelivered: Boolean = false,
    val webhookStatus: String = "unconfigured",
)

data class WebhookTestResult(
    val configured: Boolean,
    val delivered: Boolean,
    val webhookStatus: String,
    val httpStatus: Int? = null,
    val error: String? = null,
    val latencyMs: Long = 0L,
)

data class StatusRefreshResult(
    val requested: Int,
)

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Error(
        val message: String,
        val code: String? = null,
        val httpStatus: Int? = null,
    ) : ApiResult<Nothing>
}
