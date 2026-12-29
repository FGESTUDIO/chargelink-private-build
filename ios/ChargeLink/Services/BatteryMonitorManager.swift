import Foundation
import UIKit
import Combine

@MainActor
final class BatteryMonitorManager: ObservableObject {
    @Published private(set) var battery: BatterySnapshot = BatterySnapshot(level: 0, charging: false, isFull: false)
    @Published private(set) var isMonitoringActive: Bool = false
    @Published private(set) var localEtaMinutes: Int? = nil
    @Published private(set) var chargeCurvePoints: [ChargeCurvePoint] = []
    @Published private(set) var chargeHistory: [ChargeHistoryEntry] = []
    @Published private(set) var chargeHistoryStats: ChargeHistoryStats = ChargeHistoryStats(
        totalSessions: 0,
        safeStopStreak: 0,
        avgDurationMinutes: 0
    )
    @Published private(set) var lastUploadAtMs: Int64 = 0
    @Published private(set) var lastUploadError: String? = nil

    private let prefs: AppPreferences
    private let historyStore: ChargeHistoryStore
    private let timeline: DiagnosticTimeline
    private let velocityTracker = ChargeVelocityTracker()
    private let curveBuffer = ChargeCurveBuffer()
    private var lastReportedLevel: Int?
    private var lastReportedCharging: Bool?
    private var lastReportAtMs: Int64 = 0
    private var disconnectedGuardUntil: Date = .distantPast
    private var postGuardTask: Task<Void, Never>?
    private var reminderTask: Task<Void, Never>?
    private var syncTask: Task<Void, Never>?
    private var observers: [NSObjectProtocol] = []

    init(
        prefs: AppPreferences = .shared,
        historyStore: ChargeHistoryStore = .shared,
        timeline: DiagnosticTimeline = .shared
    ) {
        self.prefs = prefs
        self.historyStore = historyStore
        self.timeline = timeline
        UIDevice.current.isBatteryMonitoringEnabled = true
        self.battery = readCurrentBattery()
        refreshHistoryState()
    }

    func refreshHistoryState() {
        chargeHistory = historyStore.recentEntries()
        chargeHistoryStats = historyStore.stats()
    }

    func clearChargeHistory() {
        historyStore.clear()
        refreshHistoryState()
    }

    func start() {
        guard !isMonitoringActive else {
            evaluateCurrentBattery(forceSync: false)
            return
        }
        UIDevice.current.isBatteryMonitoringEnabled = true
        isMonitoringActive = true

        let center = NotificationCenter.default
        let levelObs = center.addObserver(
            forName: UIDevice.batteryLevelDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.evaluateCurrentBattery(forceSync: false) }
        }
        let stateObs = center.addObserver(
            forName: UIDevice.batteryStateDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.evaluateCurrentBattery(forceSync: true) }
        }
        observers = [levelObs, stateObs]
        evaluateCurrentBattery(forceSync: true)
    }

    func stop() {
        observers.forEach { NotificationCenter.default.removeObserver($0) }
        observers.removeAll()
        postGuardTask?.cancel()
        postGuardTask = nil
        reminderTask?.cancel()
        reminderTask = nil
        syncTask?.cancel()
        syncTask = nil
        velocityTracker.reset()
        curveBuffer.reset()
        chargeCurvePoints = []
        localEtaMinutes = nil
        isMonitoringActive = false
    }

    func readCurrentBattery() -> BatterySnapshot {
        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        let rawLevel = device.batteryLevel
        // Guard unknown sensor reading (<0, e.g. Simulator or pre-init) so we never publish a phantom 0%.
        let pct = rawLevel >= 0 ? Int((rawLevel * 100).rounded()) : battery.level
        let state = device.batteryState
        let isFull = state == .full
        let charging = state == .charging || state == .full
        return BatterySnapshot(
            level: min(max(pct, 0), 100),
            charging: charging,
            isFull: isFull
        )
    }

    func refreshReminderSchedule() {
        reminderTask?.cancel()
        reminderTask = nil
        evaluateCurrentBattery(forceSync: true)
    }

    func evaluateCurrentBattery(forceSync: Bool) {
        let previous = battery
        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        let sensorUnknown = device.batteryLevel < 0
        let raw = readCurrentBattery()
        let now = Date()

        if previous.charging && !raw.charging {
            disconnectedGuardUntil = now.addingTimeInterval(2.5)
        }

        let inDisconnectGuard = now < disconnectedGuardUntil
        if inDisconnectGuard && raw.charging {
            // If user unplugged and rapidly replugged within 2.5s, schedule a re-check once guard expires.
            postGuardTask?.cancel()
            postGuardTask = Task { [weak self] in
                try? await Task.sleep(for: .milliseconds(2600))
                guard !Task.isCancelled else { return }
                self?.evaluateCurrentBattery(forceSync: true)
            }
        } else if !inDisconnectGuard {
            postGuardTask?.cancel()
            postGuardTask = nil
        }

        let guarded = inDisconnectGuard
            ? BatterySnapshot(level: raw.level, charging: false, isFull: false)
            : raw

        battery = guarded
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        if !sensorUnknown {
            let effectiveCharging = guarded.charging && prefs.monitorEnabled
            localEtaMinutes = velocityTracker.record(
                level: guarded.level,
                charging: effectiveCharging,
                targetThreshold: prefs.threshold,
                nowMs: nowMs
            )
            chargeCurvePoints = curveBuffer.record(
                level: guarded.level,
                charging: effectiveCharging,
                nowMs: nowMs
            )
            if historyStore.onBatterySample(
                level: guarded.level,
                charging: effectiveCharging,
                targetThreshold: prefs.threshold,
                nowMs: nowMs
            ) != nil {
                refreshHistoryState()
            }
        }

        guard prefs.monitorEnabled, prefs.isPaired, prefs.isBackendConfigured else {
            reminderTask?.cancel()
            reminderTask = nil
            return
        }

        // Skip uploading while iOS battery sensor reports unknown (-1.0) unless we are flushing an unplug stop.
        if sensorUnknown && prefs.pendingStoppedSessions.isEmpty {
            return
        }

        if guarded.charging {
            if prefs.chargeSessionId == nil {
                prefs.chargeSessionId = UUID().uuidString.lowercased()
            }
        } else {
            reminderTask?.cancel()
            reminderTask = nil
            if prefs.chargeSessionId != nil {
                prefs.endChargingSession()
            }
        }

        let shouldSync = BatteryReportPolicy.shouldReport(
            currentLevel: guarded.level,
            currentCharging: guarded.charging,
            threshold: prefs.threshold,
            lastReportedLevel: lastReportedLevel,
            lastReportedCharging: lastReportedCharging,
            lastReportAtMs: lastReportAtMs,
            nowMs: nowMs,
            hasPendingStops: !prefs.pendingStoppedSessions.isEmpty,
            forceSync: forceSync || (previous.charging && !guarded.charging)
        )

        if shouldSync {
            triggerStatusSync(snapshot: guarded)
        }
        updateReminderLoop(snapshot: guarded, newlyConnected: !previous.charging && guarded.charging)
    }

    private func triggerStatusSync(snapshot: BatterySnapshot) {
        syncTask?.cancel()
        syncTask = Task { [weak self] in
            guard let self else { return }
            let stopped = self.prefs.pendingStoppedSessions
            do {
                try await BackendClient.from(self.prefs).updateDevice(
                    prefs: self.prefs,
                    battery: snapshot,
                    stoppedSessions: stopped,
                    etaMinutes: self.localEtaMinutes
                )
                let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
                guard !Task.isCancelled else { return }
                self.lastReportAtMs = nowMs
                self.lastUploadAtMs = nowMs
                self.lastUploadError = nil
                self.lastReportedLevel = snapshot.level
                self.lastReportedCharging = snapshot.charging
                self.prefs.acknowledgeStops(stopped)
                self.timeline.record(
                    category: "UPLOAD",
                    level: .ok,
                    summary: "\(snapshot.level)% chg=\(snapshot.charging)"
                )
            } catch is CancellationError {
                return
            } catch {
                guard !Task.isCancelled else { return }
                self.lastUploadError = error.localizedDescription
                self.timeline.record(
                    category: "UPLOAD",
                    level: .warn,
                    summary: error.localizedDescription
                )
            }
        }
    }

    private func updateReminderLoop(snapshot: BatterySnapshot, newlyConnected: Bool) {
        guard snapshot.charging,
              snapshot.level >= prefs.threshold,
              prefs.monitorEnabled,
              prefs.isPaired,
              prefs.isBackendConfigured,
              let session = prefs.chargeSessionId else {
            reminderTask?.cancel()
            reminderTask = nil
            return
        }
        if reminderTask != nil { return }

        reminderTask = Task { [weak self] in
            if newlyConnected {
                // 4-second stability debounce against wall-switch / GaN charger capacitor flickers
                try? await Task.sleep(for: .seconds(4))
            }
            var consecutiveFailures = 0
            while !Task.isCancelled {
                guard let self else { return }
                let current = self.readCurrentBattery()
                guard current.charging,
                      current.level >= self.prefs.threshold,
                      self.prefs.monitorEnabled,
                      self.prefs.isPaired,
                      self.prefs.chargeSessionId == session else {
                    self.reminderTask = nil
                    return
                }
                let eventId = "\(session):\(Int64(Date().timeIntervalSince1970 * 1000))"
                let normalDelaySec = max(1, self.prefs.reminderIntervalMinutes) * 60
                do {
                    let res = try await BackendClient.from(self.prefs).sendThresholdAlert(
                        prefs: self.prefs,
                        battery: current,
                        eventId: eventId
                    )
                    guard !Task.isCancelled else { return }
                    consecutiveFailures = 0
                    self.timeline.record(
                        category: "ALERT",
                        level: .ok,
                        summary: "Sent \(current.level)% fcm=\(res.sent ?? 0) direct=\(res.queuedForPoll ?? 0) wh=\(res.webhookDelivered == true)"
                    )
                    try? await Task.sleep(for: .seconds(normalDelaySec))
                } catch is CancellationError {
                    return
                } catch {
                    guard !Task.isCancelled else { return }
                    consecutiveFailures += 1
                    self.timeline.record(
                        category: "ALERT",
                        level: .warn,
                        summary: "Retry #\(consecutiveFailures): \(error.localizedDescription)"
                    )
                    let backoffSec = min(normalDelaySec, 15 * (1 << min(consecutiveFailures - 1, 2)))
                    try? await Task.sleep(for: .seconds(backoffSec))
                }
            }
        }
    }
}
