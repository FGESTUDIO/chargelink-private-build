import SwiftUI
import UIKit

struct SettingsTabView: View {
    @ObservedObject var vm: ChargeLinkViewModel
    @ObservedObject var notifications: NotificationManager
    let palette: GlassPalette
    let animateEntrance: Bool
    @Binding var showServerSetup: Bool
    @Binding var showQRShare: Bool
    @Binding var showQRScanner: Bool
    @Binding var showShortcutsGuide: Bool
    @Binding var showLicenseSheet: Bool

    var body: some View {
        let p = palette

        // Self-Hosted Backend & Smart-Plug Webhook Card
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

            if vm.webhookConfigured {
                LiquidGlassPill(
                    label: NSLocalizedString("settings_webhook_active_pill", comment: ""),
                    accent: p.accent,
                    systemImage: "powerplug.fill"
                )
            }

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

            if vm.paired && vm.isServerConfigured && vm.webhookConfigured {
                CraftGlassButton(
                    title: vm.webhookTesting
                        ? NSLocalizedString("settings_btn_webhook_testing", comment: "")
                        : NSLocalizedString("settings_btn_webhook_test", comment: ""),
                    systemImage: "powerplug.fill",
                    accent: p.accent,
                    borderColor: p.accent.opacity(0.42),
                    enabled: !vm.webhookTesting,
                    loading: vm.webhookTesting,
                    action: { Task { await vm.testWebhook() } }
                )
            }
        }
        .staggeredCraft(index: 0, animate: animateEntrance)

        // Device Profile Card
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

        // Appearance Card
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

        // Notifications, Quiet Hours, 4-Step Self-Test & Event Timeline Card
        LiquidGlassCard {
            Text(NSLocalizedString("settings_health_title", comment: ""))
                .font(.system(size: 16.5, weight: .bold))
                .foregroundStyle(p.ink)
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Image(systemName: notifications.authorizationGranted ? "checkmark.circle.fill" : "bell.slash.fill")
                        .foregroundStyle(notifications.authorizationGranted ? p.accent : p.danger)
                    Text(notifications.authorizationGranted ? NSLocalizedString("health_notif_ready", comment: "") : NSLocalizedString("health_notif_blocked", comment: ""))
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundStyle(notifications.authorizationGranted ? p.accent : p.danger)
                }
                if !notifications.authorizationGranted {
                    CraftGlassButton(
                        title: NSLocalizedString("health_btn_open_settings", comment: ""),
                        systemImage: "gearshape.fill",
                        accent: p.danger,
                        surfaceTint: p.dangerSurface,
                        borderColor: p.danger.opacity(0.45),
                        action: {
                            if let url = URL(string: UIApplication.openSettingsURLString) {
                                UIApplication.shared.open(url)
                            }
                        }
                    )
                }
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
                        .accessibilityLabel(NSLocalizedString("quiet_hours_title", comment: ""))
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
                        vm.refreshLocalSnapshots()
                        vm.showBanner(NSLocalizedString("msg_local_test_sent", comment: ""))
                    }
                )
                CraftGlassButton(
                    title: NSLocalizedString("ios_shortcuts_btn", comment: ""),
                    systemImage: "sparkles",
                    action: { showShortcutsGuide = true }
                )
            }

            if vm.paired && vm.isServerConfigured {
                Divider().overlay(p.divider)

                CraftGlassButton(
                    title: vm.selfTestBusy
                        ? NSLocalizedString("diag_btn_self_testing", comment: "")
                        : NSLocalizedString("diag_btn_self_test", comment: ""),
                    systemImage: "stethoscope",
                    accent: p.accent,
                    borderColor: p.accent.opacity(0.42),
                    enabled: !vm.selfTestBusy,
                    loading: vm.selfTestBusy,
                    action: { Task { await vm.runEndToEndSelfTest() } }
                )

                if !vm.selfTestSteps.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(vm.selfTestSteps) { step in
                            let stepColor = self.stepColor(for: step.status, palette: p)
                            let iconName = self.stepIcon(for: step.status)
                            HStack(alignment: .top, spacing: 8) {
                                Image(systemName: iconName)
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(stepColor)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(step.title)
                                        .font(.system(size: 12.5, weight: .semibold))
                                        .foregroundStyle(p.ink)
                                    if !step.detail.isEmpty {
                                        Text(step.detail)
                                            .font(.system(size: 11.5))
                                            .foregroundStyle(stepColor)
                                    }
                                }
                            }
                        }
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(p.chipFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(p.divider, lineWidth: 0.75))
                }
            }

            Divider().overlay(p.divider)

            // Persistent Diagnostic Event Timeline
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text(NSLocalizedString("diag_timeline_title", comment: ""))
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundStyle(p.ink)
                    Spacer()
                    Button {
                        CraftMotion.impactLight()
                        vm.copyDiagnosticReport()
                    } label: {
                        Label(NSLocalizedString("diag_timeline_copy", comment: ""), systemImage: "doc.on.doc")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(p.accent)
                    }
                    .buttonStyle(.plain)
                    if !vm.diagnosticEvents.isEmpty {
                        Button {
                            CraftMotion.impactLight()
                            vm.clearDiagnosticTimeline()
                        } label: {
                            Text(NSLocalizedString("diag_timeline_clear", comment: ""))
                                .font(.system(size: 11.5, weight: .semibold))
                                .foregroundStyle(p.inkSecondary)
                        }
                        .buttonStyle(.plain)
                    }
                }

                if vm.diagnosticEvents.isEmpty {
                    Text(NSLocalizedString("diag_timeline_empty", comment: ""))
                        .font(.system(size: 12))
                        .foregroundStyle(p.inkSecondary)
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(vm.diagnosticEvents.prefix(6)) { ev in
                            let evColor = self.eventColor(for: ev.level, palette: p)
                            HStack(alignment: .top, spacing: 6) {
                                Text(Date(timeIntervalSince1970: Double(ev.timestampMs) / 1000.0).formatted(.dateTime.hour().minute().second()))
                                    .font(.system(size: 10.5, design: .monospaced))
                                    .foregroundStyle(p.inkSecondary)
                                Text(ev.category)
                                    .font(.system(size: 10, weight: .bold, design: .monospaced))
                                    .foregroundStyle(evColor)
                                Text(ev.summary)
                                    .font(.system(size: 11))
                                    .foregroundStyle(p.ink)
                                    .lineLimit(2)
                                Spacer(minLength: 0)
                            }
                        }
                    }
                    .padding(10)
                    .background(p.chipFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }
        }
        .staggeredCraft(index: 3, animate: animateEntrance)

        // Security & Privacy Card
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

        // About Card
        LiquidGlassCard {
            HStack(alignment: .center, spacing: 10) {
                Image("FGESTUDIOLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(height: 18)
                    .accessibilityLabel("FGESTUDIO")
                Spacer()
                let appVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "3.3.0"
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

    private func stepColor(for status: SelfTestStepStatus, palette p: GlassPalette) -> Color {
        switch status {
        case .pass: return p.accent
        case .warn: return p.warning
        case .fail: return p.danger
        case .running: return p.inkSecondary
        }
    }

    private func stepIcon(for status: SelfTestStepStatus) -> String {
        switch status {
        case .pass: return "checkmark.circle.fill"
        case .warn: return "exclamationmark.triangle.fill"
        case .fail: return "xmark.circle.fill"
        case .running: return "hourglass"
        }
    }

    private func eventColor(for level: DiagnosticLevel, palette p: GlassPalette) -> Color {
        switch level {
        case .ok: return p.accent
        case .warn: return p.warning
        case .error: return p.danger
        case .info: return p.inkSecondary
        }
    }
}
