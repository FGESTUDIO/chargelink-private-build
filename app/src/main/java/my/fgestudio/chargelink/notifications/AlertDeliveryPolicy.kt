package my.fgestudio.chargelink.notifications

data class AlertDeliveryState(
    var revision: Long = 0L,
    var sessionId: String? = null,
    var lastEventId: String? = null,
    var lastShownAt: Long = 0L,
    var closedSessions: Set<String> = emptySet(),
    var stoppedRevision: Long = 0L,
)

/** Shared by push and fallback, so neither path can ring twice for one reminder. */
object AlertDeliveryPolicy {
    const val MAX_MESSAGE_AGE_MS = 90_000L
    const val MIN_REMINDER_GAP_MS = 55_000L

    fun threshold(
        state: AlertDeliveryState,
        sessionId: String?,
        revision: Long,
        eventId: String,
        sentAt: Long,
        now: Long,
        test: Boolean = false,
    ): Boolean {
        if (sentAt > 0L && now - sentAt > MAX_MESSAGE_AGE_MS) return false
        if (eventId == state.lastEventId) return false
        if (!test) {
            if (sessionId != null && sessionId in state.closedSessions) return false
            if (revision < state.revision) return false
            if (revision <= state.stoppedRevision) return false
            // A new charging cycle may notify immediately; repeats stay one minute apart.
            val sameCycle = sessionId == null || sessionId == state.sessionId
            val elapsed = now - state.lastShownAt
            if (sameCycle && state.lastShownAt > 0L && elapsed in 0 until MIN_REMINDER_GAP_MS) {
                return false
            }
            state.revision = maxOf(state.revision, revision)
            state.sessionId = sessionId
            state.lastShownAt = now
        }
        state.lastEventId = eventId
        return true
    }

    /** Close old cycles even when their stop arrives after the next plug-in. */
    fun stopped(state: AlertDeliveryState, sessionId: String?, revision: Long): Boolean {
        if (sessionId != null) state.closedSessions = (state.closedSessions + sessionId).toList().takeLast(8).toSet()
        if (revision < state.revision) return false
        if (sessionId != null && state.sessionId != null && sessionId != state.sessionId) return false
        state.revision = maxOf(state.revision, revision)
        state.stoppedRevision = maxOf(state.stoppedRevision, revision)
        state.lastShownAt = 0L
        return true
    }
}
