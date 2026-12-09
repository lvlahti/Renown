package io.nekohasekai.sagernet.renown.otp

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local app-private persistence for Renown OTP Manager accounts.
 * Stored in `filesDir/renown_otp.json` (excluded from Android cloud backup) with atomic temp-file replacement.
 */
object OtpStore {

    private const val FILE_NAME = "renown_otp.json"
    private val lock = Any()

    private fun storageFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    fun load(context: Context): List<TotpGenerator.OtpAccount> = synchronized(lock) {
        val file = storageFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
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

    fun save(context: Context, accounts: List<TotpGenerator.OtpAccount>) = synchronized(lock) {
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
        val payload = JSONObject().apply {
            put("version", 1)
            put("accounts", arr)
        }.toString(2)
        val target = storageFile(context)
        val tmp = File(target.parentFile, "$FILE_NAME.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(payload, Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun add(context: Context, account: TotpGenerator.OtpAccount): List<TotpGenerator.OtpAccount> = synchronized(lock) {
        val next = load(context).toMutableList().apply { add(account) }
        save(context, next)
        next
    }

    fun delete(context: Context, id: String): List<TotpGenerator.OtpAccount> = synchronized(lock) {
        val next = load(context).filterNot { it.id == id }
        save(context, next)
        next
    }

    fun incrementCounter(context: Context, id: String): List<TotpGenerator.OtpAccount> = synchronized(lock) {
        val next = load(context).map { if (it.id == id) it.copy(counter = it.counter + 1L) else it }
        save(context, next)
        next
    }

    fun expandForContext(context: Context, text: String): String {
        if (!text.contains("{{otp:", ignoreCase = true)) return text
        return TotpGenerator.expandPlaceholders(text, load(context))
    }
}
