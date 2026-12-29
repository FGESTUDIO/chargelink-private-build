package my.fgestudio.chargelink.monitor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LanAlertPacketCodecTest {
    private val roomCode = "A7K9M2P4"
    private val lanKey = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val wrongKey = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
    private val nowMs = 1_750_000_000_000L

    private fun samplePacket(kind: String = LanAlertPacketCodec.KIND_THRESHOLD) = LanAlertPacket(
        kind = kind,
        sourceId = "honor-phone-1",
        sourceName = "HONOR Magic",
        batteryLevel = 96,
        threshold = 95,
        temperatureC = 43.4f,
        sessionId = "sess-42",
        observedAt = nowMs - 200L,
        eventId = if (kind == LanAlertPacketCodec.KIND_HELLO || kind == LanAlertPacketCodec.KIND_STOPPED) "" else "sess-42:e1",
        sentAtMs = nowMs,
    )

    @Test
    fun roundTripAllPacketKindsAndNeverLeaksPlaintextRoomCode() {
        val kinds = listOf(
            LanAlertPacketCodec.KIND_HELLO,
            LanAlertPacketCodec.KIND_THRESHOLD,
            LanAlertPacketCodec.KIND_OVERHEAT,
            LanAlertPacketCodec.KIND_TEST,
            LanAlertPacketCodec.KIND_STOPPED,
        )
        for (kind in kinds) {
            val pkt = samplePacket(kind)
            val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, pkt)
            assertNotNull("encode must succeed for $kind", bytes)
            val rawString = String(bytes!!, Charsets.UTF_8)
            assertFalse("Wire payload must never leak plaintext roomCode", rawString.contains(roomCode, ignoreCase = true))

            val decoded = LanAlertPacketCodec.decodeAndVerify(
                rawBytes = bytes,
                expectedRoomCode = roomCode,
                lanKey = lanKey,
                selfDeviceId = "honor-tablet-2",
                nowMs = nowMs + 1_500L,
            )
            assertNotNull("decode must succeed for $kind", decoded)
            assertEquals(kind, decoded!!.kind)
            assertEquals("honor-phone-1", decoded.sourceId)
            assertEquals("HONOR Magic", decoded.sourceName)
            assertEquals(96, decoded.batteryLevel)
            assertEquals(95, decoded.threshold)
            assertEquals(43.4f, decoded.temperatureC!!, 0.05f)
            assertEquals("sess-42", decoded.sessionId)
            assertEquals(pkt.eventId, decoded.eventId)
        }
    }

    @Test
    fun rejectsWrongLanKeyWrongRoomAndSelfReflection() {
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, samplePacket())!!

        assertNull(
            "Wrong lanKey must be rejected",
            LanAlertPacketCodec.decodeAndVerify(bytes, bytes.size, roomCode, wrongKey, "honor-tablet-2", nowMs),
        )
        assertNull(
            "Wrong roomCode must be rejected",
            LanAlertPacketCodec.decodeAndVerify(bytes, bytes.size, "ZZZZ9999", lanKey, "honor-tablet-2", nowMs),
        )
        assertNull(
            "Self-originated packet must be ignored",
            LanAlertPacketCodec.decodeAndVerify(bytes, bytes.size, roomCode, lanKey, "honor-phone-1", nowMs),
        )
    }

    @Test
    fun rejectsTamperedPayloadFieldsAndReplayTimestamps() {
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, samplePacket())!!

        // Tamper batteryLevel without re-signing
        val tamperedJson = JSONObject(String(bytes, Charsets.UTF_8)).put("l", 100).toString().toByteArray(Charsets.UTF_8)
        assertNull(
            "Tampered batteryLevel must fail HMAC check",
            LanAlertPacketCodec.decodeAndVerify(tamperedJson, tamperedJson.size, roomCode, lanKey, "honor-tablet-2", nowMs),
        )

        // Tamper eventId without re-signing
        val tamperedEid = JSONObject(String(bytes, Charsets.UTF_8)).put("eid", "spoof-1").toString().toByteArray(Charsets.UTF_8)
        assertNull(
            "Tampered eventId must fail HMAC check",
            LanAlertPacketCodec.decodeAndVerify(tamperedEid, tamperedEid.size, roomCode, lanKey, "honor-tablet-2", nowMs),
        )

        // Replay older than 2 minutes rejected
        assertNull(
            "Expired replay (>2 min) must be rejected",
            LanAlertPacketCodec.decodeAndVerify(bytes, bytes.size, roomCode, lanKey, "honor-tablet-2", nowMs + 121_000L),
        )

        // Far-future timestamp (>2 min ahead) rejected
        assertNull(
            "Future timestamp (>2 min ahead) must be rejected",
            LanAlertPacketCodec.decodeAndVerify(bytes, bytes.size, roomCode, lanKey, "honor-tablet-2", nowMs - 121_000L),
        )

        // Malformed junk rejected cleanly
        val junk = "not-json{{{".toByteArray(Charsets.UTF_8)
        assertNull(LanAlertPacketCodec.decodeAndVerify(junk, junk.size, roomCode, lanKey, "honor-tablet-2", nowMs))
    }

    @Test
    fun rejectsShortLanKeyOnEncodeAndDecode() {
        assertNull(LanAlertPacketCodec.encodeSigned(roomCode, "too-short", samplePacket()))
        val bytes = LanAlertPacketCodec.encodeSigned(roomCode, lanKey, samplePacket())!!
        assertNull(LanAlertPacketCodec.decodeAndVerify(bytes, bytes.size, roomCode, "too-short", "honor-tablet-2", nowMs))
    }
}
