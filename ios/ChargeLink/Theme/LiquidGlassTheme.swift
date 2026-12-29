import SwiftUI

struct GlassPalette {
    let isDark: Bool
    let backdrop: Color
    let backdropSecondary: Color
    let orbPrimary: Color
    let orbSecondary: Color
    let orbAccent: Color
    let heroFillTop: Color
    let heroFillBottom: Color
    let heroInk: Color
    let heroInkSecondary: Color
    let ringTrack: Color
    let energyStart: Color
    let energyMid: Color
    let energyEnd: Color
    let accent: Color
    let accentContainer: Color
    let warning: Color
    let warningSurface: Color
    let danger: Color
    let dangerSurface: Color
    let ink: Color
    let inkSecondary: Color
    let divider: Color
    let chipFill: Color

    /// Obsidian Titanium (Dark) & Porcelain Optical Glass (Light) matching Android v2.3.0 WCAG AA tokens.
    static func forScheme(_ scheme: ColorScheme) -> GlassPalette {
        if scheme == .dark {
            return GlassPalette(
                isDark: true,
                backdrop: Color(red: 0.035, green: 0.039, blue: 0.051),
                backdropSecondary: Color(red: 0.063, green: 0.075, blue: 0.098),
                orbPrimary: Color(red: 0.188, green: 0.820, blue: 0.345),
                orbSecondary: Color(red: 0.227, green: 0.271, blue: 0.337),
                orbAccent: Color(red: 0.157, green: 0.192, blue: 0.243),
                heroFillTop: Color(red: 0.086, green: 0.098, blue: 0.125),
                heroFillBottom: Color(red: 0.055, green: 0.063, blue: 0.082),
                heroInk: Color(red: 0.961, green: 0.969, blue: 0.980),
                heroInkSecondary: Color(red: 0.604, green: 0.639, blue: 0.698),
                ringTrack: Color.white.opacity(0.14),
                energyStart: Color(red: 0.431, green: 0.949, blue: 0.604),
                energyMid: Color(red: 0.188, green: 0.820, blue: 0.345),
                energyEnd: Color(red: 0.102, green: 0.620, blue: 0.259),
                accent: Color(red: 0.188, green: 0.820, blue: 0.345),
                accentContainer: Color(red: 0.188, green: 0.820, blue: 0.345).opacity(0.15),
                warning: Color(red: 1.0, green: 0.702, blue: 0.251),
                warningSurface: Color(red: 1.0, green: 0.624, blue: 0.039).opacity(0.16),
                danger: Color(red: 1.0, green: 0.412, blue: 0.380),
                dangerSurface: Color(red: 1.0, green: 0.271, blue: 0.227).opacity(0.16),
                ink: Color(red: 0.953, green: 0.961, blue: 0.973),
                inkSecondary: Color(red: 0.604, green: 0.639, blue: 0.698),
                divider: Color.white.opacity(0.12),
                chipFill: Color.white.opacity(0.09)
            )
        } else {
            return GlassPalette(
                isDark: false,
                backdrop: Color(red: 0.949, green: 0.953, blue: 0.969),
                backdropSecondary: Color(red: 0.906, green: 0.918, blue: 0.937),
                orbPrimary: Color(red: 0.086, green: 0.639, blue: 0.290),
                orbSecondary: Color(red: 0.796, green: 0.835, blue: 0.882),
                orbAccent: Color(red: 0.863, green: 0.894, blue: 0.933),
                heroFillTop: Color.white.opacity(0.92),
                heroFillBottom: Color(red: 0.953, green: 0.961, blue: 0.976).opacity(0.84),
                heroInk: Color(red: 0.067, green: 0.075, blue: 0.094),
                heroInkSecondary: Color(red: 0.337, green: 0.369, blue: 0.420),
                ringTrack: Color(red: 0.067, green: 0.075, blue: 0.094).opacity(0.10),
                energyStart: Color(red: 0.290, green: 0.871, blue: 0.502),
                energyMid: Color(red: 0.086, green: 0.639, blue: 0.290),
                energyEnd: Color(red: 0.055, green: 0.486, blue: 0.227),
                accent: Color(red: 0.055, green: 0.502, blue: 0.231),
                accentContainer: Color(red: 0.055, green: 0.502, blue: 0.231).opacity(0.11),
                warning: Color(red: 0.639, green: 0.322, blue: 0.0),
                warningSurface: Color(red: 1.0, green: 0.584, blue: 0.0).opacity(0.12),
                danger: Color(red: 0.773, green: 0.133, blue: 0.122),
                dangerSurface: Color(red: 0.937, green: 0.267, blue: 0.267).opacity(0.11),
                ink: Color(red: 0.067, green: 0.075, blue: 0.094),
                inkSecondary: Color(red: 0.329, green: 0.361, blue: 0.412),
                divider: Color(red: 0.067, green: 0.075, blue: 0.094).opacity(0.10),
                chipFill: Color(red: 0.067, green: 0.075, blue: 0.094).opacity(0.06)
            )
        }
    }
}

/// Architectural skylight backdrop with state-responsive light field and static DotPattern matrix.
struct LiquidGlassBackdrop: View {
    @Environment(\.colorScheme) private var colorScheme
    var charging: Bool = false
    var reached: Bool = false

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let stateLight: Color = reached
            ? Color(red: 1.0, green: 0.624, blue: 0.039)
            : (charging ? p.orbPrimary : p.orbSecondary)

        ZStack {
            LinearGradient(
                colors: [p.backdropSecondary, p.backdrop],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            GeometryReader { geo in
                ZStack {
                    Circle()
                        .fill(
                            stateLight.opacity(
                                reached ? (p.isDark ? 0.26 : 0.20)
                                    : (charging ? (p.isDark ? 0.24 : 0.18) : (p.isDark ? 0.22 : 0.24))
                            )
                        )
                        .frame(width: geo.size.width * 1.1)
                        .blur(radius: 90)
                        .offset(x: -geo.size.width * 0.26, y: -geo.size.height * 0.38)
                        .animation(.easeInOut(duration: 0.9), value: charging)
                        .animation(.easeInOut(duration: 0.9), value: reached)

                    Circle()
                        .fill(p.orbAccent.opacity(p.isDark ? 0.32 : 0.42))
                        .frame(width: geo.size.width * 0.95)
                        .blur(radius: 95)
                        .offset(x: geo.size.width * 0.32, y: geo.size.height * 0.34)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .ignoresSafeArea()

            // Static architectural DotPattern matrix giving glass cards & dock tangible depth
            Canvas { ctx, size in
                let step: CGFloat = 22
                let dotR: CGFloat = 1.05
                let baseColor = p.isDark ? Color.white : p.ink
                let maxAlpha: Double = p.isDark ? 0.085 : 0.075
                let cx = size.width * 0.5
                let cy = size.height * 0.24
                let maxDist = max(1, size.width * 0.85)
                var y = step * 0.5
                while y < size.height * 0.72 {
                    var x = step * 0.5
                    while x < size.width {
                        let dx = x - cx
                        let dy = (y - cy) * 0.85
                        let dist = sqrt(dx * dx + dy * dy)
                        let falloff = max(0, min(1, 1.0 - dist / maxDist))
                        if falloff > 0.08 {
                            let rect = CGRect(x: x - dotR, y: y - dotR, width: dotR * 2, height: dotR * 2)
                            ctx.fill(Path(ellipseIn: rect), with: .color(baseColor.opacity(maxAlpha * Double(falloff * falloff))))
                        }
                        x += step
                    }
                    y += step
                }
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)
        }
    }
}

/// Uses Apple's official native Liquid Glass (`.glassEffect(_:in:)`) on iOS 26+ when compiled
/// with Xcode 26/27 SDK, and falls back smoothly to smoked frosted material on iOS 17–18.
struct LiquidGlassCard<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    var cornerRadius: CGFloat = 24
    var strong: Bool = false
    @ViewBuilder let content: () -> Content

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        let inner = VStack(alignment: .leading, spacing: 13) {
            content()
        }
        .padding(18)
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
                                ? [Color(red: 0.08, green: 0.10, blue: 0.14).opacity(strong ? 0.68 : 0.56), Color(red: 0.05, green: 0.07, blue: 0.10).opacity(strong ? 0.78 : 0.68)]
                                : [Color.white.opacity(strong ? 0.86 : 0.74), Color(red: 0.96, green: 0.97, blue: 0.99).opacity(strong ? 0.72 : 0.58)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                }
            )
            .overlay(alignment: .top) {
                Rectangle()
                    .fill(
                        LinearGradient(
                            colors: [.clear, Color.white.opacity(p.isDark ? 0.24 : 0.92), .clear],
                            startPoint: .leading,
                            endPoint: .trailing
                        )
                    )
                    .frame(height: 0.9)
                    .padding(.horizontal, cornerRadius * 0.6)
            }
            .overlay(
                shape.strokeBorder(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(p.isDark ? 0.28 : 0.95),
                            Color.white.opacity(p.isDark ? 0.08 : 0.45),
                            Color.white.opacity(p.isDark ? 0.16 : 0.24),
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 0.85
                )
            )
            .shadow(
                color: Color.black.opacity(p.isDark ? 0.30 : 0.06),
                radius: 16,
                x: 0,
                y: 8
            )
    }
}

struct LiquidGlassPill: View {
    let label: String
    let accent: Color
    var showDot: Bool = false
    var pulseDot: Bool = false
    var systemImage: String? = nil

    var body: some View {
        let row = HStack(spacing: 5) {
            if showDot {
                PulsingBeacon(color: accent, active: pulseDot, size: 5.5)
            }
            if let systemImage {
                Image(systemName: systemImage)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(accent)
            }
            Text(label)
                .font(.system(size: 11.5, weight: .semibold))
                .foregroundStyle(accent)
                .lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 5)

        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            row.glassEffect(.regular.tint(accent.opacity(0.16)), in: Capsule())
        } else {
            row
                .background(accent.opacity(0.14), in: Capsule())
                .overlay(Capsule().strokeBorder(accent.opacity(0.32), lineWidth: 0.8))
        }
        #else
        row
            .background(accent.opacity(0.14), in: Capsule())
            .overlay(Capsule().strokeBorder(accent.opacity(0.32), lineWidth: 0.8))
        #endif
    }
}

/// v2.3.0 Flagship Watch-Bezel Precision Instrument Hero (60 radial ticks, liquid crystal wave core,
/// rolling odometer numerals, Magic UI BorderBeam when charging/reached, and 3-column Bento telemetry strip).
struct EnergyRingHeroView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let battery: BatterySnapshot
    let threshold: Int
    let reminderIntervalMinutes: Int
    let monitoring: Bool
    var peerCount: Int = 0
    var onTap: (() -> Void)? = nil

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let reached = battery.charging && battery.level >= threshold
        let shape = RoundedRectangle(cornerRadius: 30, style: .continuous)
        let progress = Double(min(max(battery.level, 0), 100)) / 100.0
        let targetProgress = Double(min(max(threshold, 50), 100)) / 100.0
        let activeAccent: Color = !monitoring ? p.heroInkSecondary : (reached ? p.warning : p.accent)
        let animateLive = battery.charging && !reduceMotion

        let cardContent = VStack(spacing: 14) {
            // Top Instrument Status Bar
            HStack {
                let badgeColor: Color = !monitoring
                    ? p.heroInkSecondary
                    : (reached ? p.warning : (battery.charging ? p.accent : p.heroInkSecondary))
                let badgeText: String = !monitoring
                    ? NSLocalizedString("home_monitor_off", comment: "")
                    : (reached
                        ? NSLocalizedString("hero_state_reached", comment: "")
                        : (battery.charging
                            ? NSLocalizedString("device_state_charging", comment: "")
                            : NSLocalizedString("hero_state_unplugged", comment: "")))

                LiquidGlassPill(
                    label: badgeText,
                    accent: badgeColor,
                    showDot: monitoring,
                    pulseDot: monitoring && (battery.charging || reached)
                )

                Spacer()

                Text(monitoring ? NSLocalizedString("home_monitor_on", comment: "") : NSLocalizedString("home_monitor_off", comment: ""))
                    .font(.system(size: 11.5, weight: .semibold))
                    .foregroundStyle(monitoring ? p.accent : p.heroInkSecondary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4.5)
                    .background(monitoring ? p.accentContainer : p.chipFill, in: Capsule())
                    .overlay(
                        Capsule().strokeBorder(monitoring ? p.accent.opacity(0.35) : p.divider, lineWidth: 0.75)
                    )
            }

            // Centerpiece 186pt 60-Tick Precision Watch-Bezel Dial
            ZStack {
                TimelineView(.animation(paused: !animateLive)) { context in
                    let t = context.date.timeIntervalSinceReferenceDate
                    let wavePhase = animateLive ? (t.truncatingRemainder(dividingBy: 3.2) / 3.2) * 2.0 * .pi : 0.0
                    let orbitAngle = animateLive ? (t.truncatingRemainder(dividingBy: 3.6) / 3.6) * 360.0 : 0.0

                    Canvas { ctx, size in
                        let center = CGPoint(x: size.width / 2, y: size.height / 2)
                        let minDim = min(size.width, size.height)
                        let tickOuterR = minDim / 2 - 2
                        let tickCount = 60
                        let activeTicks = Int((progress * Double(tickCount)).rounded())
                        let targetTick = Int((targetProgress * Double(tickCount)).rounded())
                        let litBase = p.isDark ? p.energyStart : p.energyMid
                        let targetTickColor = reached ? p.warning : (p.isDark ? Color.white : p.heroInk)
                        let photonCore = p.isDark ? Color.white : p.accent

                        // 60 precision radial ticks
                        for i in 0..<tickCount {
                            let isMajor = i % 5 == 0
                            let tickLen: CGFloat = isMajor ? 7.5 : 4.2
                            let rad = (-90.0 + Double(i) * (360.0 / Double(tickCount))) * .pi / 180.0
                            let cosA = CGFloat(cos(rad))
                            let sinA = CGFloat(sin(rad))
                            let start = CGPoint(x: center.x + (tickOuterR - tickLen) * cosA, y: center.y + (tickOuterR - tickLen) * sinA)
                            let end = CGPoint(x: center.x + tickOuterR * cosA, y: center.y + tickOuterR * sinA)
                            let isTarget = i == targetTick % tickCount
                            let isLit = i <= activeTicks && battery.level > 0
                            let color: Color
                            if isTarget {
                                color = targetTickColor
                            } else if isLit && reached {
                                color = p.warning.opacity(isMajor ? 0.95 : 0.72)
                            } else if isLit {
                                color = litBase.opacity(isMajor ? 0.95 : 0.68)
                            } else {
                                color = p.ringTrack.opacity(isMajor ? 0.75 : 0.42)
                            }
                            var tickPath = Path()
                            tickPath.move(to: start)
                            tickPath.addLine(to: end)
                            ctx.stroke(
                                tickPath,
                                with: .color(color),
                                style: StrokeStyle(lineWidth: isTarget ? 2.4 : (isMajor ? 1.6 : 1.0), lineCap: .round)
                            )
                        }

                        // Inner ring geometry
                        let strokeW: CGFloat = 8.5
                        let inset: CGFloat = 17
                        let arcRadius = (minDim - inset * 2) / 2
                        let innerRadius = arcRadius - strokeW * 0.85

                        // Translucent liquid-crystal fluid core clipped to inner circle
                        if innerRadius > 10 {
                            let innerRect = CGRect(
                                x: center.x - innerRadius,
                                y: center.y - innerRadius,
                                width: innerRadius * 2,
                                height: innerRadius * 2
                            )
                            let circlePath = Path(ellipseIn: innerRect)
                            ctx.fill(
                                circlePath,
                                with: .color(p.isDark ? Color(red: 0.035, green: 0.047, blue: 0.071).opacity(0.45) : Color.white.opacity(0.50))
                            )
                            ctx.drawLayer { layer in
                                layer.clip(to: circlePath)
                                let topY = center.y + innerRadius - (innerRadius * 2 * CGFloat(progress))
                                let waveAmp: CGFloat = battery.charging ? 4.4 : 1.5
                                let fluidColor = reached ? p.warning : (battery.charging ? p.energyMid : p.accent)
                                var wavePath = Path()
                                wavePath.move(to: CGPoint(x: center.x - innerRadius, y: center.y + innerRadius))
                                let steps = 32
                                for stepIdx in 0...steps {
                                    let frac = Double(stepIdx) / Double(steps)
                                    let x = center.x - innerRadius + CGFloat(frac) * innerRadius * 2
                                    let y = topY + CGFloat(sin(frac * 2.0 * .pi + wavePhase)) * waveAmp
                                    wavePath.addLine(to: CGPoint(x: x, y: y))
                                }
                                wavePath.addLine(to: CGPoint(x: center.x + innerRadius, y: center.y + innerRadius))
                                wavePath.closeSubpath()
                                layer.fill(
                                    wavePath,
                                    with: .linearGradient(
                                        Gradient(colors: [
                                            fluidColor.opacity(p.isDark ? 0.28 : 0.20),
                                            fluidColor.opacity(p.isDark ? 0.08 : 0.05),
                                        ]),
                                        startPoint: CGPoint(x: center.x, y: topY),
                                        endPoint: CGPoint(x: center.x, y: center.y + innerRadius)
                                    )
                                )
                            }
                            ctx.stroke(circlePath, with: .color(p.divider), lineWidth: 0.8)
                        }

                        // Recessed ring track
                        var trackPath = Path()
                        trackPath.addArc(center: center, radius: arcRadius, startAngle: .degrees(-90), endAngle: .degrees(270), clockwise: false)
                        ctx.stroke(trackPath, with: .color(p.ringTrack), style: StrokeStyle(lineWidth: strokeW, lineCap: .round))

                        // Active sweep arc
                        let sweep = max(battery.level > 0 ? 6.0 : 0.0, 360.0 * progress)
                        if sweep > 0 {
                            var sweepPath = Path()
                            sweepPath.addArc(
                                center: center,
                                radius: arcRadius,
                                startAngle: .degrees(-90),
                                endAngle: .degrees(-90 + sweep),
                                clockwise: false
                            )
                            let arcColors = reached
                                ? [Color(red: 1.0, green: 0.835, blue: 0.502), p.warning, p.energyMid]
                                : [p.energyStart, p.energyMid, p.energyEnd]
                            ctx.stroke(
                                sweepPath,
                                with: .conicGradient(Gradient(colors: arcColors), center: center, angle: .degrees(-90)),
                                style: StrokeStyle(lineWidth: strokeW, lineCap: .round)
                            )
                        }

                        // Orbiting charge photon bead
                        if battery.charging && sweep > 12 {
                            let beadFrac = (orbitAngle.truncatingRemainder(dividingBy: 360.0)) / 360.0
                            let beadRad = (-90.0 + sweep * beadFrac) * .pi / 180.0
                            let bx = center.x + arcRadius * CGFloat(cos(beadRad))
                            let by = center.y + arcRadius * CGFloat(sin(beadRad))
                            let glowRect = CGRect(x: bx - 9, y: by - 9, width: 18, height: 18)
                            ctx.fill(
                                Path(ellipseIn: glowRect),
                                with: .radialGradient(
                                    Gradient(colors: [photonCore.opacity(0.95), .clear]),
                                    center: CGPoint(x: bx, y: by),
                                    startRadius: 0,
                                    endRadius: 9
                                )
                            )
                        }

                        // Target threshold jewel marker
                        let targetRad = (-90.0 + 360.0 * targetProgress) * .pi / 180.0
                        let mx = center.x + arcRadius * CGFloat(cos(targetRad))
                        let my = center.y + arcRadius * CGFloat(sin(targetRad))
                        let outerJewel = CGRect(x: mx - 6.8, y: my - 6.8, width: 13.6, height: 13.6)
                        let innerJewel = CGRect(x: mx - 4.2, y: my - 4.2, width: 8.4, height: 8.4)
                        ctx.fill(Path(ellipseIn: outerJewel), with: .color(p.isDark ? Color(red: 0.055, green: 0.063, blue: 0.082) : .white))
                        ctx.fill(Path(ellipseIn: innerJewel), with: .color(reached ? p.warning : p.accent))
                    }
                }

                // Giant Centered Rolling Odometer Readout
                VStack(spacing: 1) {
                    if !monitoring {
                        Image(systemName: "pause.circle")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(p.heroInkSecondary)
                    } else if battery.charging {
                        Image(systemName: "bolt.fill")
                            .font(.system(size: 17, weight: .bold))
                            .foregroundStyle(reached ? p.warning : p.accent)
                    }
                    HStack(alignment: .firstTextBaseline, spacing: 2) {
                        Text("\(battery.level)")
                            .font(.system(size: 44, weight: .heavy, design: .rounded))
                            .monospacedDigit()
                            .contentTransition(.numericText(value: Double(battery.level)))
                            .animation(CraftMotion.tactileSpring(reduceMotion: reduceMotion), value: battery.level)
                            .foregroundStyle(p.heroInk)
                        Text("%")
                            .font(.system(size: 22, weight: .bold, design: .rounded))
                            .foregroundStyle(p.heroInk.opacity(0.72))
                    }
                    Text(String(format: NSLocalizedString("hero_target_tag", comment: ""), threshold))
                        .font(.system(size: 11.5, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(activeAccent)
                }
            }
            .frame(width: 186, height: 186)

            Text(statusDescription(reached: reached))
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(p.heroInkSecondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)

            // 3-Column Bento Telemetry Strip (real iOS telemetry — never fake temperature)
            let stripShape = RoundedRectangle(cornerRadius: 18, style: .continuous)
            HStack(spacing: 0) {
                heroTelemetryCell(
                    label: NSLocalizedString("hero_label_target", comment: ""),
                    value: "\(threshold)%",
                    accent: activeAccent,
                    palette: p
                )
                Rectangle()
                    .fill(p.divider)
                    .frame(width: 0.8, height: 26)
                heroTelemetryCell(
                    label: NSLocalizedString("hero_label_repeat", comment: ""),
                    value: String(format: NSLocalizedString("interval_short", comment: ""), reminderIntervalMinutes),
                    accent: p.heroInk,
                    palette: p
                )
                Rectangle()
                    .fill(p.divider)
                    .frame(width: 0.8, height: 26)
                if battery.charging {
                    let left = max(0, threshold - battery.level)
                    heroTelemetryCell(
                        label: NSLocalizedString("hero_label_left", comment: ""),
                        value: left == 0 ? "0%" : "+\(left)%",
                        accent: reached ? p.warning : p.heroInk,
                        palette: p
                    )
                } else {
                    heroTelemetryCell(
                        label: NSLocalizedString("hero_label_peers", comment: ""),
                        value: "\(peerCount)",
                        accent: p.heroInk,
                        palette: p
                    )
                }
            }
            .padding(.vertical, 10)
            .padding(.horizontal, 6)
            .background(p.isDark ? Color.white.opacity(0.06) : Color.white.opacity(0.72), in: stripShape)
            .overlay(stripShape.strokeBorder(p.divider, lineWidth: 0.75))
        }
        .padding(18)
        .background(
            ZStack {
                shape.fill(
                    LinearGradient(
                        colors: [p.heroFillTop, p.heroFillBottom],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                )
                RadialGradient(
                    colors: [
                        (reached ? p.warning : (battery.charging ? p.energyMid : p.accent))
                            .opacity(battery.charging ? (p.isDark ? 0.24 : 0.16) : (p.isDark ? 0.10 : 0.08)),
                        Color.clear,
                    ],
                    center: UnitPoint(x: 0.5, y: 0.44),
                    startRadius: 10,
                    endRadius: 210
                )
                .clipShape(shape)
            }
        )
        .overlay(alignment: .top) {
            Rectangle()
                .fill(
                    LinearGradient(
                        colors: [.clear, Color.white.opacity(p.isDark ? 0.28 : 0.95), .clear],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )
                .frame(height: 1.0)
                .padding(.horizontal, 24)
        }
        .overlay(
            shape.strokeBorder(
                LinearGradient(
                    colors: [Color.white.opacity(p.isDark ? 0.30 : 0.96), p.accent.opacity(p.isDark ? 0.18 : 0.26)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                ),
                lineWidth: 0.9
            )
        )
        .magicBorderBeam(
            cornerRadius: 30,
            beamColor: reached ? p.warning : (p.isDark ? p.energyStart : p.accent),
            lineWidth: 1.7,
            duration: reached ? 2.4 : 3.6,
            active: monitoring && (battery.charging || reached)
        )
        .shadow(color: Color.black.opacity(p.isDark ? 0.42 : 0.08), radius: 20, x: 0, y: 10)

        if let onTap {
            Button(action: onTap) {
                cardContent
            }
            .buttonStyle(LiquidPressableButtonStyle(pressedScale: 0.985))
        } else {
            cardContent
        }
    }

    private func heroTelemetryCell(label: String, value: String, accent: Color, palette p: GlassPalette) -> some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.system(size: 15, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(accent)
                .lineLimit(1)
            Text(label)
                .font(.system(size: 10.5, weight: .medium))
                .foregroundStyle(p.heroInkSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 6)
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
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let device: RemoteDevice
    var onRemove: (() -> Void)? = nil

    private static let staleThresholdMs: Int64 = 35 * 60 * 1000
    private static let sevenDaysMs: Int64 = 7 * 24 * 60 * 60 * 1000

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let reached = device.charging && device.batteryLevel >= device.threshold
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let stale = device.lastSeen <= 0 || (nowMs - device.lastSeen) > Self.staleThresholdMs
        let accent: Color = reached ? p.warning : (device.charging ? p.accent : p.inkSecondary)
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)

        VStack(alignment: .leading, spacing: 9) {
            HStack(spacing: 10) {
                ZStack {
                    Circle()
                        .fill(accent.opacity(p.isDark ? 0.18 : 0.12))
                        .frame(width: 38, height: 38)
                        .overlay(Circle().strokeBorder(accent.opacity(0.30), lineWidth: 0.75))
                    Image(systemName: iconSymbol(device.resolvedIcon))
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(accent)
                }

                HStack(spacing: 5) {
                    Text(device.name)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(p.ink)
                        .lineLimit(1)
                    if device.charging {
                        PulsingBeacon(color: reached ? p.warning : p.accent, active: true, size: 5.5)
                        Image(systemName: "bolt.fill")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(reached ? p.warning : p.accent)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Text("\(device.batteryLevel)%")
                    .font(.system(size: 19, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .contentTransition(.numericText(value: Double(device.batteryLevel)))
                    .animation(CraftMotion.tactileSpring(reduceMotion: reduceMotion), value: device.batteryLevel)
                    .foregroundStyle(reached ? p.warning : p.ink)

                if let onRemove {
                    Button(action: onRemove) {
                        Image(systemName: "person.badge.minus")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(p.danger.opacity(0.88))
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(String(format: NSLocalizedString("remove_peer_title", comment: ""), device.name))
                }
            }

            let stateText = reached
                ? NSLocalizedString("device_state_reached", comment: "")
                : (device.charging ? NSLocalizedString("device_state_charging", comment: "") : NSLocalizedString("device_state_idle", comment: ""))
            let pushText = device.pushReady
                ? NSLocalizedString("device_push_ready", comment: "")
                : NSLocalizedString("device_push_pending", comment: "")

            HStack(spacing: 8) {
                Text("\(stateText) · \(formattedLastSeen(device.lastSeen, nowMs: nowMs))")
                    .font(.system(size: 12))
                    .foregroundStyle(reached ? p.warning : p.inkSecondary)
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)

                Text(device.resolvedPlatform == "ios" ? "iOS" : "Android")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(p.inkSecondary)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(p.chipFill, in: Capsule())

                Text(String(format: NSLocalizedString("device_target_short", comment: ""), device.threshold))
                    .font(.system(size: 11.5, weight: .medium))
                    .monospacedDigit()
                    .foregroundStyle(p.inkSecondary)
            }

            let showPower = device.charging && (device.powerWatts ?? 0) >= 1.0
            let showEta = device.charging && !reached && (device.etaMinutes ?? 0) > 0
            let tempValue = device.temperatureC.flatMap { (10.0...90.0).contains($0) ? $0 : nil }
            let isHot = (tempValue ?? 0) >= 42.0

            if showPower || showEta || tempValue != nil {
                FlowTagLayout(spacing: 6) {
                    if showPower, let w = device.powerWatts {
                        Text(String(format: "%.1fW", w))
                            .font(.system(size: 11, weight: .bold))
                            .monospacedDigit()
                            .lineLimit(1)
                            .foregroundStyle(p.accent)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(p.accentContainer, in: Capsule())
                    }
                    if showEta, let eta = device.etaMinutes {
                        Text(String(format: NSLocalizedString("peer_eta_short", comment: ""), eta, device.threshold))
                            .font(.system(size: 11, weight: .semibold))
                            .monospacedDigit()
                            .lineLimit(1)
                            .foregroundStyle(p.accent)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(p.accentContainer, in: Capsule())
                    }
                    if let t = tempValue {
                        let tempStr = String(format: "%.1f°C", t)
                        Text(isHot ? String(format: NSLocalizedString("peer_temp_hot", comment: ""), tempStr) : tempStr)
                            .font(.system(size: 11, weight: isHot ? .bold : .medium))
                            .monospacedDigit()
                            .lineLimit(1)
                            .foregroundStyle(isHot ? p.danger : p.inkSecondary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(isHot ? p.dangerSurface : p.chipFill, in: Capsule())
                    }
                }
            }

            Text(pushText)
                .font(.system(size: 11.5))
                .foregroundStyle((stale && !device.pushReady) ? p.warning : p.inkSecondary)
                .lineLimit(2)

            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(p.isDark ? Color.white.opacity(0.15) : Color.black.opacity(0.08))
                    Capsule()
                        .fill(
                            LinearGradient(
                                colors: reached
                                    ? [p.warning, Color(red: 1.0, green: 0.835, blue: 0.502)]
                                    : (device.charging ? [p.energyEnd, p.energyMid, p.energyStart] : [p.inkSecondary.opacity(0.55), p.inkSecondary]),
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                        )
                        .frame(width: geo.size.width * CGFloat(min(max(device.batteryLevel, 0), 100)) / 100.0)
                        .animation(CraftMotion.tactileSpring(reduceMotion: reduceMotion), value: device.batteryLevel)
                    Rectangle()
                        .fill(p.isDark ? Color.white : p.ink)
                        .frame(width: 2, height: 8)
                        .offset(x: max(2, min(geo.size.width - 4, geo.size.width * CGFloat(device.threshold) / 100.0)))
                }
            }
            .frame(height: 8)
        }
        .padding(14)
        .background(p.isDark ? Color(red: 0.08, green: 0.10, blue: 0.14).opacity(0.62) : Color.white.opacity(0.76), in: shape)
        .overlay(shape.strokeBorder(reached ? p.warning.opacity(0.45) : p.divider, lineWidth: 0.85))
        .magicBorderBeam(
            cornerRadius: 18,
            beamColor: reached ? p.warning : p.accent,
            lineWidth: 1.4,
            duration: reached ? 2.6 : 4.4,
            active: device.charging
        )
    }

    private func iconSymbol(_ icon: String) -> String {
        switch icon {
        case "ipad", "tablet": return "ipad"
        case "iphone": return "iphone"
        default: return "iphone"
        }
    }

    private func formattedLastSeen(_ ms: Int64, nowMs: Int64) -> String {
        guard ms > 0 else { return NSLocalizedString("device_never_synced", comment: "") }
        let date = Date(timeIntervalSince1970: Double(ms) / 1000.0)
        if (nowMs - ms) >= Self.sevenDaysMs {
            return date.formatted(.dateTime.month(.abbreviated).day().hour().minute())
        }
        return date.formatted(.relative(presentation: .named, unitsStyle: .abbreviated))
    }
}

/// Lightweight SwiftUI Layout that wraps telemetry pills cleanly across lines on compact screens (e.g. iPhone SE).
struct FlowTagLayout: Layout {
    var spacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let finiteWidth = proposal.width.flatMap { $0.isFinite ? $0 : nil }
        let maxWidth = finiteWidth ?? .infinity
        var rowWidth: CGFloat = 0
        var rowHeight: CGFloat = 0
        var totalHeight: CGFloat = 0
        var maxLineWidth: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if rowWidth > 0 && rowWidth + spacing + size.width > maxWidth + 0.5 {
                totalHeight += rowHeight + spacing
                maxLineWidth = max(maxLineWidth, rowWidth)
                rowWidth = size.width
                rowHeight = size.height
            } else {
                rowWidth = rowWidth > 0 ? rowWidth + spacing + size.width : size.width
                rowHeight = max(rowHeight, size.height)
            }
        }
        totalHeight += rowHeight
        maxLineWidth = max(maxLineWidth, rowWidth)
        return CGSize(width: finiteWidth ?? maxLineWidth, height: totalHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX + 0.5 {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

/// Floating Liquid Glass tab dock. Uses native iOS 26 `GlassEffectContainer` + interactive
/// `.glassEffect` when available, and matched-geometry gliding glass lens on iOS 17–18.
struct LiquidGlassDock: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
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
                            if selectedTab != index {
                                CraftMotion.impactLight()
                                withAnimation(CraftMotion.tactileSpring(reduceMotion: reduceMotion)) {
                                    selectedTab = index
                                }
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
                        .accessibilityAddTraits(active ? .isSelected : [])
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
                    if selectedTab != index {
                        CraftMotion.impactLight()
                        withAnimation(CraftMotion.tactileSpring(reduceMotion: reduceMotion)) {
                            selectedTab = index
                        }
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
                                .fill(p.isDark ? Color.white.opacity(0.15) : Color.white.opacity(0.92))
                                .overlay(Capsule().strokeBorder(p.accent.opacity(0.38), lineWidth: 0.8))
                                .matchedGeometryEffect(id: "dock_active", in: dockNamespace)
                        }
                    }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(active ? .isSelected : [])
            }
        }
        .padding(7)
        .background(.ultraThinMaterial, in: Capsule())
        .overlay(
            Capsule()
                .strokeBorder(
                    LinearGradient(
                        colors: [Color.white.opacity(p.isDark ? 0.30 : 0.94), p.divider],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 0.9
                )
        )
        .shadow(color: Color.black.opacity(p.isDark ? 0.45 : 0.14), radius: 22, x: 0, y: 10)
        .padding(.horizontal, 20)
        .padding(.bottom, 8)
    }
}
