package com.example.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Android Keystore-backed AES-256-GCM encryption utility for locally stored credentials,
 * activity logs, and backup metadata.
 *
 * Security properties:
 * - Generates a hardware/TEE-backed 256-bit AES key in `AndroidKeyStore` when running on Android.
 * - Uses AES/GCM/NoPadding with a fresh random 12-byte IV on every [encrypt] call (no static IV).
 * - Never embeds a static encryption key for new ciphertexts; in JVM-only unit tests without
 *   `AndroidKeyStore`, uses an ephemeral in-memory random 256-bit key.
 */
object CryptoHelper {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "mobile_optimiser_aes256_gcm_v2"
    private const val GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_PREFIX = "GCM1:"

    // Read-only legacy CBC compatibility for migrating pre-existing records from older installs.
    private const val LEGACY_CBC_TRANSFORMATION = "AES/CBC/PKCS5Padding"

    private val secureRandom = SecureRandom()

    @Volatile
    private var ephemeralFallbackKey: SecretKey? = null

    private fun getOrCreateSecretKey(): SecretKey {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                existing
            } else {
                val keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE
                )
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGenerator.init(spec)
                keyGenerator.generateKey()
            }
        } catch (_: Throwable) {
            // Local JVM unit tests (without AndroidKeyStore provider) use an ephemeral in-memory key.
            ephemeralFallbackKey ?: synchronized(this) {
                ephemeralFallbackKey ?: KeyGenerator.getInstance("AES").apply {
                    init(256, secureRandom)
                }.generateKey().also { ephemeralFallbackKey = it }
            }
        }
    }

    private fun encodeBase64(bytes: ByteArray): String {
        return try {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes)
        }
    }

    private fun decodeBase64(value: String): ByteArray {
        return try {
            Base64.decode(value, Base64.DEFAULT)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(value.trim())
        }
    }

    /**
     * Encrypts [plainText] using AES-256-GCM backed by Android Keystore with a fresh random IV.
     */
    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherText, 0, combined, iv.size, cipherText.size)
        return GCM_PREFIX + encodeBase64(combined)
    }

    /**
     * Decrypts a [GCM_PREFIX] AES-256-GCM payload back to UTF-8 plaintext.
     * Supports read-only migration of legacy CBC payloads without weakening new encryptions.
     */
    fun decrypt(encryptedText: String): String {
        if (encryptedText.isEmpty()) return ""
        return try {
            when {
                encryptedText.startsWith(GCM_PREFIX) -> {
                    val payload = decodeBase64(encryptedText.removePrefix(GCM_PREFIX))
                    if (payload.size <= GCM_IV_LENGTH_BYTES) {
                        return "Decryption failed or invalid key payload."
                    }
                    val iv = payload.copyOfRange(0, GCM_IV_LENGTH_BYTES)
                    val cipherBytes = payload.copyOfRange(GCM_IV_LENGTH_BYTES, payload.size)
                    val cipher = Cipher.getInstance(GCM_TRANSFORMATION)
                    cipher.init(
                        Cipher.DECRYPT_MODE,
                        getOrCreateSecretKey(),
                        GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
                    )
                    String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
                }
                encryptedText.startsWith("ENC_ERR:") -> {
                    val rawBase64 = encryptedText.substringAfter("ENC_ERR:")
                    String(decodeBase64(rawBase64), StandardCharsets.UTF_8)
                }
                else -> {
                    // Attempt read-only legacy CBC migration for pre-upgrade local records
                    decryptLegacyCbc(encryptedText)
                }
            }
        } catch (_: Exception) {
            "Decryption failed or invalid key payload."
        }
    }

    /**
     * Encrypts a sensitive preference value (such as a user-supplied API key). Returns empty string
     * when blank so empty keys are never persisted.
     */
    fun encryptPreference(plainValue: String): String {
        val trimmed = plainValue.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            encrypt(trimmed)
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Decrypts a preference value. If a pre-upgrade plaintext preference is read, returns it cleanly
     * so callers can transparently re-encrypt on next save.
     */
    fun decryptPreference(storedValue: String?): String {
        val raw = storedValue?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        if (raw.startsWith(GCM_PREFIX) || raw.startsWith("ENC_ERR:")) {
            val decrypted = decrypt(raw)
            return if (decrypted.startsWith("Decryption failed")) "" else decrypted
        }
        return raw
    }

    private fun decryptLegacyCbc(legacyBase64: String): String {
        val legacyKey = byteArrayOf(
            0x4D, 0x6F, 0x62, 0x69, 0x6C, 0x65, 0x4F, 0x70,
            0x74, 0x69, 0x6D, 0x69, 0x73, 0x65, 0x72, 0x4B
        )
        val legacyIv = byteArrayOf(
            0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07,
            0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F
        )
        val cipher = Cipher.getInstance(LEGACY_CBC_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(legacyKey, "AES"), IvParameterSpec(legacyIv))
        val decoded = decodeBase64(legacyBase64)
        return String(cipher.doFinal(decoded), StandardCharsets.UTF_8)
    }

    fun isAndroidKeystoreBacked(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && ephemeralFallbackKey == null
}
