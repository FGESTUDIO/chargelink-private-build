import Foundation

struct ChargeCurvePoint: Identifiable, Equatable, Codable, Sendable {
    let timestampMs: Int64
    let level: Int

    var id: Int64 { timestampMs }
}

/// Bounded in-memory ring buffer storing up to 60 live charging curve points for the active session.
/// Automatically clears when unplugged so each charge cycle starts with a clean curve.
final class ChargeCurveBuffer: @unchecked Sendable {
    private let lock = NSLock()
    private var points: [ChargeCurvePoint] = []
    private var sessionActive: Bool = false

    private let maxPoints: Int
    private let minSampleIntervalMs: Int64

    init(maxPoints: Int = 60, minSampleIntervalMs: Int64 = 15_000) {
        self.maxPoints = max(2, maxPoints)
        self.minSampleIntervalMs = max(0, minSampleIntervalMs)
    }

    @discardableResult
    func record(
        level: Int,
        charging: Bool,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) -> [ChargeCurvePoint] {
        let clamped = min(max(level, 0), 100)
        return lock.withLock {
            if !charging {
                points.removeAll()
                sessionActive = false
                return []
            }
            if !sessionActive || points.isEmpty {
                sessionActive = true
                points = [ChargeCurvePoint(timestampMs: nowMs, level: clamped)]
                return points
            }
            if let last = points.last {
                let elapsed = nowMs - last.timestampMs
                if clamped != last.level || elapsed >= minSampleIntervalMs {
                    let ts = max(nowMs, last.timestampMs + 1)
                    points.append(ChargeCurvePoint(timestampMs: ts, level: clamped))
                    if points.count > maxPoints {
                        points.removeFirst(points.count - maxPoints)
                    }
                }
            }
            return points
        }
    }

    func snapshot() -> [ChargeCurvePoint] {
        lock.withLock { points }
    }

    func reset() {
        lock.withLock {
            points.removeAll()
            sessionActive = false
        }
    }
}
