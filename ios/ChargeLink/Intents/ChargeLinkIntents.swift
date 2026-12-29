import AppIntents
import Foundation
import UIKit

/// Native iOS App Intent for Apple Shortcuts Personal Automations.
/// Users can create two 1-tap Personal Automations in Apple's Shortcuts app:
/// 1) When Battery Level rises above [target%] -> Run "Sync ChargeLink Battery"
/// 2) When Charger is Disconnected -> Run "Notify ChargeLink Unplugged"
/// This enables 100% reliable, zero-battery-drain lock-screen alerts from iOS to Android/iOS!
struct SyncChargeLinkBatteryIntent: AppIntent {
    static let title: LocalizedStringResource = "Sync ChargeLink Battery"
    static let description = IntentDescription(
        "Reads your iPhone/iPad battery level and alerts paired devices if your target threshold is reached."
    )
    static let openAppWhenRun: Bool = false

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let prefs = AppPreferences.shared
        prefs.seedSystemDefaultsIfNeeded()
        guard prefs.isBackendConfigured, prefs.isPaired else {
            return .result(dialog: "ChargeLink is not paired yet.")
        }
        guard prefs.monitorEnabled else {
            return .result(dialog: "ChargeLink monitoring is currently paused.")
        }

        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        let rawLevel = device.batteryLevel
        guard rawLevel >= 0 else {
            return .result(dialog: "Battery level is temporarily unavailable.")
        }
        let level = min(max(Int((rawLevel * 100).rounded()), 0), 100)
        let charging = device.batteryState == .charging || device.batteryState == .full
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        prefs.lastShortcutRunAtMs = nowMs
        ChargeHistoryStore.shared.onBatterySample(
            level: level,
            charging: charging,
            targetThreshold: prefs.threshold,
            nowMs: nowMs
        )

        let sessionId: String?
        let event: String
        if charging {
            let active = prefs.chargeSessionId ?? UUID().uuidString.lowercased()
            prefs.chargeSessionId = active
            sessionId = active
            event = level >= prefs.threshold ? "threshold" : "status"
        } else {
            sessionId = prefs.endChargingSession()
            event = "disconnected"
        }

        let res = try await BackendClient.from(prefs).reportShortcutBattery(
            prefs: prefs,
            batteryLevel: level,
            charging: charging,
            event: event,
            sessionId: sessionId
        )
        if !charging, let stopped = sessionId {
            prefs.acknowledgeStops([stopped])
        }
        DiagnosticTimeline.shared.record(
            category: "SHORTCUT",
            level: .ok,
            summary: "Sync \(level)% (\(res.action ?? event))",
            nowMs: nowMs
        )
        if res.action == "alerted" {
            return .result(dialog: "Alerted paired devices at \(level)%.")
        } else if res.action == "stopped" {
            return .result(dialog: "Notified paired devices that charging stopped.")
        } else {
            return .result(dialog: "Synced battery level (\(level)%).")
        }
    }
}

struct NotifyChargeLinkUnpluggedIntent: AppIntent {
    static let title: LocalizedStringResource = "Notify ChargeLink Unplugged"
    static let description = IntentDescription(
        "Immediately cancels active charging alerts on your paired Android and Apple devices when power is disconnected."
    )
    static let openAppWhenRun: Bool = false

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        let prefs = AppPreferences.shared
        prefs.seedSystemDefaultsIfNeeded()
        guard prefs.isBackendConfigured, prefs.isPaired else {
            return .result(dialog: "ChargeLink is not paired yet.")
        }

        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        let rawLevel = device.batteryLevel
        let level = rawLevel >= 0 ? min(max(Int((rawLevel * 100).rounded()), 0), 100) : 0
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        prefs.lastShortcutRunAtMs = nowMs
        ChargeHistoryStore.shared.onBatterySample(
            level: level,
            charging: false,
            targetThreshold: prefs.threshold,
            nowMs: nowMs
        )
        let stoppedSession = prefs.endChargingSession()

        _ = try await BackendClient.from(prefs).reportShortcutBattery(
            prefs: prefs,
            batteryLevel: level,
            charging: false,
            event: "disconnected",
            sessionId: stoppedSession
        )
        if let stoppedSession {
            prefs.acknowledgeStops([stoppedSession])
        }
        DiagnosticTimeline.shared.record(
            category: "SHORTCUT",
            level: .ok,
            summary: "Unplug stop notified (\(level)%)",
            nowMs: nowMs
        )
        return .result(dialog: "Charging alerts stopped on paired devices.")
    }
}

struct ChargeLinkShortcutsProvider: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: SyncChargeLinkBatteryIntent(),
            phrases: [
                "Sync battery in \(.applicationName)",
                "Check charge target in \(.applicationName)",
            ],
            shortTitle: "Sync Battery",
            systemImageName: "bolt.batteryblock.fill"
        )
        AppShortcut(
            intent: NotifyChargeLinkUnpluggedIntent(),
            phrases: [
                "Stop charging alert in \(.applicationName)",
            ],
            shortTitle: "Notify Unplugged",
            systemImageName: "bolt.slash.fill"
        )
    }
}
