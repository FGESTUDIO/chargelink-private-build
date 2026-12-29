package my.fgestudio.chargelink.monitor

import org.json.JSONObject
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class LanAlertPacket(
    val kind: String,
    val sourceId: String,
    val sourceName: String,
    val batteryLevel: Int,
    val threshold: Int,
    val temperatureC: Float?,
    val sessionId: String?,
    val observedAt: Long,
    val eventId: String,
    val sentAtMs: Long,
)

/**
 * Pure-JVM HMAC-SHA256 authenticated LAN packet codec for instant (<100ms) same-Wi-Fi
 * delivery of threshold, overheat, test, and unplug events alongside Cloudflare Worker sync.
 *
 * Security properties:
 * - Uses a 256-bit room-scoped `lanKey` minted by the user's Cloudflare Worker and rotated
 *   automatically whenever a device leaves or is removed from the pairing group.
 * - Never transmits the plaintext `roomCode` over Wi-Fi (uses a truncated SHA-256 room hash).
 * - Verifies signatures in constant time via [MessageDigest.isEqual] and enforces a +/-2 min
 *   timestamp freshness window to reject LAN replay packets.
 */
object LanAlertPacketCodec {
    const val PROTOCOL_VERSION = 1
    const val MAX_PACKET_BYTES = 1024
    const val MAX_CLOCK_SKEW_MS = 120_000L

    const val KIND_HELLO = "hello"
    const val KIND_THRESHOLD = "threshold"
    const val KIND_OVERHEAT = "overheat"
    const val KIND_TEST = "test"
    const val KIND_STOPPED = "stopped"

    private val ALLOWED_KINDS = setOf(KIND_HELLO, KIND_THRESHOLD, KIND_OVERHEAT, KIND_TEST, KIND_STOPPED)

    fun roomHash(roomCode: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("chargelink-lan-v1:${roomCode.trim().uppercase()}".toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun encodeSigned(
        roomCode: String,
        lanKey: String,
        packet: LanAlertPacket,
    ): ByteArray? {
        if (roomCode.isBlank() || lanKey.length < 32 || packet.kind !in ALLOWED_KINDS) return null
        val rHash = roomHash(roomCode)
        val safeName = packet.sourceName.trim().take(32).ifEmpty { "Device" }
        val safeLevel = packet.batteryLevel.coerceIn(0, 100)
        val safeThreshold = packet.threshold.coerceIn(50, 100)
        val tempTenths = packet.temperatureC?.takeIf { it in -20f..100f }?.let { kotlin.math.round(it * 10f).toInt() }
        val safeSid = packet.sessionId?.trim()?.take(64)?.takeIf { it.isNotEmpty() }
        val safeEid = packet.eventId.trim().take(96)
        val canonical = canonicalString(
            roomHash = rHash,
            kind = packet.kind,
            sourceId = packet.sourceId,
            sourceName = safeName,
            level = safeLevel,
            threshold = safeThreshold,
            tempTenths = tempTenths,
            sessionId = safeSid,
            observedAt = packet.observedAt,
            eventId = safeEid,
            sentAtMs = packet.sentAtMs,
        )
        val sig = hmacSha256Hex(lanKey, canonical)
        val obj = JSONObject()
            .put("v", PROTOCOL_VERSION)
            .put("rh", rHash)
            .put("k", packet.kind)
            .put("src", packet.sourceId)
            .put("n", safeName)
            .put("l", safeLevel)
            .put("t", safeThreshold)
            .put("obs", packet.observedAt)
            .put("eid", safeEid)
            .put("ts", packet.sentAtMs)
            .put("sig", sig)
        if (tempTenths != null) obj.put("tmp", tempTenths)
        if (safeSid != null) obj.put("sid", safeSid)
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        return if (bytes.size <= MAX_PACKET_BYTES) bytes else null
    }

    fun decodeAndVerify(
        rawBytes: ByteArray,
        length: Int = rawBytes.size,
        expectedRoomCode: String,
        lanKey: String,
        selfDeviceId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): LanAlertPacket? {
        if (length <= 0 || length > MAX_PACKET_BYTES || expectedRoomCode.isBlank() || lanKey.length < 32) {
            return null
        }
        val json = runCatching { JSONObject(String(rawBytes, 0, length, Charsets.UTF_8)) }.getOrNull() ?: return null
        if (json.optInt("v", -1) != PROTOCOL_VERSION) return null
        val kind = json.optString("k", "").trim()
        if (kind !in ALLOWED_KINDS) return null
        val sourceId = json.optString("src", "").trim()
        if (sourceId.isEmpty() || sourceId == selfDeviceId || sourceId.length > 96) return null

        val actualRoomHash = json.optString("rh", "").trim()
        val expectedRoomHash = roomHash(expectedRoomCode)
        if (!constantTimeEqualsAscii(expectedRoomHash, actualRoomHash)) return null

        val sentAtMs = json.optLong("ts", 0L)
        if (sentAtMs <= 0L || kotlin.math.abs(nowMs - sentAtMs) > MAX_CLOCK_SKEW_MS) return null

        val sourceName = json.optString("n", "Device").trim().take(32).ifEmpty { "Device" }
        val level = json.optInt("l", -1)
        val threshold = json.optInt("t", -1)
        if (level !in 0..100 || threshold !in 50..100) return null
        val tempTenths = if (json.has("tmp") && !json.isNull("tmp")) json.optInt("tmp", Int.MIN_VALUE).takeIf { it in -200..1000 } else null
        val sessionId = json.optString("sid", "").trim().takeIf { it.isNotEmpty() && it != "null" }?.take(64)
        val observedAt = json.optLong("obs", 0L).coerceAtLeast(0L)
        val eventId = json.optString("eid", "").trim().take(96)
        if (kind != KIND_HELLO && kind != KIND_STOPPED && eventId.isEmpty()) return null

        val providedSig = json.optString("sig", "").trim().lowercase()
        val canonical = canonicalString(
            roomHash = actualRoomHash,
            kind = kind,
            sourceId = sourceId,
            sourceName = sourceName,
            level = level,
            threshold = threshold,
            tempTenths = tempTenths,
            sessionId = sessionId,
            observedAt = observedAt,
            eventId = eventId,
            sentAtMs = sentAtMs,
        )
        val expectedSig = hmacSha256Hex(lanKey, canonical)
        if (!constantTimeEqualsAscii(expectedSig, providedSig)) return null

        return LanAlertPacket(
            kind = kind,
            sourceId = sourceId,
            sourceName = sourceName,
            batteryLevel = level,
            threshold = threshold,
            temperatureC = tempTenths?.let { it / 10f },
            sessionId = sessionId,
            observedAt = observedAt,
            eventId = eventId,
            sentAtMs = sentAtMs,
        )
    }

    private fun canonicalString(
        roomHash: String,
        kind: String,
        sourceId: String,
        sourceName: String,
        level: Int,
        threshold: Int,
        tempTenths: Int?,
        sessionId: String?,
        observedAt: Long,
        eventId: String,
        sentAtMs: Long,
    ): String {
        fun clean(value: String): String = value.replace('|', ' ')
        return listOf(
            "v$PROTOCOL_VERSION",
            clean(roomHash),
            clean(kind),
            clean(sourceId),
            clean(sourceName),
            level.toString(),
            threshold.toString(),
            tempTenths?.toString() ?: "",
            clean(sessionId ?: ""),
            observedAt.toString(),
            clean(eventId),
            sentAtMs.toString(),
        ).joinToString("|")
    }

    private fun hmacSha256Hex(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val raw = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        return raw.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEqualsAscii(a: String, b: String): Boolean {
        val ba = a.toByteArray(Charsets.UTF_8)
        val bb = b.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(ba, bb)
    }
}
