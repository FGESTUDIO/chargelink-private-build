import SwiftUI

struct OpenSourceLicenseSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section(header: Text(NSLocalizedString("license_mit_heading", comment: ""))) {
                    Text(NSLocalizedString("license_mit_summary", comment: ""))
                        .font(.subheadline)
                    Text(NSLocalizedString("license_brand_note", comment: ""))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text("Copyright (c) 2026 FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO) & ChargeLink Contributors.\n\nPermission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the \"Software\"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, subject to retaining the copyright and permission notice.\n\nTHE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND.")
                        .font(.system(size: 11.5, design: .monospaced))
                        .foregroundStyle(.secondary)
                }
                Section(header: Text(NSLocalizedString("license_third_party_heading", comment: ""))) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Firebase iOS SDK")
                                .font(.subheadline.weight(.semibold))
                            Text("Google · Optional FCM / APNs bridge")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("Apache-2.0")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Sonner, Magic UI & Craft Motion Design")
                                .font(.subheadline.weight(.semibold))
                            Text("Inspired by emilkowalski/sonner, magicuidesign/magicui, motiondivision/motion & shadcn-ui/ui")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("MIT")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("ChargeLink Cloudflare Worker")
                                .font(.subheadline.weight(.semibold))
                            Text("FGESTUDIO · Zero runtime dependencies")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Text("MIT")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(NSLocalizedString("license_sheet_title", comment: ""))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(NSLocalizedString("common_done", comment: "")) { dismiss() }
                }
            }
        }
    }
}
