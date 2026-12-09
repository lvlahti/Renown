package io.nekohasekai.sagernet.renown.otp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

class OtpStoreEncryptionTest {

    private class JvmAesGcmCipher : OtpStore.SecretCipher {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val random = SecureRandom()

        override fun encrypt(plaintext: ByteArray): OtpStore.EncryptedPayload {
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            return OtpStore.EncryptedPayload(iv = iv, ciphertext = cipher.doFinal(plaintext))
        }

        override fun decrypt(payload: OtpStore.EncryptedPayload): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload.iv))
            return cipher.doFinal(payload.ciphertext)
        }
    }

    private fun newEngine(dir: File, cipher: OtpStore.SecretCipher = JvmAesGcmCipher()): OtpStore.StorageEngine =
        OtpStore.StorageEngine(
            dir = dir,
            cipher = cipher,
            encodeBase64 = { Base64.getEncoder().encodeToString(it) },
            decodeBase64 = { Base64.getDecoder().decode(it) },
        )

    @Test
    fun secretsAreEncryptedAtRestAndRoundTripCleanly() {
        val dir = Files.createTempDirectory("renown-otp-enc").toFile()
        try {
            val engine = newEngine(dir)
            val account = TotpGenerator.OtpAccount(
                id = "acc-1",
                name = "CorpVPN",
                issuer = "ExampleCorp",
                secret = "JBSWY3DPEHPK3PXP",
                type = TotpGenerator.Type.TOTP,
            )
            engine.add(account)

            assertTrue(engine.isEncryptedAtRest())
            val encFile = File(dir, OtpStore.ENCRYPTED_FILE_NAME)
            assertTrue(encFile.exists())
            val diskContent = encFile.readText(Charsets.UTF_8)
            assertFalse("Plaintext Base32 secret must NEVER appear on disk", diskContent.contains("JBSWY3DPEHPK3PXP"))
            assertFalse("Account name must be encrypted inside AEAD ciphertext", diskContent.contains("CorpVPN"))
            assertTrue(diskContent.contains("AES-256-GCM"))

            val loaded = engine.load()
            assertEquals(1, loaded.size)
            assertEquals("CorpVPN", loaded[0].name)
            assertEquals("JBSWY3DPEHPK3PXP", loaded[0].secret)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun legacyPlaintextJsonMigratesSafelyAndIsDeleted() {
        val dir = Files.createTempDirectory("renown-otp-mig").toFile()
        try {
            val legacyFile = File(dir, OtpStore.LEGACY_PLAINTEXT_FILE_NAME)
            val account = TotpGenerator.OtpAccount(
                id = "legacy-1",
                name = "LegacyVPN",
                issuer = "OldIssuer",
                secret = "GEZDGNBVGY3TQOJQ",
                type = TotpGenerator.Type.HOTP,
                counter = 7L,
            )
            legacyFile.writeText(OtpStore.serializeAccountsJson(listOf(account)), Charsets.UTF_8)
            assertTrue(legacyFile.exists())

            val engine = newEngine(dir)
            val loaded = engine.load()

            assertEquals(1, loaded.size)
            assertEquals("LegacyVPN", loaded[0].name)
            assertEquals(7L, loaded[0].counter)
            assertFalse("Legacy plaintext renown_otp.json must be deleted after migration", legacyFile.exists())
            assertTrue(engine.isEncryptedAtRest())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun tamperedCiphertextIsRejectedByAeadTag() {
        val dir = Files.createTempDirectory("renown-otp-tamper").toFile()
        try {
            val engine = newEngine(dir)
            engine.add(
                TotpGenerator.OtpAccount(
                    id = "acc-2",
                    name = "Secure",
                    secret = "JBSWY3DPEHPK3PXP",
                )
            )
            val encFile = File(dir, OtpStore.ENCRYPTED_FILE_NAME)
            val tampered = encFile.readText(Charsets.UTF_8).replaceFirst("\"ct\":\"", "\"ct\":\"AAAA")
            encFile.writeText(tampered, Charsets.UTF_8)

            // AEAD verification fails cleanly rather than returning corrupted secret data
            assertTrue(engine.load().isEmpty())
            // An unreadable store must not be treated as a fresh empty account list on mutation.
            org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                engine.add(TotpGenerator.OtpAccount(id = "new", name = "New", secret = "JBSWY3DPEHPK3PXP"))
            }
            org.junit.Assert.assertThrows(IllegalStateException::class.java) { engine.save(emptyList()) }
            assertEquals(tampered, encFile.readText(Charsets.UTF_8))
        } finally {
            dir.deleteRecursively()
        }
    }
}
