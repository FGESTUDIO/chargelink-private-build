import SwiftUI

struct ServerSetupSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var urlInput: String
    @State private var keyInput: String
    @State private var testing: Bool = false
    @State private var health: HealthStatus?
    @State private var errorText: String?

    let onScanQR: () -> Void
    let onSave: (String, String) -> Void

    init(
        initialUrl: String,
        initialKey: String,
        onScanQR: @escaping () -> Void = {},
        onSave: @escaping (String, String) -> Void
    ) {
        _urlInput = State(initialValue: initialUrl)
        _keyInput = State(initialValue: initialKey)
        self.onScanQR = onScanQR
        self.onSave = onSave
    }

    private var normalized: String { AppPreferences.normalizeBackendUrl(urlInput) }
    private var valid: Bool { AppPreferences.isValidBackendUrl(normalized) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Button {
                        onScanQR()
                    } label: {
                        Label(NSLocalizedString("qr_btn_scan", comment: ""), systemImage: "qrcode.viewfinder")
                            .font(.system(size: 15, weight: .semibold))
                    }
                }

                Section(header: Text(NSLocalizedString("server_url_label", comment: ""))) {
                    TextField("https://charge-link-api.your-subdomain.workers.dev", text: $urlInput)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField(NSLocalizedString("server_key_label", comment: ""), text: $keyInput)
                }

                Section {
                    Button {
                        guard valid, !testing else { return }
                        testing = true
                        health = nil
                        errorText = nil
                        Task {
                            do {
                                health = try await BackendClient(baseUrl: normalized, accessKey: keyInput).checkHealth()
                            } catch {
                                errorText = error.localizedDescription
                            }
                            testing = false
                        }
                    } label: {
                        HStack {
                            Text(testing ? NSLocalizedString("server_btn_testing", comment: "") : NSLocalizedString("server_btn_test", comment: ""))
                            Spacer()
                            if testing { ProgressView() }
                        }
                    }
                    .disabled(!valid || testing)

                    if let health {
                        Label(
                            String(format: NSLocalizedString("server_test_ok", comment: ""), health.protocolVersion),
                            systemImage: "checkmark.circle.fill"
                        )
                        .foregroundStyle(.green)
                        if health.webhookConfigured == true {
                            Label(
                                NSLocalizedString("server_test_webhook_active", comment: ""),
                                systemImage: "powerplug.fill"
                            )
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(.green)
                        }
                        if !health.firebaseConfigured {
                            Text(NSLocalizedString("server_test_firebase_warn", comment: ""))
                                .font(.footnote)
                                .foregroundStyle(.orange)
                        }
                    }
                    if let errorText {
                        Label(errorText, systemImage: "exclamationmark.triangle.fill")
                            .foregroundStyle(.red)
                    }
                }
            }
            .navigationTitle(NSLocalizedString("server_dialog_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(NSLocalizedString("common_cancel", comment: "")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(NSLocalizedString("common_save", comment: "")) {
                        onSave(normalized, keyInput.trimmingCharacters(in: .whitespacesAndNewlines))
                    }
                    .disabled(!valid)
                }
            }
        }
    }
}
