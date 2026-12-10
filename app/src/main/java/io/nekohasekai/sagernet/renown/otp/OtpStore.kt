package io.nekohasekai.sagernet.renown.otp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted, cross-process-safe local persistence for Renown OTP Manager accounts.
 *
 * Security model:
 * - Secrets are encrypted at rest using Android Keystore-backed AES-256-GCM (`renown_otp.enc`)
 *   with a fresh 96-bit IV per write and 128-bit AEAD authentication tag.
 * - Cross-process access (`:bg` VpnAuthRuntime vs UI process) is serialized with an OS-level
 *   file lock (`renown_otp.lock`) plus atomic temp-file replacement.
 * - Legacy plaintext `renown_otp.json` files from v1.0.0 are transparently migrated into
 *   `renown_otp.enc`, verified by decrypting back, and securely zero-wiped + deleted.
 */
object OtpStore {

    interface SecretCipher {
        fun encrypt(plaintext: ByteArray): EncryptedPayload
        fun decrypt(payload: EncryptedPayload): ByteArray
    }

    data class EncryptedPayload(
        val iv: ByteArray,
        val ciphertext: ByteArray,
    )

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "renown_otp_aes256_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    internal const val ENCRYPTED_FILE_NAME = "renown_otp.enc"
    internal const val LEGACY_PLAINTEXT_FILE_NAME = "renown_otp.json"
    private const val LOCK_FILE_NAME = "renown_otp.lock"

    private val processLock = Any()

    /** Production cipher backed by hardware/TEE-assisted AndroidKeyStore AES-256-GCM. */
    private object AndroidKeyStoreCipher : SecretCipher {

        private fun getOrCreateKey(): SecretKey {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGen.init(spec)
            return keyGen.generateKey()
        }

        override fun encrypt(plaintext: ByteArray): EncryptedPayload {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ciphertext = cipher.doFinal(plaintext)
            return EncryptedPayload(iv = cipher.iv, ciphertext = ciphertext)
        }

        override fun decrypt(payload: EncryptedPayload): ByteArray {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_BITS, payload.iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
            return cipher.doFinal(payload.ciphertext)
        }
    }

    /**
     * Testable storage engine decoupled from Android `Context` and `AndroidKeyStore` so JVM unit
     * tests can exercise AES-GCM encryption, AEAD tamper detection, and legacy migration directly.
     */
    class StorageEngine(
        private val dir: File,
        private val cipher: SecretCipher,
        private val encodeBase64: (ByteArray) -> String = {
            Base64.encodeToString(it, Base64.NO_WRAP)
        },
        private val decodeBase64: (String) -> ByteArray = {
            Base64.decode(it, Base64.DEFAULT)
        },
    ) {
        private val encryptedFile get() = File(dir, ENCRYPTED_FILE_NAME)
        private val legacyFile get() = File(dir, LEGACY_PLAINTEXT_FILE_NAME)
        private val lockFile get() = File(dir, LOCK_FILE_NAME)

        private inline fun <T> withCrossProcessLock(block: () -> T): T = synchronized(processLock) {
            dir.mkdirs()
            RandomAccessFile(lockFile, "rw").use { raf ->
                raf.channel.lock().use {
                    block()
                }
            }
        }

        /** True when the encrypted store exists and no legacy plaintext file remains. */
        fun isEncryptedAtRest(): Boolean = encryptedFile.exists() && !legacyFile.exists()

        fun load(): List<TotpGenerator.OtpAccount> = withCrossProcessLock {
            migrateLegacyIfNeededLocked()
            val file = encryptedFile
            if (!file.exists()) return@withCrossProcessLock emptyList()
            val plaintext = decryptFileLocked(file) ?: return@withCrossProcessLock emptyList()
            parseAccountsJson(String(plaintext, Charsets.UTF_8))
        }

        fun save(accounts: List<TotpGenerator.OtpAccount>) = withCrossProcessLock {
            // Refuse to overwrite a store that cannot be authenticated/decrypted.
            readCurrentLocked()
            migrateLegacyIfNeededLocked()
            writeEncryptedLocked(accounts)
            // If a legacy plaintext file somehow still existed, remove it safely after encrypted write succeeds.
            if (legacyFile.exists()) secureDelete(legacyFile)
        }

        fun add(account: TotpGenerator.OtpAccount): List<TotpGenerator.OtpAccount> = withCrossProcessLock {
            migrateLegacyIfNeededLocked()
            val current = readCurrentLocked()
            val next = current.toMutableList().apply { add(account) }
            writeEncryptedLocked(next)
            next
        }

        fun delete(id: String): List<TotpGenerator.OtpAccount> = withCrossProcessLock {
            migrateLegacyIfNeededLocked()
            val next = readCurrentLocked().filterNot { it.id == id }
            writeEncryptedLocked(next)
            next
        }

        fun incrementCounter(id: String): List<TotpGenerator.OtpAccount> = withCrossProcessLock {
            migrateLegacyIfNeededLocked()
            val next = readCurrentLocked().map {
                if (it.id == id) it.copy(counter = it.counter + 1L) else it
            }
            writeEncryptedLocked(next)
            next
        }

        private fun readCurrentLocked(): List<TotpGenerator.OtpAccount> {
            val file = encryptedFile
            if (!file.exists()) return emptyList()
            val plaintext = decryptFileLocked(file)
                ?: throw IllegalStateException("OTP store cannot be decrypted; existing data was preserved")
            return parseAccountsJson(String(plaintext, Charsets.UTF_8))
        }

        private fun migrateLegacyIfNeededLocked() {
            val legacy = legacyFile
            if (!legacy.exists()) return
            val raw = legacy.readText(Charsets.UTF_8)
            check(JSONObject(raw).optJSONArray("accounts") != null) { "Invalid legacy OTP store" }
            val legacyAccounts = parseAccountsJson(raw)

            if (encryptedFile.exists()) {
                // Merge any accounts from legacy not already present by id/secret into encrypted store.
                val existing = readCurrentLocked()
                val seenIds = existing.map { it.id }.toHashSet()
                val merged = existing + legacyAccounts.filter { it.id !in seenIds }
                writeEncryptedLocked(merged)
            } else {
                writeEncryptedLocked(legacyAccounts)
            }

            // Verify decryption round-trip before wiping legacy plaintext file.
            val verified = decryptFileLocked(encryptedFile)
            if (verified != null) {
                secureDelete(legacy)
            }
        }

        private fun writeEncryptedLocked(accounts: List<TotpGenerator.OtpAccount>) {
            val json = serializeAccountsJson(accounts)
            val encrypted = cipher.encrypt(json.toByteArray(Charsets.UTF_8))
            val envelope = JSONObject().apply {
                put("v", 2)
                put("alg", "AES-256-GCM")
                put("iv", encodeBase64(encrypted.iv))
                put("ct", encodeBase64(encrypted.ciphertext))
            }.toString()

            val target = encryptedFile
            val tmp = File(dir, "$ENCRYPTED_FILE_NAME.tmp")
            tmp.writeText(envelope, Charsets.UTF_8)
            try {
                check(tmp.renameTo(target)) { "Could not replace OTP store; existing data was preserved" }
            } finally {
                tmp.delete()
            }
        }

        private fun decryptFileLocked(file: File): ByteArray? = runCatching {
            val env = JSONObject(file.readText(Charsets.UTF_8))
            if (env.optInt("v", 0) != 2) return null
            val iv = decodeBase64(env.getString("iv"))
            val ct = decodeBase64(env.getString("ct"))
            cipher.decrypt(EncryptedPayload(iv = iv, ciphertext = ct))
        }.getOrNull()

        private fun secureDelete(file: File) {
            runCatching {
                if (file.exists() && file.isFile) {
                    val len = file.length().toInt().coerceIn(0, 1024 * 1024)
                    if (len > 0) {
                        RandomAccessFile(file, "rws").use { raf ->
                            raf.seek(0)
                            raf.write(ByteArray(len))
                        }
                    }
                    file.delete()
                }
            }
        }
    }

    private fun engine(context: Context): StorageEngine =
        StorageEngine(context.applicationContext.filesDir, AndroidKeyStoreCipher)

    fun load(context: Context): List<TotpGenerator.OtpAccount> = engine(context).load()

    fun save(context: Context, accounts: List<TotpGenerator.OtpAccount>) = engine(context).save(accounts)

    fun add(context: Context, account: TotpGenerator.OtpAccount): List<TotpGenerator.OtpAccount> =
        engine(context).add(account)

    fun delete(context: Context, id: String): List<TotpGenerator.OtpAccount> =
        engine(context).delete(id)

    fun incrementCounter(context: Context, id: String): List<TotpGenerator.OtpAccount> =
        engine(context).incrementCounter(id)

    fun isEncryptedAtRest(context: Context): Boolean = engine(context).isEncryptedAtRest()

    fun expandForContext(context: Context, text: String): String {
        if (!text.contains("{{otp:", ignoreCase = true)) return text
        return TotpGenerator.expandPlaceholders(text, load(context))
    }

    internal fun serializeAccountsJson(accounts: List<TotpGenerator.OtpAccount>): String {
        val arr = JSONArray()
        for (a in accounts) {
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("name", a.name)
                    put("issuer", a.issuer)
                    put("secret", a.normalizedSecret())
                    put("type", a.type.name)
                    put("algorithm", a.algorithm.uriName)
                    put("digits", a.digits)
                    put("period", a.period)
                    put("counter", a.counter)
                }
            )
        }
        return JSONObject().apply {
            put("version", 1)
            put("accounts", arr)
        }.toString()
    }

    internal fun parseAccountsJson(raw: String): List<TotpGenerator.OtpAccount> = runCatching {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("accounts") ?: JSONArray()
        val out = ArrayList<TotpGenerator.OtpAccount>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val secret = obj.optString("secret").trim()
            if (secret.isEmpty() || !TotpGenerator.isValidBase32(secret)) continue
            val type = if (obj.optString("type").equals("HOTP", ignoreCase = true)) {
                TotpGenerator.Type.HOTP
            } else {
                TotpGenerator.Type.TOTP
            }
            out.add(
                TotpGenerator.OtpAccount(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    name = obj.optString("name").ifBlank { "OTP Account" },
                    issuer = obj.optString("issuer"),
                    secret = secret,
                    type = type,
                    algorithm = TotpGenerator.Algorithm.fromName(obj.optString("algorithm")),
                    digits = obj.optInt("digits", 6).coerceIn(6, 8),
                    period = obj.optInt("period", 30).coerceAtLeast(1),
                    counter = obj.optLong("counter", 0L).coerceAtLeast(0L),
                )
            )
        }
        out
    }.getOrDefault(emptyList())
}
