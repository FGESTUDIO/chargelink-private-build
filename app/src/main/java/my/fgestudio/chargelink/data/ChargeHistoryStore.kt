package my.fgestudio.chargelink.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

data class ChargeHistoryEntry(
    val startedAtMs: Long,
    val endedAtMs: Long,
    val startLevel: Int,
    val endLevel: Int,
    val targetThreshold: Int,
    val peakTempC: Float?,
    val reachedTarget: Boolean,
    val unpluggedSafely: Boolean,
    val peakPowerWatts: Float? = null,
) {
    val durationMinutes: Int
        get() = ((endedAtMs - startedAtMs).coerceAtLeast(0L) / 60_000L).toInt()
}

data class ChargeHistoryStats(
    val totalSessions: Int = 0,
    val safeStopCount: Int = 0,
    val safeStopStreak: Int = 0,
    val avgDurationMinutes: Int = 0,
    val highestPeakTempC: Float? = null,
    val highestPeakPowerWatts: Float? = null,
)

interface ChargeHistoryStorage {
    fun loadRaw(): String?
    fun saveRaw(json: String)
    fun clear()
}

/**
 * Pure Kotlin local-only charging history tracker & battery protection insights store.
 * Stores up to [MAX_ENTRIES] completed sessions on disk (zero cloud upload, zero PII).
 */
class ChargeHistoryStore(
    private val storage: ChargeHistoryStorage? = null,
    private val maxEntries: Int = MAX_ENTRIES,
) {
    private val lock = Any()
    private val entries = ArrayDeque<ChargeHistoryEntry>()

    // Active charging session accumulator
    private var activeStartedAtMs: Long = 0L
    private var activeStartLevel: Int = -1
    private var activeLastLevel: Int = -1
    private var activeTarget: Int = 95
    private var activePeakTempC: Float? = null
    private var activePeakPowerW: Float? = null
    private var activeReachedTarget: Boolean = false

    init {
        hydrate()
    }

    fun hydrate() = synchronized(lock) {
        entries.clear()
        val raw = storage?.loadRaw() ?: return@synchronized
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@synchronized
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val startAt = obj.optLong("sAt", 0L)
            val endAt = obj.optLong("eAt", 0L)
            if (startAt <= 0L || endAt < startAt) continue
            val temp = if (obj.has("pT") && !obj.isNull("pT")) obj.optDouble("pT").takeIf { it.isFinite() }?.toFloat() else null
            val power = if (obj.has("pW") && !obj.isNull("pW")) obj.optDouble("pW").takeIf { it.isFinite() }?.toFloat() else null
            entries.addLast(
                ChargeHistoryEntry(
                    startedAtMs = startAt,
                    endedAtMs = endAt,
                    startLevel = obj.optInt("sLv", 0).coerceIn(0, 100),
                    endLevel = obj.optInt("eLv", 0).coerceIn(0, 100),
                    targetThreshold = obj.optInt("tgt", 95).coerceIn(50, 100),
                    peakTempC = temp,
                    reachedTarget = obj.optBoolean("rch", false),
                    unpluggedSafely = obj.optBoolean("safe", false),
                    peakPowerWatts = power,
                ),
            )
        }
        while (entries.size > maxEntries) entries.removeFirst()
    }

    /**
     * Feeds live battery observations. When an active session ends (unplug), persists a summary
     * entry if the session lasted >= 2 minutes or gained >= 3% battery.
     * Returns the newly recorded [ChargeHistoryEntry] if a session just completed, else null.
     */
    fun onBatterySample(
        snapshot: BatterySnapshot,
        targetThreshold: Int,
        nowMs: Long,
    ): ChargeHistoryEntry? = synchronized(lock) {
        if (snapshot.charging) {
            if (activeStartedAtMs <= 0L) {
                activeStartedAtMs = nowMs
                activeStartLevel = snapshot.level
                activeLastLevel = snapshot.level
                activeTarget = targetThreshold
                activePeakTempC = snapshot.temperatureC
                activePeakPowerW = snapshot.powerWatts
                activeReachedTarget = snapshot.level >= targetThreshold
            } else {
                activeLastLevel = maxOf(activeLastLevel, snapshot.level)
                activeTarget = targetThreshold
                snapshot.temperatureC?.let { temp ->
                    activePeakTempC = activePeakTempC?.let { prev -> maxOf(prev, temp) } ?: temp
                }
                snapshot.powerWatts?.let { watts ->
                    activePeakPowerW = activePeakPowerW?.let { prev -> maxOf(prev, watts) } ?: watts
                }
                if (snapshot.level >= targetThreshold) {
                    activeReachedTarget = true
                }
            }
            return@synchronized null
        }

        if (activeStartedAtMs <= 0L) return@synchronized null

        val durationMs = (nowMs - activeStartedAtMs).coerceAtLeast(0L)
        val endLevel = maxOf(activeLastLevel, snapshot.level).coerceIn(0, 100)
        val gained = endLevel - activeStartLevel
        val entry = if (durationMs >= MIN_SESSION_DURATION_MS || gained >= MIN_GAIN_PERCENT) {
            val safe = endLevel <= (activeTarget + 2).coerceAtMost(99) || (activeTarget == 100 && endLevel <= 100)
            ChargeHistoryEntry(
                startedAtMs = activeStartedAtMs,
                endedAtMs = nowMs,
                startLevel = activeStartLevel.coerceIn(0, 100),
                endLevel = endLevel,
                targetThreshold = activeTarget,
                peakTempC = activePeakTempC?.let { (it * 10f).roundToInt() / 10f },
                reachedTarget = activeReachedTarget || endLevel >= activeTarget,
                unpluggedSafely = safe,
                peakPowerWatts = activePeakPowerW?.let { (it * 10f).roundToInt() / 10f },
            ).also { completed ->
                entries.addLast(completed)
                while (entries.size > maxEntries) entries.removeFirst()
                persistLocked()
            }
        } else {
            null
        }
        resetActiveLocked()
        entry
    }

    fun snapshot(): List<ChargeHistoryEntry> = synchronized(lock) { entries.toList().asReversed() }

    fun stats(): ChargeHistoryStats = synchronized(lock) {
        if (entries.isEmpty()) return@synchronized ChargeHistoryStats()
        val list = entries.toList()
        val safeCount = list.count { it.unpluggedSafely }
        var streak = 0
        for (item in list.asReversed()) {
            if (item.unpluggedSafely) streak += 1 else break
        }
        val avgMin = list.map { it.durationMinutes }.average().roundToInt()
        val maxTemp = list.mapNotNull { it.peakTempC }.maxOrNull()
        val maxPower = list.mapNotNull { it.peakPowerWatts }.maxOrNull()
        ChargeHistoryStats(
            totalSessions = list.size,
            safeStopCount = safeCount,
            safeStopStreak = streak,
            avgDurationMinutes = avgMin,
            highestPeakTempC = maxTemp,
            highestPeakPowerWatts = maxPower,
        )
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        resetActiveLocked()
        storage?.clear()
    }

    private fun resetActiveLocked() {
        activeStartedAtMs = 0L
        activeStartLevel = -1
        activeLastLevel = -1
        activeTarget = 95
        activePeakTempC = null
        activePeakPowerW = null
        activeReachedTarget = false
    }

    private fun persistLocked() {
        val store = storage ?: return
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("sAt", e.startedAtMs)
                    .put("eAt", e.endedAtMs)
                    .put("sLv", e.startLevel)
                    .put("eLv", e.endLevel)
                    .put("tgt", e.targetThreshold)
                    .put("pT", e.peakTempC?.toDouble() ?: JSONObject.NULL)
                    .put("pW", e.peakPowerWatts?.toDouble() ?: JSONObject.NULL)
                    .put("rch", e.reachedTarget)
                    .put("safe", e.unpluggedSafely),
            )
        }
        store.saveRaw(arr.toString())
    }

    companion object {
        const val MAX_ENTRIES = 30
        private const val MIN_SESSION_DURATION_MS = 2 * 60_000L
        private const val MIN_GAIN_PERCENT = 3
    }
}
