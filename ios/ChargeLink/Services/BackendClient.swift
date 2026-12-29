import Foundation

struct BackendClient: Sendable {
    let baseUrl: String
    let accessKey: String
    let timeoutSeconds: TimeInterval

    init(baseUrl: String, accessKey: String = "", timeoutSeconds: TimeInterval = 8) {
        self.baseUrl = AppPreferences.normalizeBackendUrl(baseUrl)
        self.accessKey = accessKey.trimmingCharacters(in: .whitespacesAndNewlines)
        self.timeoutSeconds = timeoutSeconds
    }

    static func from(_ prefs: AppPreferences = .shared, timeoutSeconds: TimeInterval = 8) -> BackendClient {
        BackendClient(baseUrl: prefs.backendUrl, accessKey: prefs.serverAccessKey, timeoutSeconds: timeoutSeconds)
    }

    var isConfigured: Bool {
        AppPreferences.isValidBackendUrl(baseUrl)
    }

    func checkHealth() async throws -> HealthStatus {
        guard isConfigured else { throw BackendError.notConfigured }
        return try await request(path: "/health", method: "GET", body: nil, token: nil, includeAccessKey: false)
    }

    func createRoom(deviceId: String, deviceName: String, deviceIcon: String) async throws -> PairingResult {
        let payload: [String: Any] = [
            "deviceId": deviceId,
            "deviceName": deviceName,
            "deviceIcon": deviceIcon,
            "platform": "ios",
        ]
        return try await request(path: "/v1/rooms", method: "POST", body: payload, token: nil, includeAccessKey: true)
    }

    func joinRoom(roomCode: String, deviceId: String, deviceName: String, deviceIcon: String) async throws -> PairingResult {
        let payload: [String: Any] = [
            "roomCode": roomCode.uppercased().trimmingCharacters(in: .whitespacesAndNewlines),
            "deviceId": deviceId,
            "deviceName": deviceName,
            "deviceIcon": deviceIcon,
            "platform": "ios",
        ]
        return try await request(path: "/v1/rooms/join", method: "POST", body: payload, token: nil, includeAccessKey: true)
    }

    func createInvite(prefs: AppPreferences) async throws -> InviteCodeResult {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        let payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
        ]
        return try await request(path: "/v1/rooms/invite", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func roomStatus(prefs: AppPreferences) async throws -> RoomStatus {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        return try await request(path: "/v1/rooms/\(roomCode)", method: "GET", body: nil, token: token, includeAccessKey: false)
    }

    func updateDevice(
        prefs: AppPreferences,
        battery: BatterySnapshot? = nil,
        stoppedSessions: [String]? = nil,
        etaMinutes: Int? = nil
    ) async throws {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        var payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
            "deviceName": prefs.deviceName,
            "deviceIcon": prefs.deviceIcon,
            "platform": "ios",
            "threshold": prefs.threshold,
            "reminderIntervalMinutes": prefs.reminderIntervalMinutes,
            "protocolVersion": 4,
            "monitorEnabled": prefs.monitorEnabled,
            "observedAt": prefs.nextStatusRevision(),
        ]
        if let battery {
            let effectiveCharging = battery.charging && prefs.monitorEnabled
            payload["batteryLevel"] = battery.level
            payload["charging"] = effectiveCharging
            payload["sessionId"] = prefs.chargeSessionId ?? NSNull()
            payload["stoppedSessionIds"] = stoppedSessions ?? prefs.pendingStoppedSessions
            if effectiveCharging {
                if let etaMinutes, (0...1440).contains(etaMinutes) {
                    payload["etaMinutes"] = etaMinutes
                }
            } else {
                payload["etaMinutes"] = NSNull()
            }
        }
        let _: EmptyOk = try await request(path: "/v1/devices/update", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func registerPushToken(prefs: AppPreferences, fcmToken: String) async throws {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        let payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
            "fcmToken": fcmToken,
            "platform": "ios",
        ]
        let _: EmptyOk = try await request(path: "/v1/devices/push-token", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func sendThresholdAlert(prefs: AppPreferences, battery: BatterySnapshot, eventId: String) async throws -> AlertResult {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        let isTest = eventId.hasPrefix("test-")
        let payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
            "deviceName": prefs.deviceName,
            "batteryLevel": battery.level,
            "threshold": prefs.threshold,
            "eventId": eventId,
            "charging": battery.charging,
            "sessionId": prefs.chargeSessionId ?? NSNull(),
            "observedAt": prefs.nextStatusRevision(),
            "protocolVersion": 4,
            "testAlert": isTest,
            "alertKind": isTest ? "test" : "threshold",
        ]
        return try await request(path: "/v1/alerts", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func testWebhook(prefs: AppPreferences, battery: BatterySnapshot? = nil) async throws -> WebhookTestResult {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        var payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
            "deviceName": prefs.deviceName,
            "threshold": prefs.threshold,
        ]
        if let battery {
            payload["batteryLevel"] = battery.level
        }
        return try await request(path: "/v1/webhooks/test", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func reportShortcutBattery(
        prefs: AppPreferences,
        batteryLevel: Int,
        charging: Bool,
        event: String,
        sessionId: String? = nil
    ) async throws -> ShortcutBatteryResult {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        var payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
            "deviceName": prefs.deviceName,
            "batteryLevel": batteryLevel,
            "threshold": prefs.threshold,
            "charging": charging,
            "event": event,
        ]
        if let sessionId, !sessionId.isEmpty {
            payload["sessionId"] = sessionId
        }
        return try await request(path: "/v1/shortcuts/battery", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func requestStatusRefresh(prefs: AppPreferences, requestId: String) async throws -> StatusRefreshResult {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        let payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
            "requestId": requestId,
        ]
        return try await request(path: "/v1/status-requests", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func leaveRoom(prefs: AppPreferences) async throws {
        guard let roomCode = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        let payload: [String: Any] = [
            "roomCode": roomCode,
            "deviceId": prefs.deviceId,
        ]
        let _: EmptyOk = try await request(path: "/v1/devices/leave", method: "POST", body: payload, token: token, includeAccessKey: false)
    }

    func removeDevice(prefs: AppPreferences, targetDeviceId: String) async throws {
        guard let room = prefs.roomCode, let token = prefs.authToken else { throw BackendError.notPaired }
        let _: EmptyOk = try await request(
            path: "/v1/devices/remove",
            method: "POST",
            body: [
                "roomCode": room,
                "deviceId": prefs.deviceId,
                "targetDeviceId": targetDeviceId,
            ],
            token: token,
            includeAccessKey: false
        )
    }

    private static let noRedirectSession: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.waitsForConnectivity = false
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: config, delegate: NoRedirectSessionDelegate(), delegateQueue: nil)
    }()

    private func request<T: Decodable>(
        path: String,
        method: String,
        body: [String: Any]?,
        token: String?,
        includeAccessKey: Bool
    ) async throws -> T {
        guard isConfigured, let url = URL(string: "\(baseUrl)\(path)") else {
            throw BackendError.notConfigured
        }
        var req = URLRequest(url: url, timeoutInterval: timeoutSeconds)
        req.httpMethod = method
        req.setValue("no-cache", forHTTPHeaderField: "Cache-Control")
        if let token {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if includeAccessKey, !accessKey.isEmpty {
            req.setValue(accessKey, forHTTPHeaderField: "X-Access-Key")
        }
        if let body {
            req.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }

        let (data, response): (Data, URLResponse)
        do {
            (data, response) = try await Self.noRedirectSession.data(for: req)
        } catch is CancellationError {
            throw CancellationError()
        } catch let urlErr as URLError where urlErr.code == .cancelled {
            throw CancellationError()
        } catch {
            throw BackendError.network(NSLocalizedString("err_network", comment: ""))
        }

        guard let http = response as? HTTPURLResponse else {
            throw BackendError.network(NSLocalizedString("err_network", comment: ""))
        }

        guard (200...299).contains(http.statusCode) else {
            let apiErr = try? JSONDecoder().decode(ApiErrorPayload.self, from: data)
            throw BackendError.serverError(
                message: apiErr?.error ?? "HTTP \(http.statusCode)",
                code: apiErr?.code,
                status: http.statusCode
            )
        }

        do {
            return try JSONDecoder().decode(T.self, from: data)
        } catch {
            throw BackendError.network("Invalid server response")
        }
    }

    private struct EmptyOk: Decodable {
        let ok: Bool?
    }

    private struct ApiErrorPayload: Decodable {
        let error: String?
        let code: String?
    }
}

private final class NoRedirectSessionDelegate: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        // Block HTTP redirects so Authorization / X-Access-Key headers are never forwarded to another origin.
        completionHandler(nil)
    }
}
