import SwiftUI

/// Native SwiftUI Canvas live charging curve sparkline with dashed target line, area fill,
/// and pulsing endpoint dot. Mirrors Android's `LiveChargingCurveSparkline` with zero third-party deps.
struct LiveChargingCurveView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let points: [ChargeCurvePoint]
    let threshold: Int
    let charging: Bool

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let reached = charging && (points.last?.level ?? 0) >= threshold
        let lineColor = reached ? p.warning : p.accent
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)

        let firstLevel = points.first?.level ?? 0
        let lastLevel = points.last?.level ?? 0
        let delta = lastLevel - firstLevel
        let deltaSign = delta >= 0 ? "+\(delta)%" : "\(delta)%"

        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: "waveform.path.ecg")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(lineColor)
                Text(NSLocalizedString("curve_title", comment: ""))
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(p.ink)
                Spacer()
                Text("\(firstLevel)% → \(lastLevel)% (\(deltaSign))")
                    .font(.system(size: 11.5, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(lineColor)
            }

            TimelineView(.animation(paused: !charging || reduceMotion)) { context in
                let pulse = (charging && !reduceMotion)
                    ? (sin(context.date.timeIntervalSinceReferenceDate * 3.4) * 0.5 + 0.5)
                    : 0.0

                Canvas { ctx, size in
                    guard points.count >= 2 else { return }
                    let padX: CGFloat = 6
                    let padY: CGFloat = 8
                    let plotW = max(1, size.width - padX * 2)
                    let plotH = max(1, size.height - padY * 2)

                    let rawMin = points.map(\.level).min() ?? 0
                    let rawMax = max(points.map(\.level).max() ?? 100, threshold)
                    let yMin = Double(max(0, min(rawMin, threshold) - 5))
                    let yMax = Double(min(100, max(rawMax + 4, Int(yMin) + 12)))
                    let ySpan = max(1.0, yMax - yMin)

                    let tMin = points.first!.timestampMs
                    let tMax = max(points.last!.timestampMs, tMin + 1)
                    let tSpan = Double(tMax - tMin)

                    func pointXY(_ pt: ChargeCurvePoint) -> CGPoint {
                        let xFrac = CGFloat(Double(pt.timestampMs - tMin) / tSpan)
                        let yFrac = CGFloat((Double(pt.level) - yMin) / ySpan)
                        return CGPoint(
                            x: padX + xFrac * plotW,
                            y: padY + (1.0 - yFrac) * plotH
                        )
                    }

                    // Dashed target threshold line
                    let targetFrac = CGFloat((Double(threshold) - yMin) / ySpan)
                    let targetY = padY + (1.0 - max(0, min(1, targetFrac))) * plotH
                    var targetLine = Path()
                    targetLine.move(to: CGPoint(x: padX, y: targetY))
                    targetLine.addLine(to: CGPoint(x: size.width - padX, y: targetY))
                    ctx.stroke(
                        targetLine,
                        with: .color(p.warning.opacity(p.isDark ? 0.55 : 0.65)),
                        style: StrokeStyle(lineWidth: 1.0, dash: [4, 4])
                    )

                    let coords = points.map(pointXY)

                    // Gradient area fill beneath curve
                    var area = Path()
                    area.move(to: CGPoint(x: coords[0].x, y: size.height - padY))
                    area.addLine(to: coords[0])
                    for idx in 1..<coords.count {
                        let prev = coords[idx - 1]
                        let curr = coords[idx]
                        let midX = (prev.x + curr.x) / 2
                        area.addCurve(
                            to: curr,
                            control1: CGPoint(x: midX, y: prev.y),
                            control2: CGPoint(x: midX, y: curr.y)
                        )
                    }
                    area.addLine(to: CGPoint(x: coords.last!.x, y: size.height - padY))
                    area.closeSubpath()
                    ctx.fill(
                        area,
                        with: .linearGradient(
                            Gradient(colors: [lineColor.opacity(p.isDark ? 0.30 : 0.22), lineColor.opacity(0.02)]),
                            startPoint: CGPoint(x: 0, y: padY),
                            endPoint: CGPoint(x: 0, y: size.height - padY)
                        )
                    )

                    // Smooth cubic Bézier curve stroke
                    var stroke = Path()
                    stroke.move(to: coords[0])
                    for idx in 1..<coords.count {
                        let prev = coords[idx - 1]
                        let curr = coords[idx]
                        let midX = (prev.x + curr.x) / 2
                        stroke.addCurve(
                            to: curr,
                            control1: CGPoint(x: midX, y: prev.y),
                            control2: CGPoint(x: midX, y: curr.y)
                        )
                    }
                    ctx.stroke(
                        stroke,
                        with: .color(lineColor),
                        style: StrokeStyle(lineWidth: 2.2, lineCap: .round, lineJoin: .round)
                    )

                    // Pulsing endpoint indicator
                    if let tip = coords.last {
                        if charging && !reduceMotion {
                            let haloR: CGFloat = 4.5 + CGFloat(pulse) * 4.5
                            let haloRect = CGRect(x: tip.x - haloR, y: tip.y - haloR, width: haloR * 2, height: haloR * 2)
                            ctx.fill(Path(ellipseIn: haloRect), with: .color(lineColor.opacity(0.32 * (1.0 - pulse * 0.6))))
                        }
                        let dotRect = CGRect(x: tip.x - 3.2, y: tip.y - 3.2, width: 6.4, height: 6.4)
                        ctx.fill(Path(ellipseIn: dotRect), with: .color(lineColor))
                    }
                }
            }
            .frame(height: 68)
        }
        .padding(12)
        .background(p.chipFill, in: shape)
        .overlay(shape.strokeBorder(p.divider, lineWidth: 0.75))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(
            String(
                format: NSLocalizedString("curve_accessibility_desc", comment: ""),
                firstLevel,
                lastLevel,
                threshold
            )
        )
    }
}
