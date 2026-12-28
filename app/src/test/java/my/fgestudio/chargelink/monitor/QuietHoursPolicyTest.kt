package my.fgestudio.chargelink.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietHoursPolicyTest {

    @Test
    fun disabledNeverReturnsQuiet() {
        assertFalse(QuietHoursPolicy.isQuietHour(enabled = false, startHour = 23, endHour = 7, currentHour = 2))
        assertFalse(QuietHoursPolicy.isQuietHour(enabled = false, startHour = 0, endHour = 23, currentHour = 12))
    }

    @Test
    fun overnightWindowHandlesMidnightWrapAround() {
        // 23:00 -> 07:00
        assertFalse(QuietHoursPolicy.isQuietHour(true, 23, 7, 22))
        assertTrue(QuietHoursPolicy.isQuietHour(true, 23, 7, 23))
        assertTrue(QuietHoursPolicy.isQuietHour(true, 23, 7, 0))
        assertTrue(QuietHoursPolicy.isQuietHour(true, 23, 7, 6))
        assertFalse(QuietHoursPolicy.isQuietHour(true, 23, 7, 7))
        assertFalse(QuietHoursPolicy.isQuietHour(true, 23, 7, 14))
    }

    @Test
    fun daytimeWindowWorksWithoutWrap() {
        // 00:00 -> 08:00
        assertTrue(QuietHoursPolicy.isQuietHour(true, 0, 8, 0))
        assertTrue(QuietHoursPolicy.isQuietHour(true, 0, 8, 7))
        assertFalse(QuietHoursPolicy.isQuietHour(true, 0, 8, 8))
        assertFalse(QuietHoursPolicy.isQuietHour(true, 0, 8, 23))
    }
}
