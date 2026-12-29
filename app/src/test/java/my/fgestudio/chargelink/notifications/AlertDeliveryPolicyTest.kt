package my.fgestudio.chargelink.notifications

import org.junit.Assert.*
import org.junit.Test

class AlertDeliveryPolicyTest {
    private fun alert(
        state: AlertDeliveryState,
        session: String? = "cycle-a",
        revision: Long = 10L,
        event: String = "push-1",
        now: Long = 100_000L,
        sentAt: Long = now,
        test: Boolean = false,
    ) = AlertDeliveryPolicy.threshold(state, session, revision, event, sentAt, now, test)

    @Test fun firstThresholdNotifiesImmediately() {
        assertTrue(alert(AlertDeliveryState()))
    }

    @Test fun duplicateFcmDeliveryDoesNotRingAgain() {
        val state = AlertDeliveryState()
        assertTrue(alert(state))
        assertFalse(alert(state, now = 160_000L))
    }

    @Test fun pushAndFallbackShareOneMinuteLimit() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, event = "fallback-1"))
        assertFalse(alert(state, event = "push-1", now = 101_000L))
        assertTrue(alert(state, revision = 11L, event = "push-2", now = 160_000L))
    }

    @Test fun delayedThresholdFromStoppedCycleIsRejected() {
        val state = AlertDeliveryState()
        assertTrue(alert(state))
        assertTrue(AlertDeliveryPolicy.stopped(state, "cycle-a", 11L))
        assertFalse(alert(state, revision = 12L, event = "late", now = 160_000L))
    }

    @Test fun staleCloudRecordCannotReopenStoppedLegacyCycle() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = null))
        assertTrue(AlertDeliveryPolicy.stopped(state, null, 11L))
        assertFalse(alert(state, session = null, revision = 11L, event = "fallback", now = 160_000L))
    }

    @Test fun replugStartsNewCycleWithoutWaitingOneMinute() {
        val state = AlertDeliveryState()
        assertTrue(alert(state))
        AlertDeliveryPolicy.stopped(state, "cycle-a", 11L)
        assertTrue(alert(state, session = "cycle-b", revision = 12L, event = "new", now = 101_000L))
    }

    @Test fun oldStopCannotCancelNewCycleNotification() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = "cycle-b", revision = 20L))
        assertFalse(AlertDeliveryPolicy.stopped(state, "cycle-a", 19L))
        assertFalse(alert(state, session = "cycle-a", revision = 21L, event = "late", now = 160_000L))
        assertTrue(alert(state, session = "cycle-b", revision = 22L, event = "next", now = 160_000L))
    }

    @Test fun expiredQueuedMessageIsDropped() {
        assertFalse(alert(AlertDeliveryState(), now = 200_001L, sentAt = 100_000L))
    }

    @Test fun olderStatusCannotOverwriteNewerNotification() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, revision = 20L))
        assertFalse(alert(state, revision = 19L, event = "old", now = 160_000L))
    }

    @Test fun testNotificationStillWorksWithChargingStopped() {
        val state = AlertDeliveryState()
        AlertDeliveryPolicy.stopped(state, "cycle-a", 20L)
        assertTrue(alert(state, event = "test-1", test = true))
        assertFalse(alert(state, event = "test-1", test = true))
    }

    @Test fun snoozeSuppressesAlertsUntilExpiry() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, now = 100_000L))
        AlertDeliveryPolicy.snooze(state, untilMs = 700_000L)
        assertFalse(alert(state, revision = 11L, event = "push-2", now = 200_000L))
        assertTrue(alert(state, revision = 12L, event = "push-3", now = 700_001L))
    }

    @Test fun muteSessionSilencesCurrentCycleOnlyAndAllowsNextCycle() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = "cycle-a", revision = 10L, event = "push-1", now = 100_000L))
        AlertDeliveryPolicy.muteSession(state, sessionId = "cycle-a", fallbackUntilMs = 3_700_000L)
        assertFalse(alert(state, session = "cycle-a", revision = 11L, event = "push-2", now = 200_000L))
        assertTrue(alert(state, session = "cycle-b", revision = 12L, event = "push-3", now = 205_000L))
    }

    @Test fun kvFallbackGraceWindowBlocksStaleSessionlessPollButAllowsBrandNewSession() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = "cycle-a", revision = 10L, event = "push-1", now = 100_000L))
        assertTrue(AlertDeliveryPolicy.stopped(state, "cycle-a", revision = 11L, now = 105_000L))
        // Legacy sessionless fallback poll during 90s KV grace is blocked
        assertFalse(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = null,
                revision = 12L,
                eventId = "fallback-stale-sessionless",
                sentAt = 120_000L,
                now = 120_000L,
                isFallback = true,
            ),
        )
        // Stale revision fallback even with a sessionId is blocked
        assertFalse(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = "cycle-b",
                revision = 11L,
                eventId = "fallback-stale-rev",
                sentAt = 120_000L,
                now = 120_000L,
                isFallback = true,
            ),
        )
        // Brand-new non-closed session with newer revision breaks through KV grace immediately (fast re-plug!)
        assertTrue(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = "cycle-b",
                revision = 12L,
                eventId = "fallback-real-replug",
                sentAt = 120_000L,
                now = 120_000L,
                isFallback = true,
            ),
        )
    }

    @Test fun repeatedIdleStopPollsDoNotExtendGraceWindowOrCancelTestAlerts() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = "cycle-a", revision = 10L, event = "push-1", now = 100_000L))
        assertTrue(AlertDeliveryPolicy.stopped(state, "cycle-a", revision = 11L, now = 105_000L))
        assertEquals(105_000L, state.stoppedAtMs)

        // Same-revision idle poll is ignored
        assertFalse(AlertDeliveryPolicy.stopped(state, null, revision = 11L, now = 160_000L))
        assertEquals(105_000L, state.stoppedAtMs)

        // Newer-revision idle discharge poll while no cycle is active must NOT extend stoppedAtMs
        // and must return false (no active charging notification to cancel)
        assertFalse(AlertDeliveryPolicy.stopped(state, null, revision = 12L, now = 300_000L))
        assertEquals(105_000L, state.stoppedAtMs)
        assertEquals(12L, state.stoppedRevision)
    }

    @Test fun nullSessionStopClosesPriorActiveSession() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = "cycle-a", revision = 10L, event = "push-1", now = 100_000L))
        assertTrue(AlertDeliveryPolicy.stopped(state, sessionId = null, revision = 11L, now = 105_000L))
        assertTrue("cycle-a" in state.closedSessions)
        assertNull(state.sessionId)
        assertFalse(alert(state, session = "cycle-a", revision = 12L, event = "late-after-null-stop", now = 200_000L))
    }

    @Test fun brandNewSessionRecoversFromPoisonedStoppedRevision() {
        val state = AlertDeliveryState(
            revision = 9_999_999L,
            stoppedRevision = 9_999_999L,
            closedSessions = setOf("old-cycle"),
        )
        // Same/closed session stays blocked
        assertFalse(alert(state, session = "old-cycle", revision = 100L, event = "ev-old", now = 500_000L))
        // Brand-new session after sender reinstall / NTP clock jump recovers cleanly
        assertTrue(alert(state, session = "fresh-cycle", revision = 100L, event = "ev-fresh", now = 500_000L))
        assertEquals(100L, state.revision)
        assertEquals(0L, state.stoppedRevision)
    }

    @Test fun testAlertDoesNotClobberRecentChargingEventDedup() {
        val state = AlertDeliveryState()
        assertTrue(alert(state, session = "cycle-a", revision = 10L, event = "chg-evt-1", now = 100_000L))
        assertTrue(alert(state, session = null, revision = 11L, event = "test-evt-1", now = 110_000L, test = true))
        // Even after minReminderGapMs, the already-shown chg-evt-1 must remain deduplicated
        assertEquals(
            AlertDecision.DUPLICATE_EVENT,
            AlertDeliveryPolicy.evaluateThreshold(state, "cycle-a", 12L, "chg-evt-1", 200_000L, 200_000L),
        )
    }

    @Test fun customMaxAgeMsAllowsDozeDelayedDirectPollAlert() {
        val state = AlertDeliveryState()
        val fiveMinutesMs = 5 * 60_000L
        val fifteenMinutesMs = 15 * 60_000L
        assertTrue(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = "cycle-doze",
                revision = 50L,
                eventId = "direct-doze-1",
                sentAt = 100_000L,
                now = 100_000L + fiveMinutesMs,
                maxAgeMs = fifteenMinutesMs,
            ),
        )
        assertFalse(
            AlertDeliveryPolicy.threshold(
                state = AlertDeliveryState(),
                sessionId = "cycle-doze",
                revision = 51L,
                eventId = "direct-doze-expired",
                sentAt = 100_000L,
                now = 100_000L + fifteenMinutesMs + 1L,
                maxAgeMs = fifteenMinutesMs,
            ),
        )
    }

    @Test fun zeroRevisionIdleStopDoesNotPoisonFutureAlerts() {
        val state = AlertDeliveryState()
        assertFalse(AlertDeliveryPolicy.stopped(state, sessionId = null, revision = 0L, now = 500_000L))
        assertEquals(0L, state.stoppedRevision)
        assertTrue(alert(state, session = "cycle-1", revision = 100L, event = "first-alert", now = 501_000L))
    }

    @Test fun customMinReminderGapRespectsMultiMinuteInterval() {
        val state = AlertDeliveryState()
        val fiveMinGap = 5 * 60_000L - 5_000L
        assertTrue(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = "cycle-5m",
                revision = 10L,
                eventId = "ev-1",
                sentAt = 100_000L,
                now = 100_000L,
                minReminderGapMs = fiveMinGap,
            ),
        )
        // 2 minutes later -> suppressed because peer configured 5-minute reminder interval
        assertFalse(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = "cycle-5m",
                revision = 11L,
                eventId = "ev-2",
                sentAt = 220_000L,
                now = 220_000L,
                minReminderGapMs = fiveMinGap,
            ),
        )
        // 5 minutes later -> delivered cleanly
        assertTrue(
            AlertDeliveryPolicy.threshold(
                state = state,
                sessionId = "cycle-5m",
                revision = 12L,
                eventId = "ev-3",
                sentAt = 400_000L,
                now = 400_000L,
                minReminderGapMs = fiveMinGap,
            ),
        )
    }

    @Test fun evaluateThresholdReportsExactRejectionReasons() {
        val state = AlertDeliveryState()
        assertEquals(
            AlertDecision.ALLOW,
            AlertDeliveryPolicy.evaluateThreshold(state, "c1", 10L, "e1", 100_000L, 100_000L),
        )
        assertEquals(
            AlertDecision.DUPLICATE_EVENT,
            AlertDeliveryPolicy.evaluateThreshold(state, "c1", 11L, "e1", 160_000L, 160_000L),
        )
        assertEquals(
            AlertDecision.REMINDER_GAP,
            AlertDeliveryPolicy.evaluateThreshold(state, "c1", 11L, "e2", 110_000L, 110_000L),
        )
        AlertDeliveryPolicy.muteSession(state, "c1", 500_000L)
        assertEquals(
            AlertDecision.MUTED_SESSION,
            AlertDeliveryPolicy.evaluateThreshold(state, "c1", 12L, "e3", 200_000L, 200_000L),
        )
        assertEquals(
            AlertDecision.EXPIRED,
            AlertDeliveryPolicy.evaluateThreshold(AlertDeliveryState(), "c2", 1L, "e4", 100_000L, 300_000L),
        )
    }

    @Test fun evaluateOverheatDeduplicatesClosesSessionAndHealsFutureClock() {
        val state = AlertDeliveryState(stoppedRevision = 9_999_999_999L, revision = 9_999_999_999L)
        val now = 1_700_000_000_000L
        // Future-clock stoppedRevision > now + 60s self-heals so overheat safety alert still fires
        assertEquals(
            AlertDecision.ALLOW,
            AlertDeliveryPolicy.evaluateOverheat(state, "hot-1", 100L, "ov-1", now = now, relativeAgeMs = 1_000L),
        )
        // Duplicate eventId blocked
        assertEquals(
            AlertDecision.DUPLICATE_EVENT,
            AlertDeliveryPolicy.evaluateOverheat(state, "hot-1", 101L, "ov-1", now = now + 5_000L, relativeAgeMs = 2_000L),
        )
        // Closed session blocked; new session allowed
        AlertDeliveryPolicy.stopped(state, "hot-1", 110L, now + 10_000L)
        assertEquals(
            AlertDecision.CLOSED_SESSION,
            AlertDeliveryPolicy.evaluateOverheat(state, "hot-1", 120L, "ov-2", now = now + 15_000L),
        )
        assertEquals(
            AlertDecision.ALLOW,
            AlertDeliveryPolicy.evaluateOverheat(state, "hot-2", 200L, "ov-3", now = now + 20_000L),
        )
    }

    @Test fun recentEventIdsIsBoundedToMax24Entries() {
        val state = AlertDeliveryState()
        val t0 = 1_700_000_000_000L
        for (i in 1..30) {
            assertTrue(alert(state, session = "c1", revision = i.toLong(), event = "test-$i", now = t0 + i * 1_000L, test = true))
        }
        assertEquals(AlertDeliveryPolicy.MAX_RECENT_EVENTS, state.recentEventIds.size)
        assertTrue("test-30" in state.recentEventIds)
        assertFalse("test-1" in state.recentEventIds)
    }
}
