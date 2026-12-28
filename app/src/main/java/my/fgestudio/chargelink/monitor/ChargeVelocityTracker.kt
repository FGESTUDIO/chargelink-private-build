package my.fgestudio.chargelink.monitor

import kotlin.math.roundToInt

/**
 * Computes live smoothed charging velocity (%/min) and estimated minutes remaining to reach
 * the configured target threshold. Pure Kotlin, thread-safe, and resets cleanly on unplug.
 */
class ChargeVelocityTracker {
    private val lock = Any()
    private var anchorLevel: Int = -1
    private var anchorAtMs: Long = 0L
    private var lastLevel: Int = -1
    private var lastAtMs: Long = 0L
    private var smoothedPctPerMin: Double? = null

    fun reset() = synchronized(lock) {
        anchorLevel = -1
        anchorAtMs = 0L
        lastLevel = -1
        lastAtMs = 0L
        smoothedPctPerMin = null
    }

    /**
     * Records a live battery observation and returns estimated minutes remaining to [targetThreshold],
     * `0` if already at/above target while charging, or `null` if not charging / insufficient data.
     */
    fun record(
        level: Int,
        charging: Boolean,
        targetThreshold: Int,
        nowMs: Long,
    ): Int? = synchronized(lock) {
        if (!charging) {
            reset()
            return@synchronized null
        }
        val clampedLevel = level.coerceIn(0, 100)
        if (clampedLevel >= targetThreshold) {
            lastLevel = clampedLevel
            lastAtMs = nowMs
            return@synchronized 0
        }
        // Reset if battery level unexpectedly dropped significantly (e.g., rapid swap / session restart)
        if (lastLevel >= 0 && clampedLevel < lastLevel - 2) {
            reset()
        }
        if (anchorLevel < 0 || anchorAtMs <= 0L) {
            anchorLevel = clampedLevel
            anchorAtMs = nowMs
            lastLevel = clampedLevel
            lastAtMs = nowMs
            return@synchronized null
        }

        if (clampedLevel > lastLevel && nowMs > lastAtMs) {
            val deltaPct = (clampedLevel - lastLevel).toDouble()
            val deltaMin = (nowMs - lastAtMs).toDouble() / 60_000.0
            // Ignore implausible spikes (> 10%/min or < 0.05%/min)
            if (deltaMin >= 0.15) {
                val instantRate = (deltaPct / deltaMin).coerceIn(0.05, 8.0)
                smoothedPctPerMin = smoothedPctPerMin?.let { prev ->
                    prev * 0.65 + instantRate * 0.35
                } ?: instantRate
                lastLevel = clampedLevel
                lastAtMs = nowMs
            }
        } else if (clampedLevel > anchorLevel && smoothedPctPerMin == null && nowMs > anchorAtMs) {
            val totalMin = (nowMs - anchorAtMs).toDouble() / 60_000.0
            if (totalMin >= 0.25) {
                smoothedPctPerMin = ((clampedLevel - anchorLevel).toDouble() / totalMin).coerceIn(0.05, 8.0)
                lastLevel = clampedLevel
                lastAtMs = nowMs
            }
        }

        val rate = smoothedPctPerMin ?: return@synchronized null
        if (rate <= 0.01) return@synchronized null
        val remainingPct = (targetThreshold - clampedLevel).coerceAtLeast(0)
        return@synchronized (remainingPct / rate).roundToInt().coerceIn(1, 720)
    }

    fun currentSpeedPctPerMin(): Double? = synchronized(lock) { smoothedPctPerMin }
}
