package io.nekohasekai.sagernet.renown.otp

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/**
 * Pure RFC 6238 (TOTP) and RFC 4226 (HOTP) generator and otpauth:// URI parser,
 * providing parity with Throne Desktop's built-in OTP Manager and OtpPlaceholder expansion.
 */
object TotpGenerator {

    enum class Type { TOTP, HOTP }

    enum class Algorithm(val hmacName: String, val uriName: String) {
        SHA1("HmacSHA1", "SHA1"),
        SHA256("HmacSHA256", "SHA256"),
        SHA512("HmacSHA512", "SHA512");

        companion object {
            fun fromName(name: String?): Algorithm = when (name?.trim()?.uppercase(Locale.US)) {
                "SHA256", "HMACSHA256" -> SHA256
                "SHA512", "HMACSHA512" -> SHA512
                else -> SHA1
            }
        }
    }

    data class OtpAccount(
        val id: String,
        val name: String,
        val issuer: String = "",
        val secret: String,
        val type: Type = Type.TOTP,
        val algorithm: Algorithm = Algorithm.SHA1,
        val digits: Int = 6,
        val period: Int = 30,
        val counter: Long = 0L,
    ) {
        fun normalizedSecret(): String = secret.replace(" ", "").replace("-", "").uppercase(Locale.US)
    }

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private val PLACEHOLDER_REGEX = Regex("""\{\{otp:([^{}]+)\}\}""", RegexOption.IGNORE_CASE)

    /** Decodes an RFC 4648 Base32 secret (case-insensitive, ignores spaces/hyphens/padding). */
    fun decodeBase32(input: String): ByteArray {
        val cleaned = input.replace(" ", "").replace("-", "").replace("=", "").uppercase(Locale.US)
        require(cleaned.isNotEmpty()) { "Empty Base32 secret" }
        val out = ByteArray((cleaned.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var idx = 0
        for (ch in cleaned) {
            val value = BASE32_ALPHABET.indexOf(ch)
            require(value >= 0) { "Invalid Base32 character: $ch" }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (idx < out.size) {
                    out[idx++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                }
            }
        }
        require(idx > 0) { "Base32 secret too short" }
        return if (idx == out.size) out else out.copyOf(idx)
    }

    fun isValidBase32(input: String): Boolean = runCatching { decodeBase32(input) }.isSuccess

    /** Generates an RFC 4226 HOTP code for [counter]. */
    fun generateHotp(
        secretBytes: ByteArray,
        counter: Long,
        digits: Int = 6,
        algorithm: Algorithm = Algorithm.SHA1,
    ): String {
        require(digits in 6..8) { "Digits must be 6, 7, or 8" }
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance(algorithm.hmacName)
        mac.init(SecretKeySpec(secretBytes, algorithm.hmacName))
        val hash = mac.doFinal(counterBytes)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary =
            ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
        val modulo = 10.0.pow(digits).toInt()
        val otp = binary % modulo
        return otp.toString().padStart(digits, '0')
    }

    /** Generates an RFC 6238 TOTP code at [epochSeconds]. */
    fun generateTotp(
        secretBase32: String,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        period: Int = 30,
        digits: Int = 6,
        algorithm: Algorithm = Algorithm.SHA1,
    ): String {
        require(period > 0) { "Period must be positive" }
        val step = epochSeconds / period
        return generateHotp(decodeBase32(secretBase32), step, digits, algorithm)
    }

    fun generateCode(account: OtpAccount, epochSeconds: Long = System.currentTimeMillis() / 1000L): String =
        when (account.type) {
            Type.TOTP -> generateTotp(account.secret, epochSeconds, account.period, account.digits, account.algorithm)
            Type.HOTP -> generateHotp(decodeBase32(account.secret), account.counter, account.digits, account.algorithm)
        }

    fun remainingSeconds(period: Int, epochSeconds: Long = System.currentTimeMillis() / 1000L): Int {
        if (period <= 0) return 0
        val elapsed = (epochSeconds % period).toInt()
        return period - elapsed
    }

    /** Parses an `otpauth://totp/...` or `otpauth://hotp/...` URI into an [OtpAccount]. */
    fun parseOtpAuthUri(rawUri: String, idGenerator: () -> String): OtpAccount {
        val trimmed = rawUri.trim()
        val uri = URI(trimmed)
        require(uri.scheme.equals("otpauth", ignoreCase = true)) { "Unsupported scheme: ${uri.scheme}" }
        val type = when (uri.host?.lowercase(Locale.US)) {
            "totp" -> Type.TOTP
            "hotp" -> Type.HOTP
            else -> throw IllegalArgumentException("Unsupported OTP type: ${uri.host}")
        }
        val rawPath = (uri.rawPath ?: "").removePrefix("/")
        val decodedLabel = URLDecoder.decode(rawPath, "UTF-8")
        val params = parseQuery(uri.rawQuery.orEmpty())
        val secret = params["secret"]?.trim().orEmpty()
        require(secret.isNotEmpty() && isValidBase32(secret)) { "Missing or invalid Base32 secret" }

        val labelIssuer: String
        val accountName: String
        val colonIdx = decodedLabel.indexOf(':')
        if (colonIdx >= 0) {
            labelIssuer = decodedLabel.substring(0, colonIdx).trim()
            accountName = decodedLabel.substring(colonIdx + 1).trim()
        } else {
            labelIssuer = ""
            accountName = decodedLabel.trim()
        }
        val issuer = params["issuer"]?.trim().orEmpty().ifEmpty { labelIssuer }
        val name = accountName.ifEmpty { issuer.ifEmpty { "OTP Account" } }
        val algorithm = Algorithm.fromName(params["algorithm"])
        val digits = params["digits"]?.toIntOrNull()?.takeIf { it in 6..8 } ?: 6
        val period = params["period"]?.toIntOrNull()?.takeIf { it > 0 } ?: 30
        val counter = params["counter"]?.toLongOrNull()?.takeIf { it >= 0L } ?: 0L

        return OtpAccount(
            id = idGenerator(),
            name = name,
            issuer = issuer,
            secret = secret.replace(" ", "").uppercase(Locale.US),
            type = type,
            algorithm = algorithm,
            digits = digits,
            period = period,
            counter = counter,
        )
    }

    fun toOtpAuthUri(account: OtpAccount): String {
        val typeStr = if (account.type == Type.HOTP) "hotp" else "totp"
        val label = if (account.issuer.isNotBlank()) "${account.issuer}:${account.name}" else account.name
        val encodedLabel = URLEncoder.encode(label, "UTF-8").replace("+", "%20")
        val sb = StringBuilder("otpauth://$typeStr/$encodedLabel?secret=${account.normalizedSecret()}")
        if (account.issuer.isNotBlank()) {
            sb.append("&issuer=").append(URLEncoder.encode(account.issuer, "UTF-8").replace("+", "%20"))
        }
        sb.append("&algorithm=").append(account.algorithm.uriName)
        sb.append("&digits=").append(account.digits)
        if (account.type == Type.TOTP) {
            sb.append("&period=").append(account.period)
        } else {
            sb.append("&counter=").append(account.counter)
        }
        return sb.toString()
    }

    /**
     * Expands `{{otp:Name}}` placeholders in VPN credentials (matching Throne Desktop's OtpPlaceholder.cpp).
     * Unknown names are left untouched so callers can spot typos.
     */
    fun expandPlaceholders(
        text: String,
        accounts: List<OtpAccount>,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): String {
        if (!text.contains("{{otp:", ignoreCase = true)) return text
        return PLACEHOLDER_REGEX.replace(text) { match ->
            val target = match.groupValues[1].trim()
            val found = accounts.firstOrNull {
                it.name.equals(target, ignoreCase = true) ||
                    (it.issuer.isNotBlank() && "${it.issuer}:${it.name}".equals(target, ignoreCase = true))
            }
            if (found != null) {
                runCatching { generateCode(found, epochSeconds) }.getOrDefault(match.value)
            } else {
                match.value
            }
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = URLDecoder.decode(if (eq >= 0) pair.substring(0, eq) else pair, "UTF-8").lowercase(Locale.US)
            val value = if (eq >= 0) URLDecoder.decode(pair.substring(eq + 1), "UTF-8") else ""
            result[key] = value
        }
        return result
    }
}
