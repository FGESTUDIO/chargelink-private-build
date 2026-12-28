package my.fgestudio.chargelink.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeVelocityTrackerTest {

    @Test
    fun returnsNullUntilVelocityObservedAndComputesEta() {
        val tracker = ChargeVelocityTracker()
        val t0 = 1_700_000_000_000L

        assertNull(tracker.record(level = 50, charging = true, targetThreshold = 95, nowMs = t0))
        // Gain 2% in 1 minute => 2%/min, remaining 43% => ~22 min
        val eta1 = tracker.record(level = 52, charging = true, targetThreshold = 95, nowMs = t0 + 60_000L)
        assertNotNull(eta1)
        assertEquals(22, eta1)

        // Gain another 2% in 1 minute => remaining 41% => ~21 min
        val eta2 = tracker.record(level = 54, charging = true, targetThreshold = 95, nowMs = t0 + 120_000L)
        assertNotNull(eta2)
        assertTrue(eta2!! in 20..22)
    }

    @Test
    fun returnsZeroWhenAlreadyAtOrAboveTargetWhileCharging() {
        val tracker = ChargeVelocityTracker()
        assertEquals(0, tracker.record(level = 95, charging = true, targetThreshold = 95, nowMs = 1_000L))
        assertEquals(0, tracker.record(level = 98, charging = true, targetThreshold = 95, nowMs = 2_000L))
    }

    @Test
    fun resetsCleanlyOnUnplug() {
        val tracker = ChargeVelocityTracker()
        val t0 = 1_000_000L
        tracker.record(level = 60, charging = true, targetThreshold = 90, nowMs = t0)
        assertNotNull(tracker.record(level = 63, charging = true, targetThreshold = 90, nowMs = t0 + 60_000L))

        assertNull(tracker.record(level = 63, charging = false, targetThreshold = 90, nowMs = t0 + 70_000L))
        assertNull(tracker.currentSpeedPctPerMin())
        // Next plug-in starts fresh with no stale speed carried over
        assertNull(tracker.record(level = 63, charging = true, targetThreshold = 90, nowMs = t0 + 80_000L))
    }
}
