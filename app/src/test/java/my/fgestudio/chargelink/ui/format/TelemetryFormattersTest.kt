package my.fgestudio.chargelink.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test

class TelemetryFormattersTest {
    @Test
    fun `formats watts and temperature deterministically in US locale`() {
        assertEquals("27.5W", TelemetryFormatters.formatWatts(27.5f))
        assertEquals("28W", TelemetryFormatters.formatWatts(27.6f, decimals = 0))
        assertEquals("36.4°C", TelemetryFormatters.formatTemperature(36.4f))
        assertEquals("42°C", TelemetryFormatters.formatTemperature(42.0f, decimals = 0))
    }

    @Test
    fun `formats countdown mm ss and clamps negative values`() {
        assertEquals("09:59", TelemetryFormatters.formatCountdownMmSs(599_000L))
        assertEquals("00:05", TelemetryFormatters.formatCountdownMmSs(5_400L))
        assertEquals("00:00", TelemetryFormatters.formatCountdownMmSs(0L))
        assertEquals("00:00", TelemetryFormatters.formatCountdownMmSs(-12_000L))
    }

    @Test
    fun `groups and sanitizes 8-char pairing codes`() {
        assertEquals("A7K9 M2P4", TelemetryFormatters.formatPairingCodeGrouped("A7K9M2P4"))
        assertEquals("SHORT", TelemetryFormatters.formatPairingCodeGrouped("SHORT"))
        // Ambiguous characters O/0/I/1/L stripped; uppercase; max 8 chars
        assertEquals("A7K9M2P4", TelemetryFormatters.sanitizePairingCode("a7k9-m2p4-o0i1l-xyz"))
    }
}
