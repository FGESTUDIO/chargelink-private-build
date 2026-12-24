import Foundation

enum BatteryReportPolicy {
    static let chargingStepPercent = 1
    static let nearThresholdWindow = 5
    static let idleStepPercent = 5
    static let chargingMaxSilenceMs: Int64 = 2 * 60_000
    static let idleMaxSilenceMs: Int64 = 30 * 60_000

    static func shouldReport(
        currentLevel: Int,
        currentCharging: Bool,
        threshold: Int,
        lastReportedLevel: Int?,
        lastReportedCharging: Bool?,
        lastReportAtMs: Int64,
        nowMs: Int64,
        hasPendingStops: Bool,
        forceSync: Bool = false
    ) -> Bool {
        if forceSync || hasPendingStops { return true }
        guard let lastLevel = lastReportedLevel, let lastCharging = lastReportedCharging, lastReportAtMs > 0 else {
            return true
        }
        if currentCharging != lastCharging { return true }

        let elapsed = max(0, nowMs - lastReportAtMs)
        let delta = abs(currentLevel - lastLevel)

        if currentCharging {
            if lastLevel < threshold && currentLevel >= threshold { return true }
            if currentLevel >= threshold - nearThresholdWindow && delta >= 1 { return true }
            if delta >= chargingStepPercent { return true }
            return elapsed >= chargingMaxSilenceMs
        }

        if delta >= idleStepPercent { return true }
        return elapsed >= idleMaxSilenceMs
    }
}
