package my.fgestudio.chargelink.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher for protecting local secrets
 * (room authToken and optional SERVER_ACCESS_KEY) at rest.
 *
 * Ciphertext format: "enc:v1:<base64url-12B-iv>:<base64url-ciphertext+128b-tag>".
 * Plaintext legacy values are read transparently and re-encrypted on next write/migration.
 */
object SecureSecretStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "chargelink_local_secrets_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val PREFIX = "enc:v1:"

    @Volatile
    var isEncryptionActive: Boolean = false
        private set

    @Volatile
    private var hasProbed: Boolean = false

    private var cachedKey: SecretKey? = null
    private val decryptedCache = HashMap<String, String>()

    fun isEncryptedValue(stored: String?): Boolean = stored?.startsWith(PREFIX) == true

    @Synchronized
    fun clearMemoryCache() {
        decryptedCache.clear()
    }

    fun ensureProbed(): Boolean {
        if (hasProbed) return isEncryptionActive
        return probeAvailability()
    }

    @Synchronized
    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        return runCatching {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            isEncryptionActive = true
            hasProbed = true
            val encoded = PREFIX + encode(iv) + ":" + encode(cipherBytes)
            if (decryptedCache.size > 16) decryptedCache.clear()
            decryptedCache[encoded] = plaintext
            encoded
        }.getOrElse {
            cachedKey = null
            isEncryptionActive = false
            plaintext
        }
    }

    @Synchronized
    fun decrypt(stored: String?): String? {
        if (stored.isNullOrEmpty()) return stored
        if (!stored.startsWith(PREFIX)) return stored
        decryptedCache[stored]?.let { return it }
        val parts = stored.removePrefix(PREFIX).split(':')
        if (parts.size != 2) return null
        val iv = runCatching { decode(parts[0]) }.getOrNull() ?: return null
        val cipherBytes = runCatching { decode(parts[1]) }.getOrNull() ?: return null

        // Retry once after clearing cachedKey to survive transient keystore2/TEE Binder hiccups in Doze.
        for (attempt in 0..1) {
            val plain = runCatching {
                val key = getOrCreateKey()
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                val plainBytes = cipher.doFinal(cipherBytes)
                isEncryptionActive = true
                hasProbed = true
                String(plainBytes, Charsets.UTF_8)
            }.getOrNull()
            if (plain != null) {
                if (decryptedCache.size > 16) decryptedCache.clear()
                decryptedCache[stored] = plain
                return plain
            }
            cachedKey = null
        }
        return null
    }

    @Synchronized
    fun probeAvailability(): Boolean {
        return runCatching {
            getOrCreateKey()
            isEncryptionActive = true
            hasProbed = true
            true
        }.getOrElse {
            cachedKey = null
            isEncryptionActive = false
            hasProbed = true
            false
        }
    }

    private fun getOrCreateKey(): SecretKey {
        cachedKey?.let { return it }
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing: SecretKey? = try {
            keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (_: KeyPermanentlyInvalidatedException) {
            // Only remove and regenerate when Android explicitly marks the key permanently invalidated.
            // Never delete on transient ProviderException / binder errors so stored secrets aren't bricked.
            runCatching { keyStore.deleteEntry(KEY_ALIAS) }
            null
        }
        if (existing != null) {
            cachedKey = existing
            return existing
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey().also { cachedKey = it }
    }

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE)

    private fun decode(text: String): ByteArray =
        Base64.decode(text, Base64.NO_WRAP or Base64.URL_SAFE)
}
