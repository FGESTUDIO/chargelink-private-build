package my.fgestudio.chargelink.e2e

import kotlinx.coroutines.test.runTest
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.DeviceSessionStore
import my.fgestudio.chargelink.monitor.BatteryReportPolicy
import my.fgestudio.chargelink.notifications.AlertDeliveryState
import my.fgestudio.chargelink.notifications.AlertNotifierSink
import my.fgestudio.chargelink.notifications.AlertStateStore
import my.fgestudio.chargelink.notifications.RemoteAlertTracker
import my.fgestudio.chargelink.notifications.RoomAlertReconciler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Full end-to-end JVM integration tests exercising:
 * BatteryReader.parse -> BatteryReportPolicy -> real HTTP BackendClient -> LocalWorkerTestServer
 * -> RoomAlertReconciler.reconcileCore -> AlertDeliveryPolicy -> NotifierSink.
 */
class ChargeLinkEndToEndTest {
    private lateinit var server: LocalWorkerTestServer
    private lateinit var client: BackendClient

    private class FakeSessionStore(
        override val deviceId: String,
        override val deviceName: String,
        override val deviceIcon: String = "phone",
        override var threshold: Int = 95,
        override var reminderIntervalMinutes: Int = 2,
        override var monitorEnabled: Boolean = true,
        var clockMs: () -> Long,
    ) : DeviceSessionStore {
        override var roomCode: String? = null
        override var authToken: String? = null
        override var chargeSessionId: String? = null
        private val stops = linkedSetOf<String>()
        private var lastRev = 0L

        override val pendingStoppedSessions: Set<String>
            get() = stops.toSet()

        override fun nextStatusRevision(): Long {
            lastRev = maxOf(clockMs(), lastRev + 1L)
            return lastRev
        }

        override fun acknowledgeStops(sessions: Set<String>) {
            stops.removeAll(sessions)
        }

        fun endChargingSession() {
            chargeSessionId?.let { stops.add(it) }
            chargeSessionId = null
        }
    }

    private class MemoryAlertStore : AlertStateStore {
        val rawJsonBySource = mutableMapOf<String, String>()
        override fun read(sourceId: String): AlertDeliveryState =
            RemoteAlertTracker.deserializeState(rawJsonBySource[sourceId] ?: "{}")

        override fun write(sourceId: String, state: AlertDeliveryState) {
            rawJsonBySource[sourceId] = RemoteAlertTracker.serializeState(state)
        }

        override fun hasRecentThresholdPush(sourceId: String, windowMs: Long): Boolean = false
    }

    private data class RecordedNotification(
        val sourceId: String,
        val level: Int,
        val threshold: Int,
        val test: Boolean,
    )

    private class RecordingSink : AlertNotifierSink {
        val shown = mutableListOf<RecordedNotification>()
        val overheats = mutableListOf<Pair<String, Float?>>()
        val cancelledSources = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        override fun onShowAlert(
            sourceId: String,
            sourceName: String,
            level: Int,
            threshold: Int,
            sessionId: String?,
            test: Boolean,
        ) {
            shown += RecordedNotification(sourceId, level, threshold, test)
        }

        override fun onShowOverheatAlert(
            sourceId: String,
            sourceName: String,
            level: Int,
            temperatureC: Float?,
            sessionId: String?,
        ) {
            overheats += sourceId to temperatureC
        }

        override fun onCancelChargingAlert(sourceId: String) {
            cancelledSources += sourceId
        }

        override fun onSkipped(sourceId: String, sourceName: String, reason: String) {
            skipped += reason
        }
    }

    @Before
    fun setUp() {
        server = LocalWorkerTestServer()
        client = BackendClient(server.baseUrl, requestTimeoutMs = 5_000, allowLoopbackForTest = true)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private suspend fun pairDevices(
        phoneClock: () -> Long,
        tabletClock: () -> Long,
        threshold: Int = 95,
        intervalMin: Int = 2,
    ): Pair<FakeSessionStore, FakeSessionStore> {
        val phone = FakeSessionStore("honor-phone", "HONOR DNP-NX9", "phone", threshold, intervalMin, true, phoneClock)
        val tablet = FakeSessionStore("honor-tablet", "HONOR Pad", "tablet", threshold, intervalMin, true, tabletClock)
        val created = (client.createRoom(phone.deviceId, phone.deviceName) as ApiResult.Success).value
        phone.roomCode = created.roomCode
        phone.authToken = created.authToken
        val joined = (client.joinRoom(created.roomCode, tablet.deviceId, tablet.deviceName, "tablet") as ApiResult.Success).value
        tablet.roomCode = joined.roomCode
        tablet.authToken = joined.authToken
        return phone to tablet
    }

    @Test
    fun e2e_fullTwoDeviceChargeCycle_34_96_97_repeat2m_100Full_unplug_replug() = runTest {
        var now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, tablet) = pairDevices({ now }, { now }, threshold = 95, intervalMin = 2)
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        // 1. 34% charging -> reported, zero notifications
        phone.chargeSessionId = "s1"
        val b34 = BatteryReader.parse(34, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(BatteryReportPolicy.shouldReport(34, true, 95, null, null, 0L, now, hasPendingStops = false))
        assertTrue(client.updateDevice(phone, battery = b34) is ApiResult.Success)
        val poll1 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll1, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(0, tabletSink.shown.size)

        // 2. 96% charging -> threshold alert fires -> Tablet rings #1
        now += 60_000L; server.serverNowMs = now
        val b96 = BatteryReader.parse(96, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.sendThresholdAlert(phone, b96, "s1:t1") is ApiResult.Success)
        val poll2 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll2, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.shown.size)
        assertEquals(96, tabletSink.shown[0].level)

        // 3. +30s: 97% update -> no duplicate ring before 2m interval
        now += 30_000L; server.serverNowMs = now
        val b97 = BatteryReader.parse(97, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.updateDevice(phone, battery = b97) is ApiResult.Success)
        val poll3 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll3, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.shown.size)

        // 4. +2m: repeat reminder -> Tablet rings #2
        now += 120_000L; server.serverNowMs = now
        assertTrue(client.sendThresholdAlert(phone, b97, "s1:t2") is ApiResult.Success)
        val poll4 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll4, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(2, tabletSink.shown.size)
        assertEquals(97, tabletSink.shown[1].level)

        // 5. +2m: 100% Honor Smart Charge FULL/DISCHARGING while plugged -> STILL charging -> Tablet rings #3
        now += 125_000L; server.serverNowMs = now
        val b100Full = BatteryReader.parse(100, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_FULL)
        assertTrue(b100Full.charging)
        assertTrue(client.sendThresholdAlert(phone, b100Full, "s1:t3") is ApiResult.Success)
        val poll5 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll5, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(3, tabletSink.shown.size)
        assertEquals(100, tabletSink.shown[2].level)

        // 6. Unplug -> notification cancelled immediately & pendingStoppedSessions acknowledged
        now += 5_000L; server.serverNowMs = now
        phone.endChargingSession()
        val bUnplug = BatteryReader.parse(100, 100, 0, BatteryReader.STATUS_DISCHARGING)
        assertTrue(client.updateDevice(phone, battery = bUnplug) is ApiResult.Success)
        assertTrue(phone.pendingStoppedSessions.isEmpty())
        val poll6 = (client.roomStatus(tablet) as ApiResult.Success).value
        assertEquals(0, poll6.activeAlerts.size)
        RoomAlertReconciler.reconcileCore(poll6, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(listOf("honor-phone"), tabletSink.cancelledSources)

        // 7. Re-plug 5s later with new session s2 at 98% -> rings immediately (#4) without 90s delay
        now += 5_000L; server.serverNowMs = now
        phone.chargeSessionId = "s2"
        val b98 = BatteryReader.parse(98, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.sendThresholdAlert(phone, b98, "s2:t4") is ApiResult.Success)
        val poll7 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll7, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(4, tabletSink.shown.size)
        assertEquals(98, tabletSink.shown[3].level)
    }

    @Test
    fun e2e_testAlertWhileUnpluggedIsNeverSelfCancelledInSameReconcilePass() = runTest {
        var now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, tablet) = pairDevices({ now }, { now })
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        // Phone is idle (unplugged), uploads idle status on app open, then taps Send Test Alert
        val idle = BatteryReader.parse(81, 100, 0, BatteryReader.STATUS_DISCHARGING)
        assertTrue(client.updateDevice(phone, battery = idle) is ApiResult.Success)
        now += 1_000L; server.serverNowMs = now
        val testRes = (client.sendThresholdAlert(phone, idle, "test-1234") as ApiResult.Success).value
        assertEquals(1, testRes.queuedForPoll)

        // Tablet polls: Step 1 shows test alert, Step 2 sees !device.charging -> MUST NOT cancel!
        val poll = (client.roomStatus(tablet) as ApiResult.Success).value
        val result = RoomAlertReconciler.reconcileCore(poll, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertTrue(result.shownTestAlert)
        assertEquals(1, tabletSink.shown.size)
        assertTrue(tabletSink.shown[0].test)
        assertTrue("Idle peer must NOT cancel test notification", tabletSink.cancelledSources.isEmpty())
    }

    @Test
    fun e2e_staleActiveAlertDoesNotBlockStep2FallbackRepeats() = runTest {
        var now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, tablet) = pairDevices({ now }, { now }, threshold = 95, intervalMin = 2)
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        // Phone sends alert #1 at T=0; Tablet rings #1
        phone.chargeSessionId = "s-stall"
        val b97 = BatteryReader.parse(97, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.sendThresholdAlert(phone, b97, "s-stall:t1") is ApiResult.Success)
        val p1 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(p1, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.shown.size)

        // Phone's reminderJob stalls, only heartbeat updateDevice(98%) arrives; Worker keeps serving s-stall:t1 for 15m.
        // At T=+2m35s, Tablet polls -> Step 1 sees DUPLICATE_EVENT, Step 2 fallback MUST fire repeat #2!
        now += 155_000L; server.serverNowMs = now
        val b98 = BatteryReader.parse(98, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.updateDevice(phone, battery = b98) is ApiResult.Success)
        val p2 = (client.roomStatus(tablet) as ApiResult.Success).value
        assertEquals(1, p2.activeAlerts.size)
        RoomAlertReconciler.reconcileCore(p2, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals("Step 2 fallback must repeat even while stale activeAlert sits in feed", 2, tabletSink.shown.size)
        assertEquals(98, tabletSink.shown[1].level)
    }

    @Test
    fun e2e_clockSkewAcrossPhoneServerAndTabletStillDeliversAlert() = runTest {
        var serverNow = 1_700_000_000_000L
        server.serverNowMs = serverNow
        val phoneClock = { serverNow - 10 * 60_000L } // -10 min
        val tabletClock = { serverNow + 12 * 60_000L } // +12 min
        val (phone, tablet) = pairDevices(phoneClock, tabletClock, threshold = 95, intervalMin = 2)
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        phone.chargeSessionId = "s-skew"
        val b97 = BatteryReader.parse(97, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.sendThresholdAlert(phone, b97, "s-skew:t1") is ApiResult.Success)

        serverNow += 5_000L; server.serverNowMs = serverNow
        val poll = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll, tablet.deviceId, false, tabletClock(), tabletStore, tabletSink)
        assertEquals(1, tabletSink.shown.size)
        assertTrue(tabletSink.skipped.isEmpty())
    }

    @Test
    fun e2e_legacyWorkerWithoutServerNowOrActiveAlertsWorksViaStep2Fallback() = runTest {
        var serverNow = 1_700_000_000_000L
        server.serverNowMs = serverNow
        server.legacyProtocolVersion = 1 // omits activeAlerts, serverNow, reminderIntervalMinutes
        val tabletClock = { serverNow + 15 * 60_000L } // +15 min skew!
        val (phone, tablet) = pairDevices({ serverNow }, tabletClock, threshold = 95, intervalMin = 1)
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        phone.chargeSessionId = "s-legacy"
        val b96 = BatteryReader.parse(96, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        assertTrue(client.updateDevice(phone, battery = b96) is ApiResult.Success)

        val poll = (client.roomStatus(tablet) as ApiResult.Success).value
        assertEquals(0L, poll.serverNow)
        assertTrue(poll.activeAlerts.isEmpty())
        val res = RoomAlertReconciler.reconcileCore(poll, tablet.deviceId, false, tabletClock(), tabletStore, tabletSink)
        assertFalse(res.modernBackend)
        assertEquals(1, tabletSink.shown.size)
    }

    @Test
    fun e2e_unauthorized401PreservesPendingStoppedSessions() = runTest {
        val now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, _) = pairDevices({ now }, { now })
        phone.chargeSessionId = "s-unauth"
        phone.endChargingSession()
        assertEquals(setOf("s-unauth"), phone.pendingStoppedSessions)

        server.failNextWithStatus = 401
        server.failNextErrorCode = "UNAUTHORIZED"
        val res = client.updateDevice(phone, battery = BatteryReader.parse(95, 100, 0, BatteryReader.STATUS_DISCHARGING))
        assertTrue(res is ApiResult.Error)
        assertEquals(401, (res as ApiResult.Error).httpStatus)
        assertEquals("UNAUTHORIZED", res.code)
        assertEquals(setOf("s-unauth"), phone.pendingStoppedSessions)
    }

    @Test
    fun e2e_overheatAlertAndTelemetrySyncAcrossDevices() = runTest {
        var now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, tablet) = pairDevices({ now }, { now }, threshold = 95, intervalMin = 2)
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        // 0. Health check exposes protocolVersion 4 & webhookConfigured
        val health = (client.checkHealth() as ApiResult.Success).value
        assertEquals(4, health.protocolVersion)
        assertTrue(health.webhookConfigured)

        // 1. Phone uploads charging status with temperatureC=43.6C, powerWatts=32.5W and etaMinutes=18 while at 72% (< 95%)
        phone.chargeSessionId = "s-hot"
        val hotBattery = BatteryReader.parse(
            level = 72,
            scale = 100,
            plugged = BatteryReader.PLUGGED_AC,
            status = BatteryReader.STATUS_CHARGING,
            tempTenths = 436,
            voltageMv = 8_600,
            currentRaw = 3_780_000, // 32.5W
        )
        assertEquals(32.5f, hotBattery.powerWatts!!, 0.1f)
        assertTrue(client.updateDevice(phone, battery = hotBattery, etaMinutes = 18) is ApiResult.Success)
        assertTrue(client.sendOverheatAlert(phone, hotBattery, "overheat:s-hot:1") is ApiResult.Success)

        // 2. Tablet polls -> sees exact telemetry on RemoteDevice and triggers overheat alert once (deduped on repeat poll)
        val poll1 = (client.roomStatus(tablet) as ApiResult.Success).value
        val remotePhone = poll1.devices.first { it.id == phone.deviceId }
        assertEquals(43.6f, remotePhone.temperatureC!!, 0.05f)
        assertEquals(18, remotePhone.etaMinutes)
        assertEquals(32.5f, remotePhone.powerWatts!!, 0.1f)

        RoomAlertReconciler.reconcileCore(poll1, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.overheats.size)
        assertEquals(43.6f, tabletSink.overheats[0].second!!, 0.05f)
        assertEquals(0, tabletSink.shown.size)

        // Repeat poll with same eventId must not duplicate overheat alert
        now += 15_000L; server.serverNowMs = now
        val poll2 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll2, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.overheats.size)

        // 3. Phone hits 96% -> threshold alert MUST STILL fire immediately (overheat does not throttle threshold alert!)
        now += 10_000L; server.serverNowMs = now
        val hotFull = BatteryReader.parse(96, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING, tempTenths = 43.8f.times(10).toInt())
        assertTrue(client.sendThresholdAlert(phone, hotFull, "s-hot:thresh1") is ApiResult.Success)
        val poll3 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(poll3, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.shown.size)
        assertEquals(96, tabletSink.shown[0].level)

        // 4. Unplug clears etaMinutes & powerWatts and cancels all alerts (threshold + overheat)
        now += 5_000L; server.serverNowMs = now
        phone.endChargingSession()
        val unplugged = BatteryReader.parse(96, 100, 0, BatteryReader.STATUS_DISCHARGING, tempTenths = 420)
        assertTrue(client.updateDevice(phone, battery = unplugged, etaMinutes = null) is ApiResult.Success)
        val poll4 = (client.roomStatus(tablet) as ApiResult.Success).value
        val remoteAfterUnplug = poll4.devices.first { it.id == phone.deviceId }
        assertEquals(null, remoteAfterUnplug.etaMinutes)
        assertEquals(null, remoteAfterUnplug.powerWatts)
        assertTrue(poll4.activeAlerts.isEmpty())
        RoomAlertReconciler.reconcileCore(poll4, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(listOf("honor-phone"), tabletSink.cancelledSources)
    }

    @Test
    fun e2e_belowThresholdOverheatCancelsOnUnplugWithoutThresholdAlert() = runTest {
        var now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, tablet) = pairDevices({ now }, { now }, threshold = 95, intervalMin = 2)
        val tabletStore = MemoryAlertStore()
        val tabletSink = RecordingSink()

        // Phone overheats at 65% (never reaches 95% threshold), then user immediately unplugs
        phone.chargeSessionId = "s-hot-only"
        val hot65 = BatteryReader.parse(65, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING, tempTenths = 442)
        assertTrue(client.updateDevice(phone, battery = hot65, etaMinutes = 22) is ApiResult.Success)
        assertTrue(client.sendOverheatAlert(phone, hot65, "overheat:s-hot-only:1") is ApiResult.Success)
        val p1 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(p1, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(1, tabletSink.overheats.size)
        assertEquals(0, tabletSink.shown.size)

        // Unplug -> Tablet MUST cancel the remote overheat notification even though threshold was never reached!
        now += 5_000L; server.serverNowMs = now
        phone.endChargingSession()
        val unplugged = BatteryReader.parse(65, 100, 0, BatteryReader.STATUS_DISCHARGING, tempTenths = 435)
        assertTrue(client.updateDevice(phone, battery = unplugged, etaMinutes = null) is ApiResult.Success)
        val p2 = (client.roomStatus(tablet) as ApiResult.Success).value
        RoomAlertReconciler.reconcileCore(p2, tablet.deviceId, false, now, tabletStore, tabletSink)
        assertEquals(listOf("honor-phone"), tabletSink.cancelledSources)
    }

    @Test
    fun e2e_webhookTestEndpointAndRoomWebhookConfiguredFlag() = runTest {
        val now = 1_700_000_000_000L
        server.serverNowMs = now
        server.webhookConfigured = true
        val (phone, _) = pairDevices({ now }, { now })

        // RoomStatus exposes webhookConfigured = true
        val statusOn = (client.roomStatus(phone) as ApiResult.Success).value
        assertTrue(statusOn.webhookConfigured)

        // POST /v1/webhooks/test reports delivered HTTP 204
        val whOk = (client.testWebhook(phone) as ApiResult.Success).value
        assertTrue(whOk.configured)
        assertTrue(whOk.delivered)
        assertEquals("delivered", whOk.webhookStatus)
        assertEquals(204, whOk.httpStatus)
        assertEquals(42L, whOk.latencyMs)

        // Threshold alert also carries webhookDelivered & webhookStatus
        val snap = BatteryReader.parse(96, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        phone.chargeSessionId = "s-wh"
        val alertRes = (client.sendThresholdAlert(phone, snap, "s-wh:1") as ApiResult.Success).value
        assertTrue(alertRes.webhookDelivered)
        assertEquals("delivered", alertRes.webhookStatus)

        // When webhook is unconfigured, testWebhook reports configured=false cleanly
        server.webhookConfigured = false
        val whOff = (client.testWebhook(phone) as ApiResult.Success).value
        assertFalse(whOff.configured)
        assertFalse(whOff.delivered)
        assertEquals("unconfigured", whOff.webhookStatus)
    }

    @Test
    fun e2e_keystoreUnavailableNullAuthTokenNeverSendsHeaderlessHttp401() = runTest {
        val now = 1_700_000_000_000L
        server.serverNowMs = now
        val (phone, _) = pairDevices({ now }, { now })
        val snap = BatteryReader.parse(96, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING)
        phone.chargeSessionId = "s-ks"

        // Simulate transient Android Keystore/TEE unavailability while device is still paired
        phone.authToken = null
        val beforeCount = server.requestCount.get()

        val results = listOf(
            client.updateDevice(phone, battery = snap),
            client.sendThresholdAlert(phone, snap, "s-ks:1"),
            client.sendOverheatAlert(phone, snap, "hot-ks:1"),
            client.roomStatus(phone),
            client.createInvite(phone),
            client.registerPushToken(phone, "fake-fcm-token-1234567890"),
            client.requestStatusRefresh(phone, "req-1"),
            client.testWebhook(phone, snap),
            client.leaveRoom(phone),
            client.removeDevice(phone, "honor-tablet"),
        )
        for (res in results) {
            assertTrue("Expected ApiResult.Error when authToken is null", res is ApiResult.Error)
            assertEquals("KEYSTORE_UNAVAILABLE", (res as ApiResult.Error).code)
        }
        assertEquals(
            "Zero HTTP requests may be sent when authToken is temporarily null",
            beforeCount,
            server.requestCount.get(),
        )
    }

    @Test
    fun e2e_kvQuota503AndWorkerV42MetadataRoundTrip() = runTest {
        val now = 1_700_000_000_000L
        server.serverNowMs = now
        val health = (client.checkHealth() as ApiResult.Success).value
        assertEquals(4, health.protocolVersion)
        assertEquals("4.2", health.workerVersion)

        val phone = FakeSessionStore("v42-phone", "Phone", "phone", 95, 2, true, { now })
        val created = (client.createRoom(phone.deviceId, phone.deviceName) as ApiResult.Success).value
        assertTrue("createRoom must return 64-char lanKey", (created.lanKey?.length ?: 0) >= 32)
        phone.roomCode = created.roomCode
        phone.authToken = created.authToken

        val joined = (client.joinRoom(created.roomCode, "v42-tablet", "Pad", "tablet") as ApiResult.Success).value
        assertEquals("joinRoom must return the same room lanKey", created.lanKey, joined.lanKey)

        val status = (client.roomStatus(phone) as ApiResult.Success).value
        assertEquals("4.2", status.workerVersion)
        assertEquals(created.lanKey, status.lanKey)

        // Simulate Cloudflare KV daily write quota exhaustion -> HTTP 503 KV_QUOTA_EXCEEDED
        server.failNextWithStatus = 503
        server.failNextErrorCode = "KV_QUOTA_EXCEEDED"
        val res = client.updateDevice(phone, battery = BatteryReader.parse(88, 100, BatteryReader.PLUGGED_AC, BatteryReader.STATUS_CHARGING))
        assertTrue(res is ApiResult.Error)
        assertEquals(503, (res as ApiResult.Error).httpStatus)
        assertEquals("KV_QUOTA_EXCEEDED", res.code)
    }

    @Test
    fun workerAssetMatchesBackendSourceByteForByte() {
        val cwd = java.io.File(System.getProperty("user.dir") ?: ".")
        val root = if (java.io.File(cwd, "backend/src/worker.js").exists()) cwd else cwd.parentFile
        val backendWorker = java.io.File(root, "backend/src/worker.js")
        val assetWorker = java.io.File(root, "app/src/main/assets/worker.js")
        assertTrue("backend/src/worker.js must exist", backendWorker.exists())
        assertTrue("app/src/main/assets/worker.js must exist", assetWorker.exists())
        assertEquals(
            "Embedded Android asset worker.js must stay byte-identical to backend/src/worker.js",
            backendWorker.readText(Charsets.UTF_8),
            assetWorker.readText(Charsets.UTF_8),
        )
    }
}
