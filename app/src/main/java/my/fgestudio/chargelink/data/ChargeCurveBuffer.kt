package my.fgestudio.chargelink.data

import kotlin.math.abs

data class ChargeCurvePoint(
    val timestampMs: Long,
    val level: Int,
    val powerWatts: Float?,
    val temperatureC: Float?,
)

/**
 * Thread-safe bounded ring buffer capturing live battery telemetry points for the active charging session.
 * Automatically clears when unplugged so the Home live charging curve always reflects the current session.
 */
class ChargeCurveBuffer(
    private val maxPoints: Int = 60,
    private val minSampleIntervalMs: Long = 60_000L,
) {
    private val points = ArrayDeque<ChargeCurvePoint>(maxPoints)

    @Synchronized
    fun record(
        snapshot: BatterySnapshot,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ChargeCurvePoint> {
        if (!snapshot.charging) {
            if (points.isNotEmpty()) {
                points.clear()
            }
            return emptyList()
        }
        val level = snapshot.level.coerceIn(0, 100)
        val power = snapshot.powerWatts?.takeIf { it.isFinite() && it >= 0f }
        val temp = snapshot.temperatureC?.takeIf { it.isFinite() && it in -10f..100f }
        val last = points.lastOrNull()
        val shouldAppend = when {
            last == null -> true
            nowMs < last.timestampMs -> false
            level != last.level -> true
            nowMs - last.timestampMs >= minSampleIntervalMs -> true
            power != null && last.powerWatts != null && abs(power - last.powerWatts) >= 3.0f && nowMs - last.timestampMs >= 10_000L -> true
            temp != null && last.temperatureC != null && abs(temp - last.temperatureC) >= 1.0f && nowMs - last.timestampMs >= 10_000L -> true
            else -> false
        }
        if (shouldAppend) {
            if (points.size >= maxPoints) {
                points.removeFirst()
            }
            points.addLast(
                ChargeCurvePoint(
                    timestampMs = nowMs,
                    level = level,
                    powerWatts = power,
                    temperatureC = temp,
                ),
            )
        }
        return points.toList()
    }

    @Synchronized
    fun snapshot(): List<ChargeCurvePoint> = points.toList()

    @Synchronized
    fun clear() {
        points.clear()
    }
}
