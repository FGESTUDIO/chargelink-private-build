import SwiftUI
import UIKit

struct ShortcutsGuideSheet: View {
    @Environment(\.dismiss) private var dismiss
    let threshold: Int
    var lastRunAtMs: Int64 = 0

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        if let url = URL(string: "shortcuts://") {
                            UIApplication.shared.open(url)
                        }
                    } label: {
                        Label(NSLocalizedString("shortcuts_btn_open_app", comment: ""), systemImage: "arrow.up.forward.app.fill")
                            .font(.system(size: 15, weight: .semibold))
                    }

                    if lastRunAtMs > 0 {
                        let rel = Date(timeIntervalSince1970: Double(lastRunAtMs) / 1000.0)
                            .formatted(.relative(presentation: .named, unitsStyle: .abbreviated))
                        Label(
                            String(format: NSLocalizedString("shortcuts_last_run_ok", comment: ""), rel),
                            systemImage: "checkmark.circle.fill"
                        )
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.green)
                    } else {
                        Label(NSLocalizedString("shortcuts_last_run_none", comment: ""), systemImage: "clock")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }

                Section(header: Text(NSLocalizedString("shortcuts_why_title", comment: ""))) {
                    Text(NSLocalizedString("shortcuts_why_body", comment: ""))
                        .font(.subheadline)
                }
                Section(header: Text(NSLocalizedString("shortcuts_step1_title", comment: ""))) {
                    Text(String(format: NSLocalizedString("shortcuts_step1_body", comment: ""), threshold))
                        .font(.subheadline)
                }
                Section(header: Text(NSLocalizedString("shortcuts_step2_title", comment: ""))) {
                    Text(NSLocalizedString("shortcuts_step2_body", comment: ""))
                        .font(.subheadline)
                }
            }
            .navigationTitle(NSLocalizedString("ios_shortcuts_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(NSLocalizedString("common_done", comment: "")) { dismiss() }
                }
            }
        }
    }
}
