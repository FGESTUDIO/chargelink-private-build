import Combine
import Foundation
import UIKit
import UserNotifications
#if canImport(FirebaseCore)
import FirebaseCore
#endif
#if canImport(FirebaseMessaging)
import FirebaseMessaging
#endif

@MainActor
final class NotificationManager: NSObject, ObservableObject {
    static let shared = NotificationManager()

    @Published private(set) var authorizationGranted: Bool = false
    @Published private(set) var firebaseConfigured: Bool = false

    private let prefs: AppPreferences = .shared
    private let stateDefaults = UserDefaults.standard
    private var snoozedUntil: [String: Date] = [:]
    private var mutedSessions: Set<String> = []
    private var alertStates: [String: AlertDeliveryState] = [:]

    override init() {
        super.init()
        loadSilenceState()
    }

    func configure() {
        prefs.seedSystemDefaultsIfNeeded()
        UNUserNotificationCenter.current().delegate = self
        registerCategories()
        refreshPermissionStatus()

        #if canImport(FirebaseCore)
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            if FirebaseApp.app() == nil {
                FirebaseApp.configure()
            }
            firebaseConfigured = true
            #if canImport(FirebaseMessaging)
            Messaging.messaging().delegate = self
            #endif
        } else {
            firebaseConfigured = false
        }
        #else
        firebaseConfigured = false
        #endif
    }

    func requestPermission() {
        UNUserNotificationCenter.current().requestAuthorization(
            options: [.alert, .sound, .badge]
        ) { [weak self] granted, _ in
            Task { @MainActor in
                self?.authorizationGranted = granted
                if granted {
                    UIApplication.shared.registerForRemoteNotifications()
                }
            }
        }
    }

    func refreshPermissionStatus() {
        UNUserNotificationCenter.current().getNotificationSettings { [weak self] settings in
            let allowed = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
            Task { @MainActor in
                self?.authorizationGranted = allowed
                if allowed {
                    UIApplication.shared.registerForRemoteNotifications()
                }
            }
        }
    }

    func refreshPermissionStatusAsync() async -> Bool {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        let allowed = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        authorizationGranted = allowed
        if allowed {
            UIApplication.shared.registerForRemoteNotifications()
        }
        return allowed
    }

    func registerCurrentPushTokenIfPossible() {
        guard prefs.isPaired, prefs.isBackendConfigured else { return }
        #if canImport(FirebaseMessaging)
        guard firebaseConfigured else { return }
        Messaging.messaging().token { [weak self] token, _ in
            guard let self, let token, !token.isEmpty else { return }
            Task { @MainActor in
                self.prefs.fcmToken = token
                try? await BackendClient.from(self.prefs).registerPushToken(prefs: self.prefs, fcmToken: token)
            }
        }
        #endif
    }

    func sendLocalTestNotification() {
        let content = UNMutableNotificationContent()
        content.title = NSLocalizedString("local_test_notif_title", comment: "")
        content.body = NSLocalizedString("local_test_notif_body", comment: "")
        content.sound = .default
        content.interruptionLevel = .timeSensitive
        let req = UNNotificationRequest(identifier: "chargelink-local-test", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
        DiagnosticTimeline.shared.record(category: "NOTIF", level: .ok, summary: "Local test notification scheduled")
    }

    /// Reconciles Worker v4 `RoomStatus` (`activeAlerts` + live peer states) into local Time-Sensitive
    /// notifications and immediate unplug cancellations — bringing iOS to full Direct-Poll parity with Android.
    @discardableResult
    func reconcile(roomStatus: RoomStatus) async -> Bool {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let serverNow = roomStatus.serverNow ?? 0
        let selfId = prefs.deviceId
        let deviceById = Dictionary(uniqueKeysWithValues: roomStatus.devices.map { ($0.id, $0) })

        var shownInStep1 = Set<String>()
        var shownTestAlert = false

        // 1. Process Worker Direct-Poll activeAlerts (threshold, overheat, test)
        for alert in roomStatus.activeAlerts ?? [] {
            guard alert.sourceDeviceId != selfId else { continue }
            let relativeAgeMs: Int64
            if let createdAt = alert.createdAt, createdAt > 0, serverNow > 0 {
                relativeAgeMs = max(0, serverNow - createdAt)
            } else {
                relativeAgeMs = 0
            }
            var state = alertStates[alert.sourceDeviceId] ?? AlertDeliveryState()
            let kind = alert.resolvedAlertKind

            if kind == "overheat" {
                let decision = AlertDeliveryPolicy.evaluateOverheat(
                    state: &state,
                    sessionId: alert.sessionId,
                    revision: alert.observedAt ?? 0,
                    eventId: alert.eventId,
                    relativeAgeMs: relativeAgeMs
                )
                if decision == .allow {
                    alertStates[alert.sourceDeviceId] = state
                    saveSilenceState()
                    postOverheatLocalNotification(
                        sourceId: alert.sourceDeviceId,
                        sourceName: alert.sourceDeviceName,
                        level: alert.batteryLevel,
                        temperatureC: alert.temperatureC,
                        sessionId: alert.sessionId
                    )
                    DiagnosticTimeline.shared.record(
                        category: "NOTIF",
                        level: .warn,
                        summary: "Overheat alert from \(alert.sourceDeviceName) (\(alert.batteryLevel)%)"
                    )
                }
                continue
            }

            let isTest = alert.isTestAlert
            let maxAgeMs: Int64 = isTest ? 2 * 60_000 : 15 * 60_000
            let peerIntervalMin = deviceById[alert.sourceDeviceId]?.resolvedReminderIntervalMinutes ?? 1
            let minGapMs = max(AlertDeliveryPolicy.minReminderGapMs, Int64(peerIntervalMin) * 60_000 - 5_000)
            let decision = AlertDeliveryPolicy.evaluateThreshold(
                state: &state,
                sessionId: alert.sessionId,
                revision: alert.observedAt ?? 0,
                eventId: alert.eventId,
                sentAt: nowMs - relativeAgeMs,
                now: nowMs,
                test: isTest,
                isFallback: false,
                maxAgeMs: maxAgeMs,
                minReminderGapMs: minGapMs
            )
            if decision == .allow {
                alertStates[alert.sourceDeviceId] = state
                saveSilenceState()
                if isTest {
                    shownTestAlert = true
                    postTestLocalNotification(sourceId: alert.sourceDeviceId, sourceName: alert.sourceDeviceName)
                    DiagnosticTimeline.shared.record(
                        category: "NOTIF",
                        level: .ok,
                        summary: "Test alert received from \(alert.sourceDeviceName)"
                    )
                } else {
                    shownInStep1.insert(alert.sourceDeviceId)
                    postThresholdLocalNotification(
                        sourceId: alert.sourceDeviceId,
                        sourceName: alert.sourceDeviceName,
                        level: alert.batteryLevel,
                        threshold: alert.threshold,
                        sessionId: alert.sessionId
                    )
                    DiagnosticTimeline.shared.record(
                        category: "NOTIF",
                        level: .ok,
                        summary: "Threshold alert from \(alert.sourceDeviceName) (\(alert.batteryLevel)%)"
                    )
                }
            }
        }

        // 2. Reconcile charging peers: remove notifications on unplug, or fire repeat fallback reminders.
        for device in roomStatus.devices where device.id != selfId {
            if !device.charging {
                var state = alertStates[device.id] ?? AlertDeliveryState()
                let shouldCancel = AlertDeliveryPolicy.stopped(
                    state: &state,
                    sessionId: device.sessionId,
                    revision: device.observedAt ?? 0,
                    now: nowMs
                )
                alertStates[device.id] = state
                if shouldCancel {
                    snoozedUntil.removeValue(forKey: device.id)
                    saveSilenceState()
                    await removeDeliveredNotifications(for: device.id)
                }
            } else if device.batteryLevel >= device.threshold {
                guard !shownInStep1.contains(device.id) else { continue }
                let statusAgeMs: Int64 = (serverNow > 0 && device.lastSeen > 0) ? max(0, serverNow - device.lastSeen) : 0
                guard statusAgeMs <= 15 * 60_000 else { continue }
                let intervalMs = Int64(device.resolvedReminderIntervalMinutes) * 60_000
                let bucket = nowMs / intervalMs
                let minGapMs = max(AlertDeliveryPolicy.minReminderGapMs, intervalMs - 5_000)
                var state = alertStates[device.id] ?? AlertDeliveryState()
                let decision = AlertDeliveryPolicy.evaluateThreshold(
                    state: &state,
                    sessionId: device.sessionId,
                    revision: device.observedAt ?? 0,
                    eventId: "fallback:\(device.sessionId ?? String(device.observedAt ?? 0)):\(bucket)",
                    sentAt: nowMs,
                    now: nowMs,
                    test: false,
                    isFallback: true,
                    minReminderGapMs: minGapMs
                )
                if decision == .allow {
                    alertStates[device.id] = state
                    saveSilenceState()
                    postThresholdLocalNotification(
                        sourceId: device.id,
                        sourceName: device.name,
                        level: device.batteryLevel,
                        threshold: device.threshold,
                        sessionId: device.sessionId
                    )
                }
            }
        }
        return shownTestAlert
    }

    func clearAlertState() {
        snoozedUntil.removeAll()
        mutedSessions.removeAll()
        alertStates.removeAll()
        saveSilenceState()
        UNUserNotificationCenter.current().removeAllDeliveredNotifications()
    }

    func mutePeerCycle(sourceId: String, sessionId: String?) async {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        if let sessionId, !sessionId.isEmpty {
            mutedSessions.insert(sessionId)
        } else {
            snoozedUntil[sourceId] = Date().addingTimeInterval(60 * 60)
        }
        var state = alertStates[sourceId] ?? AlertDeliveryState()
        AlertDeliveryPolicy.muteSession(state: &state, sessionId: sessionId, fallbackUntilMs: nowMs + 60 * 60_000)
        alertStates[sourceId] = state
        saveSilenceState()
        await removeDeliveredNotifications(for: sourceId)
    }

    func handleRemoteNotification(_ userInfo: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        guard let type = userInfo["type"] as? String else { return .noData }
        let sourceId = userInfo["sourceDeviceId"] as? String ?? ""
        if sourceId == prefs.deviceId { return .noData }
        if let room = userInfo["roomCode"] as? String, !room.isEmpty, room != prefs.roomCode {
            return .noData
        }

        switch type {
        case "charge_stopped":
            if !sourceId.isEmpty {
                let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                let rev = Int64(userInfo["observedAt"] as? String ?? "") ?? 0
                let sess = userInfo["sessionId"] as? String
                var state = alertStates[sourceId] ?? AlertDeliveryState()
                let shouldCancel = AlertDeliveryPolicy.stopped(state: &state, sessionId: sess, revision: rev, now: nowMs)
                alertStates[sourceId] = state
                if shouldCancel {
                    snoozedUntil.removeValue(forKey: sourceId)
                    saveSilenceState()
                    await removeDeliveredNotifications(for: sourceId)
                } else {
                    saveSilenceState()
                }
                return .newData
            }
            return .noData
        case "status_request":
            guard prefs.isPaired, prefs.isBackendConfigured else { return .noData }
            let device = UIDevice.current
            device.isBatteryMonitoringEnabled = true
            let rawLevel = device.batteryLevel
            guard rawLevel >= 0 else { return .noData }
            let level = Int((rawLevel * 100).rounded())
            let charging = (device.batteryState == .charging || device.batteryState == .full) && prefs.monitorEnabled
            let snap = BatterySnapshot(level: min(max(level, 0), 100), charging: charging, isFull: device.batteryState == .full)
            do {
                try await BackendClient.from(prefs, timeoutSeconds: 4).updateDevice(prefs: prefs, battery: snap)
                return .newData
            } catch {
                return .failed
            }
        default:
            return .noData
        }
    }

    private func postThresholdLocalNotification(
        sourceId: String,
        sourceName: String,
        level: Int,
        threshold: Int,
        sessionId: String?
    ) {
        let inQuietHours = QuietHoursPolicy.isQuietNow(
            enabled: prefs.quietHoursEnabled,
            startHour: prefs.quietStartHour,
            endHour: prefs.quietEndHour
        )
        let content = UNMutableNotificationContent()
        content.title = String(format: NSLocalizedString("alert_threshold_title", comment: ""), sourceName, level)
        content.body = String(format: NSLocalizedString("alert_threshold_body", comment: ""), threshold)
        content.sound = inQuietHours ? nil : .default
        content.categoryIdentifier = "CHARGE_ALERT"
        content.interruptionLevel = inQuietHours ? .active : .timeSensitive
        content.userInfo = [
            "sourceDeviceId": sourceId,
            "sessionId": sessionId ?? "",
            "alertKind": "threshold",
        ]
        let req = UNNotificationRequest(identifier: "chargelink-threshold-\(sourceId)", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
    }

    private func postOverheatLocalNotification(
        sourceId: String,
        sourceName: String,
        level: Int,
        temperatureC: Double?,
        sessionId: String?
    ) {
        let tempLabel = temperatureC.map { String(format: "%.1f°C", $0) } ?? "42°C+"
        let content = UNMutableNotificationContent()
        content.title = String(format: NSLocalizedString("alert_overheat_title", comment: ""), sourceName, tempLabel)
        content.body = String(format: NSLocalizedString("alert_overheat_body", comment: ""), level)
        content.sound = .default
        content.interruptionLevel = .timeSensitive
        content.userInfo = [
            "sourceDeviceId": sourceId,
            "sessionId": sessionId ?? "",
            "alertKind": "overheat",
        ]
        let req = UNNotificationRequest(identifier: "chargelink-overheat-\(sourceId)", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
    }

    private func postTestLocalNotification(sourceId: String, sourceName: String) {
        let content = UNMutableNotificationContent()
        content.title = String(format: NSLocalizedString("alert_test_title", comment: ""), sourceName)
        content.body = NSLocalizedString("alert_test_body", comment: "")
        content.sound = .default
        content.interruptionLevel = .timeSensitive
        let req = UNNotificationRequest(identifier: "chargelink-test-\(sourceId)", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
    }

    private func removeDeliveredNotifications(for sourceId: String) async {
        let delivered = await UNUserNotificationCenter.current().deliveredNotifications()
        let matchingIds = delivered
            .filter { ($0.request.content.userInfo["sourceDeviceId"] as? String) == sourceId }
            .map { $0.request.identifier }
        if !matchingIds.isEmpty {
            UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: matchingIds)
        }
    }

    private func registerCategories() {
        let snooze = UNNotificationAction(
            identifier: ActionId.snooze10m,
            title: NSLocalizedString("alert_action_snooze_10m", comment: ""),
            options: []
        )
        let mute = UNNotificationAction(
            identifier: ActionId.muteCycle,
            title: NSLocalizedString("alert_action_mute_cycle", comment: ""),
            options: []
        )
        let category = UNNotificationCategory(
            identifier: "CHARGE_ALERT",
            actions: [snooze, mute],
            intentIdentifiers: [],
            options: []
        )
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }

    private func loadSilenceState() {
        if let rawSnooze = stateDefaults.dictionary(forKey: "cl_ios_snoozed_until") as? [String: Double] {
            let now = Date()
            snoozedUntil = rawSnooze.compactMapValues { ts in
                let d = Date(timeIntervalSince1970: ts)
                return d > now ? d : nil
            }
        }
        if let rawMuted = stateDefaults.stringArray(forKey: "cl_ios_muted_sessions") {
            mutedSessions = Set(rawMuted.suffix(12))
        }
        if let data = stateDefaults.data(forKey: "cl_ios_alert_delivery_v1"),
           let decoded = try? JSONDecoder().decode([String: AlertDeliveryState].self, from: data) {
            alertStates = decoded
        }
    }

    private func saveSilenceState() {
        let dict = snoozedUntil.mapValues { $0.timeIntervalSince1970 }
        stateDefaults.set(dict, forKey: "cl_ios_snoozed_until")
        stateDefaults.set(Array(mutedSessions.suffix(12)), forKey: "cl_ios_muted_sessions")
        if let encoded = try? JSONEncoder().encode(alertStates) {
            stateDefaults.set(encoded, forKey: "cl_ios_alert_delivery_v1")
        }
    }

    private enum ActionId {
        static let snooze10m = "CHARGELINK_SNOOZE_10M"
        static let muteCycle = "CHARGELINK_MUTE_CYCLE"
    }
}

extension NotificationManager: UNUserNotificationCenterDelegate {
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        let userInfo = notification.request.content.userInfo
        let alertKind = userInfo["alertKind"] as? String ?? (userInfo["type"] as? String ?? "")
        let isLocalTest = notification.request.identifier == "chargelink-local-test"
        let isTest = isLocalTest || alertKind == "test" || (userInfo["testAlert"] as? String) == "true" || (userInfo["testAlert"] as? Bool) == true
        if alertKind == "overheat" || alertKind == "charge_overheat" || isTest {
            return [.banner, .sound, .list]
        }
        let sourceId = userInfo["sourceDeviceId"] as? String ?? ""
        let sessionId = userInfo["sessionId"] as? String ?? ""

        let (shouldSuppress, inQuietHours) = await MainActor.run { () -> (Bool, Bool) in
            let suppressed: Bool
            if !sessionId.isEmpty, mutedSessions.contains(sessionId) {
                suppressed = true
            } else if let until = snoozedUntil[sourceId], until > Date() {
                suppressed = true
            } else {
                suppressed = false
            }
            let quiet = QuietHoursPolicy.isQuietNow(
                enabled: prefs.quietHoursEnabled,
                startHour: prefs.quietStartHour,
                endHour: prefs.quietEndHour
            )
            return (suppressed, quiet)
        }
        if shouldSuppress { return [] }
        return inQuietHours ? [.banner, .list] : [.banner, .sound, .list]
    }

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        let userInfo = response.notification.request.content.userInfo
        let sourceId = userInfo["sourceDeviceId"] as? String ?? ""
        let sessionId = userInfo["sessionId"] as? String ?? ""
        let actionId = response.actionIdentifier

        await MainActor.run {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            if actionId == ActionId.snooze10m, !sourceId.isEmpty {
                snoozedUntil[sourceId] = Date().addingTimeInterval(10 * 60)
                var state = alertStates[sourceId] ?? AlertDeliveryState()
                AlertDeliveryPolicy.snooze(state: &state, untilMs: nowMs + 10 * 60_000)
                alertStates[sourceId] = state
                saveSilenceState()
            } else if actionId == ActionId.muteCycle, !sessionId.isEmpty {
                mutedSessions.insert(sessionId)
                if !sourceId.isEmpty {
                    var state = alertStates[sourceId] ?? AlertDeliveryState()
                    AlertDeliveryPolicy.muteSession(state: &state, sessionId: sessionId, fallbackUntilMs: nowMs + 60 * 60_000)
                    alertStates[sourceId] = state
                }
                saveSilenceState()
            }
        }
    }
}

#if canImport(FirebaseMessaging)
extension NotificationManager: MessagingDelegate {
    nonisolated func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let token = fcmToken, !token.isEmpty else { return }
        Task { @MainActor in
            self.prefs.fcmToken = token
            if self.prefs.isPaired && self.prefs.isBackendConfigured {
                try? await BackendClient.from(self.prefs).registerPushToken(prefs: self.prefs, fcmToken: token)
            }
        }
    }
}
#endif
