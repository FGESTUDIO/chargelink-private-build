import SwiftUI
import UIKit

/// Unified motion tokens inspired by emilkowalski/skills for ChargeLink iOS.
/// Respects `@Environment(\.accessibilityReduceMotion)` across all animations.
enum CraftMotion {
    static let pressScale: CGFloat = 0.97

    static func easeOutExpo(duration: Double = 0.24) -> Animation {
        .timingCurve(0.19, 1.0, 0.22, 1.0, duration: duration)
    }

    static func easeOutQuart(duration: Double = 0.16) -> Animation {
        .timingCurve(0.25, 1.0, 0.5, 1.0, duration: duration)
    }

    static func tactileSpring(reduceMotion: Bool) -> Animation {
        reduceMotion ? .linear(duration: 0.01) : .spring(response: 0.34, dampingFraction: 0.78)
    }

    static func enter(reduceMotion: Bool) -> Animation {
        reduceMotion ? .linear(duration: 0.01) : easeOutExpo(duration: 0.24)
    }

    static func exit(reduceMotion: Bool) -> Animation {
        reduceMotion ? .linear(duration: 0.01) : easeOutQuart(duration: 0.16)
    }

    static func impactLight() {
        let generator = UIImpactFeedbackGenerator(style: .light)
        generator.impactOccurred()
    }

    static func selection() {
        let generator = UISelectionFeedbackGenerator()
        generator.selectionChanged()
    }
}

/// Tactile press-scale button style matching Android `liquidPressable` (0.97 scale + light haptic).
struct LiquidPressableButtonStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var pressedScale: CGFloat = CraftMotion.pressScale
    var haptic: Bool = true

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? pressedScale : 1.0)
            .animation(CraftMotion.tactileSpring(reduceMotion: reduceMotion), value: configuration.isPressed)
            .onChange(of: configuration.isPressed) { _, pressed in
                if pressed && haptic {
                    CraftMotion.impactLight()
                }
            }
    }
}

/// Motion-inspired staggered spring entrance for screen cards (runs once per tab reveal).
struct StaggeredCraftModifier: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let index: Int
    let animate: Bool
    @State private var revealed: Bool = false

    func body(content: Content) -> some View {
        let shown = revealed || !animate || reduceMotion
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown ? 0 : 18)
            .scaleEffect(shown ? 1.0 : 0.968)
            .onAppear {
                guard !revealed else { return }
                if !animate || reduceMotion {
                    revealed = true
                } else {
                    let delaySec = Double(min(index, 6)) * 0.042
                    withAnimation(CraftMotion.easeOutExpo(duration: 0.30).delay(delaySec)) {
                        revealed = true
                    }
                }
            }
    }
}

extension View {
    func staggeredCraft(index: Int, animate: Bool = true) -> some View {
        modifier(StaggeredCraftModifier(index: index, animate: animate))
    }
}
