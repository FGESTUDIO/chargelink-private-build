package my.fgestudio.chargelink.data

data class PairingResult(
    val roomCode: String,
    val authToken: String,
)

data class RemoteDevice(
    val id: String,
    val name: String,
    val threshold: Int,
    val batteryLevel: Int,
    val charging: Boolean,
    val lastSeen: Long,
    val pushReady: Boolean,
)

data class RoomStatus(
    val devices: List<RemoteDevice>,
)

data class BatterySnapshot(
    val level: Int,
    val charging: Boolean,
)

data class AlertResult(
    val sent: Int,
    val duplicate: Boolean,
    val reason: String?,
)

data class StatusRefreshResult(
    val requested: Int,
)

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Error(val message: String) : ApiResult<Nothing>
}
