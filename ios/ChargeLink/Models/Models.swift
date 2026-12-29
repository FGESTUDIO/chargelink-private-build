import Foundation

struct PairingResult: Codable, Sendable {
    let roomCode: String
    let authToken: String
    let maxDevices: Int?
    let expiresAt: Int64?
    let lanKey: String?
}

struct InviteCodeResult: Codable, Sendable {
    let inviteCode: String
    let roomCode: String
    let expiresAt: Int64
    let maxDevices: Int?
}

struct HealthStatus: Codable, Sendable {
    let ok: Bool
    let service: String?
    let protocolVersion: Int
    let workerVersion: String?
    let firebaseConfigured: Bool
    let accessKeyRequired: Bool
    let webhookConfigured: Bool?
}

struct RemoteDevice: Codable, Identifiable, Equatable, Sendable {
    let id: String
    let name: String
    let icon: String?
    let platform: String?
    let threshold: Int
    let batteryLevel: Int
    let charging: Bool
    let lastSeen: Int64
    let pushReady: Bool
    let observedAt: Int64?
    let sessionId: String?
    let reminderIntervalMinutes: Int?
    let temperatureC: Double?
    let etaMinutes: Int?
    let powerWatts: Double?

    var resolvedIcon: String { icon ?? (platform == "ios" ? "iphone" : "phone") }
    var resolvedPlatform: String { platform ?? "android" }
    var resolvedReminderIntervalMinutes: Int { min(max(reminderIntervalMinutes ?? 1, 1), 60) }
}

struct DirectAlert: Codable, Equatable, Sendable {
    let eventId: String
    let sourceDeviceId: String
    let sourceDeviceName: String
    let batteryLevel: Int
    let threshold: Int
    let sessionId: String?
    let observedAt: Int64?
    let testAlert: Bool?
    let alertKind: String?
    let temperatureC: Double?
    let createdAt: Int64?

    var isTestAlert: Bool { testAlert == true || alertKind == "test" || eventId.hasPrefix("test-") }
    var resolvedAlertKind: String {
        if isTestAlert { return "test" }
        if let kind = alertKind, !kind.isEmpty { return kind }
        return "threshold"
    }
}

struct RoomStatus: Codable, Sendable {
    let roomCode: String
    let devices: [RemoteDevice]
    let activeAlerts: [DirectAlert]?
    let maxDevices: Int?
    let protocolVersion: Int?
    let workerVersion: String?
    let pairingExpiresAt: Int64?
    let pairLocked: Bool?
    let serverNow: Int64?
    let webhookConfigured: Bool?
    let lanKey: String?
}

struct AlertResult: Codable, Sendable {
    let ok: Bool?
    let sent: Int?
    let queuedForPoll: Int?
    let duplicate: Bool?
    let reason: String?
    let webhookDelivered: Bool?
    let webhookStatus: String?
}

struct WebhookTestResult: Codable, Sendable {
    let ok: Bool?
    let configured: Bool
    let delivered: Bool
    let webhookStatus: String?
    let status: Int?
    let error: String?
    let latencyMs: Int?
}

enum SelfTestStepStatus: Equatable, Sendable {
    case running
    case pass
    case warn
    case fail
}

struct SelfTestStep: Identifiable, Equatable, Sendable {
    let id: String
    let title: String
    let detail: String
    let status: SelfTestStepStatus
}

struct StatusRefreshResult: Codable, Sendable {
    let ok: Bool?
    let requested: Int?
}

struct ShortcutBatteryResult: Codable, Sendable {
    let ok: Bool?
    let action: String?
    let sent: Int?
}

struct BatterySnapshot: Equatable, Sendable {
    let level: Int
    let charging: Bool
    let isFull: Bool
}

enum BackendError: LocalizedError, Sendable {
    case notConfigured
    case notPaired
    case serverError(message: String, code: String?, status: Int)
    case network(String)

    var errorDescription: String? {
        switch self {
        case .notConfigured:
            return NSLocalizedString("err_server_not_configured", comment: "")
        case .notPaired:
            return NSLocalizedString("err_not_paired", comment: "")
        case let .serverError(message, code, _):
            if let code, let localized = Self.localizedCode(code) {
                return localized
            }
            return message
        case let .network(msg):
            return msg
        }
    }

    var httpStatus: Int? {
        if case let .serverError(_, _, status) = self { return status }
        return nil
    }

    var errorCode: String? {
        if case let .serverError(_, code, _) = self { return code }
        return nil
    }

    private static func localizedCode(_ code: String) -> String? {
        let key: String? = switch code {
        case "ACCESS_KEY_REQUIRED": "err_access_key_required"
        case "INVALID_ACCESS_KEY": "err_invalid_access_key"
        case "ROOM_NOT_FOUND": "err_room_not_found"
        case "PAIRING_LOCKED": "err_pairing_locked"
        case "PAIRING_EXPIRED": "err_pairing_expired"
        case "ROOM_FULL": "err_room_full"
        case "RATE_LIMITED": "err_rate_limited"
        case "UNAUTHORIZED": "err_unauthorized"
        case "FIREBASE_NOT_CONFIGURED": "err_worker_firebase_missing"
        case "FCM_DELIVERY_FAILED": "err_fcm_delivery_failed"
        case "WEBHOOK_NOT_CONFIGURED": "err_webhook_not_configured"
        case "KV_QUOTA_EXCEEDED": "err_kv_quota_exceeded"
        default: nil
        }
        guard let key else { return nil }
        return NSLocalizedString(key, comment: "")
    }
}
