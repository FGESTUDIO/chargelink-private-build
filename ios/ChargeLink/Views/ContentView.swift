import SwiftUI
import UIKit

struct ContentView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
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
    @State private var pendingScannedQR: String? = nil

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
                    reachedPeerBanners(palette: p)

                    let animateEntrance = !visitedTabs.contains(selectedTab)
                    if selectedTab == 0 {
                        HomeTabView(
                            vm: vm,
                            palette: p,
                            animateEntrance: animateEntrance,
                            selectedTab: $selectedTab,
                            showServerSetup: $showServerSetup,
                            showShortcutsGuide: $showShortcutsGuide
                        )
                    } else if selectedTab == 1 {
                        DevicesTabView(
                            vm: vm,
                            palette: p,
                            animateEntrance: animateEntrance,
                            joinCode: $joinCode,
                            showQRScanner: $showQRScanner,
                            showServerSetup: $showServerSetup,
                            showQRShare: $showQRShare,
                            confirmUnpair: $confirmUnpair,
                            pendingRemovePeer: $pendingRemovePeer
                        )
                    } else {
                        SettingsTabView(
                            vm: vm,
                            notifications: notifications,
                            palette: p,
                            animateEntrance: animateEntrance,
                            showServerSetup: $showServerSetup,
                            showQRShare: $showQRShare,
                            showQRScanner: $showQRScanner,
                            showShortcutsGuide: $showShortcutsGuide,
                            showLicenseSheet: $showLicenseSheet
                        )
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
        .task(id: selectedTab) {
            if !visitedTabs.contains(selectedTab) {
                try? await Task.sleep(for: .milliseconds(520))
                guard !Task.isCancelled else { return }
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
            ShortcutsGuideSheet(
                threshold: vm.threshold,
                lastRunAtMs: vm.lastShortcutRunAtMs
            )
        }
        .sheet(isPresented: $showLicenseSheet) {
            OpenSourceLicenseSheet()
        }
        .sheet(isPresented: $showQRScanner, onDismiss: {
            if let scanned = pendingScannedQR {
                pendingScannedQR = nil
                Task {
                    let shouldOpenDevices = await vm.applyScannedQR(scanned)
                    if shouldOpenDevices {
                        selectedTab = 1
                    }
                }
            }
        }) {
            QRScannerSheet { scanned in
                pendingScannedQR = scanned
            }
        }
        .sheet(isPresented: $showQRShare) {
            let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
            let validInvite = vm.activeInvite.flatMap { $0.expiresAt > nowMs ? $0 : nil }
            let roomCodeUsable = vm.paired && vm.remoteDevices.isEmpty && !vm.pairLocked &&
                vm.roomCode.count == 8 && (vm.pairingExpiresAt <= 0 || vm.pairingExpiresAt > nowMs)
            let code = validInvite?.inviteCode ?? (roomCodeUsable ? vm.roomCode : nil)
            let canAttach = (vm.remoteDevices.count + 1) < vm.maxDevices
            QRShareSheet(
                backendUrl: vm.backendUrl,
                accessKey: vm.serverAccessKey,
                pairingCode: code,
                paired: vm.paired,
                canAttachInvite: canAttach,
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
                        try? await Task.sleep(for: .milliseconds(350))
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
        .alert(
            NSLocalizedString("qr_switch_server_title", comment: ""),
            isPresented: Binding(
                get: { vm.pendingQrSwitchPayload != nil },
                set: { if !$0 { vm.pendingQrSwitchPayload = nil } }
            )
        ) {
            Button(NSLocalizedString("common_cancel", comment: ""), role: .cancel) {
                vm.pendingQrSwitchPayload = nil
            }
            Button(NSLocalizedString("qr_switch_server_confirm", comment: ""), role: .destructive) {
                if let pending = vm.pendingQrSwitchPayload {
                    Task {
                        let openDevices = await vm.confirmApplyQrPayload(pending)
                        if openDevices {
                            selectedTab = 1
                        }
                    }
                }
            }
        } message: {
            Text(
                String(
                    format: NSLocalizedString("qr_switch_server_body", comment: ""),
                    vm.pendingQrSwitchPayload?.backendUrl ?? ""
                )
            )
        }
        .onAppear {
            notifications.requestPermission()
            vm.refreshLocalSnapshots()
            if vm.monitorEnabled {
                vm.monitor.start()
            }
            if vm.paired && vm.isServerConfigured {
                notifications.registerCurrentPushTokenIfPossible()
                Task { await vm.refreshRoom() }
            }
        }
        .onChange(of: scenePhase) { _, newPhase in
            if newPhase == .active {
                notifications.refreshPermissionStatus()
                vm.refreshLocalSnapshots()
                if vm.monitorEnabled {
                    vm.monitor.evaluateCurrentBattery(forceSync: false)
                }
                if vm.paired && vm.isServerConfigured {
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
    private func reachedPeerBanners(palette p: GlassPalette) -> some View {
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
}
