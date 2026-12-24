package my.fgestudio.chargelink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupQrCodecTest {

    @Test
    fun `round trips url access key and pairing code`() {
        val encoded = SetupQrCodec.encode(
            backendUrl = "https://charge-link-api.example.workers.dev/",
            accessKey = "CL-pass+word&123=",
            pairingCode = "a7k9-m2p4",
        )
        val result = SetupQrCodec.decode(encoded)
        assertTrue(result is SetupQrDecodeResult.Valid)
        val payload = (result as SetupQrDecodeResult.Valid).payload
        assertEquals("https://charge-link-api.example.workers.dev", payload.backendUrl)
        assertEquals("CL-pass+word&123=", payload.accessKey)
        assertEquals("A7K9M2P4", payload.pairingCode)
    }

    @Test
    fun `decodes server only qr without key or code`() {
        val encoded = SetupQrCodec.encode("https://charge-link-api.example.workers.dev")
        val result = SetupQrCodec.decode(encoded) as SetupQrDecodeResult.Valid
        assertEquals("https://charge-link-api.example.workers.dev", result.payload.backendUrl)
        assertNull(result.payload.accessKey)
        assertNull(result.payload.pairingCode)
    }

    @Test
    fun `rejects unsafe http or private ip urls in qr payload`() {
        val httpRes = SetupQrCodec.decode("chargelink://setup?u=http%3A%2F%2Fexample.com")
        assertEquals(SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNSAFE_SERVER_URL), httpRes)

        val ssrfRes = SetupQrCodec.decode("chargelink://setup?u=https%3A%2F%2F192.168.1.1")
        assertEquals(SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNSAFE_SERVER_URL), ssrfRes)
    }

    @Test
    fun `accepts fallback plain https url and plain 8 char code`() {
        val urlRes = SetupQrCodec.decode("https://charge-link-api.demo.workers.dev/") as SetupQrDecodeResult.Valid
        assertEquals("https://charge-link-api.demo.workers.dev", urlRes.payload.backendUrl)

        val codeRes = SetupQrCodec.decode("ABCD 2345") as SetupQrDecodeResult.Valid
        assertEquals("ABCD2345", codeRes.payload.pairingCode)
        assertNull(codeRes.payload.backendUrl)

        val ambiguousRes = SetupQrCodec.decode("ABCD 1234")
        assertEquals(SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT), ambiguousRes)
    }

    @Test
    fun `rejects unrecognized random qr text`() {
        val res = SetupQrCodec.decode("hello world not a qr payload")
        assertEquals(SetupQrDecodeResult.Invalid(SetupQrDecodeResult.Reason.UNRECOGNIZED_FORMAT), res)
    }
}
