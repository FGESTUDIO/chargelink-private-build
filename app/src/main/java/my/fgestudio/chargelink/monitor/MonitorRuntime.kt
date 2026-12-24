package my.fgestudio.chargelink.monitor

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import my.fgestudio.chargelink.data.RoomStatus

data class PublishedRoomStatus(
    val roomCode: String,
    val status: RoomStatus,
    val receivedAtMs: Long,
)

/** Process-local runtime coordination between service, FCM receiver, and UI. */
object MonitorRuntime {
    @Volatile var running: Boolean = false
        internal set

    @Volatile var disconnectedGuardUntilMs: Long = 0L
        internal set

    private val _latestRoomStatus = MutableStateFlow<PublishedRoomStatus?>(null)
    val latestRoomStatus: StateFlow<PublishedRoomStatus?> = _latestRoomStatus.asStateFlow()

    private val _uiRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val uiRefreshRequests: SharedFlow<Unit> = _uiRefreshRequests.asSharedFlow()

    fun isInDisconnectGuard(): Boolean = SystemClock.elapsedRealtime() < disconnectedGuardUntilMs

    fun publishRoomStatus(roomCode: String, status: RoomStatus) {
        _latestRoomStatus.value = PublishedRoomStatus(
            roomCode = roomCode,
            status = status,
            receivedAtMs = System.currentTimeMillis(),
        )
    }

    fun clearRoomStatus() {
        _latestRoomStatus.value = null
    }

    fun requestUiRefresh() {
        _uiRefreshRequests.tryEmit(Unit)
    }
}
