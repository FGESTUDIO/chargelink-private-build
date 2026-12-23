package my.fgestudio.chargelink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareDeployerTest {

    @Test
    fun `sanitizes worker names safely`() {
        assertEquals("charge-link-api", CloudflareDeployer.sanitizeWorkerName("  Charge_Link API  "))
        assertEquals("charge-link-api", CloudflareDeployer.sanitizeWorkerName("   "))
        assertTrue(CloudflareDeployer.isValidWorkerName("my-worker-01"))
        assertFalse(CloudflareDeployer.isValidWorkerName("-bad-name"))
    }

    @Test
    fun `parses valid firebase service account json and rejects invalid`() {
        val sample = """
            {
              "project_id": "demo-proj",
              "client_email": "firebase-adminsdk@demo-proj.iam.gserviceaccount.com",
              "private_key": "-----BEGIN PRIVATE KEY-----\nTEST\n-----END PRIVATE KEY-----\n"
            }
        """.trimIndent()
        val parsed = CloudflareDeployer.parseFirebaseServiceAccountJson(sample)
        assertNotNull(parsed)
        assertEquals("demo-proj", parsed!!.projectId)
        assertEquals("firebase-adminsdk@demo-proj.iam.gserviceaccount.com", parsed.clientEmail)

        assertNull(CloudflareDeployer.parseFirebaseServiceAccountJson("""{"project_id": "only-id"}"""))
        assertNull(CloudflareDeployer.parseFirebaseServiceAccountJson("not json"))
    }

    @Test
    fun `generates high-entropy access key with CL prefix`() {
        val k1 = CloudflareDeployer.generateRandomAccessKey()
        val k2 = CloudflareDeployer.generateRandomAccessKey()
        assertTrue(k1.startsWith("CL-"))
        assertEquals(23, k1.length)
        assertTrue(k1 != k2)
    }
}
