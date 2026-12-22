import SwiftUI

struct GlassPalette {
    let isDark: Bool
    let backdrop: Color
    let orbPrimary: Color
    let orbSecondary: Color
    let orbAccent: Color
    let energyStart: Color
    let energyMid: Color
    let energyEnd: Color
    let accent: Color
    let warning: Color
    let danger: Color
    let ink: Color
    let inkSecondary: Color

    static func forScheme(_ scheme: ColorScheme) -> GlassPalette {
        if scheme == .dark {
            return GlassPalette(
                isDark: true,
                backdrop: Color(red: 0.024, green: 0.051, blue: 0.039),
                orbPrimary: Color(red: 0.0, green: 0.84, blue: 0.50),
                orbSecondary: Color(red: 0.05, green: 0.65, blue: 0.91),
                orbAccent: Color(red: 0.02, green: 0.59, blue: 0.41),
                energyStart: Color(red: 0.49, green: 0.98, blue: 0.82),
                energyMid: Color(red: 0.10, green: 0.90, blue: 0.55),
                energyEnd: Color(red: 0.0, green: 0.66, blue: 0.39),
                accent: Color(red: 0.17, green: 0.94, blue: 0.60),
                warning: Color(red: 1.0, green: 0.82, blue: 0.47),
                danger: Color(red: 1.0, green: 0.56, blue: 0.53),
                ink: Color(red: 0.95, green: 0.98, blue: 0.96),
                inkSecondary: Color(red: 0.61, green: 0.71, blue: 0.66)
            )
        } else {
            return GlassPalette(
                isDark: false,
                backdrop: Color(red: 0.925, green: 0.957, blue: 0.941),
                orbPrimary: Color(red: 0.06, green: 0.73, blue: 0.51),
                orbSecondary: Color(red: 0.22, green: 0.74, blue: 0.97),
                orbAccent: Color(red: 0.20, green: 0.83, blue: 0.60),
                energyStart: Color(red: 0.49, green: 0.98, blue: 0.82),
                energyMid: Color(red: 0.10, green: 0.90, blue: 0.55),
                energyEnd: Color(red: 0.0, green: 0.66, blue: 0.39),
                accent: Color(red: 0.0, green: 0.60, blue: 0.36),
                warning: Color(red: 0.57, green: 0.37, blue: 0.0),
                danger: Color(red: 0.77, green: 0.14, blue: 0.11),
                ink: Color(red: 0.05, green: 0.12, blue: 0.10),
                inkSecondary: Color(red: 0.33, green: 0.42, blue: 0.38)
            )
        }
    }
}

struct LiquidGlassBackdrop: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        ZStack {
            p.backdrop.ignoresSafeArea()
            GeometryReader { geo in
                ZStack {
                    Circle()
                        .fill(p.orbPrimary.opacity(p.isDark ? 0.24 : 0.22))
                        .frame(width: geo.size.width * 0.95)
                        .blur(radius: 85)
                        .offset(x: -geo.size.width * 0.32, y: -geo.size.height * 0.28)
                    Circle()
                        .fill(p.orbSecondary.opacity(0.17))
                        .frame(width: geo.size.width * 0.80)
                        .blur(radius: 85)
                        .offset(x: geo.size.width * 0.38, y: -geo.size.height * 0.08)
                    Circle()
                        .fill(p.orbAccent.opacity(0.19))
                        .frame(width: geo.size.width * 0.88)
                        .blur(radius: 90)
                        .offset(x: -geo.size.width * 0.08, y: geo.size.height * 0.36)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .ignoresSafeArea()
        }
    }
}

/// Uses Apple's official native Liquid Glass (`.glassEffect(_:in:)`) on iOS 26+ when compiled
/// with Xcode 26/27 SDK, and falls back smoothly to frosted `.ultraThinMaterial` on iOS 17–18.
struct LiquidGlassCard<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    var cornerRadius: CGFloat = 26
    var strong: Bool = false
    @ViewBuilder let content: () -> Content

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        let inner = VStack(alignment: .leading, spacing: 14) {
            content()
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)

        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            inner
                .glassEffect(
                    strong ? .regular.tint(p.accent.opacity(p.isDark ? 0.08 : 0.05)) : .regular,
                    in: shape
                )
        } else {
            legacyCard(inner: inner, shape: shape, palette: p)
        }
        #else
        legacyCard(inner: inner, shape: shape, palette: p)
        #endif
    }

    @ViewBuilder
    private func legacyCard<V: View>(inner: V, shape: RoundedRectangle, palette p: GlassPalette) -> some View {
        inner
            .background(
                ZStack {
                    shape.fill(strong ? .regularMaterial : .ultraThinMaterial)
                    shape.fill(
                        LinearGradient(
                            colors: p.isDark
                                ? [Color.white.opacity(0.10), Color.white.opacity(0.02)]
                                : [Color.white.opacity(0.60), Color.white.opacity(0.24)],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                }
            )
            .overlay(
                shape.strokeBorder(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(p.isDark ? 0.36 : 0.92),
                            Color.white.opacity(p.isDark ? 0.08 : 0.35),
                            p.accent.opacity(p.isDark ? 0.35 : 0.28),
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 1
                )
            )
            .shadow(
                color: Color.black.opacity(p.isDark ? 0.32 : 0.08),
                radius: 18,
                x: 0,
                y: 10
            )
    }
}

struct LiquidGlassPill: View {
    let label: String
    let accent: Color
    var showDot: Bool = false
    var systemImage: String? = nil

    var body: some View {
        let row = HStack(spacing: 6) {
            if showDot {
                Circle()
                    .fill(accent)
                    .frame(width: 6.5, height: 6.5)
            }
            if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(accent)
            }
            Text(label)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(accent)
                .lineLimit(1)
        }
        .padding(.horizontal, 11)
        .padding(.vertical, 6)

        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            row.glassEffect(.regular.tint(accent.opacity(0.18)), in: Capsule())
        } else {
            row
                .background(accent.opacity(0.16), in: Capsule())
                .overlay(Capsule().strokeBorder(accent.opacity(0.38), lineWidth: 0.8))
        }
        #else
        row
            .background(accent.opacity(0.16), in: Capsule())
            .overlay(Capsule().strokeBorder(accent.opacity(0.38), lineWidth: 0.8))
        #endif
    }
}

struct EnergyRingHeroView: View {
    let battery: BatterySnapshot
    let threshold: Int
    let reminderIntervalMinutes: Int
    let monitoring: Bool

    @State private var pulse = false

    var body: some View {
        let reached = battery.charging && battery.level >= threshold
        let shape = RoundedRectangle(cornerRadius: 30, style: .continuous)
        let progress = Double(min(max(battery.level, 0), 100)) / 100.0
        let targetAngle = (-90.0 + 360.0 * (Double(threshold) / 100.0)) * .pi / 180.0

        HStack(spacing: 18) {
            ZStack {
                Circle()
                    .stroke(Color.white.opacity(0.18), lineWidth: 11)
                Circle()
                    .trim(from: 0, to: max(progress, battery.level > 0 ? 0.02 : 0))
                    .stroke(
                        AngularGradient(
                            colors: reached
                                ? [Color.yellow, Color.orange, Color(red: 0.10, green: 0.90, blue: 0.55)]
                                : [Color(red: 0.49, green: 0.98, blue: 0.82), Color(red: 0.10, green: 0.90, blue: 0.55), Color(red: 0.0, green: 0.66, blue: 0.39)],
                            center: .center,
                            startAngle: .degrees(-90),
                            endAngle: .degrees(270)
                        ),
                        style: StrokeStyle(lineWidth: 11, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
                    .animation(.easeInOut(duration: 0.6), value: progress)

                // Target threshold jewel marker on the ring perimeter
                GeometryReader { geo in
                    let radius = min(geo.size.width, geo.size.height) / 2
                    let cx = geo.size.width / 2 + CGFloat(cos(targetAngle)) * radius
                    let cy = geo.size.height / 2 + CGFloat(sin(targetAngle)) * radius
                    ZStack {
                        Circle()
                            .fill(Color(red: 0.04, green: 0.09, blue: 0.07))
                            .frame(width: 14, height: 14)
                        Circle()
                            .fill(reached ? Color.yellow : Color.white)
                            .frame(width: 9.5, height: 9.5)
                    }
                    .position(x: cx, y: cy)
                }

                VStack(spacing: 2) {
                    if battery.charging {
                        Image(systemName: "bolt.fill")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(reached ? Color.yellow : Color(red: 0.10, green: 0.90, blue: 0.55))
                    }
                    Text("\(battery.level)%")
                        .font(.system(size: 29, weight: .heavy, design: .rounded))
                        .foregroundStyle(.white)
                    Text(String(format: NSLocalizedString("hero_target_tag", comment: ""), threshold))
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(Color(red: 0.64, green: 0.77, blue: 0.72))
                }
            }
            .frame(width: 116, height: 116)
            .padding(6)

            VStack(alignment: .leading, spacing: 8) {
                let badgeColor: Color = reached
                    ? .yellow
                    : (battery.charging ? Color(red: 0.10, green: 0.90, blue: 0.55) : Color(red: 0.66, green: 0.77, blue: 0.73))
                let badgeText = reached
                    ? NSLocalizedString("hero_state_reached", comment: "")
                    : (battery.charging ? NSLocalizedString("device_state_charging", comment: "") : NSLocalizedString("hero_state_unplugged", comment: ""))

                LiquidGlassPill(label: badgeText, accent: badgeColor, showDot: true)

                Text(statusDescription(reached: reached))
                    .font(.system(size: 13.5, weight: .medium))
                    .foregroundStyle(Color(red: 0.91, green: 0.96, blue: 0.93))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(22)
        .background(
            ZStack {
                shape.fill(
                    LinearGradient(
                        colors: [Color(red: 0.06, green: 0.14, blue: 0.11), Color(red: 0.03, green: 0.08, blue: 0.06)],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                RadialGradient(
                    colors: [
                        (reached ? Color.yellow : Color(red: 0.10, green: 0.90, blue: 0.55))
                            .opacity(battery.charging ? (pulse ? 0.36 : 0.18) : 0.12),
                        Color.clear,
                    ],
                    center: .leading,
                    startRadius: 10,
                    endRadius: 210
                )
                .clipShape(shape)
            }
        )
        .overlay(
            shape.strokeBorder(
                LinearGradient(
                    colors: [Color(red: 0.45, green: 0.98, blue: 0.77).opacity(0.45), Color.white.opacity(0.14)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                ),
                lineWidth: 1.2
            )
        )
        .shadow(color: Color.black.opacity(0.28), radius: 20, x: 0, y: 10)
        .onAppear {
            withAnimation(.easeInOut(duration: 1.8).repeatForever(autoreverses: true)) {
                pulse = true
            }
        }
    }

    private func statusDescription(reached: Bool) -> String {
        if !monitoring { return NSLocalizedString("hero_desc_paused", comment: "") }
        if reached { return String(format: NSLocalizedString("hero_desc_alerting", comment: ""), reminderIntervalMinutes) }
        if battery.charging { return String(format: NSLocalizedString("hero_desc_remaining", comment: ""), max(0, threshold - battery.level)) }
        return String(format: NSLocalizedString("hero_desc_standby", comment: ""), threshold)
    }
}

struct PeerDeviceRowView: View {
    @Environment(\.colorScheme) private var colorScheme
    let device: RemoteDevice

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let reached = device.charging && device.batteryLevel >= device.threshold
        let accent: Color = reached ? p.warning : (device.charging ? p.accent : p.inkSecondary)
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)

        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                ZStack {
                    Circle()
                        .fill(accent.opacity(0.16))
                        .frame(width: 42, height: 42)
                    Image(systemName: iconSymbol(device.resolvedIcon))
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(accent)
                }

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(device.name)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(p.ink)
                            .lineLimit(1)
                        Text(device.resolvedPlatform == "ios" ? "iOS" : "Android")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(p.inkSecondary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(p.inkSecondary.opacity(0.14), in: Capsule())
                        if device.charging {
                            Image(systemName: "bolt.fill")
                                .font(.system(size: 12))
                                .foregroundStyle(reached ? p.warning : p.accent)
                        }
                    }
                    let stateText = reached
                        ? NSLocalizedString("device_state_reached", comment: "")
                        : (device.charging ? NSLocalizedString("device_state_charging", comment: "") : NSLocalizedString("device_state_idle", comment: ""))
                    let pushText = device.pushReady
                        ? NSLocalizedString("device_push_ready", comment: "")
                        : NSLocalizedString("device_push_pending", comment: "")
                    Text("\(stateText) · \(relativeTime(device.lastSeen)) · \(pushText)")
                        .font(.system(size: 12))
                        .foregroundStyle(device.pushReady ? p.inkSecondary : p.danger)
                        .lineLimit(1)
                }

                Spacer()

                VStack(alignment: .trailing, spacing: 1) {
                    Text("\(device.batteryLevel)%")
                        .font(.system(size: 19, weight: .bold, design: .rounded))
                        .foregroundStyle(reached ? p.warning : p.ink)
                    Text(String(format: NSLocalizedString("device_target_short", comment: ""), device.threshold))
                        .font(.system(size: 11))
                        .foregroundStyle(p.inkSecondary)
                }
            }

            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(p.isDark ? Color.white.opacity(0.16) : Color.black.opacity(0.08))
                    Capsule()
                        .fill(
                            LinearGradient(
                                colors: reached
                                    ? [Color.orange, Color.yellow]
                                    : (device.charging ? [p.energyEnd, p.energyMid, p.energyStart] : [p.inkSecondary.opacity(0.6), p.inkSecondary]),
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                        )
                        .frame(width: geo.size.width * CGFloat(min(max(device.batteryLevel, 0), 100)) / 100.0)
                    Rectangle()
                        .fill(p.isDark ? Color.white : Color.black)
                        .frame(width: 2, height: 8)
                        .offset(x: max(2, min(geo.size.width - 4, geo.size.width * CGFloat(device.threshold) / 100.0)))
                }
            }
            .frame(height: 8)
        }
        .padding(14)
        .background(p.isDark ? Color.white.opacity(0.07) : Color.white.opacity(0.55), in: shape)
        .overlay(shape.strokeBorder(reached ? p.warning.opacity(0.45) : Color.white.opacity(p.isDark ? 0.14 : 0.7), lineWidth: 0.8))
    }

    private func iconSymbol(_ icon: String) -> String {
        switch icon {
        case "ipad", "tablet": return "ipad"
        case "iphone": return "iphone"
        default: return "iphone"
        }
    }

    private func relativeTime(_ ms: Int64) -> String {
        guard ms > 0 else { return NSLocalizedString("device_never_synced", comment: "") }
        let formatter = RelativeDateTimeFormatter()
        formatter.unitsStyle = .abbreviated
        return formatter.localizedString(for: Date(timeIntervalSince1970: Double(ms) / 1000.0), relativeTo: Date())
    }
}

/// Floating Liquid Glass tab dock. Uses native iOS 26 `GlassEffectContainer` + interactive
/// `.glassEffect` with matched-geometry morphing when available, and `.ultraThinMaterial` on iOS 17–18.
struct LiquidGlassDock: View {
    @Environment(\.colorScheme) private var colorScheme
    @Namespace private var dockNamespace
    @Binding var selectedTab: Int

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let tabs: [(Int, String, String)] = [
            (0, NSLocalizedString("nav_home", comment: ""), "house.fill"),
            (1, NSLocalizedString("nav_devices", comment: ""), "ipad.and.iphone"),
            (2, NSLocalizedString("nav_settings", comment: ""), "slider.horizontal.3"),
        ]

        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            GlassEffectContainer(spacing: 8) {
                HStack(spacing: 6) {
                    ForEach(tabs, id: \.0) { index, title, symbol in
                        let active = selectedTab == index
                        Button {
                            withAnimation(.spring(response: 0.32, dampingFraction: 0.78)) {
                                selectedTab = index
                            }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: symbol)
                                    .font(.system(size: 16, weight: .semibold))
                                Text(title)
                                    .font(.system(size: 13, weight: active ? .bold : .medium))
                                    .lineLimit(1)
                            }
                            .foregroundStyle(active ? p.accent : p.inkSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background {
                                if active {
                                    Capsule()
                                        .fill(p.accent.opacity(0.18))
                                        .matchedGeometryEffect(id: "dock_active", in: dockNamespace)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(7)
                .glassEffect(.regular.interactive(), in: Capsule())
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 8)
        } else {
            legacyDock(tabs: tabs, palette: p)
        }
        #else
        legacyDock(tabs: tabs, palette: p)
        #endif
    }

    @ViewBuilder
    private func legacyDock(tabs: [(Int, String, String)], palette p: GlassPalette) -> some View {
        HStack(spacing: 6) {
            ForEach(tabs, id: \.0) { index, title, symbol in
                let active = selectedTab == index
                Button {
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.8)) {
                        selectedTab = index
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: symbol)
                            .font(.system(size: 16, weight: .semibold))
                        Text(title)
                            .font(.system(size: 13, weight: active ? .bold : .medium))
                            .lineLimit(1)
                    }
                    .foregroundStyle(active ? p.accent : p.inkSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(
                        Capsule()
                            .fill(active ? p.accent.opacity(0.18) : Color.clear)
                    )
                    .overlay(
                        Capsule()
                            .strokeBorder(active ? p.accent.opacity(0.42) : Color.clear, lineWidth: 0.8)
                    )
                }
                .buttonStyle(.plain)
            }
        }
        .padding(7)
        .background(.ultraThinMaterial, in: Capsule())
        .overlay(
            Capsule()
                .strokeBorder(
                    LinearGradient(
                        colors: [Color.white.opacity(p.isDark ? 0.34 : 0.9), p.accent.opacity(0.28)],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 1
                )
        )
        .shadow(color: Color.black.opacity(p.isDark ? 0.40 : 0.14), radius: 22, x: 0, y: 10)
        .padding(.horizontal, 20)
        .padding(.bottom, 8)
    }
}
