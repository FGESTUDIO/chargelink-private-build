import SwiftUI
import UIKit

struct ContentView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var vm = ChargeLinkViewModel()
    @ObservedObject private var notifications = NotificationManager.shared

    @State private var selectedTab: Int = 0
    @State private var showServerSetup: Bool = false
    @State private var showShortcutsGuide: Bool = false
    @State private var showLicenseSheet: Bool = false
    @State private var showQRScanner: Bool = false
    @State private var showQRShare: Bool = false
    @State private var joinCode: String = ""
    @State private var confirmUnpair: Bool = false
    @State private var forceUnpairError: String? = nil

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)

        ZStack(alignment: .bottom) {
            LiquidGlassBackdrop()

            ScrollView(showsIndicators: false) {
                VStack(spacing: 16) {
                    headerBar(palette: p)

                    if let banner = vm.bannerMessage {
                        HStack(spacing: 8) {
                            Text(banner)
                                .font(.system(size: 13.5, weight: .medium))
                                .foregroundStyle(vm.bannerIsError ? p.danger : p.accent)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Button {
                                vm.bannerMessage = nil
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(vm.bannerIsError ? p.danger : p.accent)
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, 15)
                        .padding(.vertical, 12)
                        .background(
                            (vm.bannerIsError ? p.danger : p.accent).opacity(0.16),
                            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder((vm.bannerIsError ? p.danger : p.accent).opacity(0.4), lineWidth: 0.8)
                        )
                    }

                    if selectedTab == 0 {
                        homeTab(palette: p)
                    } else if selectedTab == 1 {
                        devicesTab(palette: p)
                    } else {
                        settingsTab(palette: p)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, 12)
                .padding(.bottom, 108)
                .frame(maxWidth: 640)
                .frame(maxWidth: .infinity)
            }

            LiquidGlassDock(selectedTab: $selectedTab)
        }
        .preferredColorScheme(vm.preferredColorScheme)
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
                    Task { await vm.refreshRoom() }
                }
            }
        }
    }

    @ViewBuilder
    private func headerBar(palette p: GlassPalette) -> some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [Color(red: 0.06, green: 0.14, blue: 0.11), Color(red: 0.03, green: 0.08, blue: 0.06)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .frame(width: 44, height: 44)
                    .overlay(
                        RoundedRectangle(cornerRadius: 15, style: .continuous)
                            .strokeBorder(p.energyMid.opacity(0.45), lineWidth: 1)
                    )
                Image(systemName: "bolt.fill")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(p.energyMid)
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
                showDot: vm.paired || !vm.isServerConfigured
            )
        }
    }

    @ViewBuilder
    private func homeTab(palette p: GlassPalette) -> some View {
        EnergyRingHeroView(
            battery: vm.monitor.battery,
            threshold: vm.threshold,
            reminderIntervalMinutes: vm.reminderIntervalMinutes,
            monitoring: vm.monitorEnabled
        )

        if !vm.isServerConfigured {
            LiquidGlassCard(strong: true) {
                Text(NSLocalizedString("setup_banner_title", comment: ""))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("setup_banner_subtitle", comment: ""))
                    .font(.system(size: 13))
                    .foregroundStyle(p.inkSecondary)
                Button {
                    showServerSetup = true
                } label: {
                    Text(NSLocalizedString("setup_banner_action", comment: ""))
                        .font(.system(size: 15, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent)
                .tint(p.accent)
            }
        }

        LiquidGlassCard {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(NSLocalizedString("home_threshold_title", comment: ""))
                        .font(.system(size: 17, weight: .bold))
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

            HStack(spacing: 8) {
                ForEach([80, 85, 90, 95, 100], id: \.self) { preset in
                    let active = vm.threshold == preset
                    Button {
                        vm.updateThreshold(preset)
                    } label: {
                        Text("\(preset)%")
                            .font(.system(size: 12.5, weight: active ? .bold : .medium))
                            .foregroundStyle(active ? p.accent : p.inkSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(active ? p.accent.opacity(0.18) : Color.white.opacity(p.isDark ? 0.08 : 0.45), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(active ? p.accent.opacity(0.5) : Color.clear, lineWidth: 0.8))
                    }
                    .buttonStyle(.plain)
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

            HStack(spacing: 8) {
                Text(NSLocalizedString("home_repeat_label", comment: ""))
                    .font(.system(size: 12.5))
                    .foregroundStyle(p.inkSecondary)
                Spacer()
                ForEach([1, 2, 3, 5], id: \.self) { m in
                    let active = vm.reminderIntervalMinutes == m
                    Button {
                        vm.updateInterval(m)
                    } label: {
                        Text(String(format: NSLocalizedString("interval_short", comment: ""), m))
                            .font(.system(size: 12, weight: active ? .bold : .medium))
                            .foregroundStyle(active ? p.accent : p.inkSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(active ? p.accent.opacity(0.18) : Color.clear, in: Capsule())
                            .overlay(Capsule().strokeBorder(active ? p.accent.opacity(0.45) : p.inkSecondary.opacity(0.25), lineWidth: 0.8))
                    }
                    .buttonStyle(.plain)
                }
            }
        }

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
            Button {
                showShortcutsGuide = true
            } label: {
                Text(NSLocalizedString("ios_shortcuts_btn", comment: ""))
                    .font(.system(size: 14, weight: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
            .buttonStyle(.bordered)
            .tint(p.accent)
        }

        LiquidGlassCard {
            HStack {
                Text(NSLocalizedString("home_peers_title", comment: ""))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(p.ink)
                Spacer()
                Button(vm.paired ? NSLocalizedString("home_btn_manage_devices", comment: "") : NSLocalizedString("home_btn_pair_now", comment: "")) {
                    selectedTab = 1
                }
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(p.accent)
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
        }
    }

    @ViewBuilder
    private func devicesTab(palette p: GlassPalette) -> some View {
        if !vm.isServerConfigured {
            LiquidGlassCard(strong: true) {
                Text(NSLocalizedString("devices_need_server_title", comment: ""))
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("devices_need_server_desc", comment: ""))
                    .font(.system(size: 13))
                    .foregroundStyle(p.inkSecondary)
                Button {
                    showQRScanner = true
                } label: {
                    Label(NSLocalizedString("qr_btn_scan", comment: ""), systemImage: "qrcode.viewfinder")
                        .font(.system(size: 15, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                }
                .buttonStyle(.borderedProminent)
                .tint(p.accent)

                Button {
                    showServerSetup = true
                } label: {
                    Text(NSLocalizedString("setup_banner_action", comment: ""))
                        .font(.system(size: 14, weight: .medium))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.bordered)
            }
        } else if !vm.paired {
            LiquidGlassCard(strong: true) {
                Text(NSLocalizedString("pair_title", comment: ""))
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(p.ink)
                Text(NSLocalizedString("pair_subtitle", comment: ""))
                    .font(.system(size: 13))
                    .foregroundStyle(p.inkSecondary)

                Button {
                    Task { await vm.createRoom() }
                } label: {
                    Text(vm.busy ? NSLocalizedString("common_working", comment: "") : NSLocalizedString("pair_btn_create", comment: ""))
                        .font(.system(size: 15, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent)
                .tint(p.accent)
                .disabled(vm.busy)

                Button {
                    showQRScanner = true
                } label: {
                    Label(NSLocalizedString("qr_btn_scan_pair", comment: ""), systemImage: "qrcode.viewfinder")
                        .font(.system(size: 14, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                }
                .buttonStyle(.bordered)
                .tint(p.accent)
                .disabled(vm.busy)

                HStack {
                    TextField(NSLocalizedString("pair_input_placeholder", comment: ""), text: $joinCode)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .font(.system(size: 16, weight: .semibold, design: .monospaced))
                        .onChange(of: joinCode) { _, newValue in
                            let allowed = Set("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")
                            joinCode = String(newValue.uppercased().filter { allowed.contains($0) }.prefix(8))
                        }
                    Button {
                        if let text = UIPasteboard.general.string {
                            let allowed = Set("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")
                            joinCode = String(text.uppercased().filter { allowed.contains($0) }.prefix(8))
                        }
                    } label: {
                        Image(systemName: "doc.on.clipboard")
                            .foregroundStyle(p.accent)
                    }
                }
                .padding(14)
                .background(p.isDark ? Color.white.opacity(0.08) : Color.white.opacity(0.65), in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                Button {
                    Task {
                        let code = joinCode
                        await vm.joinRoom(code: code)
                        if vm.paired { joinCode = "" }
                    }
                } label: {
                    Text(NSLocalizedString("pair_btn_join", comment: ""))
                        .font(.system(size: 15, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.bordered)
                .tint(p.accent)
                .disabled(vm.busy || joinCode.count != 8)
            }
        } else {
            let total = vm.remoteDevices.count + 1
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
                        showDot: true
                    )
                }

                if let code = visibleCode {
                    HStack(spacing: 10) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(validInvite != nil ? NSLocalizedString("invite_code_short_hint", comment: "") : NSLocalizedString("initial_code_hint", comment: ""))
                                .font(.system(size: 11.5))
                                .foregroundStyle(p.inkSecondary)
                            Text(code)
                                .font(.system(size: 24, weight: .heavy, design: .monospaced))
                                .tracking(3)
                                .foregroundStyle(p.ink)
                        }
                        Spacer()
                        if total < vm.maxDevices {
                            Button {
                                Task { await vm.generateInvite() }
                            } label: {
                                Image(systemName: "arrow.triangle.2.circlepath")
                                    .font(.system(size: 17, weight: .semibold))
                                    .foregroundStyle(p.accent)
                            }
                            .disabled(vm.busy)
                        }
                        Button {
                            UIPasteboard.general.string = code
                            vm.showBanner(NSLocalizedString("msg_code_copied", comment: ""))
                        } label: {
                            Image(systemName: "doc.on.doc")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(p.accent)
                        }
                    }
                    .padding(14)
                    .background(p.accent.opacity(0.15), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(p.accent.opacity(0.4), lineWidth: 1))
                } else if total < vm.maxDevices {
                    Button {
                        Task { await vm.generateInvite() }
                    } label: {
                        Label(NSLocalizedString("connected_btn_add_device", comment: ""), systemImage: "person.badge.plus")
                            .font(.system(size: 14, weight: .semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                    .buttonStyle(.bordered)
                    .tint(p.accent)
                    .disabled(vm.busy)
                }

                Button {
                    showQRShare = true
                } label: {
                    Label(NSLocalizedString("qr_btn_share", comment: ""), systemImage: "qrcode")
                        .font(.system(size: 14, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                }
                .buttonStyle(.bordered)
                .tint(p.accent)
                .disabled(vm.busy)

                if vm.remoteDevices.isEmpty {
                    Text(NSLocalizedString("connected_no_peers", comment: ""))
                        .font(.system(size: 13.5))
                        .foregroundStyle(p.inkSecondary)
                } else {
                    VStack(spacing: 10) {
                        ForEach(vm.remoteDevices) { device in
                            PeerDeviceRowView(device: device)
                        }
                    }
                }

                HStack(spacing: 10) {
                    Button {
                        Task { await vm.wakeAndRefreshPeers() }
                    } label: {
                        Label(
                            vm.refreshing ? NSLocalizedString("connected_btn_refreshing", comment: "") : NSLocalizedString("connected_btn_refresh", comment: ""),
                            systemImage: "arrow.clockwise"
                        )
                        .font(.system(size: 14, weight: .semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 11)
                    }
                    .buttonStyle(.bordered)
                    .disabled(vm.busy || vm.refreshing)

                    Button {
                        Task { await vm.sendTestAlert() }
                    } label: {
                        Label(NSLocalizedString("connected_btn_test", comment: ""), systemImage: "bell.badge.fill")
                            .font(.system(size: 14, weight: .semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 11)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(p.accent)
                    .disabled(vm.busy || vm.remoteDevices.isEmpty)
                }

                Button(role: .destructive) {
                    confirmUnpair = true
                } label: {
                    Label(NSLocalizedString("connected_btn_unpair", comment: ""), systemImage: "minus.circle")
                        .font(.system(size: 14, weight: .medium))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                }
                .buttonStyle(.bordered)
                .disabled(vm.busy)
            }
        }
    }

    @ViewBuilder
    private func settingsTab(palette p: GlassPalette) -> some View {
        LiquidGlassCard(strong: true) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(NSLocalizedString("settings_server_title", comment: ""))
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(p.ink)
                    Text(NSLocalizedString("settings_server_subtitle", comment: ""))
                        .font(.system(size: 12.5))
                        .foregroundStyle(p.inkSecondary)
                }
                Spacer()
                LiquidGlassPill(
                    label: vm.isServerConfigured ? NSLocalizedString("settings_server_ready", comment: "") : NSLocalizedString("settings_server_unset", comment: ""),
                    accent: vm.isServerConfigured ? p.accent : p.warning
                )
            }
            Text(vm.isServerConfigured ? vm.backendUrl : NSLocalizedString("settings_server_empty_hint", comment: ""))
                .font(.system(size: 12.5, design: vm.isServerConfigured ? .monospaced : .default))
                .foregroundStyle(vm.isServerConfigured ? p.ink : p.inkSecondary)
                .lineLimit(2)

            Button {
                showServerSetup = true
            } label: {
                Text(NSLocalizedString("settings_server_btn_edit", comment: ""))
                    .font(.system(size: 14, weight: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
            .buttonStyle(.bordered)
            .tint(p.accent)

            Button {
                if vm.isServerConfigured {
                    showQRShare = true
                } else {
                    showQRScanner = true
                }
            } label: {
                Label(
                    NSLocalizedString(vm.isServerConfigured ? "qr_btn_share_server" : "qr_btn_scan", comment: ""),
                    systemImage: vm.isServerConfigured ? "qrcode" : "qrcode.viewfinder"
                )
                .font(.system(size: 14, weight: .semibold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
            }
            .buttonStyle(.bordered)
        }

        LiquidGlassCard {
            Text(NSLocalizedString("settings_device_title", comment: ""))
                .font(.system(size: 17, weight: .bold))
                .foregroundStyle(p.ink)
            TextField(NSLocalizedString("settings_device_name_label", comment: ""), text: $vm.deviceName)
                .padding(12)
                .background(p.isDark ? Color.white.opacity(0.08) : Color.white.opacity(0.65), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            Picker("", selection: $vm.deviceIcon) {
                Text("iPhone").tag("iphone")
                Text("iPad").tag("ipad")
            }
            .pickerStyle(.segmented)
            Button {
                vm.saveProfile()
            } label: {
                Text(NSLocalizedString("settings_device_save", comment: ""))
                    .font(.system(size: 14, weight: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
            .buttonStyle(.borderedProminent)
            .tint(p.accent)
        }

        LiquidGlassCard {
            Text(NSLocalizedString("settings_appearance_title", comment: ""))
                .font(.system(size: 17, weight: .bold))
                .foregroundStyle(p.ink)
            Picker("", selection: Binding(
                get: { vm.themeMode },
                set: { vm.themeMode = $0; vm.prefs.themeMode = $0 }
            )) {
                Text(NSLocalizedString("theme_system", comment: "")).tag("system")
                Text(NSLocalizedString("theme_dark", comment: "")).tag("dark")
                Text(NSLocalizedString("theme_light", comment: "")).tag("light")
            }
            .pickerStyle(.segmented)
        }

        LiquidGlassCard {
            Text(NSLocalizedString("settings_health_title", comment: ""))
                .font(.system(size: 17, weight: .bold))
                .foregroundStyle(p.ink)
            HStack {
                Image(systemName: notifications.authorizationGranted ? "checkmark.circle.fill" : "bell.slash.fill")
                    .foregroundStyle(notifications.authorizationGranted ? p.accent : p.danger)
                Text(notifications.authorizationGranted ? NSLocalizedString("health_notif_ready", comment: "") : NSLocalizedString("health_notif_blocked", comment: ""))
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(notifications.authorizationGranted ? p.accent : p.danger)
            }
            HStack(spacing: 10) {
                Button(NSLocalizedString("health_btn_local_test", comment: "")) {
                    notifications.sendLocalTestNotification()
                    vm.showBanner(NSLocalizedString("msg_local_test_sent", comment: ""))
                }
                .buttonStyle(.bordered)
                .frame(maxWidth: .infinity)

                Button(NSLocalizedString("ios_shortcuts_btn", comment: "")) {
                    showShortcutsGuide = true
                }
                .buttonStyle(.bordered)
                .tint(p.accent)
                .frame(maxWidth: .infinity)
            }
        }

        LiquidGlassCard {
            Text(NSLocalizedString("settings_security_title", comment: ""))
                .font(.system(size: 17, weight: .bold))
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

        LiquidGlassCard {
            HStack(alignment: .center, spacing: 10) {
                Image("FGESTUDIOLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(height: 18)
                    .accessibilityLabel("FGESTUDIO")
                Spacer()
                let appVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "2.0.0"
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
            Button {
                showLicenseSheet = true
            } label: {
                Label(NSLocalizedString("about_btn_licenses", comment: ""), systemImage: "doc.text.fill")
                    .font(.system(size: 13.5, weight: .semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
            }
            .buttonStyle(.bordered)
            .tint(p.accent)
        }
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
