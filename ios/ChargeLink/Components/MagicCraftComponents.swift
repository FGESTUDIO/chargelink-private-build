import SwiftUI

/// Magic UI BorderBeam (native SwiftUI Canvas rotating sweep gradient along rounded border).
/// Pauses automatically when `active` is false or Reduce Motion is enabled.
struct BorderBeamModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let cornerRadius: CGFloat
    let beamColor: Color
    var lineWidth: CGFloat = 1.6
    var duration: Double = 4.0
    var active: Bool = true

    func body(content: Content) -> some View {
        if !active || reduceMotion {
            content
        } else {
            content.overlay {
                TimelineView(.animation(paused: !active || reduceMotion)) { context in
                    let t = context.date.timeIntervalSinceReferenceDate
                    let angle = (t.truncatingRemainder(dividingBy: duration) / duration) * 360.0
                    let isDark = colorScheme == .dark
                    let tipColor = isDark ? Color.white.opacity(0.92) : beamColor

                    Canvas { ctx, size in
                        let half = lineWidth / 2
                        let rect = CGRect(
                            x: half,
                            y: half,
                            width: max(0, size.width - lineWidth),
                            height: max(0, size.height - lineWidth)
                        )
                        let path = Path(roundedRect: rect, cornerRadius: cornerRadius, style: .continuous)
                        let gradient = Gradient(stops: [
                            .init(color: .clear, location: 0.00),
                            .init(color: .clear, location: 0.18),
                            .init(color: beamColor.opacity(0.28), location: 0.30),
                            .init(color: beamColor, location: 0.40),
                            .init(color: tipColor, location: 0.44),
                            .init(color: .clear, location: 0.47),
                            .init(color: .clear, location: 0.84),
                            .init(color: beamColor.opacity(0.42), location: 0.93),
                            .init(color: .clear, location: 1.00),
                        ])
                        let center = CGPoint(x: size.width / 2, y: size.height / 2)
                        ctx.stroke(
                            path,
                            with: .conicGradient(
                                gradient,
                                center: center,
                                angle: .degrees(angle)
                            ),
                            lineWidth: lineWidth
                        )
                    }
                    .allowsHitTesting(false)
                }
            }
        }
    }
}

extension View {
    func magicBorderBeam(
        cornerRadius: CGFloat = 24,
        beamColor: Color,
        lineWidth: CGFloat = 1.6,
        duration: Double = 4.0,
        active: Bool = true
    ) -> some View {
        modifier(
            BorderBeamModifier(
                cornerRadius: cornerRadius,
                beamColor: beamColor,
                lineWidth: lineWidth,
                duration: duration,
                active: active
            )
        )
    }
}

/// Live radar-ripple status dot (falls back to static dot when idle or Reduce Motion enabled).
struct PulsingBeacon: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let color: Color
    var active: Bool = true
    var size: CGFloat = 6.0

    var body: some View {
        let shouldAnimate = active && !reduceMotion
        TimelineView(.animation(paused: !shouldAnimate)) { context in
            let period = 1.8
            let phase = shouldAnimate
                ? (context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: period) / period)
                : 0.0
            let eased = 1.0 - pow(1.0 - phase, 4.0)

            Canvas { ctx, canvasSize in
                let center = CGPoint(x: canvasSize.width / 2, y: canvasSize.height / 2)
                let coreR = size / 2
                if shouldAnimate {
                    let rippleR = coreR + (center.x - coreR) * CGFloat(eased)
                    let rippleAlpha = max(0, (1.0 - eased) * 0.55)
                    let rippleRect = CGRect(x: center.x - rippleR, y: center.y - rippleR, width: rippleR * 2, height: rippleR * 2)
                    ctx.fill(Path(ellipseIn: rippleRect), with: .color(color.opacity(rippleAlpha)))
                }
                let coreRect = CGRect(x: center.x - coreR, y: center.y - coreR, width: size, height: size)
                ctx.fill(Path(ellipseIn: coreRect), with: .color(color))
            }
            .frame(width: size * 2, height: size * 2)
        }
        .accessibilityHidden(true)
    }
}

/// Glossy primary CTA with optional diagonal shimmer sweep and WCAG AA dark/light ink contrast.
struct CraftShimmerButton: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let title: String
    var systemImage: String? = nil
    var enabled: Bool = true
    var loading: Bool = false
    var shimmer: Bool = true
    let action: () -> Void

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let contentInk = p.isDark ? Color(red: 0.016, green: 0.11, blue: 0.063) : Color.white
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        let topColor = p.accent
        let bottomColor = p.isDark
            ? Color(red: 0.12, green: 0.66, blue: 0.28)
            : Color(red: 0.04, green: 0.40, blue: 0.19)
        let animateShimmer = shimmer && enabled && !loading && !reduceMotion

        Button(action: action) {
            HStack(spacing: 8) {
                if loading {
                    ProgressView()
                        .tint(contentInk)
                        .scaleEffect(0.85)
                } else if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 15, weight: .bold))
                }
                Text(title)
                    .font(.system(size: 14.5, weight: .bold))
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
            }
            .foregroundStyle(contentInk)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 16)
            .padding(.vertical, 13.5)
            .background(
                LinearGradient(colors: [topColor, bottomColor], startPoint: .top, endPoint: .bottom),
                in: shape
            )
            .overlay {
                if animateShimmer {
                    TimelineView(.animation(paused: !animateShimmer)) { context in
                        let cycle = 4.2
                        let raw = context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: cycle)
                        let activeWindow = 2.4
                        let progress = raw < activeWindow ? (raw / activeWindow) : -1.0
                        GeometryReader { geo in
                            if progress >= 0 {
                                let beamW = geo.size.width * 0.36
                                let xOffset = CGFloat(progress) * (geo.size.width + beamW * 2) - beamW
                                LinearGradient(
                                    colors: [.clear, Color.white.opacity(0.28), .clear],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                                .frame(width: beamW)
                                .offset(x: xOffset)
                            }
                        }
                        .clipShape(shape)
                        .allowsHitTesting(false)
                    }
                }
            }
            .overlay(
                shape.strokeBorder(
                    LinearGradient(
                        colors: [Color.white.opacity(0.48), Color.white.opacity(0.08)],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 0.9
                )
            )
            .opacity(enabled ? 1.0 : 0.48)
        }
        .buttonStyle(LiquidPressableButtonStyle(pressedScale: 0.972))
        .disabled(!enabled || loading)
    }
}

/// Secondary / destructive Liquid Glass button with crisp hairline rim and tactile press.
struct CraftGlassButton: View {
    @Environment(\.colorScheme) private var colorScheme

    let title: String
    var systemImage: String? = nil
    var accent: Color? = nil
    var surfaceTint: Color? = nil
    var borderColor: Color? = nil
    var enabled: Bool = true
    var loading: Bool = false
    let action: () -> Void

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let ink = accent ?? p.ink
        let bg = surfaceTint ?? (p.isDark ? Color(red: 0.09, green: 0.11, blue: 0.15).opacity(0.76) : Color.white.opacity(0.84))
        let rim = borderColor ?? p.divider
        let shape = RoundedRectangle(cornerRadius: 15, style: .continuous)

        Button(action: action) {
            HStack(spacing: 7) {
                if loading {
                    ProgressView()
                        .tint(ink)
                        .scaleEffect(0.82)
                } else if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: 14.5, weight: .semibold))
                }
                Text(title)
                    .font(.system(size: 13.5, weight: .semibold))
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
            }
            .foregroundStyle(ink)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(bg, in: shape)
            .overlay(shape.strokeBorder(rim, lineWidth: 0.85))
            .opacity(enabled ? 1.0 : 0.46)
        }
        .buttonStyle(LiquidPressableButtonStyle(pressedScale: 0.972))
        .disabled(!enabled || loading)
    }
}

/// 2-column Bento action tile with elevated icon badge and 2-line wrap support.
struct BentoActionTile: View {
    @Environment(\.colorScheme) private var colorScheme

    let title: String
    let systemImage: String
    var accent: Color? = nil
    var enabled: Bool = true
    var loading: Bool = false
    let action: () -> Void

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let tint = accent ?? p.accent
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)
        let badgeShape = RoundedRectangle(cornerRadius: 11, style: .continuous)

        Button(action: action) {
            VStack(alignment: .leading, spacing: 9) {
                ZStack {
                    badgeShape
                        .fill(tint.opacity(p.isDark ? 0.18 : 0.12))
                        .overlay(badgeShape.strokeBorder(tint.opacity(0.30), lineWidth: 0.75))
                        .frame(width: 34, height: 34)
                    if loading {
                        ProgressView()
                            .tint(tint)
                            .scaleEffect(0.75)
                    } else {
                        Image(systemName: systemImage)
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(tint)
                    }
                }
                Text(title)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(p.ink)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .padding(13)
            .background(
                LinearGradient(
                    colors: p.isDark
                        ? [Color(red: 0.09, green: 0.11, blue: 0.16).opacity(0.72), Color(red: 0.06, green: 0.08, blue: 0.12).opacity(0.84)]
                        : [Color.white.opacity(0.92), Color(red: 0.95, green: 0.96, blue: 0.98).opacity(0.82)],
                    startPoint: .top,
                    endPoint: .bottom
                ),
                in: shape
            )
            .overlay(shape.strokeBorder(tint.opacity(p.isDark ? 0.30 : 0.24), lineWidth: 0.85))
            .opacity(enabled ? 1.0 : 0.45)
        }
        .buttonStyle(LiquidPressableButtonStyle(pressedScale: 0.965))
        .disabled(!enabled || loading)
    }
}

/// Custom sliding Liquid Glass segmented bar matching Android `LiquidSegmentedBar`.
struct LiquidSegmentedBar<Value: Hashable>: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var segmentNS

    let options: [(Value, String)]
    let selected: Value
    let onSelect: (Value) -> Void

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let outerShape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        let activeShape = RoundedRectangle(cornerRadius: 11, style: .continuous)

        HStack(spacing: 3) {
            ForEach(Array(options.enumerated()), id: \.offset) { _, pair in
                let isSelected = pair.0 == selected
                Button {
                    if !isSelected {
                        CraftMotion.impactLight()
                        withAnimation(CraftMotion.tactileSpring(reduceMotion: reduceMotion)) {
                            onSelect(pair.0)
                        }
                    }
                } label: {
                    Text(pair.1)
                        .font(.system(size: 12.5, weight: isSelected ? .bold : .medium))
                        .monospacedDigit()
                        .foregroundStyle(isSelected ? p.accent : p.inkSecondary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background {
                            if isSelected {
                                activeShape
                                    .fill(p.isDark ? Color.white.opacity(0.14) : Color.white)
                                    .overlay(activeShape.strokeBorder(p.accent.opacity(p.isDark ? 0.40 : 0.28), lineWidth: 0.75))
                                    .shadow(color: Color.black.opacity(p.isDark ? 0.22 : 0.08), radius: 4, x: 0, y: 2)
                                    .matchedGeometryEffect(id: "segment_active", in: segmentNS)
                            }
                        }
                }
                .buttonStyle(.plain)
            }
        }
        .padding(3)
        .background(p.chipFill, in: outerShape)
        .overlay(outerShape.strokeBorder(p.divider, lineWidth: 0.75))
    }
}

/// Magic UI AnimatedBeam visualizer bridging This Device -> Paired Peer(s).
struct DeviceLinkBeamCard: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let localName: String
    let localLevel: Int
    let localCharging: Bool
    let localReached: Bool
    let paired: Bool
    let peerCount: Int
    let peerSummary: String
    var peerSymbol: String = "ipad.and.iphone"
    let onTap: () -> Void

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let animateBeam = paired && (localCharging || localReached)
        let beamColor: Color = localReached ? p.warning : (paired ? p.accent : p.inkSecondary)
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)

        Button(action: onTap) {
            HStack(spacing: 0) {
                // Left node: This Device
                VStack(spacing: 5) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(beamColor.opacity(p.isDark ? 0.18 : 0.12))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .strokeBorder(beamColor.opacity(0.45), lineWidth: 0.9)
                            )
                            .frame(width: 44, height: 44)
                        Image(systemName: localCharging ? "bolt.fill" : "iphone")
                            .font(.system(size: 19, weight: .semibold))
                            .foregroundStyle(beamColor)
                    }
                    Text(localName)
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(p.ink)
                        .lineLimit(1)
                    Text("\(localLevel)%")
                        .font(.system(size: 11, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(beamColor)
                }
                .frame(width: 82)

                // Center Animated Beam Conduit
                ZStack(alignment: .bottom) {
                    TimelineView(.animation(paused: !animateBeam || reduceMotion)) { context in
                        let period = localReached ? 1.5 : 1.9
                        let progress = animateBeam && !reduceMotion
                            ? CGFloat(context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: period) / period)
                            : 0.5
                        let photonCore = p.isDark ? Color.white : beamColor

                        Canvas { ctx, size in
                            let yMid = size.height * 0.38
                            let startX: CGFloat = 6
                            let endX = max(startX + 1, size.width - 6)
                            let span = endX - startX

                            var track = Path()
                            track.move(to: CGPoint(x: startX, y: yMid))
                            track.addLine(to: CGPoint(x: endX, y: yMid))
                            let trackStyle = StrokeStyle(
                                lineWidth: 2.2,
                                lineCap: .round,
                                dash: paired ? [] : [5, 5]
                            )
                            ctx.stroke(track, with: .color(paired ? beamColor.opacity(0.32) : p.divider), style: trackStyle)

                            if animateBeam && !reduceMotion {
                                let packetX = startX + span * progress
                                let tailStartX = max(startX, packetX - span * 0.34)
                                var beam = Path()
                                beam.move(to: CGPoint(x: tailStartX, y: yMid))
                                beam.addLine(to: CGPoint(x: packetX, y: yMid))
                                ctx.stroke(
                                    beam,
                                    with: .linearGradient(
                                        Gradient(colors: [.clear, beamColor.opacity(0.85), photonCore]),
                                        startPoint: CGPoint(x: tailStartX, y: yMid),
                                        endPoint: CGPoint(x: packetX, y: yMid)
                                    ),
                                    style: StrokeStyle(lineWidth: 3.0, lineCap: .round)
                                )
                                let glowRect = CGRect(x: packetX - 9, y: yMid - 9, width: 18, height: 18)
                                ctx.fill(
                                    Path(ellipseIn: glowRect),
                                    with: .radialGradient(
                                        Gradient(colors: [photonCore.opacity(0.95), beamColor.opacity(0.55), .clear]),
                                        center: CGPoint(x: packetX, y: yMid),
                                        startRadius: 0,
                                        endRadius: 9
                                    )
                                )
                            }

                            let leftDot = CGRect(x: startX - 3, y: yMid - 3, width: 6, height: 6)
                            let rightDot = CGRect(x: endX - 3, y: yMid - 3, width: 6, height: 6)
                            ctx.fill(Path(ellipseIn: leftDot), with: .color(beamColor))
                            ctx.fill(Path(ellipseIn: rightDot), with: .color(paired ? beamColor : p.inkSecondary))
                        }
                    }
                    .frame(height: 54)

                    HStack(spacing: 4) {
                        PulsingBeacon(color: beamColor, active: animateBeam, size: 5)
                        Text(paired ? (localCharging ? "SYNC" : "LINK") : "OFF")
                            .font(.system(size: 10.5, weight: .bold))
                            .tracking(0.7)
                            .foregroundStyle(beamColor)
                    }
                    .padding(.horizontal, 9)
                    .padding(.vertical, 3)
                    .background(p.isDark ? Color(red: 0.08, green: 0.10, blue: 0.13) : Color.white, in: Capsule())
                    .overlay(Capsule().strokeBorder(beamColor.opacity(0.38), lineWidth: 0.75))
                }
                .frame(maxWidth: .infinity)

                // Right node: Peer Devices
                VStack(spacing: 5) {
                    let peerAccent = (paired && peerCount > 0) ? p.accent : p.inkSecondary
                    ZStack {
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(peerAccent.opacity(p.isDark ? 0.16 : 0.10))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .strokeBorder(peerAccent.opacity(0.38), lineWidth: 0.9)
                            )
                            .frame(width: 44, height: 44)
                        Image(systemName: peerSymbol)
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(peerAccent)
                    }
                    Text(peerSummary)
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(p.ink)
                        .lineLimit(1)
                    Text(paired ? "\(peerCount)x" : "—")
                        .font(.system(size: 11, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(peerAccent)
                }
                .frame(width: 82)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .background(
                LinearGradient(
                    colors: p.isDark
                        ? [Color(red: 0.08, green: 0.10, blue: 0.14).opacity(0.78), Color(red: 0.05, green: 0.07, blue: 0.10).opacity(0.88)]
                        : [Color.white.opacity(0.90), Color(red: 0.95, green: 0.96, blue: 0.98).opacity(0.78)],
                    startPoint: .top,
                    endPoint: .bottom
                ),
                in: shape
            )
            .overlay(shape.strokeBorder(p.divider, lineWidth: 0.85))
            .magicBorderBeam(
                cornerRadius: 22,
                beamColor: beamColor,
                lineWidth: 1.4,
                duration: localReached ? 2.6 : 4.2,
                active: animateBeam
            )
        }
        .buttonStyle(LiquidPressableButtonStyle(pressedScale: 0.985))
    }
}
