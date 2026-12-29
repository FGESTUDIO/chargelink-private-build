package my.fgestudio.chargelink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeCurveBufferTest {
    @Test
    fun `records level changes, throttles duplicates, and clears on unplug`() {
        val buf = ChargeCurveBuffer(maxPoints = 60, minSampleIntervalMs = 60_000L)
        val t0 = 1_700_000_000_000L

        // Initial charging sample
        val p1 = buf.record(BatterySnapshot(level = 50, charging = true, temperatureC = 32.0f, powerWatts = 20.0f), t0)
        assertEquals(1, p1.size)
        assertEquals(50, p1[0].level)

        // Same level within 60s -> ignored
        val p2 = buf.record(BatterySnapshot(level = 50, charging = true, temperatureC = 32.2f, powerWatts = 20.5f), t0 + 15_000L)
        assertEquals(1, p2.size)

        // Level increases -> recorded immediately
        val p3 = buf.record(BatterySnapshot(level = 51, charging = true, temperatureC = 32.5f, powerWatts = 21.0f), t0 + 20_000L)
        assertEquals(2, p3.size)
        assertEquals(51, p3[1].level)

        // Significant wattage drop (>= 3W) after 10s -> recorded even at same level
        val p4 = buf.record(BatterySnapshot(level = 51, charging = true, temperatureC = 32.5f, powerWatts = 14.0f), t0 + 35_000L)
        assertEquals(3, p4.size)
        assertEquals(14.0f, p4[2].powerWatts!!, 0.01f)

        // Significant temperature rise (>= 1.0C) after 10s -> recorded
        val p5 = buf.record(BatterySnapshot(level = 51, charging = true, temperatureC = 34.0f, powerWatts = 14.0f), t0 + 50_000L)
        assertEquals(4, p5.size)

        // Unplug clears buffer immediately
        val cleared = buf.record(BatterySnapshot(level = 51, charging = false), t0 + 55_000L)
        assertTrue(cleared.isEmpty())
        assertTrue(buf.snapshot().isEmpty())
    }

    @Test
    fun `enforces 60-point ring buffer cap and rejects invalid telemetry`() {
        val buf = ChargeCurveBuffer(maxPoints = 60, minSampleIntervalMs = 1_000L)
        val t0 = 1_700_000_000_000L

        for (i in 0 until 75) {
            buf.record(
                BatterySnapshot(
                    level = (20 + i).coerceAtMost(100),
                    charging = true,
                    powerWatts = if (i == 0) Float.NaN else 18.0f,
                    temperatureC = if (i == 0) 999f else 35.0f,
                ),
                nowMs = t0 + i * 2_000L,
            )
        }
        val pts = buf.snapshot()
        assertEquals(60, pts.size)
        assertEquals(t0 + 15 * 2_000L, pts.first().timestampMs)
        assertEquals(t0 + 74 * 2_000L, pts.last().timestampMs)

        // Verify NaN / out-of-range telemetry is sanitized to null
        val fresh = ChargeCurveBuffer()
        val sanitized = fresh.record(
            BatterySnapshot(level = 150, charging = true, powerWatts = -5f, temperatureC = 150f),
            nowMs = t0,
        )
        assertEquals(100, sanitized[0].level)
        assertNull(sanitized[0].powerWatts)
        assertNull(sanitized[0].temperatureC)
    }
}
