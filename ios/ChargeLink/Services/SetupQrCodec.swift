import Foundation

struct SetupQrPayload: Equatable {
    let backendUrl: String?
    let accessKey: String?
    let pairingCode: String?

    var hasServer: Bool {
        guard let url = backendUrl else { return false }
        return !url.isEmpty
    }
}

enum SetupQrDecodeError: Equatable {
    case unrecognizedFormat
    case unsafeServerUrl
}

enum SetupQrDecodeResult: Equatable {
    case valid(SetupQrPayload)
    case invalid(SetupQrDecodeError)
}

/// Cross-platform (iOS, Android, and offline PC helper webpage) QR payload codec.
/// Canonical URI: chargelink://setup?u=<https-worker-url>&k=<optional-key>&c=<optional-8-char-code>
enum SetupQrCodec {
    private static let scheme = "chargelink"
    private static let host = "setup"
    private static let maxAccessKeyLength = 256

    static func encode(
        backendUrl: String,
        accessKey: String = "",
        pairingCode: String? = nil
    ) -> String? {
        let normalized = AppPreferences.normalizeBackendUrl(backendUrl)
        guard AppPreferences.isValidBackendUrl(normalized) else { return nil }

        var components = URLComponents()
        components.scheme = scheme
        components.host = host

        var queryParts: [String] = ["u=\(encodeQueryValue(normalized))"]
        let cleanKey = accessKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanKey.isEmpty {
            queryParts.append("k=\(encodeQueryValue(String(cleanKey.prefix(maxAccessKeyLength))))")
        }
        if let rawCode = pairingCode {
            let cleanCode = sanitizeCode(rawCode)
            if cleanCode.count == 8 {
                queryParts.append("c=\(cleanCode)")
            }
        }
        components.percentEncodedQuery = queryParts.joined(separator: "&")
        return components.url?.absoluteString
    }

    static func decode(_ rawInput: String) -> SetupQrDecodeResult {
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return .invalid(.unrecognizedFormat) }

        let lower = trimmed.lowercased()

        // 1. Canonical ChargeLink setup URI
        if lower.hasPrefix("\(scheme)://") {
            guard let components = URLComponents(string: trimmed),
                  components.host?.lowercased() == host
            else {
                return .invalid(.unrecognizedFormat)
            }
            var map: [String: String] = [:]
            for item in components.queryItems ?? [] {
                if let val = item.value {
                    map[item.name] = val
                }
            }
            let rawUrl = (map["u"] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let normalizedUrl = rawUrl.isEmpty ? "" : AppPreferences.normalizeBackendUrl(rawUrl)
            if !rawUrl.isEmpty && !AppPreferences.isValidBackendUrl(normalizedUrl) {
                return .invalid(.unsafeServerUrl)
            }
            let rawKey = (map["k"] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let key = rawKey.isEmpty ? nil : String(rawKey.prefix(maxAccessKeyLength))
            let codeCandidate = map["c"].map { sanitizeCode($0) }
            let code = (codeCandidate?.count == 8) ? codeCandidate : nil

            if normalizedUrl.isEmpty && code == nil {
                return .invalid(.unrecognizedFormat)
            }
            return .valid(
                SetupQrPayload(
                    backendUrl: normalizedUrl.isEmpty ? nil : normalizedUrl,
                    accessKey: key,
                    pairingCode: code
                )
            )
        }

        // 2. Fallback: standalone https:// or http:// URL
        if lower.hasPrefix("https://") || lower.hasPrefix("http://") {
            let normalized = AppPreferences.normalizeBackendUrl(trimmed)
            if AppPreferences.isValidBackendUrl(normalized) {
                return .valid(SetupQrPayload(backendUrl: normalized, accessKey: nil, pairingCode: nil))
            }
            return .invalid(.unsafeServerUrl)
        }

        // 3. Fallback: standalone 8-character pairing code
        let codeCandidate = sanitizeCode(trimmed)
        if codeCandidate.count == 8 && trimmed.count <= 12 {
            return .valid(SetupQrPayload(backendUrl: nil, accessKey: nil, pairingCode: codeCandidate))
        }

        return .invalid(.unrecognizedFormat)
    }

    private static func encodeQueryValue(_ value: String) -> String {
        var allowed = CharacterSet.urlQueryAllowed
        allowed.remove(charactersIn: "&=+?#")
        return value.addingPercentEncoding(withAllowedCharacters: allowed) ?? value
    }

    private static func sanitizeCode(_ raw: String) -> String {
        let allowed = CharacterSet(charactersIn: "23456789ABCDEFGHJKLMNPQRSTUVWXYZ")
        return String(
            raw.uppercased().unicodeScalars.filter { allowed.contains($0) }.map { Character($0) }
        )
    }
}
