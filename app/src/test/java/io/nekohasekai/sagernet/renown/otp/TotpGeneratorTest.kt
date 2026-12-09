package io.nekohasekai.sagernet.renown.otp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies RFC 6238 (TOTP) / RFC 4226 (HOTP) test vectors, Base32 decoding,
 * otpauth:// URI parsing/serialization, and {{otp:Name}} placeholder expansion.
 */
class TotpGeneratorTest {

    // RFC 6238 Appendix B ASCII seed "12345678901234567890" (20 bytes) in Base32
    private val rfcSha1Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"

    // RFC 6238 Appendix B 32-byte SHA-256 seed "12345678901234567890123456789012"
    private val rfcSha256Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA===="

    @Test
    fun rfc6238Sha1Vectors() {
        assertEquals("94287082", TotpGenerator.generateTotp(rfcSha1Secret, 59L, 30, 8, TotpGenerator.Algorithm.SHA1))
        assertEquals("07081804", TotpGenerator.generateTotp(rfcSha1Secret, 1111111109L, 30, 8, TotpGenerator.Algorithm.SHA1))
        assertEquals("14050471", TotpGenerator.generateTotp(rfcSha1Secret, 1111111111L, 30, 8, TotpGenerator.Algorithm.SHA1))
        assertEquals("89005924", TotpGenerator.generateTotp(rfcSha1Secret, 1234567890L, 30, 8, TotpGenerator.Algorithm.SHA1))
        assertEquals("69279037", TotpGenerator.generateTotp(rfcSha1Secret, 2000000000L, 30, 8, TotpGenerator.Algorithm.SHA1))
    }

    @Test
    fun rfc6238Sha256Vector() {
        assertEquals("46119246", TotpGenerator.generateTotp(rfcSha256Secret, 59L, 30, 8, TotpGenerator.Algorithm.SHA256))
    }

    @Test
    fun base32ValidationAndSpaces() {
        assertTrue(TotpGenerator.isValidBase32("JBSW Y3DP EHPK 3PXP"))
        assertTrue(TotpGenerator.isValidBase32("jbswy3dpehpk3pxp"))
        assertFalse(TotpGenerator.isValidBase32(""))
        assertFalse(TotpGenerator.isValidBase32("INVALID-0189!"))
    }

    @Test
    fun parseAndRoundTripOtpAuthUri() {
        val uri = "otpauth://totp/CorpVPN:alice%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=CorpVPN&algorithm=SHA256&digits=6&period=30"
        val account = TotpGenerator.parseOtpAuthUri(uri) { "id-1" }
        assertEquals("alice@example.com", account.name)
        assertEquals("CorpVPN", account.issuer)
        assertEquals("JBSWY3DPEHPK3PXP", account.secret)
        assertEquals(TotpGenerator.Algorithm.SHA256, account.algorithm)
        assertEquals(6, account.digits)
        assertEquals(30, account.period)

        val serialized = TotpGenerator.toOtpAuthUri(account)
        val reparsed = TotpGenerator.parseOtpAuthUri(serialized) { "id-2" }
        assertEquals(account.name, reparsed.name)
        assertEquals(account.issuer, reparsed.issuer)
        assertEquals(account.secret, reparsed.secret)
        assertEquals(account.algorithm, reparsed.algorithm)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectNonOtpAuthScheme() {
        TotpGenerator.parseOtpAuthUri("https://example.com/?secret=JBSWY3DPEHPK3PXP") { "id" }
    }

    @Test
    fun expandOtpPlaceholdersMatchesNameAndLeavesUnknownIntact() {
        val accounts = listOf(
            TotpGenerator.OtpAccount(
                id = "1",
                name = "WorkVPN",
                issuer = "Acme",
                secret = rfcSha1Secret,
                digits = 8,
                period = 30,
            )
        )
        val expanded = TotpGenerator.expandPlaceholders(
            text = "pin-{{otp:WorkVPN}}-{{otp:Missing}}",
            accounts = accounts,
            epochSeconds = 59L,
        )
        assertEquals("pin-94287082-{{otp:Missing}}", expanded)
    }

    @Test
    fun remainingSecondsCountsDownWithinPeriod() {
        assertEquals(30, TotpGenerator.remainingSeconds(30, 0L))
        assertEquals(1, TotpGenerator.remainingSeconds(30, 29L))
        assertEquals(30, TotpGenerator.remainingSeconds(30, 30L))
    }
}
