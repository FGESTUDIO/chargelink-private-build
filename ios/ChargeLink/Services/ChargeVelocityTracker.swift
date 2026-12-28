import Foundation

/// Computes EWMA-smoothed charging velocity (%/min) and estimated minutes remaining to reach
/// the configured target threshold. Thread-safe and resets cleanly on unplug.
final class ChargeVelocityTracker: @unchecked Sendable {
    private let lock = NSLock()
    private var anchorLevel: Int = -1
    private var anchorAtMs: Int64 = 0
    private var lastLevel: Int = -1
    private var lastAtMs: Int64 = 0
    private var smoothedPctPerMin: Double?

    func reset() {
        lock.withLock {
            resetLocked()
        }
    }

    func record(
        level: Int,
        charging: Bool,
        targetThreshold: Int,
        nowMs: Int64
    ) -> Int? {
        lock.withLock {
            guard charging else {
                resetLocked()
                return nil
            }
            let clamped = min(max(level, 0), 100)
            if clamped >= targetThreshold {
                lastLevel = clamped
                lastAtMs = nowMs
                return 0
            }
            if lastLevel >= 0 && clamped < lastLevel - 2 {
                resetLocked()
            }
            if anchorLevel < 0 || anchorAtMs <= 0 {
                anchorLevel = clamped
                anchorAtMs = nowMs
                lastLevel = clamped
                lastAtMs = nowMs
                return nil
            }
            if clamped > lastLevel && nowMs > lastAtMs {
                let deltaPct = Double(clamped - lastLevel)
                let deltaMin = Double(nowMs - lastAtMs) / 60_000.0
                if deltaMin >= 0.15 {
                    let instantRate = min(max(deltaPct / deltaMin, 0.05), 8.0)
                    if let prev = smoothedPctPerMin {
                        smoothedPctPerMin = prev * 0.65 + instantRate * 0.35
                    } else {
                        smoothedPctPerMin = instantRate
                    }
                    lastLevel = clamped
                    lastAtMs = nowMs
                }
            } else if clamped > anchorLevel && smoothedPctPerMin == nil && nowMs > anchorAtMs {
                let totalMin = Double(nowMs - anchorAtMs) / 60_000.0
                if totalMin >= 0.25 {
                    smoothedPctPerMin = min(max(Double(clamped - anchorLevel) / totalMin, 0.05), 8.0)
                    lastLevel = clamped
                    lastAtMs = nowMs
                }
            }
            guard let rate = smoothedPctPerMin, rate > 0.01 else { return nil }
            let remaining = max(0, targetThreshold - clamped)
            let est = Int((Double(remaining) / rate).rounded())
            return min(max(est, 1), 720)
        }
    }

    func currentSpeedPctPerMin() -> Double? {
        lock.withLock { smoothedPctPerMin }
    }

    private func resetLocked() {
        anchorLevel = -1
        anchorAtMs = 0
        lastLevel = -1
        lastAtMs = 0
        smoothedPctPerMin = nil
    }
}
