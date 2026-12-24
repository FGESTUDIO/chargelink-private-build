package my.fgestudio.chargelink.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReportPolicyTest {
    @Test fun firstReportAndStateChangesAlwaysSync() {
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 50,
                currentCharging = false,
                threshold = 90,
                lastReportedLevel = null,
                lastReportedCharging = null,
                lastReportAtMs = 0L,
                nowMs = 1_000L,
                hasPendingStops = false,
            ),
        )
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 50,
                currentCharging = true,
                threshold = 90,
                lastReportedLevel = 50,
                lastReportedCharging = false,
                lastReportAtMs = 1_000L,
                nowMs = 2_000L,
                hasPendingStops = false,
            ),
        )
    }

    @Test fun idleSmallDropsAreThrottledToSaveKvWrites() {
        assertFalse(
            BatteryReportPolicy.shouldReport(
                currentLevel = 78,
                currentCharging = false,
                threshold = 90,
                lastReportedLevel = 80,
                lastReportedCharging = false,
                lastReportAtMs = 10_000L,
                nowMs = 60_000L,
                hasPendingStops = false,
            ),
        )
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 75,
                currentCharging = false,
                threshold = 90,
                lastReportedLevel = 80,
                lastReportedCharging = false,
                lastReportAtMs = 10_000L,
                nowMs = 60_000L,
                hasPendingStops = false,
            ),
        )
    }

    @Test fun chargingReportsEveryOnePercentAndTwoMinuteHeartbeat() {
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 61,
                currentCharging = true,
                threshold = 90,
                lastReportedLevel = 60,
                lastReportedCharging = true,
                lastReportAtMs = 10_000L,
                nowMs = 30_000L,
                hasPendingStops = false,
            ),
        )
        assertFalse(
            BatteryReportPolicy.shouldReport(
                currentLevel = 60,
                currentCharging = true,
                threshold = 90,
                lastReportedLevel = 60,
                lastReportedCharging = true,
                lastReportAtMs = 10_000L,
                nowMs = 70_000L,
                hasPendingStops = false,
            ),
        )
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 60,
                currentCharging = true,
                threshold = 90,
                lastReportedLevel = 60,
                lastReportedCharging = true,
                lastReportAtMs = 10_000L,
                nowMs = 10_000L + BatteryReportPolicy.CHARGING_MAX_SILENCE_MS,
                hasPendingStops = false,
            ),
        )
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 86,
                currentCharging = true,
                threshold = 90,
                lastReportedLevel = 85,
                lastReportedCharging = true,
                lastReportAtMs = 10_000L,
                nowMs = 30_000L,
                hasPendingStops = false,
            ),
        )
    }

    @Test fun pendingStopSessionsAlwaysForceSync() {
        assertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel = 80,
                currentCharging = false,
                threshold = 90,
                lastReportedLevel = 80,
                lastReportedCharging = false,
                lastReportAtMs = 10_000L,
                nowMs = 11_000L,
                hasPendingStops = true,
            ),
        )
    }
}
