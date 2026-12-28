import SwiftUI
import UIKit

struct ContentView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @StateObject private var vm = ChargeLinkViewModel()
    @ObservedObject private var notifications = NotificationManager.shared

    @State private var selectedTab: Int = 0
    @State private var visitedTabs: Set<Int> = []
    @State private var showServerSetup: Bool = false
    @State private var showShortcutsGuide: Bool = false
    @State private var showLicenseSheet: Bool = false
    @State private var showQRScanner: Bool = false
    @State private var showQRShare: Bool = false
    @State private var joinCode: String = ""
    @State private var confirmUnpair: Bool = false
    @State private var pendingRemovePeer: RemoteDevice? = nil
    @State private var forceUnpairError: String? = nil

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let reached = vm.monitor.battery.charging && vm.monitor.battery.level >= vm.threshold

        ZStack {
            LiquidGlassBackdrop(
                charging: vm.monitor.battery.charging,
                reached: reached
            )

            ScrollView(showsIndicators: false) {
                VStack(spacing: 16) {
                    headerBar(palette: p)

                    // Glowing in-app reached-threshold alert banner for paired peers (mirrors Android)
                    let reachedPeers = vm.remoteDevices.filter { peer in
                        peer.charging && peer.batteryLevel >= peer.threshold &&
                            !vm.mutedBannerCycles.contains(vm.bannerCycleKey(for: peer))
                    }
                    if !reachedPeers.isEmpty {
                        ForEach(reachedPeers) { peer in
                            HStack(spacing: 10) {
                                Image(systemName: "bell.badge.fill")
                                    .font(.system(size: 18, weight: .bold))
                                    .foregroundStyle(p.warning)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(String(format: NSLocalizedString("banner_peer_reached_title", comment: ""), peer.name, peer.batteryLevel))
                                        .font(.system(size: 14, weight: .bold))
                                        .foregroundStyle(p.ink)
                                    Text(String(format: NSLocalizedString("banner_peer_reached_body", comment: ""), peer.threshold))
                                        .font(.system(size: 11.5))
                                        .foregroundStyle(p.inkSecondary)
                                }
                                Spacer(minLength: 6)
                                Button {
                                    CraftMotion.impactLight()
                                    vm.silencePeerBanner(peer)
                                } label: {
                                    Text(NSLocalizedString("banner_btn_mute_cycle", comment: ""))
                                        .font(.system(size: 11.5, weight: .bold))
                                        .foregroundStyle(p.warning)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(p.warningSurface, in: Capsule())
                                        .overlay(Capsule().strokeBorder(p.warning.opacity(0.45), lineWidth: 0.8))
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(14)
                            .background(p.warningSurface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(p.warning.opacity(0.50), lineWidth: 1.0))
                            .magicBorderBeam(cornerRadius: 18, beamColor: p.warning, lineWidth: 1.6, duration: 2.6, active: true)
                        }
                    }

                    let animateEntrance = !visitedTabs.contains(selectedTab)
                    if selectedTab == 0 {
                        homeTab(palette: p, animateEntrance: animateEntrance)
                    } else if selectedTab == 1 {
                        devicesTab(palette: p, animateEntrance: animateEntrance)
                    } else {
                        settingsTab(palette: p, animateEntrance: animateEntrance)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 12)
                .padding(.bottom, 108)
                .frame(maxWidth: 640)
                .frame(maxWidth: .infinity)
            }

            VStack {
                LiquidSonnerToast(
                    notice: vm.activeToast,
                    onDismiss: { vm.dismissToast() }
                )
                Spacer()
                LiquidGlassDock(selectedTab: $selectedTab)
            }
            .zIndex(100)
        }
        .preferredColorScheme(vm.preferredColorScheme)
        .sensoryFeedback(.selection, trigger: vm.threshold)
        .task(id: selectedTab) {
            if !visitedTabs.contains(selectedTab) {
                try? await Task.sleep(for: .milliseconds(520))
                visitedTabs.insert(selectedTab)
            }
        }
        .sheet(isPresented: $showServerSetup) {
            ServerSetupSheet(
                initialUrl: vm.backendUrl,
                initialKey: vm.serverAccessKey,
                onScanQR: {
                    showServerSetup = false
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                        showQRScanner = true
                    }
                }
            ) { url, key in
                vm.saveServer(url: url, accessKey: key)
                showServerSetup = false
            }
        }
        .sheet(isPresented: $showShortcutsGuide) {
            ShortcutsGuideSheet(threshold: vm.threshold)
        }
        .sheet(isPresented: $showLicenseSheet) {
            OpenSourceLicenseSheet()
        }
        .sheet(isPresented: $showQRScanner) {
            QRScannerSheet { scanned in
                Task {
                    let shouldOpenDevices = await vm.applyScannedQR(scanned)
                    if shouldOpenDevices {
                        selectedTab = 1
                    }
                }
            }
        }
        .sheet(isPresented: $showQRShare) {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let validInvite = vm.activeInvite.flatMap { $0.expiresAt > nowMs ? $0 : nil }
            let roomCodeUsable = vm.paired && vm.remoteDevices.isEmpty && !vm.pairLocked &&
                vm.roomCode.count == 8 && (vm.pairingExpiresAt <= 0 || vm.pairingExpiresAt > nowMs)
            let code = validInvite?.inviteCode ?? (roomCodeUsable ? vm.roomCode : nil)
            QRShareSheet(
                backendUrl: vm.backendUrl,
                accessKey: vm.serverAccessKey,
                pairingCode: code,
                paired: vm.paired,
                busy: vm.busy,
                onGenerateInvite: {
                    Task { await vm.generateInvite() }
                }
            )
        }
        .alert(NSLocalizedString("unpair_dialog_title", comment: ""), isPresented: $confirmUnpair) {
            Button(NSLocalizedString("unpair_btn_keep", comment: ""), role: .cancel) {}
            Button(NSLocalizedString("unpair_btn_confirm", comment: ""), role: .destructive) {
                Task {
                    if let err = await vm.leaveRoom(forceLocalOnError: false) {
                        forceUnpairError = err
                    }
                }
            }
        } message: {
            Text(NSLocalizedString("unpair_dialog_body", comment: ""))
        }
        .alert(
            String(format: NSLocalizedString("remove_peer_title", comment: ""), pendingRemovePeer?.name ?? ""),
            isPresented: Binding(get: { pendingRemovePeer != nil }, set: { if !$0 { pendingRemovePeer = nil } })
        ) {
            Button(NSLocalizedString("common_cancel", comment: ""), role: .cancel) { pendingRemovePeer = nil }
            Button(NSLocalizedString("remove_peer_confirm", comment: ""), role: .destructive) {
                if let target = pendingRemovePeer {
                    pendingRemovePeer = nil
                    Task { await vm.removePeer(target) }
                }
            }
        } message: {
            Text(NSLocalizedString("remove_peer_body", comment: ""))
        }
        .alert(
            NSLocalizedString("force_unpair_title", comment: ""),
            isPresented: Binding(get: { forceUnpairError != nil }, set: { if !$0 { forceUnpairError = nil } })
        ) {
            Button(NSLocalizedString("common_cancel", comment: ""), role: .cancel) { forceUnpairError = nil }
            Button(NSLocalizedString("force_unpair_confirm", comment: ""), role: .destructive) {
                forceUnpairError = nil
                Task { _ = await vm.leaveRoom(forceLocalOnError: true) }
            }
        } message: {
            Text(String(format: NSLocalizedString("force_unpair_body", comment: ""), forceUnpairError ?? ""))
        }
        .onAppear {
            notifications.requestPermission()
            if vm.paired && vm.isServerConfigured {
                vm.monitor.start()
                notifications.registerCurrentPushTokenIfPossible()
                Task { await vm.refreshRoom() }
            }
        }
        .onChange(of: scenePhase) { _, newPhase in
            if newPhase == .active {
                notifications.refreshPermissionStatus()
                if vm.paired && vm.isServerConfigured {
                    vm.monitor.evaluateCurrentBattery(forceSync: false)
                    Task { await vm.refreshRoom(silent: true) }
                }
            }
        }
        .task(id: "\(vm.paired):\(vm.isServerConfigured):\(scenePhase == .active)") {
            guard vm.paired, vm.isServerConfigured, scenePhase == .active else { return }
            while !Task.isCancelled {
                let isAnyCharging = vm.monitor.battery.charging || vm.remoteDevices.contains { $0.charging }
                try? await Task.sleep(for: .seconds(isAnyCharging ? 10 : 15))
                guard !Task.isCancelled else { break }
                _ = await vm.refreshRoom(silent: true)
            }
        }
    }

    @ViewBuilder
    private func headerBar(palette p: GlassPalette) -> some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(p.accentContainer)
                    .frame(width: 42, height: 42)
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .strokeBorder(p.accent.opacity(0.42), lineWidth: 0.9)
                    )
                Image(systemName: "bolt.fill")
                    .font(.system(size: 19, weight: .bold))
                    .foregroundStyle(p.accent)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(NSLocalizedString("app_name", comment: ""))
                    .font(.system(size: 22, weight: .heavy, design: .rounded))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("app_tagline", comment: ""))
                    .font(.system(size: 12))
                    .foregroundStyle(p.inkSecondary)
            }
            Spacer()
            LiquidGlassPill(
                label: !vm.isServerConfigured
                    ? NSLocalizedString("status_setup_needed", comment: "")
                    : (vm.paired ? NSLocalizedString("status_paired", comment: "") : NSLocalizedString("status_unpaired", comment: "")),
                accent: !vm.isServerConfigured ? p.warning : (vm.paired ? p.accent : p.inkSecondary),
                showDot: vm.paired || !vm.isServerConfigured,
                pulseDot: false
            )
        }
    }

    @ViewBuilder
    private func homeTab(palette p: GlassPalette, animateEntrance: Bool) -> some View {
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
                            CraftMotion.impactLight()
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
                    set: { vm.threshold = Int($0.rounded()) }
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
            CraftGlassButton(
                title: NSLocalizedString("ios_shortcuts_btn", comment: ""),
                systemImage: "bolt.badge.automatic",
                accent: p.accent,
                borderColor: p.accent.opacity(0.42),
                action: { showShortcutsGuide = true }
            )
        }
        .staggeredCraft(index: 4, animate: animateEntrance)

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
        .staggeredCraft(index: 5, animate: animateEntrance)
    }

    @ViewBuilder
    private func devicesTab(palette p: GlassPalette, animateEntrance: Bool) -> some View {
        if !vm.isServerConfigured {
            LiquidGlassCard(strong: true) {
                Text(NSLocalizedString("devices_need_server_title", comment: ""))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("devices_need_server_desc", comment: ""))
                    .font(.system(size: 13))
                    .foregroundStyle(p.inkSecondary)
                CraftShimmerButton(
                    title: NSLocalizedString("qr_btn_scan", comment: ""),
                    systemImage: "qrcode.viewfinder",
                    shimmer: true,
                    action: { showQRScanner = true }
                )
                CraftGlassButton(
                    title: NSLocalizedString("setup_banner_action", comment: ""),
                    systemImage: "pencil",
                    action: { showServerSetup = true }
                )
            }
            .staggeredCraft(index: 0, animate: animateEntrance)
        } else if !vm.paired {
            LiquidGlassCard(strong: true) {
                Text(NSLocalizedString("pair_title", comment: ""))
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("pair_subtitle", comment: ""))
                    .font(.system(size: 13))
                    .foregroundStyle(p.inkSecondary)

                CraftShimmerButton(
                    title: vm.busy ? NSLocalizedString("common_working", comment: "") : NSLocalizedString("pair_btn_create", comment: ""),
                    systemImage: "plus",
                    enabled: !vm.busy,
                    loading: vm.busy,
                    shimmer: true,
                    action: { Task { await vm.createRoom() } }
                )

                CraftGlassButton(
                    title: NSLocalizedString("qr_btn_scan_pair", comment: ""),
                    systemImage: "qrcode.viewfinder",
                    accent: p.accent,
                    surfaceTint: p.accentContainer,
                    borderColor: p.accent.opacity(0.45),
                    enabled: !vm.busy,
                    action: { showQRScanner = true }
                )

                HStack {
                    TextField(NSLocalizedString("pair_input_placeholder", comment: ""), text: $joinCode)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .font(.system(size: 16, weight: .semibold, design: .monospaced))
                        .foregroundStyle(p.ink)
                        .onChange(of: joinCode) { _, newValue in
                            let allowed = Set("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")
                            joinCode = String(newValue.uppercased().filter { allowed.contains($0) }.prefix(8))
                        }
                    Button {
                        if let text = UIPasteboard.general.string {
                            let allowed = Set("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")
                            joinCode = String(text.uppercased().filter { allowed.contains($0) }.prefix(8))
                            CraftMotion.impactLight()
                        }
                    } label: {
                        Image(systemName: "doc.on.clipboard")
                            .foregroundStyle(p.accent)
                    }
                    .buttonStyle(.plain)
                }
                .padding(14)
                .background(p.chipFill, in: RoundedRectangle(cornerRadius: 15, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 15, style: .continuous).strokeBorder(p.divider, lineWidth: 0.85))

                CraftGlassButton(
                    title: NSLocalizedString("pair_btn_join", comment: ""),
                    systemImage: "link",
                    accent: p.accent,
                    borderColor: p.accent.opacity(0.45),
                    enabled: !vm.busy && joinCode.count == 8,
                    action: {
                        Task {
                            let code = joinCode
                            await vm.joinRoom(code: code)
                            if vm.paired { joinCode = "" }
                        }
                    }
                )
            }
            .staggeredCraft(index: 0, animate: animateEntrance)
        } else {
            let total = vm.remoteDevices.count + 1
            let canAdd = total < vm.maxDevices
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let validInvite = vm.activeInvite.flatMap { $0.expiresAt > nowMs ? $0 : nil }
            let roomCodeUsable = vm.remoteDevices.isEmpty && !vm.pairLocked &&
                vm.roomCode.count == 8 && (vm.pairingExpiresAt <= 0 || vm.pairingExpiresAt > nowMs)
            let visibleCode = validInvite?.inviteCode ?? (roomCodeUsable ? vm.roomCode : nil)

            LiquidGlassCard(strong: true) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(NSLocalizedString("connected_title", comment: ""))
                            .font(.system(size: 18, weight: .bold))
                            .foregroundStyle(p.ink)
                        Text(NSLocalizedString("connected_subtitle", comment: ""))
                            .font(.system(size: 12.5))
                            .foregroundStyle(p.inkSecondary)
                    }
                    Spacer()
                    LiquidGlassPill(
                        label: String(format: NSLocalizedString("connected_device_count", comment: ""), total, vm.maxDevices),
                        accent: p.accent,
                        showDot: true,
                        pulseDot: vm.remoteDevices.contains { $0.charging }
                    )
                }

                if let code = visibleCode {
                    let formatted = code.count == 8 ? "\(code.prefix(4)) \(code.suffix(4))" : code
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(validInvite != nil ? NSLocalizedString("invite_code_short_hint", comment: "") : NSLocalizedString("initial_code_hint", comment: ""))
                                .font(.system(size: 11.5))
                                .foregroundStyle(p.inkSecondary)
                            Text(formatted)
                                .font(.system(size: 24, weight: .heavy, design: .monospaced))
                                .tracking(2.2)
                                .foregroundStyle(p.ink)
                        }
                        Spacer()
                        if canAdd {
                            Button {
                                CraftMotion.impactLight()
                                Task { await vm.generateInvite() }
                            } label: {
                                Image(systemName: "arrow.triangle.2.circlepath")
                                    .font(.system(size: 17, weight: .semibold))
                                    .foregroundStyle(p.accent)
                            }
                            .buttonStyle(.plain)
                            .disabled(vm.busy)
                        }
                        Button {
                            CraftMotion.impactLight()
                            UIPasteboard.general.string = code
                            vm.showBanner(NSLocalizedString("msg_code_copied", comment: ""))
                        } label: {
                            Image(systemName: "doc.on.doc")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(p.accent)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(14)
                    .background(p.accentContainer, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(p.accent.opacity(0.38), lineWidth: 0.9))
                    .magicBorderBeam(cornerRadius: 18, beamColor: p.accent, lineWidth: 1.5, duration: 3.6, active: true)
                }

                if visibleCode == nil && canAdd {
                    HStack(spacing: 10) {
                        BentoActionTile(
                            title: NSLocalizedString("bento_share_qr", comment: ""),
                            systemImage: "qrcode",
                            accent: p.accent,
                            enabled: !vm.busy,
                            action: { showQRShare = true }
                        )
                        BentoActionTile(
                            title: NSLocalizedString("bento_add_device", comment: ""),
                            systemImage: "person.badge.plus",
                            accent: p.accent,
                            enabled: !vm.busy,
                            loading: vm.busy,
                            action: { Task { await vm.generateInvite() } }
                        )
                    }
                    .fixedSize(horizontal: false, vertical: true)
                } else {
                    CraftGlassButton(
                        title: NSLocalizedString("qr_btn_share", comment: ""),
                        systemImage: "qrcode",
                        accent: p.accent,
                        borderColor: p.accent.opacity(0.38),
                        enabled: !vm.busy,
                        action: { showQRShare = true }
                    )
                }

                if vm.remoteDevices.isEmpty {
                    Text(NSLocalizedString("connected_no_peers", comment: ""))
                        .font(.system(size: 13.5))
                        .foregroundStyle(p.inkSecondary)
                } else {
                    VStack(spacing: 10) {
                        ForEach(vm.remoteDevices) { device in
                            PeerDeviceRowView(
                                device: device,
                                onRemove: vm.busy ? nil : { pendingRemovePeer = device }
                            )
                        }
                    }
                }

                HStack(spacing: 10) {
                    BentoActionTile(
                        title: vm.refreshing ? NSLocalizedString("connected_btn_refreshing", comment: "") : NSLocalizedString("connected_btn_refresh", comment: ""),
                        systemImage: "arrow.clockwise",
                        accent: p.ink,
                        enabled: !vm.busy && !vm.refreshing,
                        loading: vm.refreshing,
                        action: { Task { await vm.wakeAndRefreshPeers() } }
                    )
                    BentoActionTile(
                        title: NSLocalizedString("connected_btn_test", comment: ""),
                        systemImage: "bell.badge.fill",
                        accent: p.accent,
                        enabled: !vm.busy && !vm.remoteDevices.isEmpty,
                        action: { Task { await vm.sendTestAlert() } }
                    )
                }
                .fixedSize(horizontal: false, vertical: true)

                CraftGlassButton(
                    title: NSLocalizedString("connected_btn_unpair", comment: ""),
                    systemImage: "minus.circle",
                    accent: p.danger,
                    surfaceTint: p.dangerSurface,
                    borderColor: p.danger.opacity(0.42),
                    enabled: !vm.busy,
                    action: { confirmUnpair = true }
                )
            }
            .staggeredCraft(index: 0, animate: animateEntrance)
        }
    }

    @ViewBuilder
    private func settingsTab(palette p: GlassPalette, animateEntrance: Bool) -> some View {
        LiquidGlassCard(strong: true) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(NSLocalizedString("settings_server_title", comment: ""))
                        .font(.system(size: 16.5, weight: .bold))
                        .foregroundStyle(p.ink)
                    Text(NSLocalizedString("settings_server_subtitle", comment: ""))
                        .font(.system(size: 12.5))
                        .foregroundStyle(p.inkSecondary)
                }
                Spacer()
                LiquidGlassPill(
                    label: vm.isServerConfigured ? NSLocalizedString("settings_server_ready", comment: "") : NSLocalizedString("settings_server_unset", comment: ""),
                    accent: vm.isServerConfigured ? p.accent : p.warning,
                    systemImage: vm.isServerConfigured ? "checkmark.icloud.fill" : "icloud.slash"
                )
            }
            Text(vm.isServerConfigured ? vm.backendUrl : NSLocalizedString("settings_server_empty_hint", comment: ""))
                .font(.system(size: 12.5, design: vm.isServerConfigured ? .monospaced : .default))
                .foregroundStyle(vm.isServerConfigured ? p.ink : p.inkSecondary)
                .lineLimit(2)
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(p.chipFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(p.divider, lineWidth: 0.8))

            HStack(spacing: 10) {
                BentoActionTile(
                    title: NSLocalizedString("bento_edit_server", comment: ""),
                    systemImage: "pencil",
                    accent: p.accent,
                    action: { showServerSetup = true }
                )
                BentoActionTile(
                    title: NSLocalizedString(vm.isServerConfigured ? "bento_share_qr" : "bento_scan_qr", comment: ""),
                    systemImage: vm.isServerConfigured ? "qrcode" : "qrcode.viewfinder",
                    accent: p.ink,
                    action: {
                        if vm.isServerConfigured {
                            showQRShare = true
                        } else {
                            showQRScanner = true
                        }
                    }
                )
            }
            .fixedSize(horizontal: false, vertical: true)
        }
        .staggeredCraft(index: 0, animate: animateEntrance)

        LiquidGlassCard {
            Text(NSLocalizedString("settings_device_title", comment: ""))
                .font(.system(size: 16.5, weight: .bold))
                .foregroundStyle(p.ink)
            TextField(NSLocalizedString("settings_device_name_label", comment: ""), text: $vm.deviceName)
                .foregroundStyle(p.ink)
                .padding(13)
                .background(p.chipFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(p.divider, lineWidth: 0.8))
            LiquidSegmentedBar(
                options: [("iphone", "iPhone"), ("ipad", "iPad")],
                selected: vm.deviceIcon == "ipad" ? "ipad" : "iphone",
                onSelect: { vm.deviceIcon = $0 }
            )
            CraftShimmerButton(
                title: NSLocalizedString("settings_device_save", comment: ""),
                systemImage: "checkmark",
                shimmer: false,
                action: { vm.saveProfile() }
            )
        }
        .staggeredCraft(index: 1, animate: animateEntrance)

        LiquidGlassCard {
            Text(NSLocalizedString("settings_appearance_title", comment: ""))
                .font(.system(size: 16.5, weight: .bold))
                .foregroundStyle(p.ink)
            LiquidSegmentedBar(
                options: [
                    ("system", NSLocalizedString("theme_system", comment: "")),
                    ("dark", NSLocalizedString("theme_dark", comment: "")),
                    ("light", NSLocalizedString("theme_light", comment: "")),
                ],
                selected: vm.themeMode,
                onSelect: { next in
                    vm.themeMode = next
                    vm.prefs.themeMode = next
                }
            )
        }
        .staggeredCraft(index: 2, animate: animateEntrance)

        LiquidGlassCard {
            Text(NSLocalizedString("settings_health_title", comment: ""))
                .font(.system(size: 16.5, weight: .bold))
                .foregroundStyle(p.ink)
            HStack(spacing: 8) {
                Image(systemName: notifications.authorizationGranted ? "checkmark.circle.fill" : "bell.slash.fill")
                    .foregroundStyle(notifications.authorizationGranted ? p.accent : p.danger)
                Text(notifications.authorizationGranted ? NSLocalizedString("health_notif_ready", comment: "") : NSLocalizedString("health_notif_blocked", comment: ""))
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(notifications.authorizationGranted ? p.accent : p.danger)
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(notifications.authorizationGranted ? p.accentContainer : p.dangerSurface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

            Divider().overlay(p.divider)

            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            Text(NSLocalizedString("quiet_hours_title", comment: ""))
                                .font(.system(size: 13.5, weight: .semibold))
                                .foregroundStyle(p.ink)
                            if QuietHoursPolicy.isQuietNow(
                                enabled: vm.quietHoursEnabled,
                                startHour: vm.quietStartHour,
                                endHour: vm.quietEndHour
                            ) {
                                LiquidGlassPill(
                                    label: NSLocalizedString("quiet_hours_active_pill", comment: ""),
                                    accent: p.accent
                                )
                                .fixedSize(horizontal: true, vertical: false)
                            }
                        }
                        Text(NSLocalizedString("quiet_hours_desc", comment: ""))
                            .font(.system(size: 11.5))
                            .foregroundStyle(p.inkSecondary)
                    }
                    Spacer()
                    Toggle("", isOn: Binding(get: { vm.quietHoursEnabled }, set: { vm.updateQuietHours(enabled: $0) }))
                        .labelsHidden()
                        .tint(p.accent)
                }

                if vm.quietHoursEnabled {
                    let quietKey = "\(vm.quietStartHour)-\(vm.quietEndHour)"
                    LiquidSegmentedBar(
                        options: [
                            ("22-7", "22:00–07:00"),
                            ("23-7", "23:00–07:00"),
                            ("0-8", "00:00–08:00"),
                        ],
                        selected: ["22-7", "23-7", "0-8"].contains(quietKey) ? quietKey : "23-7",
                        onSelect: { picked in
                            switch picked {
                            case "22-7": vm.updateQuietWindow(startHour: 22, endHour: 7)
                            case "0-8": vm.updateQuietWindow(startHour: 0, endHour: 8)
                            default: vm.updateQuietWindow(startHour: 23, endHour: 7)
                            }
                        }
                    )
                }
            }

            HStack(spacing: 10) {
                CraftGlassButton(
                    title: NSLocalizedString("health_btn_local_test", comment: ""),
                    systemImage: "bell.badge",
                    accent: p.accent,
                    borderColor: p.accent.opacity(0.38),
                    action: {
                        notifications.sendLocalTestNotification()
                        vm.showBanner(NSLocalizedString("msg_local_test_sent", comment: ""))
                    }
                )
                CraftGlassButton(
                    title: NSLocalizedString("ios_shortcuts_btn", comment: ""),
                    systemImage: "sparkles",
                    action: { showShortcutsGuide = true }
                )
            }
        }
        .staggeredCraft(index: 3, animate: animateEntrance)

        LiquidGlassCard {
            Text(NSLocalizedString("settings_security_title", comment: ""))
                .font(.system(size: 16.5, weight: .bold))
                .foregroundStyle(p.ink)
            Text(NSLocalizedString("settings_security_subtitle", comment: ""))
                .font(.system(size: 12.5))
                .foregroundStyle(p.inkSecondary)
            Label(NSLocalizedString("security_keychain_active", comment: ""), systemImage: "checkmark.shield.fill")
                .font(.system(size: 13))
                .foregroundStyle(p.ink)
            Label(NSLocalizedString("security_https_guard", comment: ""), systemImage: "lock.shield.fill")
                .font(.system(size: 13))
                .foregroundStyle(p.ink)
            Label(NSLocalizedString("security_pair_lock", comment: ""), systemImage: "lock.fill")
                .font(.system(size: 13))
                .foregroundStyle(p.ink)
        }
        .staggeredCraft(index: 4, animate: animateEntrance)

        LiquidGlassCard {
            HStack(alignment: .center, spacing: 10) {
                Image("FGESTUDIOLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(height: 18)
                    .accessibilityLabel("FGESTUDIO")
                Spacer()
                let appVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "3.1.0"
                LiquidGlassPill(
                    label: "v\(appVersion)",
                    accent: p.accent
                )
            }
            Text("FANTASY GENESIS ENTERTAINMENT STUDIO")
                .font(.system(size: 10.5, weight: .semibold))
                .tracking(1.1)
                .foregroundStyle(p.inkSecondary)
            Text(NSLocalizedString("about_version_ios", comment: ""))
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundStyle(p.accent)
            Text(NSLocalizedString("about_desc_1", comment: ""))
                .font(.system(size: 13))
                .foregroundStyle(p.inkSecondary)
            Text(NSLocalizedString("about_desc_2", comment: ""))
                .font(.system(size: 13))
                .foregroundStyle(p.inkSecondary)
            CraftGlassButton(
                title: NSLocalizedString("about_btn_licenses", comment: ""),
                systemImage: "doc.text.fill",
                accent: p.accent,
                action: { showLicenseSheet = true }
            )
        }
        .staggeredCraft(index: 5, animate: animateEntrance)
    }
}

struct ServerSetupSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var urlInput: String
    @State private var keyInput: String
    @State private var testing: Bool = false
    @State private var health: HealthStatus?
    @State private var errorText: String?

    let onScanQR: () -> Void
    let onSave: (String, String) -> Void

    init(
        initialUrl: String,
        initialKey: String,
        onScanQR: @escaping () -> Void = {},
        onSave: @escaping (String, String) -> Void
    ) {
        _urlInput = State(initialValue: initialUrl)
        _keyInput = State(initialValue: initialKey)
        self.onScanQR = onScanQR
        self.onSave = onSave
    }

    private var normalized: String { AppPreferences.normalizeBackendUrl(urlInput) }
    private var valid: Bool { AppPreferences.isValidBackendUrl(normalized) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Button {
                        onScanQR()
                    } label: {
                        Label(NSLocalizedString("qr_btn_scan", comment: ""), systemImage: "qrcode.viewfinder")
                            .font(.system(size: 15, weight: .semibold))
                    }
                }

                Section(header: Text(NSLocalizedString("server_url_label", comment: ""))) {
                    TextField("https://charge-link-api.your-subdomain.workers.dev", text: $urlInput)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField(NSLocalizedString("server_key_label", comment: ""), text: $keyInput)
                }

                Section {
                    Button {
                        guard valid, !testing else { return }
                        testing = true
                        health = nil
                        errorText = nil
                        Task {
                            do {
                                health = try await BackendClient(baseUrl: normalized, accessKey: keyInput).checkHealth()
                            } catch {
                                errorText = error.localizedDescription
                            }
                            testing = false
                        }
                    } label: {
                        HStack {
                            Text(testing ? NSLocalizedString("server_btn_testing", comment: "") : NSLocalizedString("server_btn_test", comment: ""))
                            Spacer()
                            if testing { ProgressView() }
                        }
                    }
                    .disabled(!valid || testing)

                    if let health {
                        Label(
                            String(format: NSLocalizedString("server_test_ok", comment: ""), health.protocolVersion),
                            systemImage: "checkmark.circle.fill"
                        )
                        .foregroundStyle(.green)
                        if !health.firebaseConfigured {
                            Text(NSLocalizedString("server_test_firebase_warn", comment: ""))
                                .font(.footnote)
                                .foregroundStyle(.orange)
                        }
                    }
                    if let errorText {
                        Label(errorText, systemImage: "exclamationmark.triangle.fill")
                            .foregroundStyle(.red)
                    }
                }
            }
            .navigationTitle(NSLocalizedString("server_dialog_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(NSLocalizedString("common_cancel", comment: "")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(NSLocalizedString("common_save", comment: "")) {
                        onSave(normalized, keyInput.trimmingCharacters(in: .whitespacesAndNewlines))
                    }
                    .disabled(!valid)
                }
            }
        }
    }
}

struct ShortcutsGuideSheet: View {
    @Environment(\.dismiss) private var dismiss
    let threshold: Int

    var body: some View {
        NavigationStack {
            List {
                Section(header: Text(NSLocalizedString("shortcuts_why_title", comment: ""))) {
                    Text(NSLocalizedString("shortcuts_why_body", comment: ""))
                        .font(.subheadline)
                }
                Section(header: Text(NSLocalizedString("shortcuts_step1_title", comment: ""))) {
                    Text(String(format: NSLocalizedString("shortcuts_step1_body", comment: ""), threshold))
                        .font(.subheadline)
                }
                Section(header: Text(NSLocalizedString("shortcuts_step2_title", comment: ""))) {
                    Text(NSLocalizedString("shortcuts_step2_body", comment: ""))
                        .font(.subheadline)
                }
            }
            .navigationTitle(NSLocalizedString("ios_shortcuts_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("OK") { dismiss() }
                }
            }
        }
    }
}

struct OpenSourceLicenseSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section(header: Text(NSLocalizedString("license_mit_heading", comment: ""))) {
                    Text(NSLocalizedString("license_mit_summary", comment: ""))
                        .font(.subheadline)
                    Text(NSLocalizedString("license_brand_note", comment: ""))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text("Copyright (c) 2026 FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO) & ChargeLink Contributors.\n\nPermission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the \"Software\"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, subject to retaining the copyright and permission notice.\n\nTHE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND.")
                        .font(.system(size: 11.5, design: .monospaced))
                        .foregroundStyle(.secondary)
                }
                Section(header: Text(NSLocalizedString("license_third_party_heading", comment: ""))) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Firebase iOS SDK")
                                .font(.subheadline.weight(.semibold))
                            Text("Google · Optional FCM / APNs bridge")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("Apache-2.0")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Sonner, Magic UI & Craft Motion Design")
                                .font(.subheadline.weight(.semibold))
                            Text("Inspired by emilkowalski/sonner, magicuidesign/magicui, motiondivision/motion & shadcn-ui/ui")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("MIT")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("ChargeLink Cloudflare Worker")
                                .font(.subheadline.weight(.semibold))
                            Text("FGESTUDIO · Zero runtime dependencies")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("MIT")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(NSLocalizedString("license_sheet_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("OK") { dismiss() }
                }
            }
        }
    }
}
