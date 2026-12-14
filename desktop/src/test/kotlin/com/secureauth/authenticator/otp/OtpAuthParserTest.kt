package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpAuthParserTest {
    @Test
    fun parsesFullTotpUri() {
        val d = OtpAuthParser.parse("otpauth://totp/ACME%20Co:john.doe@email.com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60")
        assertEquals(OtpType.TOTP, d.type)
        assertEquals("ACME Co", d.issuer)
        assertEquals("john.doe@email.com", d.accountName)
        assertEquals("HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ", d.secret)
        assertEquals(OtpAlgorithm.SHA256, d.algorithm)
        assertEquals(8, d.digits)
        assertEquals(60, d.period)
    }

    @Test
    fun appliesDefaults() {
        val d = OtpAuthParser.parse("otpauth://totp/Example:alice@google.com?secret=JBSWY3DPEHPK3PXP&issuer=Example")
        assertEquals(OtpAlgorithm.SHA1, d.algorithm)
        assertEquals(6, d.digits)
        assertEquals(30, d.period)
        assertEquals("Example", d.issuer)
        assertEquals("alice@google.com", d.accountName)
    }

    @Test
    fun issuerFromLabelWhenParameterMissing_andParameterWinsOverLabel() {
        assertEquals("GitHub", OtpAuthParser.parse("otpauth://totp/GitHub:octocat?secret=JBSWY3DPEHPK3PXP").issuer)
        assertEquals("Real", OtpAuthParser.parse("otpauth://totp/Label:me?secret=JBSWY3DPEHPK3PXP&issuer=Real").issuer)
        val noIssuer = OtpAuthParser.parse("otpauth://totp/justme?secret=JBSWY3DPEHPK3PXP")
        assertEquals("", noIssuer.issuer)
        assertEquals("justme", noIssuer.accountName)
    }

    @Test
    fun handlesEncodingAndCase() {
        val d = OtpAuthParser.parse("OTPAUTH://TOTP/My%3AService:user%2Btag@x.com?SECRET=jbsw%20y3dp%20ehpk%203pxp&Issuer=My+Service&ALGORITHM=sha512")
        assertEquals("My Service", d.issuer)          // '+' in query means space
        assertEquals("Service:user+tag@x.com", d.accountName) // only the first ':' separates issuer
        assertEquals("JBSWY3DPEHPK3PXP", d.secret)
        assertEquals(OtpAlgorithm.SHA512, d.algorithm)
    }

    @Test
    fun parsesHotp() {
        val d = OtpAuthParser.parse("otpauth://hotp/Bank:me?secret=JBSWY3DPEHPK3PXP&counter=42&digits=6")
        assertEquals(OtpType.HOTP, d.type)
        assertEquals(42L, d.counter)
    }

    @Test
    fun rejectsInvalidCodes() {
        val bad = listOf(
            "https://example.com",
            "hello world",
            "otpauth://xotp/A:b?secret=JBSWY3DPEHPK3PXP",
            "otpauth://totp/A:b",
            "otpauth://totp/A:b?secret=",
            "otpauth://totp/A:b?secret=NOT_BASE32!!",
            "otpauth://totp/A:b?secret=JBSWY3DP",                      // too short
            "otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&digits=4",
            "otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&digits=x",
            "otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&period=0",
            "otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP&algorithm=MD5",
            "otpauth://hotp/A:b?secret=JBSWY3DPEHPK3PXP&counter=-1",
            "otpauth://totp/?secret=JBSWY3DPEHPK3PXP",                 // no label at all
            "otpauth://totp/A%ZZ:b?secret=JBSWY3DPEHPK3PXP",           // malformed escape
            "otpauth-migration://offline?data=abc",
            "otpauth://totp/" + "a".repeat(5000) + "?secret=JBSWY3DPEHPK3PXP",
        )
        bad.forEach { uri ->
            assertThrows("should reject: ${uri.take(60)}", OtpAuthParseException::class.java) { OtpAuthParser.parse(uri) }
            assertNull(OtpAuthParser.parseOrNull(uri))
        }
    }

    @Test
    fun roundTripsThroughBuilder() {
        val original = OtpAuthData(OtpType.TOTP, "Acme Corp", "jane@acme.io", "JBSWY3DPEHPK3PXP", OtpAlgorithm.SHA256, 8, 45, 0)
        assertEquals(original, OtpAuthParser.parse(OtpAuthParser.build(original)))
    }

    @Test
    fun toStringNeverLeaksSecret() {
        val d = OtpAuthParser.parse("otpauth://totp/A:b?secret=JBSWY3DPEHPK3PXP")
        assertFalse(d.toString().contains("JBSWY3DPEHPK3PXP"))
        assertTrue(d.toString().contains("redacted"))
    }
}
