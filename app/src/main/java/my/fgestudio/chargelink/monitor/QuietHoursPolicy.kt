package my.fgestudio.chargelink.monitor

import java.util.Calendar

/**
 * Determines whether quiet hours are currently active.
 * During quiet hours, visual notifications still post normally, while the loud 3.5s alarm-stream
 * chime is muted so sleeping users are not startled overnight.
 */
object QuietHoursPolicy {
    fun isQuietHour(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        currentHour: Int,
    ): Boolean {
        if (!enabled) return false
        val start = startHour.coerceIn(0, 23)
        val end = endHour.coerceIn(0, 23)
        val now = currentHour.coerceIn(0, 23)
        if (start == end) return false
        return if (start < end) {
            now in start until end
        } else {
            // Overnight span, e.g. 23:00 -> 07:00
            now >= start || now < end
        }
    }

    fun isQuietNow(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!enabled) return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return isQuietHour(enabled, startHour, endHour, cal.get(Calendar.HOUR_OF_DAY))
    }
}
