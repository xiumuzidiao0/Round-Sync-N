package ca.pkay.rcloneexplorer.Database.json

import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated password encryption helper for Round-Sync unified backup archives.
 *
 * Wire format:
 * - 5 bytes: magic header `"RSBK1"`
 * - 16 bytes: random PBKDF2 salt
 * - 12 bytes: random AES-GCM IV
 * - N bytes: AES-256-GCM ciphertext + 128-bit authentication tag (with `"RSBK1"` as AAD)
 */
object BackupCrypto {

    private val MAGIC = "RSBK1".toByteArray(StandardCharsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_BITS = 256
    private const val HEADER_BYTES = 5 + SALT_BYTES + IV_BYTES

    private val secureRandom = SecureRandom()

    @JvmStatic
    fun isEncryptedBackup(data: ByteArray?): Boolean {
        if (data == null || data.size < MAGIC.size) return false
        for (i in MAGIC.indices) {
            if (data[i] != MAGIC[i]) return false
        }
        return true
    }

    @JvmStatic
    fun isZipArchive(data: ByteArray?): Boolean {
        if (data == null || data.size < 4) return false
        // Standard PKZIP local file header (PK\x03\x04) or empty archive EOCD (PK\x05\x06)
        return data[0] == 0x50.toByte() &&
            data[1] == 0x4B.toByte() &&
            ((data[2] == 0x03.toByte() && data[3] == 0x04.toByte()) ||
                (data[2] == 0x05.toByte() && data[3] == 0x06.toByte()))
    }

    @JvmStatic
    @Throws(GeneralSecurityException::class)
    fun encrypt(plainBytes: ByteArray, password: String): ByteArray {
        require(password.isNotEmpty()) { "Backup password must not be empty" }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        val encrypted = cipher.doFinal(plainBytes)

        val output = ByteArray(HEADER_BYTES + encrypted.size)
        System.arraycopy(MAGIC, 0, output, 0, MAGIC.size)
        System.arraycopy(salt, 0, output, MAGIC.size, SALT_BYTES)
        System.arraycopy(iv, 0, output, MAGIC.size + SALT_BYTES, IV_BYTES)
        System.arraycopy(encrypted, 0, output, HEADER_BYTES, encrypted.size)
        return output
    }

    @JvmStatic
    @Throws(GeneralSecurityException::class)
    fun decrypt(encryptedBytes: ByteArray, password: String): ByteArray {
        require(password.isNotEmpty()) { "Backup password must not be empty" }
        if (!isEncryptedBackup(encryptedBytes) || encryptedBytes.size <= HEADER_BYTES + (GCM_TAG_BITS / 8)) {
            throw GeneralSecurityException("Invalid or truncated encrypted backup archive")
        }

        val salt = encryptedBytes.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        val iv = encryptedBytes.copyOfRange(MAGIC.size + SALT_BYTES, HEADER_BYTES)
        val payload = encryptedBytes.copyOfRange(HEADER_BYTES, encryptedBytes.size)
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC)
        return cipher.doFinal(payload)
    }

    @Throws(GeneralSecurityException::class)
    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val encoded = factory.generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
