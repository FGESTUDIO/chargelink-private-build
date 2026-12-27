package my.fgestudio.chargelink.monitor

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import my.fgestudio.chargelink.data.RoomStatus

data class PublishedRoomStatus(
    val roomCode: String,
    val status: RoomStatus,
    val receivedAtMs: Long,
)

data class SyncDiagnostics(
    val lastUploadAtMs: Long = 0L,
    val lastUploadLevel: Int? = null,
    val lastUploadCharging: Boolean? = null,
    val lastUploadError: String? = null,
    val lastPollAtMs: Long = 0L,
    val lastPollError: String? = null,
    val lastProtocolVersion: Int = 0,
    val lastActiveAlertCount: Int = 0,
    val lastAlertOutcome: String? = null,
    val lastAlertOutcomeAtMs: Long = 0L,
    val chargingKeepAliveActive: Boolean = false,
    val wakeEngineMode: String = "",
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

    private val _diagnostics = MutableStateFlow(SyncDiagnostics())
    val diagnostics: StateFlow<SyncDiagnostics> = _diagnostics.asStateFlow()

    fun isInDisconnectGuard(): Boolean = SystemClock.elapsedRealtime() < disconnectedGuardUntilMs

    fun publishRoomStatus(roomCode: String, status: RoomStatus) {
        val now = System.currentTimeMillis()
        _latestRoomStatus.value = PublishedRoomStatus(
            roomCode = roomCode,
            status = status,
            receivedAtMs = now,
        )
        recordPollSuccess(status, now)
    }

    fun recordPollSuccess(status: RoomStatus, now: Long = System.currentTimeMillis()) {
        _diagnostics.update {
            it.copy(
                lastPollAtMs = now,
                lastPollError = null,
                lastProtocolVersion = status.protocolVersion,
                lastActiveAlertCount = status.activeAlerts.size,
            )
        }
    }

    fun recordUploadSuccess(level: Int, charging: Boolean) {
        val now = System.currentTimeMillis()
        _diagnostics.update {
            it.copy(
                lastUploadAtMs = now,
                lastUploadLevel = level,
                lastUploadCharging = charging,
                lastUploadError = null,
            )
        }
    }

    fun recordUploadError(error: String) {
        _diagnostics.update {
            it.copy(lastUploadError = error.take(120))
        }
    }

    fun recordPollError(error: String) {
        _diagnostics.update {
            it.copy(lastPollError = error.take(120))
        }
    }

    fun recordAlertOutcome(outcome: String) {
        val now = System.currentTimeMillis()
        _diagnostics.update {
            it.copy(
                lastAlertOutcome = outcome,
                lastAlertOutcomeAtMs = now,
            )
        }
    }

    fun recordChargingKeepAlive(active: Boolean) {
        _diagnostics.update { it.copy(chargingKeepAliveActive = active) }
    }

    fun recordWakeEngine(mode: String) {
        _diagnostics.update { it.copy(wakeEngineMode = mode) }
    }

    fun clearRoomStatus() {
        _latestRoomStatus.value = null
        _diagnostics.value = SyncDiagnostics()
    }

    fun requestUiRefresh() {
        _uiRefreshRequests.tryEmit(Unit)
    }
}
