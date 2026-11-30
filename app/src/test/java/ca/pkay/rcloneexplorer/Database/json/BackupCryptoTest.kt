package ca.pkay.rcloneexplorer.Database.json

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class BackupCryptoTest {

    @Test
    fun encryptAndDecryptRoundTripsAndDetectsMagicHeaders() {
        val sampleZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "mock-zip-content-123".toByteArray()
        assertTrue(BackupCrypto.isZipArchive(sampleZip))
        assertFalse(BackupCrypto.isEncryptedBackup(sampleZip))

        val emptyZip = byteArrayOf(0x50, 0x4B, 0x05, 0x06, 0x00, 0x00)
        assertTrue(BackupCrypto.isZipArchive(emptyZip))

        val encryptedA = BackupCrypto.encrypt(sampleZip, "s3cr3t-Pass!")
        val encryptedB = BackupCrypto.encrypt(sampleZip, "s3cr3t-Pass!")

        assertTrue(BackupCrypto.isEncryptedBackup(encryptedA))
        assertFalse(BackupCrypto.isZipArchive(encryptedA))
        assertFalse(encryptedA.contentEquals(encryptedB))

        val decrypted = BackupCrypto.decrypt(encryptedA, "s3cr3t-Pass!")
        assertArrayEquals(sampleZip, decrypted)
    }

    @Test(expected = GeneralSecurityException::class)
    fun wrongPasswordRejectsDecryption() {
        val encrypted = BackupCrypto.encrypt("hello-backup".toByteArray(), "correct-password")
        BackupCrypto.decrypt(encrypted, "wrong-password")
    }

    @Test(expected = GeneralSecurityException::class)
    fun tamperedCiphertextFailsGcmAuthentication() {
        val encrypted = BackupCrypto.encrypt("sensitive-config".toByteArray(), "my-password")
        encrypted[encrypted.size - 1] = (encrypted[encrypted.size - 1].toInt() xor 0xFF).toByte()
        BackupCrypto.decrypt(encrypted, "my-password")
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyPasswordIsRejected() {
        BackupCrypto.encrypt("payload".toByteArray(), "")
    }
}
