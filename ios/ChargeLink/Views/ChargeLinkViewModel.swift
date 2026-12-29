import Combine
import SwiftUI
import UIKit

@MainActor
final class ChargeLinkViewModel: ObservableObject {
    @Published var backendUrl: String
    @Published var serverAccessKey: String
    @Published var deviceName: String
    @Published var deviceIcon: String
    @Published var threshold: Int
    @Published var reminderIntervalMinutes: Int
    @Published var themeMode: String
    @Published var monitorEnabled: Bool
    @Published var quietHoursEnabled: Bool
    @Published var quietStartHour: Int
    @Published var quietEndHour: Int
    @Published var mutedBannerCycles: Set<String> = []
    @Published var paired: Bool
    @Published var roomCode: String
    @Published var pairingExpiresAt: Int64 = 0
    @Published var pairLocked: Bool = false
    @Published var maxDevices: Int = 5
    @Published var activeInvite: InviteCodeResult?
    @Published var remoteDevices: [RemoteDevice] = []
    @Published var webhookConfigured: Bool = false
    @Published var webhookTesting: Bool = false
    @Published var selfTestSteps: [SelfTestStep] = []
    @Published var selfTestBusy: Bool = false
    @Published var diagnosticEvents: [DiagnosticEvent] = []
    @Published var lastProtocolVersion: Int = 0
    @Published var lastPollAtMs: Int64 = 0
    @Published var lastPollError: String? = nil
    @Published var lastShortcutRunAtMs: Int64 = 0
    @Published var pendingQrSwitchPayload: SetupQrPayload? = nil
    @Published var busy: Bool = false
    @Published var refreshing: Bool = false
    @Published var activeToast: ToastNotice?

    let prefs: AppPreferences
    let monitor: BatteryMonitorManager
    private var monitorCancellable: AnyCancellable?

    init(prefs: AppPreferences = .shared, monitor: BatteryMonitorManager? = nil) {
        prefs.seedSystemDefaultsIfNeeded()
        let resolvedMonitor = monitor ?? BatteryMonitorManager(prefs: prefs)
        self.prefs = prefs
        self.monitor = resolvedMonitor
        self.backendUrl = prefs.backendUrl
        self.serverAccessKey = prefs.serverAccessKey
        self.deviceName = prefs.deviceName
        self.deviceIcon = prefs.deviceIcon
        self.threshold = prefs.threshold
        self.reminderIntervalMinutes = prefs.reminderIntervalMinutes
        self.themeMode = prefs.themeMode
        self.monitorEnabled = prefs.monitorEnabled
        self.quietHoursEnabled = prefs.quietHoursEnabled
        self.quietStartHour = prefs.quietStartHour
        self.quietEndHour = prefs.quietEndHour
        self.paired = prefs.isPaired
        self.roomCode = prefs.roomCode ?? ""
        self.lastShortcutRunAtMs = prefs.lastShortcutRunAtMs
        self.diagnosticEvents = DiagnosticTimeline.shared.events()

        self.monitorCancellable = resolvedMonitor.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }
    }

    func refreshLocalSnapshots() {
        lastShortcutRunAtMs = prefs.lastShortcutRunAtMs
        diagnosticEvents = DiagnosticTimeline.shared.events()
        monitor.refreshHistoryState()
    }

    func updateQuietHours(enabled: Bool) {
        quietHoursEnabled = enabled
        prefs.quietHoursEnabled = enabled
    }

    func updateQuietWindow(startHour: Int, endHour: Int) {
        quietStartHour = startHour
        quietEndHour = endHour
        prefs.quietStartHour = startHour
        prefs.quietEndHour = endHour
    }

    func bannerCycleKey(for device: RemoteDevice) -> String {
        let cycle = (device.sessionId?.isEmpty == false) ? device.sessionId! : "reached-\(device.threshold)"
        return "\(device.id):\(cycle)"
    }

    func silencePeerBanner(_ device: RemoteDevice) {
        mutedBannerCycles.insert(bannerCycleKey(for: device))
        Task {
            await NotificationManager.shared.mutePeerCycle(sourceId: device.id, sessionId: device.sessionId)
            refreshLocalSnapshots()
        }
    }

    var isServerConfigured: Bool {
        AppPreferences.isValidBackendUrl(backendUrl)
    }

    var preferredColorScheme: ColorScheme? {
        switch themeMode {
        case "dark": return .dark
        case "light": return .light
        default: return nil
        }
    }

    func showBanner(_ text: String, error: Bool = false) {
        activeToast = ToastNotice(message: text, isError: error)
    }

    func dismissToast() {
        activeToast = nil
    }

    func saveServer(url: String, accessKey: String) {
        let normalized = AppPreferences.normalizeBackendUrl(url)
        let changed = normalized != backendUrl
        backendUrl = normalized
        serverAccessKey = accessKey.trimmingCharacters(in: .whitespacesAndNewlines)
        prefs.backendUrl = normalized
        prefs.serverAccessKey = serverAccessKey
        if changed {
            webhookConfigured = false
            lastProtocolVersion = 0
        }
        if changed && paired {
            clearLocalPairing(notice: NSLocalizedString("msg_server_changed_unpaired", comment: ""))
        } else {
            showBanner(NSLocalizedString("msg_server_saved", comment: ""))
        }
    }

    /// Decodes a scanned `chargelink://setup?...` QR code (or fallback URL / 8-char code).
    /// When switching away from an already-configured server, stores `pendingQrSwitchPayload`
    /// so the UI can ask the user to confirm before replacing server credentials.
    @discardableResult
    func applyScannedQR(_ raw: String) async -> Bool {
        switch SetupQrCodec.decode(raw) {
        case .invalid(let err):
            let key = (err == .unsafeServerUrl) ? "msg_qr_unsafe_url" : "msg_qr_invalid"
            showBanner(NSLocalizedString(key, comment: ""), error: true)
            return false

        case .valid(let payload):
            if let newUrl = payload.backendUrl, isServerConfigured, newUrl != backendUrl {
                pendingQrSwitchPayload = payload
                return false
            }
            return await confirmApplyQrPayload(payload)
        }
    }

    @discardableResult
    func confirmApplyQrPayload(_ payload: SetupQrPayload) async -> Bool {
        pendingQrSwitchPayload = nil
        var urlChanged = false
        if let newUrl = payload.backendUrl {
            let newKey = payload.accessKey ?? (newUrl != backendUrl ? "" : serverAccessKey)
            urlChanged = newUrl != backendUrl
            backendUrl = newUrl
            serverAccessKey = newKey
            prefs.backendUrl = newUrl
            prefs.serverAccessKey = newKey
            if urlChanged {
                webhookConfigured = false
                lastProtocolVersion = 0
            }
            if urlChanged && paired {
                clearLocalPairing(notice: NSLocalizedString("msg_server_changed_unpaired", comment: ""))
            }
        }

        if let code = payload.pairingCode {
            guard isServerConfigured else {
                showBanner(NSLocalizedString("err_server_not_configured", comment: ""), error: true)
                return false
            }
            if !paired || urlChanged {
                await joinRoom(code: code)
                if paired && payload.hasServer {
                    showBanner(NSLocalizedString("msg_qr_server_and_joined", comment: ""))
                }
                return true
            }
        }

        if payload.hasServer {
            showBanner(NSLocalizedString("msg_qr_server_applied", comment: ""))
        }
        return false
    }

    func updateThreshold(_ value: Int) {
        threshold = min(max(value, 50), 100)
        prefs.threshold = threshold
        monitor.evaluateCurrentBattery(forceSync: true)
    }

    func updateInterval(_ minutes: Int) {
        reminderIntervalMinutes = minutes
        prefs.reminderIntervalMinutes = minutes
        monitor.refreshReminderSchedule()
        showBanner(String(format: NSLocalizedString("msg_interval_saved", comment: ""), minutes))
    }

    func toggleMonitoring(_ enabled: Bool) {
        monitorEnabled = enabled
        prefs.monitorEnabled = enabled
        if enabled {
            monitor.start()
        } else {
            prefs.endChargingSession()
            monitor.stop()
            if paired && isServerConfigured {
                Task {
                    let stopped = prefs.pendingStoppedSessions
                    do {
                        try await BackendClient.from(prefs).updateDevice(
                            prefs: prefs,
                            battery: BatterySnapshot(level: monitor.battery.level, charging: false, isFull: false),
                            stoppedSessions: stopped
                        )
                        prefs.acknowledgeStops(stopped)
                    } catch {
                        // Keep pending stops for retry on next sync
                    }
                }
            }
        }
    }

    func saveProfile() {
        let cleaned = String(deviceName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(32))
        guard !cleaned.isEmpty else {
            showBanner(NSLocalizedString("msg_enter_device_name", comment: ""), error: true)
            return
        }
        deviceName = cleaned
        prefs.deviceName = cleaned
        prefs.deviceIcon = deviceIcon
        if paired && isServerConfigured {
            Task {
                do {
                    try await BackendClient.from(prefs).updateDevice(
                        prefs: prefs,
                        battery: monitor.battery,
                        etaMinutes: monitor.localEtaMinutes
                    )
                    showBanner(NSLocalizedString("msg_name_saved", comment: ""))
                } catch {
                    showBanner(error.localizedDescription, error: true)
                }
            }
        } else {
            showBanner(NSLocalizedString("msg_name_saved", comment: ""))
        }
    }

    @discardableResult
    func refreshRoom(silent: Bool = false) async -> Bool {
        guard paired, isServerConfigured else { return false }
        let currentRoom = prefs.roomCode
        do {
            let status = try await BackendClient.from(prefs).roomStatus(prefs: prefs)
            guard paired, prefs.roomCode == currentRoom else { return false }
            maxDevices = status.maxDevices ?? 5
            if let proto = status.protocolVersion, proto > 0 {
                lastProtocolVersion = proto
            }
            if let wh = status.webhookConfigured {
                webhookConfigured = wh
            }
            if let exp = status.pairingExpiresAt, exp > 0 {
                pairingExpiresAt = exp
            }
            if let locked = status.pairLocked {
                pairLocked = locked
            }
            let nextPeers = status.devices.filter { $0.id != prefs.deviceId }
            let prevIds = Set(remoteDevices.map { $0.id })
            if nextPeers.contains(where: { !prevIds.contains($0.id) }) {
                activeInvite = nil
            }
            remoteDevices = nextPeers
            lastPollAtMs = Int64(Date().timeIntervalSince1970 * 1000)
            lastPollError = nil
            let shownTest = await NotificationManager.shared.reconcile(roomStatus: status)
            refreshLocalSnapshots()
            if shownTest {
                showBanner(NSLocalizedString("msg_test_alert_received", comment: ""))
            }
            return true
        } catch let err as BackendError where err.httpStatus == 401 && err.errorCode == "UNAUTHORIZED" {
            if paired, prefs.roomCode == currentRoom {
                DiagnosticTimeline.shared.record(category: "AUTH", level: .error, summary: "Room credential revoked (401)")
                clearLocalPairing(notice: err.localizedDescription)
                refreshLocalSnapshots()
            }
            return false
        } catch {
            lastPollError = error.localizedDescription
            DiagnosticTimeline.shared.record(category: "POLL", level: .warn, summary: error.localizedDescription)
            refreshLocalSnapshots()
            if !silent {
                showBanner(error.localizedDescription, error: true)
            }
            return false
        }
    }

    func wakeAndRefreshPeers() async {
        guard paired, isServerConfigured, !refreshing else { return }
        refreshing = true
        defer { refreshing = false }
        showBanner(NSLocalizedString("msg_refreshing_peers", comment: ""))
        do {
            try await BackendClient.from(prefs).updateDevice(
                prefs: prefs,
                battery: monitor.battery,
                etaMinutes: monitor.localEtaMinutes
            )
            _ = try? await BackendClient.from(prefs).requestStatusRefresh(
                prefs: prefs,
                requestId: "status-\(UUID().uuidString.lowercased())"
            )
            try? await Task.sleep(for: .seconds(2))
            if await refreshRoom() {
                showBanner(NSLocalizedString("msg_status_refreshed", comment: ""))
            }
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
    }

    func createRoom() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let result = try await BackendClient.from(prefs).createRoom(
                deviceId: prefs.deviceId,
                deviceName: prefs.deviceName,
                deviceIcon: prefs.deviceIcon
            )
            prefs.savePairing(result)
            roomCode = result.roomCode
            pairingExpiresAt = result.expiresAt ?? (Int64(Date().timeIntervalSince1970 * 1000) + 600_000)
            pairLocked = false
            activeInvite = nil
            maxDevices = result.maxDevices ?? 5
            paired = true
            NotificationManager.shared.registerCurrentPushTokenIfPossible()
            monitor.start()
            DiagnosticTimeline.shared.record(category: "PAIR", level: .ok, summary: "Created pairing group")
            showBanner(NSLocalizedString("msg_room_created", comment: ""))
            await refreshRoom()
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
    }

    func joinRoom(code: String) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let result = try await BackendClient.from(prefs).joinRoom(
                roomCode: code,
                deviceId: prefs.deviceId,
                deviceName: prefs.deviceName,
                deviceIcon: prefs.deviceIcon
            )
            prefs.savePairing(result)
            roomCode = result.roomCode
            pairingExpiresAt = 0
            pairLocked = true
            activeInvite = nil
            maxDevices = result.maxDevices ?? 5
            paired = true
            NotificationManager.shared.registerCurrentPushTokenIfPossible()
            monitor.start()
            DiagnosticTimeline.shared.record(category: "PAIR", level: .ok, summary: "Joined pairing group")
            showBanner(NSLocalizedString("msg_room_joined", comment: ""))
            await refreshRoom()
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
    }

    func generateInvite() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let invite = try await BackendClient.from(prefs).createInvite(prefs: prefs)
            activeInvite = invite
            maxDevices = invite.maxDevices ?? 5
            showBanner(NSLocalizedString("msg_invite_created", comment: ""))
        } catch let err as BackendError where remoteDevices.isEmpty && (err.httpStatus == 401 || err.httpStatus == 404) {
            do {
                let recreated = try await BackendClient.from(prefs).createRoom(
                    deviceId: prefs.deviceId,
                    deviceName: prefs.deviceName,
                    deviceIcon: prefs.deviceIcon
                )
                prefs.savePairing(recreated)
                roomCode = recreated.roomCode
                pairingExpiresAt = recreated.expiresAt ?? (Int64(Date().timeIntervalSince1970 * 1000) + 600_000)
                pairLocked = false
                activeInvite = nil
                maxDevices = recreated.maxDevices ?? 5
                paired = true
                showBanner(NSLocalizedString("msg_invite_created", comment: ""))
            } catch {
                showBanner(error.localizedDescription, error: true)
            }
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
    }

    func sendTestAlert() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let res = try await BackendClient.from(prefs).sendThresholdAlert(
                prefs: prefs,
                battery: monitor.battery,
                eventId: "test-\(UUID().uuidString.lowercased())"
            )
            if (res.sent ?? 0) > 0 {
                showBanner(String(format: NSLocalizedString("msg_test_sent", comment: ""), res.sent ?? 1))
            } else if (res.queuedForPoll ?? 0) > 0 {
                showBanner(String(format: NSLocalizedString("msg_test_queued_direct", comment: ""), res.queuedForPoll ?? 1))
            } else if res.webhookDelivered == true {
                showBanner(NSLocalizedString("msg_test_webhook_sent", comment: ""))
            } else {
                showBanner(NSLocalizedString("msg_test_no_targets", comment: ""), error: true)
            }
            DiagnosticTimeline.shared.record(
                category: "TEST",
                level: .ok,
                summary: "Test alert fcm=\(res.sent ?? 0) direct=\(res.queuedForPoll ?? 0) wh=\(res.webhookDelivered == true)"
            )
            refreshLocalSnapshots()
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
    }

    func testWebhook() async {
        guard paired, isServerConfigured, !webhookTesting else { return }
        webhookTesting = true
        defer { webhookTesting = false }
        do {
            let res = try await BackendClient.from(prefs).testWebhook(prefs: prefs, battery: monitor.battery)
            webhookConfigured = res.configured
            if !res.configured {
                showBanner(NSLocalizedString("err_webhook_not_configured", comment: ""), error: true)
                DiagnosticTimeline.shared.record(category: "WEBHOOK", level: .warn, summary: "Webhook not configured on Worker")
            } else if res.delivered {
                let code = res.status ?? 200
                let ms = res.latencyMs ?? 0
                showBanner(String(format: NSLocalizedString("msg_webhook_test_ok", comment: ""), code, ms))
                DiagnosticTimeline.shared.record(category: "WEBHOOK", level: .ok, summary: "Test HTTP \(code) (\(ms)ms)")
            } else {
                let detail = res.error ?? (res.status.map { "HTTP \($0)" } ?? (res.webhookStatus ?? "failed"))
                showBanner(String(format: NSLocalizedString("msg_webhook_test_fail", comment: ""), detail), error: true)
                DiagnosticTimeline.shared.record(category: "WEBHOOK", level: .warn, summary: "Test failed: \(detail)")
            }
            refreshLocalSnapshots()
        } catch {
            DiagnosticTimeline.shared.record(category: "WEBHOOK", level: .error, summary: error.localizedDescription)
            refreshLocalSnapshots()
            showBanner(error.localizedDescription, error: true)
        }
    }

    func runEndToEndSelfTest() async {
        guard paired, isServerConfigured, !selfTestBusy else { return }
        selfTestBusy = true
        defer {
            selfTestBusy = false
            refreshLocalSnapshots()
        }

        let t1 = NSLocalizedString("selftest_step_worker", comment: "")
        let t2 = NSLocalizedString("selftest_step_upload", comment: "")
        let t3 = NSLocalizedString("selftest_step_alert", comment: "")
        let t4 = NSLocalizedString("selftest_step_channel", comment: "")
        selfTestSteps = [
            SelfTestStep(id: "1", title: t1, detail: "…", status: .running),
            SelfTestStep(id: "2", title: t2, detail: "", status: .running),
            SelfTestStep(id: "3", title: t3, detail: "", status: .running),
            SelfTestStep(id: "4", title: t4, detail: "", status: .running),
        ]

        // Step 1: Worker Health & Protocol
        let s1Start = Date()
        let step1: SelfTestStep
        do {
            let health = try await BackendClient.from(prefs).checkHealth()
            let ms1 = max(1, Int(Date().timeIntervalSince(s1Start) * 1000))
            lastProtocolVersion = health.protocolVersion
            if let wh = health.webhookConfigured {
                webhookConfigured = wh
            }
            if health.protocolVersion >= 4 {
                step1 = SelfTestStep(
                    id: "1",
                    title: t1,
                    detail: String(format: NSLocalizedString("selftest_pass_worker", comment: ""), health.protocolVersion, ms1),
                    status: .pass
                )
            } else {
                step1 = SelfTestStep(
                    id: "1",
                    title: t1,
                    detail: String(format: NSLocalizedString("selftest_warn_worker_legacy", comment: ""), health.protocolVersion),
                    status: .warn
                )
            }
        } catch {
            step1 = SelfTestStep(id: "1", title: t1, detail: error.localizedDescription, status: .fail)
        }
        guard setSelfTestStep(0, step1) else { return }

        // Step 2: Auth & Battery KV Upload
        let s2Start = Date()
        let snap = monitor.readCurrentBattery()
        let step2: SelfTestStep
        do {
            try await BackendClient.from(prefs).updateDevice(prefs: prefs, battery: snap, etaMinutes: monitor.localEtaMinutes)
            let ms2 = max(1, Int(Date().timeIntervalSince(s2Start) * 1000))
            step2 = SelfTestStep(
                id: "2",
                title: t2,
                detail: String(format: NSLocalizedString("selftest_pass_upload", comment: ""), snap.level, ms2),
                status: .pass
            )
        } catch {
            step2 = SelfTestStep(id: "2", title: t2, detail: error.localizedDescription, status: .fail)
        }
        guard setSelfTestStep(1, step2) else { return }

        // Step 3: Cloud Alert + Poll Round-Trip
        let step3: SelfTestStep
        do {
            let alertRes = try await BackendClient.from(prefs).sendThresholdAlert(
                prefs: prefs,
                battery: snap,
                eventId: "test-\(UUID().uuidString.lowercased())"
            )
            let pollOk = await refreshRoom(silent: true)
            guard paired else { return }
            if !pollOk {
                step3 = SelfTestStep(id: "3", title: t3, detail: lastPollError ?? "Poll failed", status: .fail)
            } else if (alertRes.sent ?? 0) > 0 {
                step3 = SelfTestStep(
                    id: "3",
                    title: t3,
                    detail: String(format: NSLocalizedString("selftest_pass_alert_fcm", comment: ""), alertRes.sent ?? 1),
                    status: .pass
                )
            } else if (alertRes.queuedForPoll ?? 0) > 0 {
                step3 = SelfTestStep(
                    id: "3",
                    title: t3,
                    detail: String(format: NSLocalizedString("selftest_pass_alert_direct", comment: ""), alertRes.queuedForPoll ?? 1),
                    status: .pass
                )
            } else if alertRes.webhookDelivered == true {
                step3 = SelfTestStep(
                    id: "3",
                    title: t3,
                    detail: NSLocalizedString("selftest_pass_alert_webhook", comment: ""),
                    status: .pass
                )
            } else {
                step3 = SelfTestStep(
                    id: "3",
                    title: t3,
                    detail: NSLocalizedString("selftest_warn_alert_no_peers", comment: ""),
                    status: .warn
                )
            }
        } catch {
            step3 = SelfTestStep(id: "3", title: t3, detail: error.localizedDescription, status: .fail)
        }
        guard setSelfTestStep(2, step3) else { return }

        // Step 4: Local Notification Permission & Time-Sensitive Test
        let notifGranted = await NotificationManager.shared.refreshPermissionStatusAsync()
        let step4: SelfTestStep
        if notifGranted {
            NotificationManager.shared.sendLocalTestNotification()
            step4 = SelfTestStep(
                id: "4",
                title: t4,
                detail: NSLocalizedString("selftest_pass_channel", comment: ""),
                status: .pass
            )
        } else {
            step4 = SelfTestStep(
                id: "4",
                title: t4,
                detail: NSLocalizedString("selftest_fail_channel", comment: ""),
                status: .fail
            )
        }
        guard setSelfTestStep(3, step4) else { return }

        DiagnosticTimeline.shared.record(
            category: "TEST",
            level: selfTestSteps.contains(where: { $0.status == .fail }) ? .error : .ok,
            summary: "4-step self-test finished"
        )
    }

    private func setSelfTestStep(_ index: Int, _ step: SelfTestStep) -> Bool {
        guard paired, selfTestSteps.indices.contains(index) else { return false }
        selfTestSteps[index] = step
        return true
    }

    func copyDiagnosticReport() {
        let appVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "3.2.0"
        let buildNumber = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "22"
        let formatter = DateFormatter()
        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
        formatter.locale = Locale(identifier: "en_US_POSIX")

        let events = DiagnosticTimeline.shared.events()
        let safeUploadErr = monitor.lastUploadError.map { DiagnosticTimeline.redactSecrets($0) } ?? "none"
        let safePollErr = lastPollError.map { DiagnosticTimeline.redactSecrets($0) } ?? "none"
        var lines: [String] = [
            "ChargeLink iOS v\(appVersion) (\(buildNumber)) Diagnostics",
            "Device: \(UIDevice.current.model) · iOS \(UIDevice.current.systemVersion)",
            "Mode: \(NotificationManager.shared.firebaseConfigured ? "FCM+Direct" : "Direct-Poll") · Worker v\(lastProtocolVersion) · Webhook=\(webhookConfigured)",
            "Monitor: enabled=\(monitorEnabled) active=\(monitor.isMonitoringActive) paired=\(paired) peers=\(remoteDevices.count)",
            "Perms: notifGranted=\(NotificationManager.shared.authorizationGranted) quietHours=\(quietHoursEnabled) (\(quietStartHour)-\(quietEndHour))",
            "Shortcuts: lastRun=\(lastShortcutRunAtMs > 0 ? formatter.string(from: Date(timeIntervalSince1970: Double(lastShortcutRunAtMs) / 1000.0)) : "never")",
            "LastUpload: \(monitor.battery.level)% err=\(safeUploadErr)",
            "LastPoll: err=\(safePollErr)",
            "--- Event Timeline (\(events.count)) ---",
        ]
        for ev in events {
            let ts = formatter.string(from: Date(timeIntervalSince1970: Double(ev.timestampMs) / 1000.0))
            lines.append("\(ts) [\(ev.level.rawValue)] [\(ev.category)] \(ev.summary)")
        }
        UIPasteboard.general.string = lines.joined(separator: "\n")
        showBanner(NSLocalizedString("msg_diag_copied", comment: ""))
    }

    func clearDiagnosticTimeline() {
        DiagnosticTimeline.shared.clear()
        diagnosticEvents = []
    }

    func clearChargeHistory() {
        monitor.clearChargeHistory()
    }

    func leaveRoom(forceLocalOnError: Bool = false) async -> String? {
        busy = true
        defer { busy = false }
        do {
            try await BackendClient.from(prefs).leaveRoom(prefs: prefs)
            clearLocalPairing(notice: NSLocalizedString("msg_unpaired", comment: ""))
            return nil
        } catch let err as BackendError {
            if forceLocalOnError || err.httpStatus == 404 || err.httpStatus == 401 || !isServerConfigured {
                clearLocalPairing(notice: NSLocalizedString("msg_unpaired", comment: ""))
                return nil
            }
            return err.localizedDescription
        } catch {
            if forceLocalOnError {
                clearLocalPairing(notice: NSLocalizedString("msg_unpaired", comment: ""))
                return nil
            }
            return error.localizedDescription
        }
    }

    func removePeer(_ device: RemoteDevice) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            try await BackendClient.from(prefs).removeDevice(prefs: prefs, targetDeviceId: device.id)
            remoteDevices.removeAll { $0.id == device.id }
            showBanner(String(format: NSLocalizedString("msg_peer_removed", comment: ""), device.name))
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
    }

    func clearLocalPairing(notice: String) {
        prefs.endChargingSession()
        prefs.leaveRoom()
        monitor.stop()
        NotificationManager.shared.clearAlertState()
        paired = false
        roomCode = ""
        pairingExpiresAt = 0
        pairLocked = false
        activeInvite = nil
        remoteDevices = []
        mutedBannerCycles.removeAll()
        selfTestSteps = []
        showBanner(notice)
    }
}
