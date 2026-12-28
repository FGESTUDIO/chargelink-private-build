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
}
