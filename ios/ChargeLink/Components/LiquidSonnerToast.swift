import SwiftUI

struct ToastNotice: Identifiable, Equatable {
    let id = UUID()
    let message: String
    let isError: Bool
}

/// Floating Sonner-style swipe-to-dismiss glass toast overlay pinned to top safe area.
/// Zero vertical layout shift, rubber-band downward drag, upward swipe dismiss + haptics,
/// and drag-pausable countdown progress hairline for non-error notices.
struct LiquidSonnerToast: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let notice: ToastNotice?
    let onDismiss: () -> Void
    var autoDismissSeconds: Double = 4.5

    @State private var dragOffsetY: CGFloat = 0
    @State private var dragging: Bool = false
    @State private var progress: CGFloat = 1.0
    @State private var timerTask: Task<Void, Never>?

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)

        Group {
            if let notice {
                let accent = notice.isError ? p.danger : p.accent
                let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)

                toastContent(notice: notice, accent: accent, palette: p, shape: shape)
                    .frame(maxWidth: 520)
                    .offset(y: dragOffsetY)
                    .gesture(
                        DragGesture(minimumDistance: 4)
                            .onChanged { value in
                                if !dragging {
                                    dragging = true
                                    timerTask?.cancel()
                                }
                                let dy = value.translation.height
                                dragOffsetY = dy > 0 ? min(22, dy * 0.22) : max(-96, dy)
                            }
                            .onEnded { value in
                                let shouldDismiss = value.translation.height <= -32 || value.predictedEndTranslation.height <= -64
                                dragging = false
                                withAnimation(CraftMotion.tactileSpring(reduceMotion: reduceMotion)) {
                                    dragOffsetY = 0
                                }
                                if shouldDismiss {
                                    CraftMotion.impactLight()
                                    onDismiss()
                                } else {
                                    restartCountdown(for: notice, resetProgress: false)
                                }
                            }
                    )
                    .transition(
                        .asymmetric(
                            insertion: .move(edge: .top).combined(with: .opacity).combined(with: .scale(scale: 0.94, anchor: .top)),
                            removal: .move(edge: .top).combined(with: .opacity).combined(with: .scale(scale: 0.96, anchor: .top))
                        )
                    )
                    .onAppear {
                        restartCountdown(for: notice, resetProgress: true)
                    }
                    .onChange(of: notice.id) { _, _ in
                        dragOffsetY = 0
                        dragging = false
                        restartCountdown(for: notice, resetProgress: true)
                    }
                    .onDisappear {
                        timerTask?.cancel()
                    }
            }
        }
        .padding(.horizontal, 18)
        .padding(.top, 8)
        .animation(CraftMotion.enter(reduceMotion: reduceMotion), value: notice?.id)
    }

    @ViewBuilder
    private func toastContent(
        notice: ToastNotice,
        accent: Color,
        palette p: GlassPalette,
        shape: RoundedRectangle
    ) -> some View {
        let cardBody = VStack(spacing: 0) {
            HStack(spacing: 10) {
                Image(systemName: notice.isError ? "exclamationmark.circle.fill" : "checkmark.circle.fill")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(accent)
                Text(notice.message)
                    .font(.system(size: 13.5, weight: .medium))
                    .foregroundStyle(p.ink)
                    .lineLimit(3)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button {
                    CraftMotion.impactLight()
                    onDismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(p.inkSecondary)
                        .frame(width: 28, height: 28)
                }
                .buttonStyle(.plain)
            }
            .padding(.leading, 14)
            .padding(.trailing, 8)
            .padding(.vertical, 11)

            if !notice.isError {
                Rectangle()
                    .fill(accent.opacity(0.60))
                    .frame(height: 2)
                    .scaleEffect(x: max(0, min(1, progress)), y: 1, anchor: .leading)
            }
        }
        .clipShape(shape)

        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            cardBody
                .glassEffect(.regular.tint(accent.opacity(p.isDark ? 0.14 : 0.08)), in: shape)
                .overlay(shape.strokeBorder(accent.opacity(p.isDark ? 0.45 : 0.35), lineWidth: 0.9))
                .shadow(color: Color.black.opacity(p.isDark ? 0.42 : 0.14), radius: 18, x: 0, y: 8)
        } else {
            legacyToastSurface(cardBody: cardBody, accent: accent, palette: p, shape: shape)
        }
        #else
        legacyToastSurface(cardBody: cardBody, accent: accent, palette: p, shape: shape)
        #endif
    }

    @ViewBuilder
    private func legacyToastSurface<V: View>(
        cardBody: V,
        accent: Color,
        palette p: GlassPalette,
        shape: RoundedRectangle
    ) -> some View {
        cardBody
            .background(
                ZStack {
                    shape.fill(.regularMaterial)
                    shape.fill(
                        LinearGradient(
                            colors: p.isDark
                                ? [Color(red: 0.07, green: 0.10, blue: 0.15).opacity(0.86), Color(red: 0.05, green: 0.07, blue: 0.11).opacity(0.92)]
                                : [Color.white.opacity(0.94), Color(red: 0.95, green: 0.97, blue: 0.99).opacity(0.90)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                }
            )
            .overlay(shape.strokeBorder(accent.opacity(p.isDark ? 0.45 : 0.35), lineWidth: 0.9))
            .shadow(color: Color.black.opacity(p.isDark ? 0.42 : 0.14), radius: 18, x: 0, y: 8)
    }

    private func restartCountdown(for notice: ToastNotice, resetProgress: Bool) {
        timerTask?.cancel()
        guard !notice.isError else {
            progress = 1.0
            return
        }
        if resetProgress {
            progress = 1.0
        }
        let remaining = max(0.3, autoDismissSeconds * Double(progress))
        withAnimation(.linear(duration: remaining)) {
            progress = 0.0
        }
        timerTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(remaining + 0.06))
            guard !Task.isCancelled else { return }
            onDismiss()
        }
    }
}
