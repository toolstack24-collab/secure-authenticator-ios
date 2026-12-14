package com.secureauth.authenticator.otp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Base32Test {
    /** RFC 4648 section 10 test vectors. */
    @Test
    fun rfc4648Vectors() {
        val cases = mapOf("f" to "MY", "fo" to "MZXQ", "foo" to "MZXW6", "foob" to "MZXW6YQ", "fooba" to "MZXW6YTB", "foobar" to "MZXW6YTBOI")
        cases.forEach { (plain, enc) ->
            assertEquals(enc, Base32.encode(plain.toByteArray()))
            assertArrayEquals(plain.toByteArray(), Base32.decode(enc))
        }
    }

    @Test
    fun decodeIsLenientAboutFormatting() {
        val expected = Base32.decode("JBSWY3DPEHPK3PXP")
        assertArrayEquals(expected, Base32.decode("jbsw y3dp ehpk 3pxp"))
        assertArrayEquals(expected, Base32.decode("JBSW-Y3DP-EHPK-3PXP"))
        assertArrayEquals(Base32.decode("MZXW6"), Base32.decode("MZXW6==="))
    }

    @Test
    fun roundTripRandomData() {
        val rnd = java.util.Random(7)
        repeat(50) {
            val data = ByteArray(rnd.nextInt(64) + 1).also(rnd::nextBytes)
            assertArrayEquals(data, Base32.decode(Base32.encode(data)))
        }
    }

    @Test
    fun rejectsInvalidInput() {
        assertThrows(Base32.InvalidBase32Exception::class.java) { Base32.decode("") }
        assertThrows(Base32.InvalidBase32Exception::class.java) { Base32.decode("ABC1") } // '1' not in alphabet
        assertThrows(Base32.InvalidBase32Exception::class.java) { Base32.decode("ABCDEFGHI") } // impossible length
        assertFalse(Base32.isValid("8888"))
        assertTrue(Base32.isValid("JBSWY3DPEHPK3PXP"))
    }
}

class OtpValidatorTest {
    @Test
    fun secretValidation() {
        assertNull(OtpValidator.validateSecret("JBSWY3DPEHPK3PXP")) // 80-bit
        assertNull(OtpValidator.validateSecret("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")) // 160-bit
        assertNotNull(OtpValidator.validateSecret(""))
        assertNotNull(OtpValidator.validateSecret("JBSWY3DP")) // too short (40-bit)
        assertNotNull(OtpValidator.validateSecret("NOT-BASE32-1890!"))
    }

    @Test
    fun labelDigitsPeriodCounter() {
        assertNotNull(OtpValidator.validateLabel("", ""))
        assertNull(OtpValidator.validateLabel("GitHub", ""))
        assertNull(OtpValidator.validateLabel("", "me@example.com"))
        assertNotNull(OtpValidator.validateIssuer("x".repeat(65)))
        assertNotNull(OtpValidator.validateAccountName("bad\u0000name"))
        assertNull(OtpValidator.validateDigits(6)); assertNull(OtpValidator.validateDigits(8))
        assertNotNull(OtpValidator.validateDigits(5)); assertNotNull(OtpValidator.validateDigits(10))
        assertNull(OtpValidator.validatePeriod(30)); assertNotNull(OtpValidator.validatePeriod(0)); assertNotNull(OtpValidator.validatePeriod(1000))
        assertNull(OtpValidator.validateCounter(0)); assertNotNull(OtpValidator.validateCounter(-1))
    }
}
