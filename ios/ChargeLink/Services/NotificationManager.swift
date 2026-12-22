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
        let req = UNNotificationRequest(identifier: "chargelink-local-test", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(req)
    }

    func handleRemoteNotification(_ userInfo: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        guard let type = userInfo["type"] as? String else { return .noData }
        let sourceId = userInfo["sourceDeviceId"] as? String ?? ""
        if sourceId == prefs.deviceId { return .noData }

        switch type {
        case "charge_stopped":
            if !sourceId.isEmpty {
                let delivered = await UNUserNotificationCenter.current().deliveredNotifications()
                let matchingIds = delivered
                    .filter { ($0.request.content.userInfo["sourceDeviceId"] as? String) == sourceId }
                    .map { $0.request.identifier }
                if !matchingIds.isEmpty {
                    UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: matchingIds)
                }
                snoozedUntil.removeValue(forKey: sourceId)
                saveSilenceState()
                return .newData
            }
            return .noData
        case "status_request":
            guard prefs.isPaired, prefs.isBackendConfigured else { return .noData }
            let device = UIDevice.current
            device.isBatteryMonitoringEnabled = true
            let rawLevel = device.batteryLevel
            let level = rawLevel >= 0 ? Int((rawLevel * 100).rounded()) : 0
            let charging = device.batteryState == .charging || device.batteryState == .full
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
    }

    private func saveSilenceState() {
        let dict = snoozedUntil.mapValues { $0.timeIntervalSince1970 }
        stateDefaults.set(dict, forKey: "cl_ios_snoozed_until")
        stateDefaults.set(Array(mutedSessions.suffix(12)), forKey: "cl_ios_muted_sessions")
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
        let sourceId = userInfo["sourceDeviceId"] as? String ?? ""
        let sessionId = userInfo["sessionId"] as? String ?? ""

        let shouldSuppress = await MainActor.run { () -> Bool in
            if !sessionId.isEmpty, mutedSessions.contains(sessionId) { return true }
            if let until = snoozedUntil[sourceId], until > Date() { return true }
            return false
        }
        return shouldSuppress ? [] : [.banner, .sound, .list]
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
            if actionId == ActionId.snooze10m, !sourceId.isEmpty {
                snoozedUntil[sourceId] = Date().addingTimeInterval(10 * 60)
                saveSilenceState()
            } else if actionId == ActionId.muteCycle, !sessionId.isEmpty {
                mutedSessions.insert(sessionId)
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
