package my.fgestudio.chargelink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeHistoryStoreTest {

    private class MemoryHistoryStorage : ChargeHistoryStorage {
        var raw: String? = null
        override fun loadRaw(): String? = raw
        override fun saveRaw(json: String) {
            raw = json
        }
        override fun clear() {
            raw = null
        }
    }

    private fun snap(level: Int, charging: Boolean, tempC: Float? = 34.0f, powerW: Float? = null) = BatterySnapshot(
        level = level,
        charging = charging,
        temperatureC = tempC,
        powerWatts = powerW,
    )

    @Test
    fun recordsCompletedSessionsComputesStreakAndPersists() {
        val storage = MemoryHistoryStorage()
        val store = ChargeHistoryStore(storage = storage)
        val t0 = 1_700_000_000_000L

        // Session 1: 40% -> 95% (target 95%, safe unplug, peak 39.6C, peak 44.2W)
        assertNull(store.onBatterySample(snap(40, true, 33.2f, 22.5f), 95, t0))
        assertNull(store.onBatterySample(snap(80, true, 39.6f, 44.2f), 95, t0 + 20 * 60_000L))
        assertNull(store.onBatterySample(snap(95, true, 37.1f, 11.0f), 95, t0 + 30 * 60_000L))
        val entry1 = store.onBatterySample(snap(95, false, 36.5f, null), 95, t0 + 31 * 60_000L)
        assertNotNull(entry1)
        assertEquals(40, entry1!!.startLevel)
        assertEquals(95, entry1.endLevel)
        assertEquals(39.6f, entry1.peakTempC!!, 0.01f)
        assertEquals(44.2f, entry1.peakPowerWatts!!, 0.05f)
        assertTrue(entry1.reachedTarget)
        assertTrue(entry1.unpluggedSafely)

        // Session 2: 50% -> 99% when target was 90% -> over target (breaks safe streak)
        store.onBatterySample(snap(50, true, 35.0f, 18.0f), 90, t0 + 60 * 60_000L)
        store.onBatterySample(snap(99, true, 41.2f, 12.4f), 90, t0 + 90 * 60_000L)
        val entry2 = store.onBatterySample(snap(99, false, 40.0f, null), 90, t0 + 91 * 60_000L)
        assertNotNull(entry2)
        assertFalse(entry2!!.unpluggedSafely)
        assertEquals(18.0f, entry2.peakPowerWatts!!, 0.05f)

        val stats = store.stats()
        assertEquals(2, stats.totalSessions)
        assertEquals(1, stats.safeStopCount)
        assertEquals(0, stats.safeStopStreak)
        assertEquals(41.2f, stats.highestPeakTempC!!, 0.01f)
        assertEquals(44.2f, stats.highestPeakPowerWatts!!, 0.05f)

        // Reload from persisted JSON in a fresh ChargeHistoryStore instance
        val reloaded = ChargeHistoryStore(storage = storage)
        assertEquals(2, reloaded.snapshot().size)
        assertEquals(99, reloaded.snapshot().first().endLevel)
        assertEquals(18.0f, reloaded.snapshot().first().peakPowerWatts!!, 0.05f)
        assertEquals(44.2f, reloaded.stats().highestPeakPowerWatts!!, 0.05f)
    }

    @Test
    fun ignoresBriefFlickerSessionsUnderThreshold() {
        val store = ChargeHistoryStore()
        val t0 = 1_700_000_000_000L
        store.onBatterySample(snap(70, true), 95, t0)
        // Unplugged 15s later with only +1% gain -> ignored
        val entry = store.onBatterySample(snap(71, false), 95, t0 + 15_000L)
        assertNull(entry)
        assertTrue(store.snapshot().isEmpty())
    }
}
