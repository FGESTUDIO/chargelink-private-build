import Foundation

struct ChargeHistoryEntry: Identifiable, Equatable, Codable, Sendable {
    let id: String
    let startedAtMs: Int64
    let endedAtMs: Int64
    let startLevel: Int
    let endLevel: Int
    let targetThreshold: Int

    var durationMinutes: Int {
        max(1, Int((endedAtMs - startedAtMs) / 60_000))
    }

    /// Considers unplugging at or within +2% of the target threshold as a safe anti-overcharge stop
    /// (capped at 99% unless target is 100%, matching Android ChargeHistoryStore).
    var safeStop: Bool {
        let maxSafe = targetThreshold >= 100 ? 100 : min(99, targetThreshold + 2)
        return endLevel <= maxSafe
    }
}

struct ChargeHistoryStats: Equatable, Sendable {
    let totalSessions: Int
    let safeStopStreak: Int
    let avgDurationMinutes: Int
}

/// Local-only 30-session charging history store persisted in UserDefaults (zero cloud upload).
/// Mirrors Android's ChargeHistoryStore so iOS users get Charging Protection Insights & Safe Streak.
final class ChargeHistoryStore: @unchecked Sendable {
    static let shared = ChargeHistoryStore()

    private let defaults: UserDefaults
    private let lock = NSLock()
    private let maxEntries = 30
    private let minSessionDurationMs: Int64 = 120_000 // 2 minutes
    private let maxSessionDurationMs: Int64 = 18 * 60 * 60 * 1000 // discard multi-day iOS suspension drift
    private let minSessionGainPct = 3

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    @discardableResult
    func onBatterySample(
        level: Int,
        charging: Bool,
        targetThreshold: Int,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) -> ChargeHistoryEntry? {
        let clampedLevel = min(max(level, 0), 100)
        let clampedTarget = min(max(targetThreshold, 50), 100)

        return lock.withLock {
            let activeStartMs = (defaults.object(forKey: Keys.activeStartMs) as? NSNumber)?.int64Value ?? 0

            if charging {
                if activeStartMs <= 0 || (nowMs - activeStartMs) > maxSessionDurationMs {
                    defaults.set(nowMs, forKey: Keys.activeStartMs)
                    defaults.set(clampedLevel, forKey: Keys.activeStartLevel)
                    defaults.set(clampedLevel, forKey: Keys.activePeakLevel)
                    defaults.set(clampedTarget, forKey: Keys.activeTarget)
                } else {
                    let prevPeak = defaults.integer(forKey: Keys.activePeakLevel)
                    if clampedLevel > prevPeak {
                        defaults.set(clampedLevel, forKey: Keys.activePeakLevel)
                    }
                    defaults.set(clampedTarget, forKey: Keys.activeTarget)
                }
                return nil
            }

            guard activeStartMs > 0 else { return nil }
            let startLevel = defaults.integer(forKey: Keys.activeStartLevel)
            let peakLevel = max(clampedLevel, defaults.integer(forKey: Keys.activePeakLevel))
            let storedTarget = defaults.integer(forKey: Keys.activeTarget)
            let effectiveTarget = storedTarget >= 50 ? storedTarget : clampedTarget

            clearActiveSessionLocked()

            let durationMs = nowMs - activeStartMs
            let gain = peakLevel - startLevel
            guard durationMs >= minSessionDurationMs,
                  durationMs <= maxSessionDurationMs,
                  (gain >= minSessionGainPct || peakLevel >= effectiveTarget)
            else {
                return nil
            }

            let entry = ChargeHistoryEntry(
                id: UUID().uuidString.lowercased(),
                startedAtMs: activeStartMs,
                endedAtMs: nowMs,
                startLevel: min(max(startLevel, 0), 100),
                endLevel: min(max(peakLevel, 0), 100),
                targetThreshold: effectiveTarget
            )
            var list = loadEntriesLocked()
            list.insert(entry, at: 0)
            if list.count > maxEntries {
                list = Array(list.prefix(maxEntries))
            }
            saveEntriesLocked(list)
            return entry
        }
    }

    func recentEntries() -> [ChargeHistoryEntry] {
        lock.withLock { loadEntriesLocked() }
    }

    func stats() -> ChargeHistoryStats {
        let entries = recentEntries()
        guard !entries.isEmpty else {
            return ChargeHistoryStats(totalSessions: 0, safeStopStreak: 0, avgDurationMinutes: 0)
        }
        var streak = 0
        for entry in entries {
            if entry.safeStop {
                streak += 1
            } else {
                break
            }
        }
        let totalMinutes = entries.reduce(0) { $0 + $1.durationMinutes }
        let avg = max(1, Int((Double(totalMinutes) / Double(entries.count)).rounded()))
        return ChargeHistoryStats(
            totalSessions: entries.count,
            safeStopStreak: streak,
            avgDurationMinutes: avg
        )
    }

    func clear() {
        lock.withLock {
            defaults.removeObject(forKey: Keys.entries)
            clearActiveSessionLocked()
        }
    }

    private func clearActiveSessionLocked() {
        defaults.removeObject(forKey: Keys.activeStartMs)
        defaults.removeObject(forKey: Keys.activeStartLevel)
        defaults.removeObject(forKey: Keys.activePeakLevel)
        defaults.removeObject(forKey: Keys.activeTarget)
    }

    private func loadEntriesLocked() -> [ChargeHistoryEntry] {
        guard let data = defaults.data(forKey: Keys.entries),
              let decoded = try? JSONDecoder().decode([ChargeHistoryEntry].self, from: data)
        else {
            return []
        }
        return decoded
    }

    private func saveEntriesLocked(_ entries: [ChargeHistoryEntry]) {
        if let data = try? JSONEncoder().encode(entries) {
            defaults.set(data, forKey: Keys.entries)
        }
    }

    private enum Keys {
        static let entries = "cl_ios_charge_history_v1"
        static let activeStartMs = "cl_ios_hist_active_start_ms"
        static let activeStartLevel = "cl_ios_hist_active_start_level"
        static let activePeakLevel = "cl_ios_hist_active_peak_level"
        static let activeTarget = "cl_ios_hist_active_target"
    }
}
