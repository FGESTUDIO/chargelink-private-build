import XCTest
@testable import ChargeLink

final class ChargeLinkLogicTests: XCTestCase {
    func testBackendUrlValidationRequiresHttps() {
        XCTAssertTrue(AppPreferences.isValidBackendUrl("https://charge-link-api.example.workers.dev"))
        XCTAssertFalse(AppPreferences.isValidBackendUrl("http://charge-link-api.example.workers.dev"))
        XCTAssertFalse(AppPreferences.isValidBackendUrl("not-a-url"))
        XCTAssertEqual(
            AppPreferences.normalizeBackendUrl("  https://example.workers.dev/// "),
            "https://example.workers.dev"
        )
    }

    func testIdleDropsAreThrottledToSaveKvWrites() {
        XCTAssertFalse(
            BatteryReportPolicy.shouldReport(
                currentLevel: 78,
                currentCharging: false,
                threshold: 90,
                lastReportedLevel: 80,
                lastReportedCharging: false,
                lastReportAtMs: 10_000,
                nowMs: 60_000,
                hasPendingStops: false
            )
        )
        XCTAssertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel: 75,
                currentCharging: false,
                threshold: 90,
                lastReportedLevel: 80,
                lastReportedCharging: false,
                lastReportAtMs: 10_000,
                nowMs: 60_000,
                hasPendingStops: false
            )
        )
    }

    func testChargingReportsEveryOnePercent() {
        XCTAssertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel: 61,
                currentCharging: true,
                threshold: 90,
                lastReportedLevel: 60,
                lastReportedCharging: true,
                lastReportAtMs: 10_000,
                nowMs: 25_000,
                hasPendingStops: false
            )
        )
        XCTAssertFalse(
            BatteryReportPolicy.shouldReport(
                currentLevel: 60,
                currentCharging: true,
                threshold: 90,
                lastReportedLevel: 60,
                lastReportedCharging: true,
                lastReportAtMs: 10_000,
                nowMs: 60_000,
                hasPendingStops: false
            )
        )
    }

    func testUnplugAndPendingStopsAlwaysSync() {
        XCTAssertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel: 95,
                currentCharging: false,
                threshold: 95,
                lastReportedLevel: 95,
                lastReportedCharging: true,
                lastReportAtMs: 10_000,
                nowMs: 11_000,
                hasPendingStops: false
            )
        )
        XCTAssertTrue(
            BatteryReportPolicy.shouldReport(
                currentLevel: 95,
                currentCharging: false,
                threshold: 95,
                lastReportedLevel: 95,
                lastReportedCharging: false,
                lastReportAtMs: 10_000,
                nowMs: 11_000,
                hasPendingStops: true
            )
        )
    }

    func testSetupQrCodecRoundTripAndValidation() {
        let encoded = SetupQrCodec.encode(
            backendUrl: "https://charge-link-api.example.workers.dev/",
            accessKey: "CL-secret+123=",
            pairingCode: "a7k9-m2p4"
        )
        XCTAssertNotNil(encoded)
        XCTAssertTrue(encoded?.contains("%2B") == true)
        let decoded = SetupQrCodec.decode(encoded ?? "")
        XCTAssertEqual(
            decoded,
            .valid(
                SetupQrPayload(
                    backendUrl: "https://charge-link-api.example.workers.dev",
                    accessKey: "CL-secret+123=",
                    pairingCode: "A7K9M2P4"
                )
            )
        )

        XCTAssertEqual(
            SetupQrCodec.decode("chargelink://setup?u=http%3A%2F%2Fexample.com"),
            .invalid(.unsafeServerUrl)
        )
        XCTAssertEqual(
            SetupQrCodec.decode("chargelink://setup?u=https%3A%2F%2F192.168.1.10"),
            .invalid(.unsafeServerUrl)
        )
        XCTAssertEqual(
            SetupQrCodec.decode("ABCD 2345"),
            .valid(SetupQrPayload(backendUrl: nil, accessKey: nil, pairingCode: "ABCD2345"))
        )
        XCTAssertEqual(
            SetupQrCodec.decode("ABCD 1234"),
            .invalid(.unrecognizedFormat)
        )
        XCTAssertEqual(
            SetupQrCodec.decode("random non qr text"),
            .invalid(.unrecognizedFormat)
        )
    }

    func testHardenedSsrfUrlValidationBlocksTricks() {
        XCTAssertFalse(AppPreferences.isValidBackendUrl("https://0177.0.0.1"))
        XCTAssertFalse(AppPreferences.isValidBackendUrl("https://0x7f.0.0.1"))
        XCTAssertFalse(AppPreferences.isValidBackendUrl("https://127.1"))
        XCTAssertFalse(AppPreferences.isValidBackendUrl("https://[::ffff:127.0.0.1]"))
        XCTAssertFalse(AppPreferences.isValidBackendUrl("https://example.workers.dev/custom/path"))
        XCTAssertTrue(AppPreferences.isValidBackendUrl("https://charge-link-api.example.workers.dev/"))
    }

    func testAlertDeliveryPolicyDedupUnplugAndSnooze() {
        var state = AlertDeliveryState()
        let t0: Int64 = 1_700_000_000_000

        // First threshold alert allowed
        let d1 = AlertDeliveryPolicy.evaluateThreshold(
            state: &state,
            sessionId: "sess-1",
            revision: 100,
            eventId: "e1",
            sentAt: t0,
            now: t0
        )
        XCTAssertEqual(d1, .allow)

        // Duplicate eventId blocked
        let dDup = AlertDeliveryPolicy.evaluateThreshold(
            state: &state,
            sessionId: "sess-1",
            revision: 101,
            eventId: "e1",
            sentAt: t0 + 60_000,
            now: t0 + 60_000
        )
        XCTAssertEqual(dDup, .duplicateEvent)

        // Unplug stops session and blocks late stale alert
        XCTAssertTrue(AlertDeliveryPolicy.stopped(state: &state, sessionId: "sess-1", revision: 120, now: t0 + 10_000))
        let dAfterStop = AlertDeliveryPolicy.evaluateThreshold(
            state: &state,
            sessionId: "sess-1",
            revision: 125,
            eventId: "e2",
            sentAt: t0 + 11_000,
            now: t0 + 11_000
        )
        XCTAssertEqual(dAfterStop, .sessionClosed)

        // New charging session after unplug is allowed, then snooze suppresses it
        let dNew = AlertDeliveryPolicy.evaluateThreshold(
            state: &state,
            sessionId: "sess-2",
            revision: 200,
            eventId: "e3",
            sentAt: t0 + 20_000,
            now: t0 + 20_000
        )
        XCTAssertEqual(dNew, .allow)

        AlertDeliveryPolicy.snooze(state: &state, untilMs: t0 + 620_000)
        let dSnoozed = AlertDeliveryPolicy.evaluateThreshold(
            state: &state,
            sessionId: "sess-2",
            revision: 205,
            eventId: "e4",
            sentAt: t0 + 120_000,
            now: t0 + 120_000
        )
        XCTAssertEqual(dSnoozed, .snoozed)
    }

    func testOverheatAlertPolicyAndRoomStatusV4Decoding() throws {
        var state = AlertDeliveryState()
        XCTAssertEqual(
            AlertDeliveryPolicy.evaluateOverheat(
                state: &state,
                sessionId: "sess-hot",
                revision: 50,
                eventId: "hot-1",
                relativeAgeMs: 2_000
            ),
            .allow
        )
        XCTAssertEqual(
            AlertDeliveryPolicy.evaluateOverheat(
                state: &state,
                sessionId: "sess-hot",
                revision: 51,
                eventId: "hot-1",
                relativeAgeMs: 3_000
            ),
            .duplicateEvent
        )

        let json = """
        {
          "roomCode": "A7K9M2P4",
          "protocolVersion": 4,
          "serverNow": 1700000005000,
          "devices": [
            {
              "id": "android-1",
              "name": "HONOR Magic",
              "icon": "phone",
              "platform": "android",
              "threshold": 95,
              "batteryLevel": 96,
              "charging": true,
              "lastSeen": 1700000004000,
              "pushReady": false,
              "observedAt": 1700000004000,
              "sessionId": "sess-9",
              "reminderIntervalMinutes": 2,
              "temperatureC": 43.4,
              "etaMinutes": 0
            }
          ],
          "activeAlerts": [
            {
              "eventId": "overheat-1",
              "sourceDeviceId": "android-1",
              "sourceDeviceName": "HONOR Magic",
              "batteryLevel": 96,
              "threshold": 95,
              "sessionId": "sess-9",
              "observedAt": 1700000004000,
              "testAlert": false,
              "alertKind": "overheat",
              "temperatureC": 43.4,
              "createdAt": 1700000004500
            }
          ]
        }
        """
        let status = try JSONDecoder().decode(RoomStatus.self, from: Data(json.utf8))
        XCTAssertEqual(status.protocolVersion, 4)
        XCTAssertEqual(status.devices.first?.resolvedReminderIntervalMinutes, 2)
        XCTAssertEqual(status.devices.first?.temperatureC, 43.4)
        XCTAssertEqual(status.devices.first?.etaMinutes, 0)
        XCTAssertEqual(status.activeAlerts?.count, 1)
        XCTAssertEqual(status.activeAlerts?.first?.resolvedAlertKind, "overheat")
        XCTAssertEqual(status.activeAlerts?.first?.temperatureC, 43.4)

        // Overheat below threshold tracks sessionId so unplug returns true to cancel Notification Center banner,
        // and a stale charge_stopped from an older session cannot cancel a newer active session.
        var hotState = AlertDeliveryState()
        XCTAssertEqual(
            AlertDeliveryPolicy.evaluateOverheat(
                state: &hotState,
                sessionId: "sess-a",
                revision: 100,
                eventId: "hot-a1",
                relativeAgeMs: 1_000
            ),
            .allow
        )
        XCTAssertTrue(AlertDeliveryPolicy.stopped(state: &hotState, sessionId: nil, revision: 110, now: 1_700_000_010_000))

        XCTAssertEqual(
            AlertDeliveryPolicy.evaluateThreshold(
                state: &hotState,
                sessionId: "sess-b",
                revision: 200,
                eventId: "b1",
                sentAt: 1_700_000_020_000,
                now: 1_700_000_020_000
            ),
            .allow
        )
        XCTAssertFalse(
            AlertDeliveryPolicy.stopped(state: &hotState, sessionId: "sess-a", revision: 150, now: 1_700_000_025_000),
            "Stale stop from old session must never cancel newer active session"
        )
    }

    func testChargeVelocityTrackerEwmaAndReset() {
        let tracker = ChargeVelocityTracker()
        let t0: Int64 = 1_700_000_000_000

        // First sample establishes anchor only
        XCTAssertNil(tracker.record(level: 60, charging: true, targetThreshold: 80, nowMs: t0))

        // +5% in 5 minutes => 1.0%/min => 15% left => ~15 min ETA
        let eta1 = tracker.record(level: 65, charging: true, targetThreshold: 80, nowMs: t0 + 300_000)
        XCTAssertEqual(eta1, 15)

        // +2% in 1 minute => instant 2.0%/min, EWMA = 1.0 * 0.65 + 2.0 * 0.35 = 1.35%/min => 13/1.35 = 9.63 -> 10 min
        let eta2 = tracker.record(level: 67, charging: true, targetThreshold: 80, nowMs: t0 + 360_000)
        XCTAssertEqual(eta2, 10)

        // Reached threshold => 0 min
        XCTAssertEqual(tracker.record(level: 80, charging: true, targetThreshold: 80, nowMs: t0 + 900_000), 0)

        // Unplug clears state
        XCTAssertNil(tracker.record(level: 80, charging: false, targetThreshold: 80, nowMs: t0 + 960_000))
        XCTAssertNil(tracker.currentSpeedPctPerMin())
    }

    func testQuietHoursPolicyOvernightDaytimeAndDisabled() {
        // Overnight 23:00 -> 07:00
        XCTAssertTrue(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 23, endHour: 7, currentHour: 23))
        XCTAssertTrue(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 23, endHour: 7, currentHour: 2))
        XCTAssertFalse(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 23, endHour: 7, currentHour: 7))
        XCTAssertFalse(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 23, endHour: 7, currentHour: 14))

        // Daytime 13:00 -> 15:00
        XCTAssertTrue(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 13, endHour: 15, currentHour: 14))
        XCTAssertFalse(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 13, endHour: 15, currentHour: 15))

        // Disabled or equal bounds
        XCTAssertFalse(QuietHoursPolicy.isQuietHour(enabled: false, startHour: 23, endHour: 7, currentHour: 1))
        XCTAssertFalse(QuietHoursPolicy.isQuietHour(enabled: true, startHour: 22, endHour: 22, currentHour: 22))
    }

    func testPowerWattsAndWebhookHealthDecoding() throws {
        let healthJson = """
        {
          "ok": true,
          "service": "charge-link-api",
          "protocolVersion": 4,
          "firebaseConfigured": true,
          "accessKeyRequired": false,
          "webhookConfigured": true
        }
        """
        let health = try JSONDecoder().decode(HealthStatus.self, from: Data(healthJson.utf8))
        XCTAssertEqual(health.service, "charge-link-api")
        XCTAssertEqual(health.protocolVersion, 4)
        XCTAssertEqual(health.webhookConfigured, true)

        let roomJson = """
        {
          "roomCode": "A7K9M2P4",
          "protocolVersion": 4,
          "devices": [
            {
              "id": "android-fast",
              "name": "Pixel 9 Pro",
              "icon": "phone",
              "platform": "android",
              "threshold": 90,
              "batteryLevel": 74,
              "charging": true,
              "lastSeen": 1700000004000,
              "pushReady": true,
              "temperatureC": 36.2,
              "etaMinutes": 14,
              "powerWatts": 27.8
            }
          ]
        }
        """
        let room = try JSONDecoder().decode(RoomStatus.self, from: Data(roomJson.utf8))
        XCTAssertEqual(room.devices.first?.powerWatts, 27.8)
        XCTAssertEqual(room.devices.first?.etaMinutes, 14)
        XCTAssertEqual(room.devices.first?.temperatureC, 36.2)
    }

    func testChargeHistoryStorePersistsSessionsAndComputesSafeStreak() {
        let suite = "cl_test_history_\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let store = ChargeHistoryStore(defaults: defaults)
        let t0: Int64 = 1_700_000_000_000

        // Session 1: 40% -> 85% (target 85%, safe stop) over 25 min
        XCTAssertNil(store.onBatterySample(level: 40, charging: true, targetThreshold: 85, nowMs: t0))
        XCTAssertNil(store.onBatterySample(level: 85, charging: true, targetThreshold: 85, nowMs: t0 + 1_500_000))
        let s1 = store.onBatterySample(level: 85, charging: false, targetThreshold: 85, nowMs: t0 + 1_560_000)
        XCTAssertNotNil(s1)
        XCTAssertEqual(s1?.startLevel, 40)
        XCTAssertEqual(s1?.endLevel, 85)
        XCTAssertEqual(s1?.safeStop, true)

        // Short <2 min plug-unplug should be ignored
        XCTAssertNil(store.onBatterySample(level: 80, charging: true, targetThreshold: 85, nowMs: t0 + 2_000_000))
        XCTAssertNil(store.onBatterySample(level: 82, charging: false, targetThreshold: 85, nowMs: t0 + 2_030_000))

        // Session 2: 50% -> 86% (target 85%, within +2% safe stop) over 20 min
        XCTAssertNil(store.onBatterySample(level: 50, charging: true, targetThreshold: 85, nowMs: t0 + 3_000_000))
        let s2 = store.onBatterySample(level: 86, charging: false, targetThreshold: 85, nowMs: t0 + 4_200_000)
        XCTAssertEqual(s2?.safeStop, true)

        let stats = store.stats()
        XCTAssertEqual(stats.totalSessions, 2)
        XCTAssertEqual(stats.safeStopStreak, 2)
        XCTAssertEqual(stats.avgDurationMinutes, 23)

        // Session 3: over target (98% vs 85%) resets leading streak to 0
        XCTAssertNil(store.onBatterySample(level: 60, charging: true, targetThreshold: 85, nowMs: t0 + 5_000_000))
        _ = store.onBatterySample(level: 98, charging: false, targetThreshold: 85, nowMs: t0 + 6_800_000)
        XCTAssertEqual(store.stats().totalSessions, 3)
        XCTAssertEqual(store.stats().safeStopStreak, 0)

        store.clear()
        XCTAssertEqual(store.recentEntries().count, 0)
    }

    func testChargeCurveBufferSamplesCapsAt60AndClearsOnUnplug() {
        let buffer = ChargeCurveBuffer(maxPoints: 60, minSampleIntervalMs: 15_000)
        let t0: Int64 = 1_700_000_000_000

        let p1 = buffer.record(level: 50, charging: true, nowMs: t0)
        XCTAssertEqual(p1.count, 1)
        // Same level inside interval ignored
        XCTAssertEqual(buffer.record(level: 50, charging: true, nowMs: t0 + 5_000).count, 1)
        // Level change recorded immediately
        XCTAssertEqual(buffer.record(level: 51, charging: true, nowMs: t0 + 6_000).count, 2)

        for i in 1...75 {
            _ = buffer.record(level: min(100, 51 + (i % 40)), charging: true, nowMs: t0 + Int64(i) * 20_000)
        }
        XCTAssertEqual(buffer.snapshot().count, 60)

        // Unplug clears points
        XCTAssertTrue(buffer.record(level: 90, charging: false, nowMs: t0 + 2_000_000).isEmpty)
        XCTAssertTrue(buffer.snapshot().isEmpty)
    }

    func testDiagnosticTimelineRedactsSecretsAndCapsAt40() {
        let suite = "cl_test_diag_\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let timeline = DiagnosticTimeline(defaults: defaults)
        timeline.record(
            category: "auth",
            level: .warn,
            summary: "Failed Bearer eyJhbGciOiJIUzI1NiJ9 with X-Access-Key: CL-secret123 & url ?u=x&k=mySuperKey",
            nowMs: 1_700_000_000_000
        )
        let first = timeline.events().first
        XCTAssertEqual(first?.category, "AUTH")
        XCTAssertFalse(first?.summary.contains("eyJhbGciOiJIUzI1NiJ9") == true)
        XCTAssertFalse(first?.summary.contains("CL-secret123") == true)
        XCTAssertFalse(first?.summary.contains("mySuperKey") == true)
        XCTAssertTrue(first?.summary.contains("[REDACTED]") == true)

        for i in 1...50 {
            timeline.record(category: "POLL", level: .ok, summary: "Tick \(i)", nowMs: 1_700_000_000_000 + Int64(i * 1000))
        }
        XCTAssertEqual(timeline.events().count, 40)
        XCTAssertEqual(timeline.events().first?.summary, "Tick 50")

        timeline.clear()
        XCTAssertTrue(timeline.events().isEmpty)
    }

    func testWebhookTestResultAndRoomWebhookFlagDecoding() throws {
        let testJson = """
        {
          "ok": true,
          "configured": true,
          "delivered": true,
          "webhookStatus": "delivered",
          "status": 204,
          "error": null,
          "latencyMs": 88
        }
        """
        let testRes = try JSONDecoder().decode(WebhookTestResult.self, from: Data(testJson.utf8))
        XCTAssertTrue(testRes.configured)
        XCTAssertTrue(testRes.delivered)
        XCTAssertEqual(testRes.status, 204)
        XCTAssertEqual(testRes.latencyMs, 88)

        let alertJson = """
        {
          "ok": true,
          "sent": 0,
          "queuedForPoll": 0,
          "duplicate": false,
          "webhookDelivered": true,
          "webhookStatus": "delivered"
        }
        """
        let alertRes = try JSONDecoder().decode(AlertResult.self, from: Data(alertJson.utf8))
        XCTAssertEqual(alertRes.webhookDelivered, true)
        XCTAssertEqual(alertRes.webhookStatus, "delivered")

        let roomJson = """
        {
          "roomCode": "A7K9M2P4",
          "protocolVersion": 4,
          "webhookConfigured": true,
          "devices": []
        }
        """
        let room = try JSONDecoder().decode(RoomStatus.self, from: Data(roomJson.utf8))
        XCTAssertEqual(room.webhookConfigured, true)
    }

    func testWorkerV42MetadataAndKvQuotaErrorDecoding() throws {
        let healthJson = """
        {
          "ok": true,
          "service": "charge-link-api",
          "protocolVersion": 4,
          "workerVersion": "4.2",
          "firebaseConfigured": false,
          "accessKeyRequired": true,
          "webhookConfigured": false
        }
        """
        let health = try JSONDecoder().decode(HealthStatus.self, from: Data(healthJson.utf8))
        XCTAssertEqual(health.protocolVersion, 4)
        XCTAssertEqual(health.workerVersion, "4.2")

        let pairJson = """
        {
          "roomCode": "A7K9M2P4",
          "authToken": "tok-123",
          "maxDevices": 5,
          "expiresAt": 1750000600000,
          "lanKey": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        }
        """
        let pair = try JSONDecoder().decode(PairingResult.self, from: Data(pairJson.utf8))
        XCTAssertEqual(pair.lanKey?.count, 64)

        let roomJson = """
        {
          "roomCode": "A7K9M2P4",
          "protocolVersion": 4,
          "workerVersion": "4.2",
          "lanKey": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
          "devices": []
        }
        """
        let room = try JSONDecoder().decode(RoomStatus.self, from: Data(roomJson.utf8))
        XCTAssertEqual(room.workerVersion, "4.2")
        XCTAssertEqual(room.lanKey?.count, 64)

        let quotaErr = BackendError.serverError(message: "raw", code: "KV_QUOTA_EXCEEDED", status: 503)
        XCTAssertEqual(quotaErr.httpStatus, 503)
        XCTAssertEqual(quotaErr.errorCode, "KV_QUOTA_EXCEEDED")
        XCTAssertNotEqual(quotaErr.errorDescription, "raw")
        XCTAssertNotEqual(quotaErr.errorDescription, "err_kv_quota_exceeded")
    }
}
