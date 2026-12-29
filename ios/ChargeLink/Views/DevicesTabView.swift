import SwiftUI
import UIKit

struct DevicesTabView: View {
    @ObservedObject var vm: ChargeLinkViewModel
    let palette: GlassPalette
    let animateEntrance: Bool
    @Binding var joinCode: String
    @Binding var showQRScanner: Bool
    @Binding var showServerSetup: Bool
    @Binding var showQRShare: Bool
    @Binding var confirmUnpair: Bool
    @Binding var pendingRemovePeer: RemoteDevice?

    var body: some View {
        let p = palette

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
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(NSLocalizedString("pair_input_placeholder", comment: ""))
                }
                .padding(.leading, 14)
                .padding(.trailing, 4)
                .padding(.vertical, 4)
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
            let hasCodeOrCountdown = vm.activeInvite != nil || (vm.remoteDevices.isEmpty && !vm.pairLocked && vm.roomCode.count == 8)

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

                if hasCodeOrCountdown {
                    PairingCodeCountdownSection(
                        vm: vm,
                        palette: p,
                        canAdd: canAdd,
                        showQRShare: $showQRShare
                    )
                } else if canAdd {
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
                        enabled: !vm.busy && (!vm.remoteDevices.isEmpty || vm.webhookConfigured),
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
                    enabled: !vm.busy && !vm.selfTestBusy,
                    action: { confirmUnpair = true }
                )
            }
            .staggeredCraft(index: 0, animate: animateEntrance)
        }
    }
}

/// Scopes the 1 Hz countdown TimelineView strictly to the active pairing/invite code banner so peer cards never re-render every second.
private struct PairingCodeCountdownSection: View {
    @ObservedObject var vm: ChargeLinkViewModel
    let palette: GlassPalette
    let canAdd: Bool
    @Binding var showQRShare: Bool

    var body: some View {
        let p = palette
        TimelineView(.periodic(from: .now, by: 1.0)) { context in
            let nowMs = Int64(context.date.timeIntervalSince1970 * 1000)
            let validInvite = vm.activeInvite.flatMap { $0.expiresAt > nowMs ? $0 : nil }
            let expiredInvite = vm.activeInvite != nil && validInvite == nil
            let roomCodeActive = vm.remoteDevices.isEmpty && !vm.pairLocked &&
                vm.roomCode.count == 8 && (vm.pairingExpiresAt <= 0 || vm.pairingExpiresAt > nowMs)
            let roomCodeExpired = vm.remoteDevices.isEmpty && !vm.pairLocked &&
                vm.roomCode.count == 8 && vm.pairingExpiresAt > 0 && vm.pairingExpiresAt <= nowMs
            let visibleCode = validInvite?.inviteCode ?? (roomCodeActive ? vm.roomCode : nil)
            let expiresAtMs: Int64 = validInvite?.expiresAt ?? (roomCodeActive ? vm.pairingExpiresAt : 0)
            let showExpiredBanner = visibleCode == nil && (expiredInvite || roomCodeExpired) && canAdd

            VStack(spacing: 12) {
                if let code = visibleCode {
                    let formatted = code.count == 8 ? "\(code.prefix(4)) \(code.suffix(4))" : code
                    let remainingSec = expiresAtMs > nowMs ? Int((expiresAtMs - nowMs) / 1000) : 0
                    HStack(spacing: 8) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(validInvite != nil ? NSLocalizedString("invite_code_short_hint", comment: "") : NSLocalizedString("initial_code_hint", comment: ""))
                                .font(.system(size: 11.5))
                                .foregroundStyle(p.inkSecondary)
                            Text(formatted)
                                .font(.system(size: 24, weight: .heavy, design: .monospaced))
                                .tracking(2.2)
                                .foregroundStyle(p.ink)
                            if remainingSec > 0 {
                                let mmss = String(format: "%02d:%02d", remainingSec / 60, remainingSec % 60)
                                Text(String(format: NSLocalizedString("pairing_expires_in", comment: ""), mmss))
                                    .font(.system(size: 11, weight: .semibold))
                                    .monospacedDigit()
                                    .foregroundStyle(remainingSec <= 90 ? p.warning : p.accent)
                            }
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
                                    .frame(width: 40, height: 40)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .disabled(vm.busy)
                            .accessibilityLabel(NSLocalizedString("pairing_btn_refresh_code", comment: ""))
                        }
                        Button {
                            CraftMotion.impactLight()
                            UIPasteboard.general.string = code
                            vm.showBanner(NSLocalizedString("msg_code_copied", comment: ""))
                        } label: {
                            Image(systemName: "doc.on.doc")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(p.accent)
                                .frame(width: 40, height: 40)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(NSLocalizedString("msg_code_copied", comment: ""))
                    }
                    .padding(14)
                    .background(p.accentContainer, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(p.accent.opacity(0.38), lineWidth: 0.9))
                    .magicBorderBeam(cornerRadius: 18, beamColor: p.accent, lineWidth: 1.5, duration: 3.6, active: true)
                } else if showExpiredBanner {
                    HStack(spacing: 10) {
                        Image(systemName: "clock.badge.exclamationmark")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(p.warning)
                        Text(NSLocalizedString("pairing_code_expired", comment: ""))
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(p.warning)
                        Spacer()
                        Button {
                            CraftMotion.impactLight()
                            Task { await vm.generateInvite() }
                        } label: {
                            Text(NSLocalizedString("pairing_btn_refresh_code", comment: ""))
                                .font(.system(size: 12, weight: .bold))
                                .foregroundStyle(p.warning)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(p.warningSurface, in: Capsule())
                                .overlay(Capsule().strokeBorder(p.warning.opacity(0.45), lineWidth: 0.8))
                        }
                        .buttonStyle(.plain)
                        .disabled(vm.busy)
                    }
                    .padding(12)
                    .background(p.warningSurface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(p.warning.opacity(0.42), lineWidth: 0.85))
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
            }
        }
    }
}
