package my.fgestudio.chargelink.notifications

data class AlertDeliveryState(
    var revision: Long = 0L,
    var sessionId: String? = null,
    var lastEventId: String? = null,
    var lastShownAt: Long = 0L,
    var closedSessions: Set<String> = emptySet(),
    var stoppedRevision: Long = 0L,
    var stoppedAtMs: Long = 0L,
    var mutedUntil: Long = 0L,
    var mutedSessions: Set<String> = emptySet(),
)

enum class AlertDecision {
    ALLOW,
    EXPIRED,
    DUPLICATE_EVENT,
    CLOSED_SESSION,
    MUTED_SESSION,
    SNOOZED,
    KV_STOP_GRACE,
    STALE_REVISION,
    STOPPED_REVISION,
    REMINDER_GAP,
}

/** Shared by push and fallback, so neither path can ring twice for one reminder. */
object AlertDeliveryPolicy {
    const val MAX_MESSAGE_AGE_MS = 90_000L
    const val MIN_REMINDER_GAP_MS = 55_000L
    // Cloudflare Workers KV is eventually consistent (~60s); suppress stale fallback polls right after stop.
    const val KV_STOP_GRACE_MS = 90_000L

    fun threshold(
        state: AlertDeliveryState,
        sessionId: String?,
        revision: Long,
        eventId: String,
        sentAt: Long,
        now: Long,
        test: Boolean = false,
        isFallback: Boolean = false,
        maxAgeMs: Long = MAX_MESSAGE_AGE_MS,
        minReminderGapMs: Long = MIN_REMINDER_GAP_MS,
    ): Boolean = evaluateThreshold(
        state = state,
        sessionId = sessionId,
        revision = revision,
        eventId = eventId,
        sentAt = sentAt,
        now = now,
        test = test,
        isFallback = isFallback,
        maxAgeMs = maxAgeMs,
        minReminderGapMs = minReminderGapMs,
    ) == AlertDecision.ALLOW

    fun evaluateThreshold(
        state: AlertDeliveryState,
        sessionId: String?,
        revision: Long,
        eventId: String,
        sentAt: Long,
        now: Long,
        test: Boolean = false,
        isFallback: Boolean = false,
        maxAgeMs: Long = MAX_MESSAGE_AGE_MS,
        minReminderGapMs: Long = MIN_REMINDER_GAP_MS,
    ): AlertDecision {
        if (sentAt > 0L && now - sentAt > maxAgeMs) return AlertDecision.EXPIRED
        if (eventId == state.lastEventId) return AlertDecision.DUPLICATE_EVENT
        if (!test) {
            if (sessionId != null && sessionId in state.closedSessions) return AlertDecision.CLOSED_SESSION
            if (sessionId != null && sessionId in state.mutedSessions) return AlertDecision.MUTED_SESSION
            if (state.mutedUntil > now) return AlertDecision.SNOOZED
            if (isFallback && state.stoppedAtMs > 0L && now - state.stoppedAtMs in 0 until KV_STOP_GRACE_MS) {
                return AlertDecision.KV_STOP_GRACE
            }
            if (revision > 0L && revision < state.revision) return AlertDecision.STALE_REVISION
            if (revision > 0L && revision <= state.stoppedRevision) return AlertDecision.STOPPED_REVISION
            // A new charging cycle may notify immediately; repeats stay at least one reminder interval apart.
            val sameCycle = sessionId == null || sessionId == state.sessionId
            val elapsed = now - state.lastShownAt
            val effectiveGap = minReminderGapMs.coerceAtLeast(MIN_REMINDER_GAP_MS)
            if (sameCycle && state.lastShownAt > 0L && elapsed in 0 until effectiveGap) {
                return AlertDecision.REMINDER_GAP
            }
            if (revision > 0L) {
                state.revision = maxOf(state.revision, revision)
            }
            state.sessionId = sessionId
            state.lastShownAt = now
        }
        state.lastEventId = eventId
        return AlertDecision.ALLOW
    }

    /** Close old cycles even when their stop arrives after the next plug-in. */
    fun stopped(
        state: AlertDeliveryState,
        sessionId: String?,
        revision: Long,
        now: Long = 0L,
    ): Boolean {
        val alreadyClosed = sessionId != null && sessionId in state.closedSessions
        if (sessionId != null) {
            state.closedSessions = (state.closedSessions + sessionId).toList().takeLast(8).toSet()
        }
        // An observedAt of 0 means the peer has not reported a device-clock revision yet; never advance revisions.
        if (revision <= 0L && sessionId == null) {
            return false
        }
        // Ignore already-processed idle stop revisions so routine idle polls never keep extending stoppedAtMs.
        if (revision > 0L && revision <= state.stoppedRevision && (sessionId == null || alreadyClosed)) {
            return false
        }
        if (revision > 0L && revision < state.revision) return false
        if (sessionId != null && state.sessionId != null && sessionId != state.sessionId) return false
        val hadActiveCycle = state.lastShownAt > 0L || state.sessionId != null || (sessionId != null && !alreadyClosed)
        if (sessionId == null && state.sessionId != null) {
            state.closedSessions = (state.closedSessions + state.sessionId!!).toList().takeLast(8).toSet()
        }
        state.sessionId = null
        if (revision > 0L) {
            state.revision = maxOf(state.revision, revision)
            state.stoppedRevision = maxOf(state.stoppedRevision, revision)
        }
        if (now > 0L && hadActiveCycle) state.stoppedAtMs = maxOf(state.stoppedAtMs, now)
        state.lastShownAt = 0L
        state.mutedUntil = 0L
        return true
    }

    /** Temporarily snooze alerts from this source device until [untilMs]. */
    fun snooze(state: AlertDeliveryState, untilMs: Long) {
        state.mutedUntil = maxOf(state.mutedUntil, untilMs)
    }

    /** Silence further reminders for the current charging cycle only; next plug-in alerts normally. */
    fun muteSession(state: AlertDeliveryState, sessionId: String?, fallbackUntilMs: Long) {
        if (!sessionId.isNullOrBlank()) {
            state.mutedSessions = (state.mutedSessions + sessionId).toList().takeLast(8).toSet()
        } else {
            state.mutedUntil = maxOf(state.mutedUntil, fallbackUntilMs)
        }
    }
}
