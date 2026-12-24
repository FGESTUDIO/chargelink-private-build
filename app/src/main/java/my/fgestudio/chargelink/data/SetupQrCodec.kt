package my.fgestudio.chargelink.data

import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class SetupQrPayload(
    val backendUrl: String? = null,
    val accessKey: String? = null,
    val pairingCode: String? = null,
) {
    val hasServer: Boolean get() = !backendUrl.isNullOrBlank()
    val hasPairingCode: Boolean get() = !pairingCode.isNullOrBlank()
}

sealed class SetupQrDecodeResult {
    data class Valid(val payload: SetupQrPayload) : SetupQrDecodeResult()
    data class Invalid(val reason: Reason) : SetupQrDecodeResult()

    enum class Reason {
        UNRECOGNIZED_FORMAT,
        UNSAFE_SERVER_URL,
    }
}

/**
 * Cross-platform (Android, iOS, and offline PC helper webpage) QR payload codec.
 *
 * Canonical format:
 *   chargelink://setup?u=<https-worker-url>&k=<optional-access-key>&c=<optional-8-char-code>
 *
 * Also accepts graceful fallbacks:
 * - A standalone https:// Worker URL
 * - A standalone 8-character pairing/invite code
 */
object SetupQrCodec {
    private const val SCHEME = "chargelink"
    private const val HOST = "setup"
    private const val MAX_ACCESS_KEY_LENGTH = 256
    private val CODE_REGEX = Regex("^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$")

    fun encode(
        backendUrl: String,
        accessKey: String = "",
        pairingCode: String? = null,
    ): String {
        val normalizedUrl = AppPreferences.normalizeBackendUrl(backendUrl)
        require(AppPreferences.isValidBackendUrl(normalizedUrl)) {
            "Cannot encode invalid or unsafe backend URL into QR code"
        }
        val params = buildList {
            add("u=${urlEncode(normalizedUrl)}")
            val cleanKey = sanitizeAccessKey(accessKey)
            if (cleanKey.isNotEmpty()) {
                add("k=${urlEncode(cleanKey.take(MAX_ACCESS_KEY_LENGTH))}")
            }
            val cleanCode = sanitizeCode(pairingCode.orEmpty())
            if (CODE_REGEX.matches(cleanCode)) {
                add("c=$cleanCode")
            }
        }
        return "$SCHEME://$HOST?${params.joinToString("&")}"
    }

    fun decode(rawInput: String): SetupQrDecodeResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT)
        }

        // 1. Canonical ChargeLink setup URI
        if (trimmed.lowercase(Locale.US).startsWith("$SCHEME://")) {
            val uri = runCatching { URI(trimmed) }.getOrNull()
                ?: return SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT)
            val hostMatches = uri.host?.equals(HOST, ignoreCase = true) == true
            if (!hostMatches) {
                return SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT)
            }
            val queryParams = parseQuery(uri.rawQuery.orEmpty())
            val rawUrl = queryParams["u"]?.trim().orEmpty()
            val normalizedUrl = if (rawUrl.isNotEmpty()) AppPreferences.normalizeBackendUrl(rawUrl) else ""
            if (rawUrl.isNotEmpty() && !AppPreferences.isValidBackendUrl(normalizedUrl)) {
                return SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNSAFE_SERVER_URL)
            }
            val key = queryParams["k"]?.let(::sanitizeAccessKey)?.take(MAX_ACCESS_KEY_LENGTH)?.takeIf { it.isNotEmpty() }
            val code = queryParams["c"]?.let { sanitizeCode(it) }?.takeIf { CODE_REGEX.matches(it) }

            if (normalizedUrl.isEmpty() && code == null) {
                return SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT)
            }
            return SetupQrDecodeResult.Valid(
                SetupQrPayload(
                    backendUrl = normalizedUrl.takeIf { it.isNotEmpty() },
                    accessKey = key,
                    pairingCode = code,
                ),
            )
        }

        // 2. Fallback: standalone https:// URL
        if (trimmed.lowercase(Locale.US).startsWith("https://") || trimmed.lowercase(Locale.US).startsWith("http://")) {
            val normalized = AppPreferences.normalizeBackendUrl(trimmed)
            return if (AppPreferences.isValidBackendUrl(normalized)) {
                SetupQrDecodeResult.Valid(SetupQrPayload(backendUrl = normalized))
            } else {
                SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNSAFE_SERVER_URL)
            }
        }

        // 3. Fallback: standalone 8-character pairing code
        val codeCandidate = sanitizeCode(trimmed)
        if (CODE_REGEX.matches(codeCandidate) && trimmed.length <= 12) {
            return SetupQrDecodeResult.Valid(SetupQrPayload(pairingCode = codeCandidate))
        }

        return SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT)
    }

    private fun sanitizeCode(raw: String): String =
        raw.uppercase(Locale.US).filter { it in 'A'..'Z' || it in '0'..'9' }

    private fun sanitizeAccessKey(raw: String): String =
        raw.trim().filter { ch -> ch.code in 0x20..0x7E }

    // RFC 3986 percent-encoding: encode spaces as %20 (never '+') so iOS & Android decode identically.
    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    // RFC 3986 percent-decoding: preserves literal '+' emitted by Swift URLComponents.queryItems.
    private fun percentDecode(value: String): String {
        val out = ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '%' && i + 2 < value.length) {
                val hi = value[i + 1].digitToIntOrNull(16)
                val lo = value[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            out.write(ch.toString().toByteArray(StandardCharsets.UTF_8))
            i += 1
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val rawKey = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val k = runCatching { percentDecode(rawKey) }.getOrDefault(rawKey)
            val v = runCatching { percentDecode(rawVal) }.getOrDefault(rawVal)
            if (k.isNotEmpty()) result[k] = v
        }
        return result
    }
}
