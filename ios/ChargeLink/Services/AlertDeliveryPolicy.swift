import Foundation

enum AlertDecision: String, Equatable, Sendable {
    case allow = "ALLOW"
    case expired = "EXPIRED"
    case duplicateEvent = "DUPLICATE_EVENT"
    case sessionClosed = "SESSION_CLOSED"
    case staleAfterStop = "STALE_AFTER_STOP"
    case snoozed = "SNOOZED"
    case mutedSession = "MUTED_SESSION"
    case reminderGap = "REMINDER_GAP"
}

struct AlertDeliveryState: Codable, Equatable, Sendable {
    var revision: Int64 = 0
    var sessionId: String? = nil
    var lastEventId: String? = nil
    var recentEventIds: [String] = []
    var lastShownAt: Int64 = 0
    var closedSessions: [String] = []
    var stoppedRevision: Int64 = 0
    var stoppedAtMs: Int64 = 0
    var mutedUntil: Int64 = 0
    var mutedSessions: [String] = []
}

enum AlertDeliveryPolicy {
    static let maxMessageAgeMs: Int64 = 90_000
    static let minReminderGapMs: Int64 = 45_000
    static let postStopGraceMs: Int64 = 8_000
    static let maxRecentEvents: Int = 24
    static let maxClosedSessions: Int = 8
    static let maxMutedSessions: Int = 8

    static func evaluateThreshold(
        state: inout AlertDeliveryState,
        sessionId: String?,
        revision: Int64,
        eventId: String,
        sentAt: Int64,
        now: Int64,
        test: Bool = false,
        isFallback: Bool = false,
        maxAgeMs: Int64 = maxMessageAgeMs,
        minReminderGapMs: Int64 = minReminderGapMs
    ) -> AlertDecision {
        let normalizedSession = sessionId.flatMap { $0.isEmpty ? nil : $0 }
        if !eventId.isEmpty && (eventId == state.lastEventId || state.recentEventIds.contains(eventId)) {
            return .duplicateEvent
        }
        if sentAt > 0 && now - sentAt > maxAgeMs {
            return .expired
        }
        if test {
            recordEvent(&state, eventId: eventId)
            return .allow
        }
        if let normalizedSession, state.closedSessions.contains(normalizedSession) {
            return .sessionClosed
        }
        let isBrandNewOpenSession = normalizedSession != nil && normalizedSession != state.sessionId
        if !isBrandNewOpenSession && revision > 0 && state.stoppedRevision > 0 && revision <= state.stoppedRevision {
            return .staleAfterStop
        }
        if revision == 0 && !isBrandNewOpenSession && state.stoppedAtMs > 0 && now - state.stoppedAtMs < postStopGraceMs {
            return .staleAfterStop
        }
        if let normalizedSession, state.mutedSessions.contains(normalizedSession) {
            return .mutedSession
        }
        if state.mutedUntil > now {
            return .snoozed
        }
        let isSameSession = (normalizedSession != nil && normalizedSession == state.sessionId)
            || (normalizedSession == nil && state.sessionId == nil)
        let effectiveMinGap = isFallback ? max(minReminderGapMs, self.minReminderGapMs) : minReminderGapMs
        if isSameSession && state.lastShownAt > 0 && now - state.lastShownAt < effectiveMinGap {
            return .reminderGap
        }

        if revision > state.revision {
            state.revision = revision
        }
        if let normalizedSession {
            state.sessionId = normalizedSession
        }
        recordEvent(&state, eventId: eventId)
        state.lastShownAt = now
        return .allow
    }

    static func evaluateOverheat(
        state: inout AlertDeliveryState,
        sessionId: String?,
        revision: Int64,
        eventId: String,
        relativeAgeMs: Int64,
        maxAgeMs: Int64 = 5 * 60_000
    ) -> AlertDecision {
        let normalizedSession = sessionId.flatMap { $0.isEmpty ? nil : $0 }
        if relativeAgeMs > maxAgeMs {
            return .expired
        }
        if !eventId.isEmpty && (eventId == state.lastEventId || state.recentEventIds.contains(eventId)) {
            return .duplicateEvent
        }
        if let normalizedSession, state.closedSessions.contains(normalizedSession) {
            return .sessionClosed
        }
        let isBrandNewOpenSession = normalizedSession != nil && normalizedSession != state.sessionId
        if !isBrandNewOpenSession && revision > 0 && state.stoppedRevision > 0 && revision <= state.stoppedRevision {
            return .staleAfterStop
        }
        if let normalizedSession {
            state.sessionId = normalizedSession
        }
        if revision > state.revision {
            state.revision = revision
        }
        recordEvent(&state, eventId: eventId)
        return .allow
    }

    @discardableResult
    static func stopped(
        state: inout AlertDeliveryState,
        sessionId: String?,
        revision: Int64,
        now: Int64
    ) -> Bool {
        let normalizedSession = sessionId.flatMap { $0.isEmpty ? nil : $0 }
        let alreadyClosed = normalizedSession.map { state.closedSessions.contains($0) } ?? false
        if let normalizedSession, !alreadyClosed {
            state.closedSessions = Array((state.closedSessions + [normalizedSession]).suffix(maxClosedSessions))
        }
        if revision <= 0 && normalizedSession == nil {
            return false
        }
        if revision > 0 && revision < state.revision {
            return false
        }
        if let normalizedSession, let active = state.sessionId, normalizedSession != active {
            return false
        }
        let hadActiveCycle = state.lastShownAt > 0 || state.sessionId != nil || (normalizedSession != nil && !alreadyClosed)
        if !hadActiveCycle {
            if revision > state.stoppedRevision {
                state.stoppedRevision = revision
            }
            if revision > state.revision {
                state.revision = revision
            }
            return false
        }
        if let active = state.sessionId, !state.closedSessions.contains(active) {
            state.closedSessions = Array((state.closedSessions + [active]).suffix(maxClosedSessions))
        }
        state.sessionId = nil
        if revision > state.stoppedRevision {
            state.stoppedRevision = revision
        }
        if revision > state.revision {
            state.revision = revision
        }
        state.stoppedAtMs = now
        state.lastShownAt = 0
        state.mutedUntil = 0
        return true
    }

    static func snooze(state: inout AlertDeliveryState, untilMs: Int64) {
        state.mutedUntil = max(state.mutedUntil, untilMs)
    }

    static func muteSession(state: inout AlertDeliveryState, sessionId: String?, fallbackUntilMs: Int64) {
        if let sessionId, !sessionId.isEmpty {
            if !state.mutedSessions.contains(sessionId) {
                state.mutedSessions = Array((state.mutedSessions + [sessionId]).suffix(maxMutedSessions))
            }
        } else {
            state.mutedUntil = max(state.mutedUntil, fallbackUntilMs)
        }
    }

    private static func recordEvent(_ state: inout AlertDeliveryState, eventId: String) {
        guard !eventId.isEmpty else { return }
        state.lastEventId = eventId
        if !state.recentEventIds.contains(eventId) {
            state.recentEventIds = Array((state.recentEventIds + [eventId]).suffix(maxRecentEvents))
        }
    }
}
