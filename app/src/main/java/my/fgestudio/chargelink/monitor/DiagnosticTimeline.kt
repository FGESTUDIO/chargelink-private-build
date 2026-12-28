package my.fgestudio.chargelink.monitor

import org.json.JSONArray
import org.json.JSONObject

enum class DiagnosticLevel {
    OK,
    INFO,
    WARN,
    ERROR,
}

data class DiagnosticEvent(
    val timestampMs: Long,
    val category: String,
    val level: DiagnosticLevel,
    val summary: String,
)

interface TimelineStorage {
    fun loadRaw(): String?
    fun saveRaw(json: String)
    fun clear()
}

/**
 * Pure Kotlin bounded ring buffer of diagnostic events that persists across OEM process kills
 * and redacts any bearer/access-key-like secrets before writing.
 */
class DiagnosticTimeline(
    private val storage: TimelineStorage? = null,
    private val maxEntries: Int = MAX_ENTRIES,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val entries = ArrayDeque<DiagnosticEvent>()

    init {
        hydrate()
    }

    fun hydrate() = synchronized(lock) {
        entries.clear()
        val raw = storage?.loadRaw() ?: return@synchronized
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@synchronized
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val ts = obj.optLong("ts", 0L)
            val cat = obj.optString("cat", "")
            val lvl = runCatching { DiagnosticLevel.valueOf(obj.optString("lvl", "INFO")) }
                .getOrDefault(DiagnosticLevel.INFO)
            val msg = obj.optString("msg", "")
            if (ts > 0L && msg.isNotBlank()) {
                entries.addLast(DiagnosticEvent(ts, cat, lvl, msg))
            }
        }
        while (entries.size > maxEntries) {
            entries.removeFirst()
        }
    }

    fun record(
        category: String,
        level: DiagnosticLevel,
        summary: String,
        timestampMs: Long = clockMs(),
    ): List<DiagnosticEvent> = synchronized(lock) {
        val clean = redactSecrets(summary).trim().take(160)
        if (clean.isEmpty()) return@synchronized snapshotLocked()
        entries.addLast(
            DiagnosticEvent(
                timestampMs = timestampMs,
                category = category.trim().take(16),
                level = level,
                summary = clean,
            ),
        )
        while (entries.size > maxEntries) {
            entries.removeFirst()
        }
        persistLocked()
        snapshotLocked()
    }

    fun snapshot(): List<DiagnosticEvent> = synchronized(lock) { snapshotLocked() }

    fun clear(): List<DiagnosticEvent> = synchronized(lock) {
        entries.clear()
        storage?.clear()
        emptyList()
    }

    private fun snapshotLocked(): List<DiagnosticEvent> = entries.toList().asReversed()

    private fun persistLocked() {
        val store = storage ?: return
        val arr = JSONArray()
        entries.forEach { ev ->
            arr.put(
                JSONObject()
                    .put("ts", ev.timestampMs)
                    .put("cat", ev.category)
                    .put("lvl", ev.level.name)
                    .put("msg", ev.summary),
            )
        }
        store.saveRaw(arr.toString())
    }

    companion object {
        const val MAX_ENTRIES = 30
        private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{8,}""")
        private val ACCESS_KEY_REGEX = Regex("""\bCL-[A-Za-z0-9._-]{4,}""")
        private val TOKEN_ASSIGN_REGEX = Regex("""(?i)(token|auth|secret|key)\s*[:=]\s*["']?[A-Za-z0-9._~+/=-]{12,}["']?""")

        fun redactSecrets(input: String): String = input
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .replace(ACCESS_KEY_REGEX, "CL-[REDACTED]")
            .replace(TOKEN_ASSIGN_REGEX) { match ->
                val label = match.groupValues[1]
                "$label=[REDACTED]"
            }
    }
}
