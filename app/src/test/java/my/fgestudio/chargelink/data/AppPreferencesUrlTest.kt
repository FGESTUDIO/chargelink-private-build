package my.fgestudio.chargelink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesUrlTest {
    @Test fun acceptsStandardAndUppercaseHttpsUrls() {
        assertTrue(AppPreferences.isValidBackendUrl("https://charge-link-api.example.workers.dev"))
        assertTrue(AppPreferences.isValidBackendUrl("Https://charge-link-api.example.workers.dev/"))
        assertTrue(AppPreferences.isValidBackendUrl("HTTPS://api.example.com:8443/prefix/"))
        assertEquals(
            "https://charge-link-api.example.workers.dev",
            AppPreferences.normalizeBackendUrl("  Https://charge-link-api.example.workers.dev///  "),
        )
    }

    @Test fun rejectsInsecureOrMalformedBackendUrls() {
        assertFalse(AppPreferences.isValidBackendUrl(""))
        assertFalse(AppPreferences.isValidBackendUrl("   "))
        assertFalse(AppPreferences.isValidBackendUrl("http://charge-link-api.example.workers.dev"))
        assertFalse(AppPreferences.isValidBackendUrl("https://charge-link-api.example.workers.dev?token=1"))
        assertFalse(AppPreferences.isValidBackendUrl("https://charge-link-api.example.workers.dev#frag"))
        assertFalse(AppPreferences.isValidBackendUrl("https://user:pass@charge-link-api.example.workers.dev"))
        assertFalse(AppPreferences.isValidBackendUrl("https://localhost"))
        assertFalse(AppPreferences.isValidBackendUrl("https://example.com/has space"))
    }

    @Test fun rejectsPrivateAndLoopbackHosts() {
        assertFalse(AppPreferences.isValidBackendUrl("https://127.0.0.1"))
        assertFalse(AppPreferences.isValidBackendUrl("https://192.168.1.1"))
        assertFalse(AppPreferences.isValidBackendUrl("https://10.0.0.5"))
        assertFalse(AppPreferences.isValidBackendUrl("https://172.16.0.10"))
        assertFalse(AppPreferences.isValidBackendUrl("https://169.254.169.254"))
        assertFalse(AppPreferences.isValidBackendUrl("https://router.local"))
        assertFalse(AppPreferences.isValidBackendUrl("https://api.internal"))
        assertFalse(AppPreferences.isValidBackendUrl("https://[::1]"))
        assertFalse(AppPreferences.isValidBackendUrl("https://[::ffff:127.0.0.1]"))
        assertFalse(AppPreferences.isValidBackendUrl("https://[fe80::1]"))
        assertFalse(AppPreferences.isValidBackendUrl("https://0177.0.0.1"))
        assertFalse(AppPreferences.isValidBackendUrl("https://0x7f.0.0.1"))
        assertFalse(AppPreferences.isValidBackendUrl("https://127.1"))
        assertFalse(AppPreferences.isValidBackendUrl("https://example.com/../secret"))
    }
}
