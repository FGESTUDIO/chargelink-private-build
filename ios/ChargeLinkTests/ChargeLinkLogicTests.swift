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
}
