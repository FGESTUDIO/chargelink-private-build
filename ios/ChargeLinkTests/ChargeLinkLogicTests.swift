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
}
