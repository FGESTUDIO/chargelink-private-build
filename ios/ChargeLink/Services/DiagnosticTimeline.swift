import Foundation

enum DiagnosticLevel: String, Codable, Sendable {
    case info = "INFO"
    case ok = "OK"
    case warn = "WARN"
    case error = "ERROR"
}

struct DiagnosticEvent: Identifiable, Equatable, Codable, Sendable {
    let id: String
    let timestampMs: Int64
    let category: String
    let level: DiagnosticLevel
    let summary: String
}

/// Persistent 40-event secret-redacted diagnostic timeline persisted in UserDefaults.
/// Matches Android's Persistent Event Timeline so iOS users can inspect and export sanitized logs.
final class DiagnosticTimeline: @unchecked Sendable {
    static let shared = DiagnosticTimeline()

    private let defaults: UserDefaults
    private let lock = NSLock()
    private let maxEvents = 40
    private let storageKey = "cl_ios_diag_timeline_v1"

    private static let redactionPatterns: [(NSRegularExpression, String)] = {
        let specs: [(String, String)] = [
            (#"(?i)(Bearer\s+)[A-Za-z0-9._~+/=-]+"#, "$1[REDACTED]"),
            (#"(?i)(X-Access-Key\s*[:=]\s*)[^\s,;\"']+"#, "$1[REDACTED]"),
            (#"(?i)([?&]k=)[^&\s]+"#, "$1[REDACTED]"),
            (#"(?i)(\"(?:authToken|accessKey|fcmToken|secret)\"\s*:\s*\")[^\"]+(\")"#, "$1[REDACTED]$2"),
            (#"(?i)((?:token|secret|key)\s*=\s*)[^\s,;\"'&]+"#, "$1[REDACTED]"),
        ]
        return specs.compactMap { pattern, replacement in
            guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
            return (regex, replacement)
        }
    }()

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    static func redactSecrets(_ raw: String) -> String {
        var result = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        for (regex, template) in redactionPatterns {
            let range = NSRange(result.startIndex..<result.endIndex, in: result)
            result = regex.stringByReplacingMatches(in: result, options: [], range: range, withTemplate: template)
        }
        return String(result.prefix(240))
    }

    func record(
        category: String,
        level: DiagnosticLevel,
        summary: String,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        let cleanCategory = String(category.trimmingCharacters(in: .whitespacesAndNewlines).uppercased().prefix(16))
        let cleanSummary = Self.redactSecrets(summary)
        guard !cleanSummary.isEmpty else { return }

        lock.withLock {
            var list = loadLocked()
            let event = DiagnosticEvent(
                id: UUID().uuidString.lowercased(),
                timestampMs: nowMs,
                category: cleanCategory.isEmpty ? "APP" : cleanCategory,
                level: level,
                summary: cleanSummary
            )
            list.insert(event, at: 0)
            if list.count > maxEvents {
                list = Array(list.prefix(maxEvents))
            }
            saveLocked(list)
        }
    }

    func events() -> [DiagnosticEvent] {
        lock.withLock { loadLocked() }
    }

    func clear() {
        lock.withLock {
            defaults.removeObject(forKey: storageKey)
        }
    }

    private func loadLocked() -> [DiagnosticEvent] {
        guard let data = defaults.data(forKey: storageKey),
              let decoded = try? JSONDecoder().decode([DiagnosticEvent].self, from: data)
        else {
            return []
        }
        return decoded
    }

    private func saveLocked(_ events: [DiagnosticEvent]) {
        if let data = try? JSONEncoder().encode(events) {
            defaults.set(data, forKey: storageKey)
        }
    }
}
