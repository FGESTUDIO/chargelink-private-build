package my.fgestudio.chargelink.notifications

data class AlertDeliveryState(
    var revision: Long = 0L,
    var sessionId: String? = null,
    var lastEventId: String? = null,
    var recentEventIds: Set<String> = emptySet(),
    var lastShownAt: Long = 0L,
    var closedSessions: Set<String> = emptySet(),
    var stoppedRevision: Long = 0L,
    var stoppedAtMs: Long = 0L,
    var mutedUntil: Long = 0L,
    var mutedSessions: Set<String> = emptySet(),
    var lastAlertSlot: Int = 0,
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

/** Shared by push, direct-poll, and fallback so neither path can ring twice or lock out new cycles. */
object AlertDeliveryPolicy {
    const val MAX_MESSAGE_AGE_MS = 90_000L
    const val MIN_REMINDER_GAP_MS = 55_000L
    // Cloudflare Workers KV is eventually consistent (~60s); suppress stale sessionless fallback polls right after stop.
    const val KV_STOP_GRACE_MS = 90_000L
    const val MAX_RECENT_EVENTS = 24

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
        if (eventId == state.lastEventId || eventId in state.recentEventIds) {
            return AlertDecision.DUPLICATE_EVENT
        }
        if (!test) {
            if (sessionId != null && sessionId in state.closedSessions) return AlertDecision.CLOSED_SESSION
            if (sessionId != null && sessionId in state.mutedSessions) return AlertDecision.MUTED_SESSION
            if (state.mutedUntil > now) return AlertDecision.SNOOZED

            // Self-heal future-clock poisoning (e.g., if a legacy Worker wrote server clock ahead of sender clock).
            if (now > 0L && state.stoppedRevision > now + 60_000L) {
                state.stoppedRevision = 0L
                if (state.revision > now + 60_000L) state.revision = 0L
            }

            // A brand-new non-closed sessionId proves a genuine new plug-in cycle.
            val isFreshSession = sessionId != null && sessionId != state.sessionId && sessionId !in state.closedSessions

            // Only apply 90s KV stop grace to legacy sessionless records or non-newer revisions;
            // never block a genuinely fresh plug-in session!
            val kvGraceApplies = isFallback &&
                state.stoppedAtMs > 0L &&
                now - state.stoppedAtMs in 0 until KV_STOP_GRACE_MS &&
                (!isFreshSession || (revision > 0L && revision <= state.stoppedRevision))
            if (kvGraceApplies) {
                return AlertDecision.KV_STOP_GRACE
            }

            // If sessionId is absent or matches the current session, strictly enforce monotonic revisions.
            // If a genuinely brand-new sessionId arrives, allow it to recover even after sender clock drift/reinstall.
            if (!isFreshSession) {
                if (revision > 0L && revision < state.revision) return AlertDecision.STALE_REVISION
                if (revision > 0L && revision <= state.stoppedRevision) return AlertDecision.STOPPED_REVISION
            }

            // A new charging cycle may notify immediately; repeats stay at least one reminder interval apart.
            val sameCycle = sessionId == null || sessionId == state.sessionId
            val elapsed = now - state.lastShownAt
            val effectiveGap = minReminderGapMs.coerceAtLeast(MIN_REMINDER_GAP_MS)
            if (sameCycle && state.lastShownAt > 0L && elapsed in 0 until effectiveGap) {
                return AlertDecision.REMINDER_GAP
            }
            if (revision > 0L) {
                state.revision = if (isFreshSession) revision else maxOf(state.revision, revision)
                if (isFreshSession && state.stoppedRevision >= revision) {
                    state.stoppedRevision = 0L
                }
            }
            state.sessionId = sessionId
            state.lastShownAt = now
        }
        state.lastEventId = eventId
        state.recentEventIds = (state.recentEventIds + eventId).toList().takeLast(MAX_RECENT_EVENTS).toSet()
        return AlertDecision.ALLOW
    }

    /**
     * Evaluates thermal overheat safety alerts with consistent dedup (24-event cap),
     * closed-session blocking, future-clock self-healing, and fresh-session recovery.
     * Overheat alerts intentionally bypass snooze and session-mute because they are safety-critical.
     */
    fun evaluateOverheat(
        state: AlertDeliveryState,
        sessionId: String?,
        revision: Long,
        eventId: String,
        now: Long,
        relativeAgeMs: Long = 0L,
        maxAgeMs: Long = 5 * 60_000L,
    ): AlertDecision {
        if (relativeAgeMs > maxAgeMs) return AlertDecision.EXPIRED
        if (eventId.isNotBlank() && (eventId == state.lastEventId || eventId in state.recentEventIds)) {
            return AlertDecision.DUPLICATE_EVENT
        }
        if (sessionId != null && sessionId in state.closedSessions) {
            return AlertDecision.CLOSED_SESSION
        }
        if (now > 0L && state.stoppedRevision > now + 60_000L) {
            state.stoppedRevision = 0L
            if (state.revision > now + 60_000L) state.revision = 0L
        }
        val isFreshSession = !sessionId.isNullOrBlank() && sessionId != state.sessionId && sessionId !in state.closedSessions
        if (!isFreshSession && revision > 0L && state.stoppedRevision > 0L && revision <= state.stoppedRevision) {
            return AlertDecision.STOPPED_REVISION
        }
        if (!sessionId.isNullOrBlank()) {
            state.sessionId = sessionId
        }
        if (revision > 0L) {
            state.revision = if (isFreshSession) revision else maxOf(state.revision, revision)
            if (isFreshSession && state.stoppedRevision >= revision) {
                state.stoppedRevision = 0L
            }
        }
        if (eventId.isNotBlank()) {
            state.recentEventIds = (state.recentEventIds + eventId).toList().takeLast(MAX_RECENT_EVENTS).toSet()
        }
        return AlertDecision.ALLOW
    }

    /**
     * Close old cycles even when their stop arrives after the next plug-in.
     * Returns `true` ONLY when an active charging cycle was ended and its charging notification should be cancelled.
     */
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
        return hadActiveCycle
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
