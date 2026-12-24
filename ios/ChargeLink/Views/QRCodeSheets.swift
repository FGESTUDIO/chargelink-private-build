import AVFoundation
import CoreImage.CIFilterBuiltins
import SwiftUI
import UIKit

enum NativeQRCodeRenderer {
    private static let context = CIContext()

    static func renderImage(for text: String) -> UIImage? {
        guard let data = text.data(using: .utf8) else { return nil }
        let filter = CIFilter.qrCodeGenerator()
        filter.message = data
        filter.correctionLevel = "M"
        guard let outputImage = filter.outputImage else { return nil }
        let scaled = outputImage.transformed(by: CGAffineTransform(scaleX: 10, y: 10))
        guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

struct QRShareSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme

    let backendUrl: String
    let accessKey: String
    let pairingCode: String?
    let paired: Bool
    let busy: Bool
    let onGenerateInvite: () -> Void

    var body: some View {
        let p = GlassPalette.forScheme(colorScheme)
        let payload = SetupQrCodec.encode(
            backendUrl: backendUrl,
            accessKey: accessKey,
            pairingCode: pairingCode
        )
        let qrImage = payload.flatMap { NativeQRCodeRenderer.renderImage(for: $0) }

        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    Text(NSLocalizedString("qr_share_subtitle", comment: ""))
                        .font(.system(size: 13))
                        .foregroundStyle(p.inkSecondary)
                        .multilineTextAlignment(.center)

                    if let qrImage {
                        Image(uiImage: qrImage)
                            .interpolation(.none)
                            .resizable()
                            .scaledToFit()
                            .frame(width: 220, height: 220)
                            .padding(16)
                            .background(Color.white, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        Label(NSLocalizedString("qr_includes_server", comment: ""), systemImage: "checkmark.circle.fill")
                            .font(.system(size: 13))
                            .foregroundStyle(p.accent)

                        if !accessKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Label(NSLocalizedString("qr_includes_key", comment: ""), systemImage: "checkmark.circle.fill")
                                .font(.system(size: 13))
                                .foregroundStyle(p.accent)
                        }

                        if let code = pairingCode, !code.isEmpty {
                            HStack(spacing: 6) {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(p.accent)
                                Text(NSLocalizedString("qr_includes_code", comment: ""))
                                    .font(.system(size: 13))
                                Text(code)
                                    .font(.system(size: 13.5, weight: .bold, design: .monospaced))
                                    .foregroundStyle(p.accent)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(14)
                    .background(Color.secondary.opacity(0.12), in: RoundedRectangle(cornerRadius: 16, style: .continuous))

                    if paired {
                        Button {
                            onGenerateInvite()
                        } label: {
                            Label(
                                NSLocalizedString("qr_btn_attach_invite", comment: ""),
                                systemImage: (pairingCode == nil || pairingCode?.isEmpty == true)
                                    ? "person.badge.plus"
                                    : "arrow.triangle.2.circlepath"
                            )
                                .font(.system(size: 14, weight: .semibold))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                        }
                        .buttonStyle(.bordered)
                        .tint(p.accent)
                        .disabled(busy)
                    }

                    HStack(alignment: .top, spacing: 8) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(p.warning)
                        Text(NSLocalizedString("qr_privacy_warning", comment: ""))
                            .font(.system(size: 12))
                            .foregroundStyle(p.warning)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .background(p.warning.opacity(0.14), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .padding(20)
            }
            .onAppear {
                if paired && !busy && (pairingCode == nil || pairingCode?.isEmpty == true) {
                    onGenerateInvite()
                }
            }
            .navigationTitle(NSLocalizedString("qr_share_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(NSLocalizedString("common_done", comment: "")) {
                        dismiss()
                    }
                }
            }
        }
    }
}

struct QRScannerSheet: View {
    @Environment(\.dismiss) private var dismiss
    let onScanned: (String) -> Void

    @State private var cameraAuthorized = false
    @State private var permissionDenied = false
    @State private var cameraUnavailable = false

    var body: some View {
        NavigationStack {
            ZStack {
                if cameraUnavailable {
                    VStack(spacing: 12) {
                        Image(systemName: "camera.fill")
                            .font(.system(size: 38))
                            .foregroundStyle(.secondary)
                        Text(NSLocalizedString("qr_camera_unavailable", comment: ""))
                            .font(.system(size: 14))
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 28)
                    }
                } else if permissionDenied {
                    VStack(spacing: 12) {
                        Image(systemName: "lock.shield")
                            .font(.system(size: 38))
                            .foregroundStyle(.orange)
                        Text(NSLocalizedString("qr_camera_denied", comment: ""))
                            .font(.system(size: 14))
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 28)
                    }
                } else if !cameraAuthorized {
                    ProgressView()
                        .controlSize(.large)
                } else {
                    CameraQRScannerRepresentable(
                        onCodeScanned: { code in
                            UINotificationFeedbackGenerator().notificationOccurred(.success)
                            onScanned(code)
                            dismiss()
                        },
                        onUnavailable: {
                            cameraUnavailable = true
                        }
                    )
                    .ignoresSafeArea(edges: .bottom)

                    VStack {
                        Spacer()
                        RoundedRectangle(cornerRadius: 24, style: .continuous)
                            .strokeBorder(Color.white.opacity(0.85), lineWidth: 2.5)
                            .frame(width: 240, height: 240)
                            .shadow(color: .black.opacity(0.4), radius: 12)
                        Spacer()
                        Text(NSLocalizedString("qr_scan_prompt", comment: ""))
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 10)
                            .background(.ultraThinMaterial, in: Capsule())
                            .padding(.bottom, 34)
                    }
                }
            }
            .navigationTitle(NSLocalizedString("qr_btn_scan", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(NSLocalizedString("common_cancel", comment: "")) {
                        dismiss()
                    }
                }
            }
            .onAppear {
                checkCameraPermission()
            }
        }
    }

    private func checkCameraPermission() {
        #if targetEnvironment(simulator)
        cameraUnavailable = true
        return
        #else
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            cameraAuthorized = true
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { granted in
                DispatchQueue.main.async {
                    if granted {
                        cameraUnavailable = false
                        cameraAuthorized = true
                    } else {
                        permissionDenied = true
                    }
                }
            }
        default:
            permissionDenied = true
        }
        #endif
    }
}

private struct CameraQRScannerRepresentable: UIViewControllerRepresentable {
    let onCodeScanned: (String) -> Void
    let onUnavailable: () -> Void

    func makeUIViewController(context: Context) -> QRScannerViewController {
        let vc = QRScannerViewController()
        vc.onCodeScanned = onCodeScanned
        vc.onUnavailable = onUnavailable
        return vc
    }

    func updateUIViewController(_ uiViewController: QRScannerViewController, context: Context) {}
}

private final class QRScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onCodeScanned: ((String) -> Void)?
    var onUnavailable: (() -> Void)?

    private let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "my.fgestudio.chargelink.qr.session")
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var didDeliverResult = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input)
        else {
            DispatchQueue.main.async { self.onUnavailable?() }
            return
        }
        session.addInput(input)

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            DispatchQueue.main.async { self.onUnavailable?() }
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: DispatchQueue.main)
        output.metadataObjectTypes = [.qr]

        let preview = AVCaptureVideoPreviewLayer(session: session)
        preview.videoGravity = .resizeAspectFill
        preview.frame = view.bounds
        view.layer.addSublayer(preview)
        previewLayer = preview
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        let captureSession = session
        sessionQueue.async {
            if !captureSession.isRunning {
                captureSession.startRunning()
            }
        }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        let captureSession = session
        sessionQueue.async {
            if captureSession.isRunning {
                captureSession.stopRunning()
            }
        }
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !didDeliverResult,
              let readable = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let value = readable.stringValue,
              !value.isEmpty
        else { return }
        didDeliverResult = true
        let captureSession = session
        sessionQueue.async {
            if captureSession.isRunning {
                captureSession.stopRunning()
            }
        }
        onCodeScanned?(value)
    }
}
