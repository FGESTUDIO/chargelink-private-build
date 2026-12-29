import Foundation
import UIKit

final class AppPreferences: @unchecked Sendable {
    static let shared = AppPreferences()

    private let defaults: UserDefaults
    private let useKeychain: Bool
    private let lock = NSLock()

    init(defaults: UserDefaults = .standard, useKeychain: Bool? = nil) {
        self.defaults = defaults
        self.useKeychain = useKeychain ?? (defaults === UserDefaults.standard)
    }

    private func readSecret(key: String) -> String? {
        if useKeychain {
            if let existing = KeychainStore.read(account: key), !existing.isEmpty {
                return existing
            }
            // Transparently migrate legacy plaintext value from UserDefaults to Keychain.
            if let legacy = defaults.string(forKey: key), !legacy.isEmpty {
                if KeychainStore.write(legacy, account: key) {
                    defaults.removeObject(forKey: key)
                }
                return legacy
            }
            return nil
        }
        return defaults.string(forKey: key)
    }

    private func writeSecret(_ value: String?, key: String) {
        if useKeychain {
            if let value, !value.isEmpty {
                if KeychainStore.write(value, account: key) {
                    defaults.removeObject(forKey: key)
                } else {
                    defaults.set(value, forKey: key)
                }
            } else {
                KeychainStore.delete(account: key)
                defaults.removeObject(forKey: key)
            }
        } else if let value, !value.isEmpty {
            defaults.set(value, forKey: key)
        } else {
            defaults.removeObject(forKey: key)
        }
    }

    @MainActor
    func seedSystemDefaultsIfNeeded() {
        let fallbackName = String(
            UIDevice.current.name
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .prefix(32)
        )
        let fallbackIcon = UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone"
        lock.withLock {
            let currentName = defaults.string(forKey: Keys.deviceName)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if currentName.isEmpty {
                defaults.set(fallbackName.isEmpty ? "iPhone" : fallbackName, forKey: Keys.deviceName)
            }
            let currentIcon = defaults.string(forKey: Keys.deviceIcon) ?? ""
            if currentIcon.isEmpty {
                defaults.set(fallbackIcon, forKey: Keys.deviceIcon)
            }
        }
    }

    var deviceId: String {
        lock.withLock {
            if let existing = defaults.string(forKey: Keys.deviceId), !existing.isEmpty {
                return existing
            }
            let created = UUID().uuidString.lowercased()
            defaults.set(created, forKey: Keys.deviceId)
            return created
        }
    }

    var deviceName: String {
        get {
            lock.withLock {
                let stored = defaults.string(forKey: Keys.deviceName)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                return stored.isEmpty ? "iPhone" : String(stored.prefix(32))
            }
        }
        set {
            let cleaned = String(newValue.trimmingCharacters(in: .whitespacesAndNewlines).prefix(32))
            lock.withLock {
                defaults.set(cleaned, forKey: Keys.deviceName)
            }
        }
    }

    var deviceIcon: String {
        get {
            lock.withLock {
                let stored = defaults.string(forKey: Keys.deviceIcon) ?? ""
                return stored.isEmpty ? "iphone" : stored
            }
        }
        set {
            lock.withLock {
                defaults.set(newValue, forKey: Keys.deviceIcon)
            }
        }
    }

    var backendUrl: String {
        get {
            lock.withLock { Self.normalizeBackendUrl(defaults.string(forKey: Keys.backendUrl) ?? "") }
        }
        set {
            let normalized = Self.normalizeBackendUrl(newValue)
            lock.withLock { defaults.set(normalized, forKey: Keys.backendUrl) }
        }
    }

    var serverAccessKey: String {
        get {
            lock.withLock { (readSecret(key: Keys.serverAccessKey) ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
        }
        set {
            let cleaned = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            lock.withLock { writeSecret(cleaned.isEmpty ? nil : cleaned, key: Keys.serverAccessKey) }
        }
    }

    var isBackendConfigured: Bool {
        Self.isValidBackendUrl(backendUrl)
    }

    var threshold: Int {
        get {
            lock.withLock {
                let v = defaults.object(forKey: Keys.threshold) as? Int ?? 95
                return min(max(v, 50), 100)
            }
        }
        set {
            let clamped = min(max(newValue, 50), 100)
            lock.withLock { defaults.set(clamped, forKey: Keys.threshold) }
        }
    }

    var reminderIntervalMinutes: Int {
        get {
            lock.withLock {
                let v = defaults.object(forKey: Keys.reminderInterval) as? Int ?? 1
                return min(max(v, 1), 15)
            }
        }
        set {
            let clamped = min(max(newValue, 1), 15)
            lock.withLock { defaults.set(clamped, forKey: Keys.reminderInterval) }
        }
    }

    var themeMode: String {
        get { lock.withLock { defaults.string(forKey: Keys.themeMode) ?? "system" } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.themeMode) } }
    }

    var monitorEnabled: Bool {
        get { lock.withLock { defaults.object(forKey: Keys.monitorEnabled) as? Bool ?? true } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.monitorEnabled) } }
    }

    var quietHoursEnabled: Bool {
        get { lock.withLock { defaults.object(forKey: Keys.quietHoursEnabled) as? Bool ?? false } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.quietHoursEnabled) } }
    }

    var quietStartHour: Int {
        get {
            lock.withLock {
                let v = defaults.object(forKey: Keys.quietStartHour) as? Int ?? 23
                return min(max(v, 0), 23)
            }
        }
        set {
            let clamped = min(max(newValue, 0), 23)
            lock.withLock { defaults.set(clamped, forKey: Keys.quietStartHour) }
        }
    }

    var quietEndHour: Int {
        get {
            lock.withLock {
                let v = defaults.object(forKey: Keys.quietEndHour) as? Int ?? 7
                return min(max(v, 0), 23)
            }
        }
        set {
            let clamped = min(max(newValue, 0), 23)
            lock.withLock { defaults.set(clamped, forKey: Keys.quietEndHour) }
        }
    }

    private(set) var roomCode: String? {
        get { lock.withLock { defaults.string(forKey: Keys.roomCode) } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.roomCode) } }
    }

    private(set) var authToken: String? {
        get { lock.withLock { readSecret(key: Keys.authToken) } }
        set { lock.withLock { writeSecret(newValue, key: Keys.authToken) } }
    }

    var isPaired: Bool {
        lock.withLock {
            guard let code = defaults.string(forKey: Keys.roomCode), !code.isEmpty,
                  let token = readSecret(key: Keys.authToken), !token.isEmpty else {
                return false
            }
            return true
        }
    }

    var chargeSessionId: String? {
        get { lock.withLock { defaults.string(forKey: Keys.chargeSessionId) } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.chargeSessionId) } }
    }

    var pendingStoppedSessions: [String] {
        get { lock.withLock { defaults.stringArray(forKey: Keys.pendingStopped) ?? [] } }
        set { lock.withLock { defaults.set(Array(newValue.suffix(8)), forKey: Keys.pendingStopped) } }
    }

    var fcmToken: String? {
        get { lock.withLock { defaults.string(forKey: Keys.fcmToken) } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.fcmToken) } }
    }

    var lastShortcutRunAtMs: Int64 {
        get { lock.withLock { (defaults.object(forKey: Keys.lastShortcutRunAtMs) as? NSNumber)?.int64Value ?? 0 } }
        set { lock.withLock { defaults.set(newValue, forKey: Keys.lastShortcutRunAtMs) } }
    }

    func nextStatusRevision() -> Int64 {
        lock.withLock {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let prev = (defaults.object(forKey: Keys.statusRevision) as? NSNumber)?.int64Value ?? 0
            let next = max(nowMs, prev + 1)
            defaults.set(next, forKey: Keys.statusRevision)
            return next
        }
    }

    @discardableResult
    func endChargingSession() -> String? {
        lock.withLock {
            let current = defaults.string(forKey: Keys.chargeSessionId)
            if let current, !current.isEmpty {
                var list = defaults.stringArray(forKey: Keys.pendingStopped) ?? []
                if !list.contains(current) {
                    list.append(current)
                }
                defaults.set(Array(list.suffix(8)), forKey: Keys.pendingStopped)
            }
            defaults.removeObject(forKey: Keys.chargeSessionId)
            return current
        }
    }

    func acknowledgeStops(_ sessions: [String]) {
        guard !sessions.isEmpty else { return }
        lock.withLock {
            let existing = defaults.stringArray(forKey: Keys.pendingStopped) ?? []
            let removeSet = Set(sessions)
            defaults.set(existing.filter { !removeSet.contains($0) }, forKey: Keys.pendingStopped)
        }
    }

    func savePairing(_ result: PairingResult) {
        lock.withLock {
            defaults.set(result.roomCode, forKey: Keys.roomCode)
            writeSecret(result.authToken, key: Keys.authToken)
        }
    }

    func leaveRoom() {
        lock.withLock {
            defaults.removeObject(forKey: Keys.roomCode)
            writeSecret(nil, key: Keys.authToken)
            defaults.removeObject(forKey: Keys.chargeSessionId)
            defaults.removeObject(forKey: Keys.pendingStopped)
        }
    }

    static func normalizeBackendUrl(_ raw: String) -> String {
        var trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        if trimmed.lowercased().hasPrefix("https://") {
            return "https://" + trimmed.dropFirst(8)
        }
        return trimmed
    }

    static func isValidBackendUrl(_ url: String) -> Bool {
        let normalized = normalizeBackendUrl(url)
        guard !normalized.isEmpty,
              !normalized.contains(where: { $0.isWhitespace }),
              let comps = URLComponents(string: normalized),
              comps.scheme?.lowercased() == "https",
              comps.user == nil,
              comps.password == nil,
              comps.query == nil,
              comps.fragment == nil,
              comps.path.isEmpty || comps.path == "/",
              let host = comps.host?.lowercased(),
              !host.isEmpty,
              !host.hasPrefix("."),
              !host.hasSuffix("."),
              !host.contains(".."),
              host.contains(".") else {
            return false
        }
        if isPrivateOrLoopbackHost(host) { return false }
        if let port = comps.port, !(1...65535).contains(port) { return false }
        return true
    }

    private static func isPrivateOrLoopbackHost(_ host: String) -> Bool {
        let bare = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]")).lowercased()
        if bare == "localhost" || bare.hasSuffix(".localhost") || bare.hasSuffix(".local") || bare.hasSuffix(".internal") {
            return true
        }
        // Reject raw IPv6 literals for self-hosted HTTPS Workers (or any loopback/ULA/link-local/IPv4-mapped IPv6).
        if bare.contains(":") {
            return true
        }
        // Reject all-numeric / octal / hex IPv4 shorthand forms (e.g. 2130706433, 0x7f000001, 0177.0.0.1, 127.1).
        let labels = bare.split(separator: ".", omittingEmptySubsequences: false)
        let allNumericLike = !labels.isEmpty && labels.allSatisfy { label in
            guard !label.isEmpty else { return false }
            if label.hasPrefix("0x") {
                return label.count > 2 && label.dropFirst(2).allSatisfy { $0.isHexDigit }
            }
            return label.allSatisfy { $0.isNumber }
        }
        if allNumericLike {
            // Only inspect standard dotted-decimal 4-octet non-octal IPv4; block shorthand/octal/hex outright.
            if labels.count != 4 { return true }
            if labels.contains(where: { $0.hasPrefix("0x") || ($0.count > 1 && $0.hasPrefix("0")) }) {
                return true
            }
            let parts = labels.compactMap { Int($0) }
            guard parts.count == 4 && parts.allSatisfy({ (0...255).contains($0) }) else { return true }
            let (a, b) = (parts[0], parts[1])
            if a == 0 || a == 10 || a == 127 { return true }
            if a == 169 && b == 254 { return true }
            if a == 192 && b == 168 { return true }
            if a == 172 && (16...31).contains(b) { return true }
            if a == 100 && (64...127).contains(b) { return true }
            if a >= 224 { return true }
        }
        return false
    }

    private enum Keys {
        static let deviceId = "cl_device_id"
        static let deviceName = "cl_device_name"
        static let deviceIcon = "cl_device_icon"
        static let backendUrl = "cl_backend_url"
        static let serverAccessKey = "cl_server_access_key"
        static let threshold = "cl_threshold"
        static let reminderInterval = "cl_reminder_interval"
        static let themeMode = "cl_theme_mode"
        static let monitorEnabled = "cl_monitor_enabled"
        static let roomCode = "cl_room_code"
        static let authToken = "cl_auth_token"
        static let chargeSessionId = "cl_charge_session_id"
        static let pendingStopped = "cl_pending_stopped"
        static let statusRevision = "cl_status_revision"
        static let fcmToken = "cl_fcm_token"
        static let quietHoursEnabled = "cl_quiet_hours_enabled"
        static let quietStartHour = "cl_quiet_start_hour"
        static let quietEndHour = "cl_quiet_end_hour"
        static let lastShortcutRunAtMs = "cl_last_shortcut_run_at_ms"
    }
}
