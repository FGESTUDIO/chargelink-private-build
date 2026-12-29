import SwiftUI
import UIKit

struct HomeTabView: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @ObservedObject var vm: ChargeLinkViewModel
    let palette: GlassPalette
    let animateEntrance: Bool
    @Binding var selectedTab: Int
    @Binding var showServerSetup: Bool
    @Binding var showShortcutsGuide: Bool

    @State private var showRecentSessions: Bool = false

    var body: some View {
        let p = palette
        let reached = vm.monitor.battery.charging && vm.monitor.battery.level >= vm.threshold

        VStack(spacing: 8) {
            EnergyRingHeroView(
                battery: vm.monitor.battery,
                threshold: vm.threshold,
                reminderIntervalMinutes: vm.reminderIntervalMinutes,
                monitoring: vm.monitorEnabled,
                peerCount: vm.remoteDevices.count,
                onTap: { vm.toggleMonitoring(!vm.monitorEnabled) }
            )
            if vm.monitor.battery.charging, !reached, let eta = vm.monitor.localEtaMinutes, eta > 0 {
                LiquidGlassPill(
                    label: String(format: NSLocalizedString("home_eta_pill", comment: ""), eta, vm.threshold),
                    accent: p.accent,
                    systemImage: "clock"
                )
            }
        }
        .staggeredCraft(index: 0, animate: animateEntrance)

        // Live Magic UI AnimatedBeam visualizer bridging This Device -> Paired Peer(s)
        let primaryPeer = vm.remoteDevices.first
        let peerSummary: String = {
            if !vm.paired { return NSLocalizedString("status_unpaired", comment: "") }
            if let first = primaryPeer {
                return vm.remoteDevices.count == 1 ? first.name : "\(first.name) +\(vm.remoteDevices.count - 1)"
            }
            return NSLocalizedString("home_peers_title", comment: "")
        }()
        let peerSymbol: String = {
            switch primaryPeer?.resolvedIcon {
            case "ipad", "tablet": return "ipad"
            case "iphone": return "iphone"
            default: return "ipad.and.iphone"
            }
        }()
        DeviceLinkBeamCard(
            localName: vm.deviceName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ? UIDevice.current.name
                : vm.deviceName,
            localLevel: vm.monitor.battery.level,
            localCharging: vm.monitor.battery.charging,
            localReached: reached,
            paired: vm.paired,
            peerCount: vm.remoteDevices.count,
            peerSummary: peerSummary,
            peerSymbol: peerSymbol,
            onTap: {
                withAnimation(CraftMotion.tactileSpring(reduceMotion: reduceMotion)) {
                    selectedTab = 1
                }
            }
        )
        .staggeredCraft(index: 1, animate: animateEntrance)

        if !vm.isServerConfigured {
            LiquidGlassCard(strong: true) {
                Text(NSLocalizedString("setup_banner_title", comment: ""))
                    .font(.system(size: 16.5, weight: .bold))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("setup_banner_subtitle", comment: ""))
                    .font(.system(size: 13))
                    .foregroundStyle(p.inkSecondary)
                CraftShimmerButton(
                    title: NSLocalizedString("setup_banner_action", comment: ""),
                    systemImage: "server.rack",
                    shimmer: true,
                    action: { showServerSetup = true }
                )
            }
            .staggeredCraft(index: 2, animate: animateEntrance)
        }

        // Alert Threshold & Repeat Interval Card
        LiquidGlassCard {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(NSLocalizedString("home_threshold_title", comment: ""))
                        .font(.system(size: 16.5, weight: .bold))
                        .foregroundStyle(p.ink)
                    Text(NSLocalizedString("home_threshold_subtitle", comment: ""))
                        .font(.system(size: 12.5))
                        .foregroundStyle(p.inkSecondary)
                }
                Spacer()
                Toggle("", isOn: Binding(get: { vm.monitorEnabled }, set: { vm.toggleMonitoring($0) }))
                    .labelsHidden()
                    .tint(p.accent)
                    .accessibilityLabel(NSLocalizedString("home_threshold_title", comment: ""))
            }

            HStack(alignment: .firstTextBaseline) {
                Text("\(vm.threshold)%")
                    .font(.system(size: 34, weight: .heavy, design: .rounded))
                    .monospacedDigit()
                    .contentTransition(.numericText(value: Double(vm.threshold)))
                    .animation(CraftMotion.tactileSpring(reduceMotion: reduceMotion), value: vm.threshold)
                    .foregroundStyle(p.ink)
                Text(vm.monitorEnabled ? NSLocalizedString("home_monitor_on", comment: "") : NSLocalizedString("home_monitor_off", comment: ""))
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(vm.monitorEnabled ? p.accent : p.inkSecondary)
                Spacer()
                LiquidGlassPill(
                    label: String(format: NSLocalizedString("interval_pill", comment: ""), vm.reminderIntervalMinutes),
                    accent: p.inkSecondary,
                    systemImage: "clock"
                )
            }

            let presets = [80, 85, 90, 95, 100]
            if presets.contains(vm.threshold) {
                LiquidSegmentedBar(
                    options: presets.map { ($0, "\($0)%") },
                    selected: vm.threshold,
                    onSelect: { vm.updateThreshold($0) }
                )
            } else {
                HStack(spacing: 7) {
                    ForEach(presets, id: \.self) { preset in
                        Button {
                            vm.updateThreshold(preset)
                        } label: {
                            Text("\(preset)%")
                                .font(.system(size: 12.5, weight: .medium))
                                .monospacedDigit()
                                .foregroundStyle(p.inkSecondary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 8)
                                .background(p.chipFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(p.divider, lineWidth: 0.8))
                        }
                        .buttonStyle(LiquidPressableButtonStyle())
                    }
                }
            }

            Slider(
                value: Binding(
                    get: { Double(vm.threshold) },
                    set: { nextVal in
                        let rounded = Int(nextVal.rounded())
                        if rounded != vm.threshold {
                            vm.threshold = rounded
                            CraftMotion.selection()
                        }
                    }
                ),
                in: 50...100,
                step: 1,
                onEditingChanged: { editing in
                    if !editing { vm.updateThreshold(vm.threshold) }
                }
            )
            .tint(p.accent)

            VStack(alignment: .leading, spacing: 8) {
                Text(NSLocalizedString("home_repeat_label", comment: ""))
                    .font(.system(size: 12.5))
                    .foregroundStyle(p.inkSecondary)
                LiquidSegmentedBar(
                    options: [1, 2, 3, 5].map { m in
                        (m, String(format: NSLocalizedString("interval_short", comment: ""), m))
                    },
                    selected: vm.reminderIntervalMinutes,
                    onSelect: { vm.updateInterval($0) }
                )
            }
        }
        .staggeredCraft(index: 3, animate: animateEntrance)

        // Charging Protection Insights & Live Charging Curve Card
        insightsCard(palette: p)
            .staggeredCraft(index: 4, animate: animateEntrance)

        // iOS Lock-Screen Shortcuts Automation highlight card
        LiquidGlassCard {
            HStack {
                VStack(alignment: .leading, spacing: 3) {
                    Text(NSLocalizedString("ios_shortcuts_title", comment: ""))
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(p.ink)
                    Text(NSLocalizedString("ios_shortcuts_subtitle", comment: ""))
                        .font(.system(size: 12.5))
                        .foregroundStyle(p.inkSecondary)
                }
                Spacer()
                Image(systemName: "sparkles")
                    .font(.system(size: 20))
                    .foregroundStyle(p.accent)
            }
            if vm.lastShortcutRunAtMs > 0 {
                let rel = Date(timeIntervalSince1970: Double(vm.lastShortcutRunAtMs) / 1000.0)
                    .formatted(.relative(presentation: .named, unitsStyle: .abbreviated))
                Label(
                    String(format: NSLocalizedString("shortcuts_last_run_ok", comment: ""), rel),
                    systemImage: "checkmark.circle.fill"
                )
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(p.accent)
            } else {
                Text(NSLocalizedString("shortcuts_last_run_none", comment: ""))
                    .font(.system(size: 12))
                    .foregroundStyle(p.inkSecondary)
            }
            CraftGlassButton(
                title: NSLocalizedString("ios_shortcuts_btn", comment: ""),
                systemImage: "bolt.badge.automatic",
                accent: p.accent,
                borderColor: p.accent.opacity(0.42),
                action: { showShortcutsGuide = true }
            )
        }
        .staggeredCraft(index: 5, animate: animateEntrance)

        // Paired Peers Summary Card
        LiquidGlassCard {
            HStack {
                Text(NSLocalizedString("home_peers_title", comment: ""))
                    .font(.system(size: 16.5, weight: .bold))
                    .foregroundStyle(p.ink)
                Spacer()
                if vm.paired && vm.monitorEnabled {
                    LiquidGlassPill(
                        label: NSLocalizedString("status_paired", comment: ""),
                        accent: p.accent,
                        showDot: true,
                        pulseDot: vm.remoteDevices.contains { $0.charging }
                    )
                }
            }

            if vm.paired && !vm.remoteDevices.isEmpty {
                VStack(spacing: 10) {
                    ForEach(vm.remoteDevices) { device in
                        PeerDeviceRowView(device: device)
                    }
                }
            } else {
                Text(vm.paired ? NSLocalizedString("home_peers_waiting", comment: "") : NSLocalizedString("home_peers_intro", comment: ""))
                    .font(.system(size: 13.5))
                    .foregroundStyle(p.inkSecondary)
            }

            if vm.paired {
                CraftGlassButton(
                    title: NSLocalizedString("home_btn_manage_devices", comment: ""),
                    systemImage: "ipad.and.iphone",
                    action: { selectedTab = 1 }
                )
            } else {
                CraftShimmerButton(
                    title: NSLocalizedString("home_btn_pair_now", comment: ""),
                    systemImage: "ipad.and.iphone",
                    shimmer: true,
                    action: { selectedTab = 1 }
                )
            }
        }
        .staggeredCraft(index: 6, animate: animateEntrance)
    }

    @ViewBuilder
    private func insightsCard(palette p: GlassPalette) -> some View {
        let stats = vm.monitor.chargeHistoryStats
        let history = vm.monitor.chargeHistory
        let curvePoints = vm.monitor.chargeCurvePoints

        LiquidGlassCard {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(NSLocalizedString("history_card_title", comment: ""))
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(p.ink)
                    Text(
                        stats.totalSessions == 0
                            ? NSLocalizedString("history_card_subtitle_empty", comment: "")
                            : String(format: NSLocalizedString("history_card_subtitle", comment: ""), stats.totalSessions)
                    )
                    .font(.system(size: 12))
                    .foregroundStyle(p.inkSecondary)
                }
                Spacer()
                if stats.totalSessions > 0 {
                    Button {
                        CraftMotion.impactLight()
                        vm.clearChargeHistory()
                    } label: {
                        Text(NSLocalizedString("history_btn_clear", comment: ""))
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(p.inkSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(p.chipFill, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }

            if curvePoints.count >= 2 {
                LiveChargingCurveView(
                    points: curvePoints,
                    threshold: vm.threshold,
                    charging: vm.monitor.battery.charging && vm.monitorEnabled
                )
            }

            if stats.totalSessions > 0 {
                HStack(spacing: 8) {
                    insightMetric(
                        value: "\(stats.safeStopStreak)",
                        label: NSLocalizedString("history_stat_streak", comment: ""),
                        accent: p.accent,
                        palette: p
                    )
                    insightMetric(
                        value: String(format: NSLocalizedString("history_stat_unit_min", comment: ""), stats.avgDurationMinutes),
                        label: NSLocalizedString("history_stat_avg", comment: ""),
                        accent: p.ink,
                        palette: p
                    )
                    insightMetric(
                        value: "\(stats.totalSessions)",
                        label: NSLocalizedString("history_stat_sessions", comment: ""),
                        accent: p.ink,
                        palette: p
                    )
                }

                Button {
                    CraftMotion.impactLight()
                    withAnimation(CraftMotion.tactileSpring(reduceMotion: reduceMotion)) {
                        showRecentSessions.toggle()
                    }
                } label: {
                    HStack {
                        Text(
                            showRecentSessions
                                ? NSLocalizedString("history_recent_collapse", comment: "")
                                : String(format: NSLocalizedString("history_recent_expand", comment: ""), min(history.count, 5))
                        )
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(p.accent)
                        Spacer()
                        Image(systemName: showRecentSessions ? "chevron.up" : "chevron.down")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(p.accent)
                    }
                    .padding(.vertical, 4)
                }
                .buttonStyle(.plain)

                if showRecentSessions {
                    VStack(spacing: 8) {
                        ForEach(history.prefix(5)) { entry in
                            HStack(spacing: 8) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("\(entry.startLevel)% → \(entry.endLevel)%")
                                        .font(.system(size: 13, weight: .bold))
                                        .monospacedDigit()
                                        .foregroundStyle(p.ink)
                                    Text(
                                        "\(Date(timeIntervalSince1970: Double(entry.endedAtMs) / 1000.0).formatted(.dateTime.month(.abbreviated).day().hour().minute())) · \(String(format: NSLocalizedString("history_stat_unit_min", comment: ""), entry.durationMinutes))"
                                    )
                                    .font(.system(size: 11))
                                    .foregroundStyle(p.inkSecondary)
                                }
                                Spacer()
                                Text(entry.safeStop ? NSLocalizedString("history_badge_safe", comment: "") : NSLocalizedString("history_badge_over", comment: ""))
                                    .font(.system(size: 10.5, weight: .bold))
                                    .foregroundStyle(entry.safeStop ? p.accent : p.warning)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(entry.safeStop ? p.accentContainer : p.warningSurface, in: Capsule())
                            }
                            .padding(10)
                            .background(p.chipFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func insightMetric(value: String, label: String, accent: Color, palette p: GlassPalette) -> some View {
        VStack(spacing: 3) {
            Text(value)
                .font(.system(size: 17, weight: .heavy, design: .rounded))
                .monospacedDigit()
                .foregroundStyle(accent)
            Text(label)
                .font(.system(size: 10.5, weight: .medium))
                .foregroundStyle(p.inkSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .padding(.horizontal, 6)
        .background(p.chipFill, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 13, style: .continuous).strokeBorder(p.divider, lineWidth: 0.75))
    }
}
