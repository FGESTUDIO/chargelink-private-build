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
}
