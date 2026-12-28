package my.fgestudio.chargelink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReaderTest {
    @Test
    fun honorFullStatusWhilePluggedRemainsCharging() {
        val snap = BatteryReader.parse(
            level = 100,
            scale = 100,
            plugged = BatteryReader.PLUGGED_AC,
            status = BatteryReader.STATUS_FULL,
            tempTenths = 315,
        )
        assertEquals(100, snap.level)
        assertTrue(snap.charging)
        assertEquals(ChargeSource.AC, snap.chargeSource)
        assertEquals(31.5f, snap.temperatureC)
    }

    @Test
    fun honorSmartChargeDischargingOrNotChargingWhilePluggedRemainsCharging() {
        val paused = BatteryReader.parse(
            level = 97,
            scale = 100,
            plugged = BatteryReader.PLUGGED_AC,
            status = BatteryReader.STATUS_NOT_CHARGING,
        )
        assertTrue(paused.charging)
        assertEquals(ChargeSource.AC, paused.chargeSource)

        val trickleDip = BatteryReader.parse(
            level = 98,
            scale = 100,
            plugged = BatteryReader.PLUGGED_USB,
            status = BatteryReader.STATUS_DISCHARGING,
        )
        assertTrue("Cable still physically attached (plugged!=0) must keep charging=true", trickleDip.charging)
        assertEquals(ChargeSource.USB, trickleDip.chargeSource)
    }

    @Test
    fun unpluggedReturnsFalseAndNone() {
        val snap = BatteryReader.parse(
            level = 85,
            scale = 100,
            plugged = 0,
            status = BatteryReader.STATUS_DISCHARGING,
        )
        assertEquals(85, snap.level)
        assertFalse(snap.charging)
        assertEquals(ChargeSource.NONE, snap.chargeSource)
    }

    @Test
    fun wirelessSourceAndEdgeClampingWork() {
        val wireless = BatteryReader.parse(
            level = 95,
            scale = 100,
            plugged = BatteryReader.PLUGGED_WIRELESS,
            status = BatteryReader.STATUS_CHARGING,
        )
        assertTrue(wireless.charging)
        assertEquals(ChargeSource.WIRELESS, wireless.chargeSource)

        val invalidScale = BatteryReader.parse(
            level = -1,
            scale = 0,
            plugged = 0,
            status = BatteryReader.STATUS_UNKNOWN,
            tempTenths = 9999,
        )
        assertEquals(0, invalidScale.level)
        assertNull(invalidScale.temperatureC)
    }

    @Test
    fun estimatePowerWattsNormalizesMicroAmpsMilliAmpsDualCellAndTrickleGuards() {
        // Standard µA positive: 4.35V * 3.0A = 13.05W -> 13.1W
        assertEquals(13.1f, BatteryReader.estimatePowerWatts(4350, 3_000_000, charging = true)!!, 0.05f)

        // Inverted sign OEM µA: 8.6V dual-cell * 6.5A = 55.9W
        assertEquals(55.9f, BatteryReader.estimatePowerWatts(8600, -6_500_000, charging = true)!!, 0.05f)

        // Legacy OEM mA fallback while actively charging: 4.4V * 4.5A = 19.8W
        assertEquals(
            19.8f,
            BatteryReader.estimatePowerWatts(
                voltageMv = 4400,
                currentRaw = 4500,
                charging = true,
                status = BatteryReader.STATUS_CHARGING,
                preferMicroAmps = false,
            )!!,
            0.05f,
        )

        // Microamp trickle near 99-100% must NEVER spike when µA unit is latched or status is FULL
        assertNull(
            BatteryReader.estimatePowerWatts(
                voltageMv = 4400,
                currentRaw = 8_000,
                charging = true,
                status = BatteryReader.STATUS_CHARGING,
                preferMicroAmps = true,
            ),
        )
        assertNull(
            BatteryReader.estimatePowerWatts(
                voltageMv = 4400,
                currentRaw = 8_000,
                charging = true,
                status = BatteryReader.STATUS_FULL,
                preferMicroAmps = false,
            ),
        )
        // Plugged-in Smart Charge pauses must never report system discharge load as charging watts
        assertNull(
            BatteryReader.estimatePowerWatts(
                voltageMv = 4350,
                currentRaw = -800_000,
                charging = true,
                status = BatteryReader.STATUS_NOT_CHARGING,
                preferMicroAmps = true,
            ),
        )
        assertNull(
            BatteryReader.estimatePowerWatts(
                voltageMv = 4350,
                currentRaw = -1_200_000,
                charging = true,
                status = BatteryReader.STATUS_DISCHARGING,
                preferMicroAmps = true,
            ),
        )

        // Unplugged or out-of-range inputs return null
        assertNull(BatteryReader.estimatePowerWatts(4350, 3_000_000, charging = false))
        assertNull(BatteryReader.estimatePowerWatts(1200, 3_000_000, charging = true))
        assertNull(BatteryReader.estimatePowerWatts(4350, Int.MIN_VALUE, charging = true))
        assertNull(BatteryReader.estimatePowerWatts(10_000, 40_000_000, charging = true)) // 400W > 260W cap
    }
}
