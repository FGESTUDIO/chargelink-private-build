package my.fgestudio.chargelink.notifications

import org.junit.Assert.*
import org.junit.Test

class AlertDeliveryPolicyTest {
    private fun alert(state: AlertDeliveryState, session: String? = "cycle-a", revision: Long = 10L, event: String = "push-1", now: Long = 100_000L, sentAt: Long = now, test: Boolean = false) =
        AlertDeliveryPolicy.threshold(state, session, revision, event, sentAt, now, test)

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
}
