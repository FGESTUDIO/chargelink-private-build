package my.fgestudio.chargelink.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticTimelineTest {
    private class MemoryStorage : TimelineStorage {
        var raw: String? = null
        override fun loadRaw(): String? = raw
        override fun saveRaw(json: String) { raw = json }
        override fun clear() { raw = null }
    }

    @Test
    fun ringBufferEvictsOldestAndPersistsAcrossProcessDeath() {
        val storage = MemoryStorage()
        var clock = 1_000_000L
        val timeline = DiagnosticTimeline(storage = storage, maxEntries = 5, clockMs = { clock })

        for (i in 1..8) {
            clock += 1_000L
            timeline.record("POLL", DiagnosticLevel.OK, "event-$i")
        }

        val current = timeline.snapshot()
        assertEquals(5, current.size)
        // Newest first
        assertEquals("event-8", current.first().summary)
        assertEquals("event-4", current.last().summary)

        // Simulate process death by constructing a fresh DiagnosticTimeline over the same storage
        val restored = DiagnosticTimeline(storage = storage, maxEntries = 5, clockMs = { clock })
        assertEquals(current, restored.snapshot())

        restored.clear()
        assertTrue(restored.snapshot().isEmpty())
        assertEquals(null, storage.raw)
    }

    @Test
    fun redactsBearerAndAccessKeysBeforePersisting() {
        val storage = MemoryStorage()
        val timeline = DiagnosticTimeline(storage = storage, clockMs = { 2_000_000L })
        timeline.record("ERR", DiagnosticLevel.ERROR, "Failed with Bearer secretToken12345678 and CL-MyPrivateKey99")
        val saved = timeline.snapshot().single().summary
        assertFalse(saved.contains("secretToken12345678"))
        assertFalse(saved.contains("MyPrivateKey99"))
        assertTrue(saved.contains("Bearer [REDACTED]"))
        assertTrue(saved.contains("CL-[REDACTED]"))
    }
}
