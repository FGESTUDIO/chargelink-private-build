package my.fgestudio.chargelink.monitor

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import my.fgestudio.chargelink.data.BatterySnapshot
import my.fgestudio.chargelink.data.ChargeCurveBuffer
import my.fgestudio.chargelink.data.ChargeCurvePoint
import my.fgestudio.chargelink.data.ChargeHistoryEntry
import my.fgestudio.chargelink.data.ChargeHistoryStats
import my.fgestudio.chargelink.data.ChargeHistoryStorage
import my.fgestudio.chargelink.data.ChargeHistoryStore
import my.fgestudio.chargelink.data.RoomStatus
import my.fgestudio.chargelink.widget.ChargeLinkTileService
import my.fgestudio.chargelink.widget.ChargeLinkWidgetProvider
import org.json.JSONObject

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
    val lastWorkerVersion: String = "",
    val lastActiveAlertCount: Int = 0,
    val lastAlertOutcome: String? = null,
    val lastAlertOutcomeAtMs: Long = 0L,
    val chargingKeepAliveActive: Boolean = false,
    val wakeEngineMode: String = "",
    val lastBgSyncAtMs: Long = 0L,
    val lanRelayActive: Boolean = false,
    val lanPeerCount: Int = 0,
)

/** Process-local runtime coordination between service, watchdog, FCM receiver, and UI. */
object MonitorRuntime {
    private const val DIAG_PREFS = "chargelink_diag_timeline"
    private const val KEY_TIMELINE = "timeline_json"
    private const val KEY_DIAG_SNAPSHOT = "diag_snapshot_json"
    private const val KEY_CHARGE_HISTORY = "charge_history_v1"

    /** Process-wide serialization lock so updateDevice & sendThresholdAlert never race across callers. */
    val syncMutex: Mutex = Mutex()

    @Volatile var running: Boolean = false
        internal set

    @Volatile var disconnectedGuardUntilMs: Long = 0L
        internal set

    @Volatile var lastKnownBattery: BatterySnapshot? = null
        internal set

    @Volatile private var handoffWakeLock: PowerManager.WakeLock? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var timelineStore: DiagnosticTimeline = DiagnosticTimeline()
    @Volatile private var historyStore: ChargeHistoryStore = ChargeHistoryStore()
    private val velocityTracker = ChargeVelocityTracker()
    private val curveBuffer = ChargeCurveBuffer()

    private val _latestRoomStatus = MutableStateFlow<PublishedRoomStatus?>(null)
    val latestRoomStatus: StateFlow<PublishedRoomStatus?> = _latestRoomStatus.asStateFlow()

    private val _uiRefreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val uiRefreshRequests: SharedFlow<Unit> = _uiRefreshRequests.asSharedFlow()

    private val _alertDismissEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val alertDismissEvents: SharedFlow<String> = _alertDismissEvents.asSharedFlow()
    private val recentDismissedElapsedBySource = java.util.concurrent.ConcurrentHashMap<String, Long>()

    @Volatile var serverClockOffsetMs: Long = 0L
        private set

    private val _diagnostics = MutableStateFlow(SyncDiagnostics())
    val diagnostics: StateFlow<SyncDiagnostics> = _diagnostics.asStateFlow()

    private val _timeline = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val timeline: StateFlow<List<DiagnosticEvent>> = _timeline.asStateFlow()

    private val _localEtaMinutes = MutableStateFlow<Int?>(null)
    val localEtaMinutes: StateFlow<Int?> = _localEtaMinutes.asStateFlow()

    private val _chargeCurvePoints = MutableStateFlow<List<ChargeCurvePoint>>(emptyList())
    val chargeCurvePoints: StateFlow<List<ChargeCurvePoint>> = _chargeCurvePoints.asStateFlow()

    private val _chargeHistory = MutableStateFlow<List<ChargeHistoryEntry>>(emptyList())
    val chargeHistory: StateFlow<List<ChargeHistoryEntry>> = _chargeHistory.asStateFlow()

    private val _chargeHistoryStats = MutableStateFlow(ChargeHistoryStats())
    val chargeHistoryStats: StateFlow<ChargeHistoryStats> = _chargeHistoryStats.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        val prefs = ctx.getSharedPreferences(DIAG_PREFS, Context.MODE_PRIVATE)
        val storage = object : TimelineStorage {
            override fun loadRaw(): String? = prefs.getString(KEY_TIMELINE, null)
            override fun saveRaw(json: String) {
                prefs.edit().putString(KEY_TIMELINE, json).apply()
            }
            override fun clear() {
                prefs.edit().remove(KEY_TIMELINE).apply()
            }
        }
        timelineStore = DiagnosticTimeline(storage = storage)
        _timeline.value = timelineStore.snapshot()

        val historyStorage = object : ChargeHistoryStorage {
            override fun loadRaw(): String? = prefs.getString(KEY_CHARGE_HISTORY, null)
            override fun saveRaw(json: String) {
                prefs.edit().putString(KEY_CHARGE_HISTORY, json).apply()
            }
            override fun clear() {
                prefs.edit().remove(KEY_CHARGE_HISTORY).apply()
            }
        }
        historyStore = ChargeHistoryStore(storage = historyStorage)
        _chargeHistory.value = historyStore.snapshot()
        _chargeHistoryStats.value = historyStore.stats()

        val rawDiag = prefs.getString(KEY_DIAG_SNAPSHOT, null)
        if (!rawDiag.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(rawDiag)
                _diagnostics.value = SyncDiagnostics(
                    lastUploadAtMs = obj.optLong("uAt", 0L),
                    lastUploadLevel = if (obj.has("uLvl") && !obj.isNull("uLvl")) obj.optInt("uLvl") else null,
                    lastUploadCharging = if (obj.has("uChg") && !obj.isNull("uChg")) obj.optBoolean("uChg") else null,
                    lastUploadError = obj.optString("uErr").takeIf { it.isNotBlank() },
                    lastPollAtMs = obj.optLong("pAt", 0L),
                    lastPollError = obj.optString("pErr").takeIf { it.isNotBlank() },
                    lastProtocolVersion = obj.optInt("proto", 0),
                    lastWorkerVersion = obj.optString("wVer", ""),
                    lastActiveAlertCount = obj.optInt("aCnt", 0),
                    lastAlertOutcome = obj.optString("aOut").takeIf { it.isNotBlank() },
                    lastAlertOutcomeAtMs = obj.optLong("aAt", 0L),
                    chargingKeepAliveActive = false,
                    wakeEngineMode = obj.optString("wake", ""),
                    lastBgSyncAtMs = obj.optLong("bgAt", 0L),
                )
            }
        }
    }

    fun onBatteryObservation(
        snapshot: BatterySnapshot,
        targetThreshold: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val prev = lastKnownBattery
        lastKnownBattery = snapshot
        _localEtaMinutes.value = velocityTracker.record(
            level = snapshot.level,
            charging = snapshot.charging,
            targetThreshold = targetThreshold,
            nowMs = nowMs,
        )
        _chargeCurvePoints.value = curveBuffer.record(snapshot = snapshot, nowMs = nowMs)
        val completed = historyStore.onBatterySample(
            snapshot = snapshot,
            targetThreshold = targetThreshold,
            nowMs = nowMs,
        )
        if (completed != null) {
            _chargeHistory.value = historyStore.snapshot()
            _chargeHistoryStats.value = historyStore.stats()
            recordEvent(
                category = "HISTORY",
                level = DiagnosticLevel.INFO,
                summary = "${completed.startLevel}%→${completed.endLevel}% (${completed.durationMinutes}m)",
            )
        }
        appContext?.let {
            ChargeLinkWidgetProvider.refreshFromRuntime(it)
            if (prev == null || prev.level != snapshot.level || prev.charging != snapshot.charging) {
                ChargeLinkTileService.requestSync(it)
            }
        }
    }

    fun clearChargeHistory() {
        historyStore.clear()
        _chargeHistory.value = emptyList()
        _chargeHistoryStats.value = ChargeHistoryStats()
    }

    /**
     * Acquires a strongly-referenced handoff WakeLock so GC finalization can never release it
     * while handing off from BroadcastReceiver to BatteryMonitorService.
     */
    @Synchronized
    fun acquireHandoffWakeLock(context: Context, tag: String = "ChargeLink:Handoff", timeoutMs: Long = 10_000L) {
        val pm = context.applicationContext.getSystemService(PowerManager::class.java) ?: return
        runCatching {
            val wl = handoffWakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag).apply {
                setReferenceCounted(false)
            }.also { handoffWakeLock = it }
            wl.acquire(timeoutMs)
        }
    }

    @Synchronized
    fun releaseHandoffWakeLock() {
        runCatching {
            val wl = handoffWakeLock
            if (wl != null && wl.isHeld) wl.release()
        }
    }

    fun isInDisconnectGuard(): Boolean = SystemClock.elapsedRealtime() < disconnectedGuardUntilMs

    fun recordEvent(category: String, level: DiagnosticLevel, summary: String) {
        _timeline.value = timelineStore.record(category, level, summary)
    }

    fun clearTimeline() {
        _timeline.value = timelineStore.clear()
    }

    fun publishRoomStatus(roomCode: String, status: RoomStatus, fromBackground: Boolean = false) {
        val now = System.currentTimeMillis()
        _latestRoomStatus.value = PublishedRoomStatus(
            roomCode = roomCode,
            status = status,
            receivedAtMs = now,
        )
        recordPollSuccess(status, now, fromBackground = fromBackground)
        appContext?.let { ChargeLinkWidgetProvider.refreshFromRuntime(it) }
    }

    fun recordPollSuccess(
        status: RoomStatus,
        now: Long = System.currentTimeMillis(),
        fromBackground: Boolean = false,
    ) {
        if (status.serverNow > 0L) {
            serverClockOffsetMs = status.serverNow - now
        }
        _diagnostics.update {
            it.copy(
                lastPollAtMs = now,
                lastPollError = null,
                lastProtocolVersion = status.protocolVersion,
                lastWorkerVersion = status.workerVersion.ifBlank { it.lastWorkerVersion },
                lastActiveAlertCount = status.activeAlerts.size,
                lastBgSyncAtMs = if (fromBackground) now else it.lastBgSyncAtMs,
            )
        }
        persistDiagnostics()
        if (fromBackground || status.activeAlerts.isNotEmpty()) {
            recordEvent(
                category = if (fromBackground) "BG_POLL" else "POLL",
                level = DiagnosticLevel.OK,
                summary = "v${status.protocolVersion} · ${status.devices.size} dev · ${status.activeAlerts.size} alert(s)",
            )
        }
    }

    fun recordUploadSuccess(level: Int, charging: Boolean, fromBackground: Boolean = false) {
        val now = System.currentTimeMillis()
        _diagnostics.update {
            it.copy(
                lastUploadAtMs = now,
                lastUploadLevel = level,
                lastUploadCharging = charging,
                lastUploadError = null,
                lastBgSyncAtMs = if (fromBackground) now else it.lastBgSyncAtMs,
            )
        }
        persistDiagnostics()
        recordEvent(
            category = if (fromBackground) "BG_UP" else "UPLOAD",
            level = DiagnosticLevel.OK,
            summary = "$level% · ${if (charging) "charging" else "idle"}",
        )
    }

    fun recordUploadError(error: String, fromBackground: Boolean = false) {
        val clipped = error.take(120)
        _diagnostics.update {
            it.copy(lastUploadError = clipped)
        }
        persistDiagnostics()
        recordEvent(
            category = if (fromBackground) "BG_UP" else "UPLOAD",
            level = DiagnosticLevel.ERROR,
            summary = "Upload failed: $clipped",
        )
    }

    fun recordPollError(error: String, fromBackground: Boolean = false) {
        val clipped = error.take(120)
        _diagnostics.update {
            it.copy(lastPollError = clipped)
        }
        persistDiagnostics()
        recordEvent(
            category = if (fromBackground) "BG_POLL" else "POLL",
            level = DiagnosticLevel.ERROR,
            summary = "Poll failed: $clipped",
        )
    }

    fun recordAlertOutcome(outcome: String, detail: String? = null) {
        val now = System.currentTimeMillis()
        _diagnostics.update {
            it.copy(
                lastAlertOutcome = outcome,
                lastAlertOutcomeAtMs = now,
            )
        }
        persistDiagnostics()
        val level = when (outcome) {
            "SHOWN" -> DiagnosticLevel.OK
            "NOTIF_BLOCKED", "CHANNEL_NO_BANNER" -> DiagnosticLevel.ERROR
            else -> DiagnosticLevel.WARN
        }
        val text = if (detail.isNullOrBlank()) outcome else "$outcome ($detail)"
        recordEvent("ALERT", level, text)
    }

    fun recordChargingKeepAlive(active: Boolean) {
        _diagnostics.update { it.copy(chargingKeepAliveActive = active) }
    }

    fun recordWakeEngine(mode: String) {
        _diagnostics.update { it.copy(wakeEngineMode = mode) }
        persistDiagnostics()
    }

    fun recordLanState(active: Boolean, peerCount: Int) {
        _diagnostics.update {
            it.copy(
                lanRelayActive = active,
                lanPeerCount = peerCount.coerceAtLeast(0),
            )
        }
    }

    fun notifyAlertDismissed(sourceId: String) {
        recentDismissedElapsedBySource[sourceId] = SystemClock.elapsedRealtime()
        _alertDismissEvents.tryEmit(sourceId)
    }

    fun wasRecentlyDismissed(sourceId: String, sinceElapsedMs: Long): Boolean {
        val dismissedAt = recentDismissedElapsedBySource[sourceId] ?: return false
        return dismissedAt >= sinceElapsedMs
    }

    fun clearRoomStatus() {
        _latestRoomStatus.value = null
        serverClockOffsetMs = 0L
        _diagnostics.value = SyncDiagnostics()
        clearTimeline()
        appContext?.getSharedPreferences(DIAG_PREFS, Context.MODE_PRIVATE)
            ?.edit()?.remove(KEY_DIAG_SNAPSHOT)?.apply()
        appContext?.let { ChargeLinkWidgetProvider.refreshFromRuntime(it) }
    }

    fun requestUiRefresh() {
        _uiRefreshRequests.tryEmit(Unit)
    }

    private fun persistDiagnostics() {
        val ctx = appContext ?: return
        val d = _diagnostics.value
        val obj = JSONObject()
            .put("uAt", d.lastUploadAtMs)
            .put("uLvl", d.lastUploadLevel ?: JSONObject.NULL)
            .put("uChg", d.lastUploadCharging ?: JSONObject.NULL)
            .put("uErr", d.lastUploadError ?: "")
            .put("pAt", d.lastPollAtMs)
            .put("pErr", d.lastPollError ?: "")
            .put("proto", d.lastProtocolVersion)
            .put("wVer", d.lastWorkerVersion)
            .put("aCnt", d.lastActiveAlertCount)
            .put("aOut", d.lastAlertOutcome ?: "")
            .put("aAt", d.lastAlertOutcomeAtMs)
            .put("wake", d.wakeEngineMode)
            .put("bgAt", d.lastBgSyncAtMs)
        ctx.getSharedPreferences(DIAG_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DIAG_SNAPSHOT, obj.toString())
            .apply()
    }
}
