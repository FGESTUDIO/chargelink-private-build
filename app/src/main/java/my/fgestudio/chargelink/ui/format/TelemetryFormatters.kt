package my.fgestudio.chargelink.ui.format

import java.util.Locale

object TelemetryFormatters {
    private const val PAIRING_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    fun formatWatts(watts: Float, decimals: Int = 1): String =
        if (decimals <= 0) {
            String.format(Locale.US, "%.0fW", watts)
        } else {
            String.format(Locale.US, "%.${decimals}fW", watts)
        }

    fun formatTemperature(tempC: Float, decimals: Int = 1): String =
        if (decimals <= 0) {
            String.format(Locale.US, "%.0f°C", tempC)
        } else {
            String.format(Locale.US, "%.${decimals}f°C", tempC)
        }

    fun formatCountdownMmSs(remainingMs: Long): String {
        val totalSec = (remainingMs / 1_000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun formatPairingCodeGrouped(code: String): String =
        if (code.length == 8) {
            "${code.substring(0, 4)} ${code.substring(4)}"
        } else {
            code
        }

    fun sanitizePairingCode(raw: String): String = raw
        .uppercase(Locale.ROOT)
        .filter { it in PAIRING_ALPHABET }
        .take(8)
}
