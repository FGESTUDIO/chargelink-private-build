package my.fgestudio.chargelink.monitor

import kotlin.math.abs

/**
 * Decides whether a battery state change should write to the Cloudflare Worker KV backend.
 * Designed to keep threshold alerts and unplug events instantaneous while cutting idle KV
 * writes by ~80% to comfortably stay within Cloudflare Workers Free Tier daily limits.
 */
object BatteryReportPolicy {
    const val CHARGING_STEP_PERCENT = 1
    const val NEAR_THRESHOLD_WINDOW = 5
    const val IDLE_STEP_PERCENT = 5
    const val CHARGING_MAX_SILENCE_MS = 2 * 60_000L
    const val IDLE_MAX_SILENCE_MS = 30 * 60_000L

    fun shouldReport(
        currentLevel: Int,
        currentCharging: Boolean,
        threshold: Int,
        lastReportedLevel: Int?,
        lastReportedCharging: Boolean?,
        lastReportAtMs: Long,
        nowMs: Long,
        hasPendingStops: Boolean,
        forceSync: Boolean = false,
    ): Boolean {
        if (forceSync || hasPendingStops) return true
        if (lastReportedLevel == null || lastReportedCharging == null || lastReportAtMs <= 0L) return true
        if (currentCharging != lastReportedCharging) return true

        val elapsed = (nowMs - lastReportAtMs).coerceAtLeast(0L)
        val delta = abs(currentLevel - lastReportedLevel)

        if (currentCharging) {
            val crossedThreshold = lastReportedLevel < threshold && currentLevel >= threshold
            if (crossedThreshold) return true
            val nearOrAboveThreshold = currentLevel >= threshold - NEAR_THRESHOLD_WINDOW
            if (nearOrAboveThreshold && delta >= 1) return true
            if (delta >= CHARGING_STEP_PERCENT) return true
            return elapsed >= CHARGING_MAX_SILENCE_MS
        }

        if (delta >= IDLE_STEP_PERCENT) return true
        return elapsed >= IDLE_MAX_SILENCE_MS
    }
}
