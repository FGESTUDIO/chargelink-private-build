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

        self.monitorCancellable = resolvedMonitor.objectWillChange.sink { [weak self] _ in
            self?.objectWillChange.send()
        }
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
        if changed && paired {
            clearLocalPairing(notice: NSLocalizedString("msg_server_changed_unpaired", comment: ""))
        } else {
            showBanner(NSLocalizedString("msg_server_saved", comment: ""))
        }
    }

    /// Applies a scanned `chargelink://setup?...` QR code (or fallback URL / 8-char code).
    /// Returns true if a pairing flow was initiated so the caller can switch to the Devices tab.
    @discardableResult
    func applyScannedQR(_ raw: String) async -> Bool {
        switch SetupQrCodec.decode(raw) {
        case .invalid(let err):
            let key = (err == .unsafeServerUrl) ? "msg_qr_unsafe_url" : "msg_qr_invalid"
            showBanner(NSLocalizedString(key, comment: ""), error: true)
            return false

        case .valid(let payload):
            var urlChanged = false
            if let newUrl = payload.backendUrl {
                let newKey = payload.accessKey ?? (newUrl != backendUrl ? "" : serverAccessKey)
                urlChanged = newUrl != backendUrl
                backendUrl = newUrl
                serverAccessKey = newKey
                prefs.backendUrl = newUrl
                prefs.serverAccessKey = newKey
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
                    try? await BackendClient.from(prefs).updateDevice(
                        prefs: prefs,
                        battery: BatterySnapshot(level: monitor.battery.level, charging: false, isFull: false),
                        stoppedSessions: stopped
                    )
                    prefs.acknowledgeStops(stopped)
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
            let shownTest = await NotificationManager.shared.reconcile(roomStatus: status)
            if shownTest {
                showBanner(NSLocalizedString("msg_test_alert_received", comment: ""))
            }
            return true
        } catch let err as BackendError where err.httpStatus == 401 && err.errorCode == "UNAUTHORIZED" {
            if paired, prefs.roomCode == currentRoom {
                clearLocalPairing(notice: err.localizedDescription)
            }
            return false
        } catch {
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
            } else {
                showBanner(NSLocalizedString("msg_test_no_targets", comment: ""), error: true)
            }
        } catch {
            showBanner(error.localizedDescription, error: true)
        }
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
        showBanner(notice)
    }
}
