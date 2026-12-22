import SwiftUI
import UIKit
#if canImport(FirebaseMessaging)
import FirebaseMessaging
#endif

@MainActor
final class ChargeLinkAppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        NotificationManager.shared.configure()
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        #if canImport(FirebaseMessaging)
        if NotificationManager.shared.firebaseConfigured {
            Messaging.messaging().apnsToken = deviceToken
        }
        #endif
    }

    func application(
        _ application: UIApplication,
        didReceiveRemoteNotification userInfo: [AnyHashable: Any],
        fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
    ) {
        Task { @MainActor in
            let result = await NotificationManager.shared.handleRemoteNotification(userInfo)
            completionHandler(result)
        }
    }
}

@main
struct ChargeLinkApp: App {
    @UIApplicationDelegateAdaptor(ChargeLinkAppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
