package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.OtpAlgorithm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HotpGeneratorTest {
    private val secret = "12345678901234567890".toByteArray()

    /** RFC 4226 Appendix D test values. */
    @Test
    fun rfc4226TestVectors() {
        val expected = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        expected.forEachIndexed { counter, code ->
            assertEquals("counter $counter", code, HotpGenerator.generate(secret, counter.toLong(), 6, OtpAlgorithm.SHA1))
        }
    }

    @Test
    fun counterIncrementChangesCode() {
        assertNotEquals(HotpGenerator.generate(secret, 41), HotpGenerator.generate(secret, 42))
    }

    @Test
    fun eightDigitHotpPadsAndTruncatesConsistently() {
        val eight = HotpGenerator.generate(secret, 0, 8)
        assertEquals(8, eight.length)
        assertEquals(HotpGenerator.generate(secret, 0, 6), eight.takeLast(6))
    }

    @Test
    fun rejectsInvalidParameters() {
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(secret, 0, 5) }
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(secret, 0, 9) }
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(secret, -1) }
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(ByteArray(0), 0) }
    }
}

class TotpGeneratorTest {
    private val sha1Seed = "12345678901234567890".toByteArray()
    private val sha256Seed = "12345678901234567890123456789012".toByteArray()
    private val sha512Seed = "1234567890123456789012345678901234567890123456789012345678901234".toByteArray()

    /** RFC 6238 Appendix B: (unix seconds, SHA1, SHA256, SHA512), 8 digits, 30 s step. */
    private val vectors = listOf(
        Triple(59L, "94287082", listOf("46119246", "90693936")),
        Triple(1111111109L, "07081804", listOf("68084774", "25091201")),
        Triple(1111111111L, "14050471", listOf("67062674", "99943326")),
        Triple(1234567890L, "89005924", listOf("91819424", "93441116")),
        Triple(2000000000L, "69279037", listOf("90698825", "38618901")),
        Triple(20000000000L, "65353130", listOf("77737706", "47863826")),
    )

    @Test
    fun rfc6238Sha1() = vectors.forEach { (t, sha1, _) ->
        assertEquals("t=$t", sha1, TotpGenerator.generate(sha1Seed, t * 1000, 30, 8, OtpAlgorithm.SHA1))
    }

    @Test
    fun rfc6238Sha256() = vectors.forEach { (t, _, rest) ->
        assertEquals("t=$t", rest[0], TotpGenerator.generate(sha256Seed, t * 1000, 30, 8, OtpAlgorithm.SHA256))
    }

    @Test
    fun rfc6238Sha512() = vectors.forEach { (t, _, rest) ->
        assertEquals("t=$t", rest[1], TotpGenerator.generate(sha512Seed, t * 1000, 30, 8, OtpAlgorithm.SHA512))
    }

    @Test
    fun sixDigitCodesAreLowSixDigitsOfTheRfcValues() = vectors.forEach { (t, sha1, rest) ->
        assertEquals(sha1.takeLast(6), TotpGenerator.generate(sha1Seed, t * 1000, 30, 6, OtpAlgorithm.SHA1))
        assertEquals(rest[0].takeLast(6), TotpGenerator.generate(sha256Seed, t * 1000, 30, 6, OtpAlgorithm.SHA256))
        assertEquals(rest[1].takeLast(6), TotpGenerator.generate(sha512Seed, t * 1000, 30, 6, OtpAlgorithm.SHA512))
    }

    @Test
    fun codeIsStableWithinAWindowAndChangesAtTheBoundary() {
        val start = 1_700_000_010_000L // exactly on a 30 s boundary (1700000010 % 30 == 0)
        val first = TotpGenerator.generate(sha1Seed, start)
        assertEquals(first, TotpGenerator.generate(sha1Seed, start + 29_999))
        assertNotEquals(first, TotpGenerator.generate(sha1Seed, start + 30_000))
    }

    @Test
    fun countdownIsAccurate() {
        val boundary = 1_700_000_010_000L
        assertEquals(30, TotpGenerator.secondsRemaining(boundary, 30))
        assertEquals(30, TotpGenerator.secondsRemaining(boundary + 999, 30))
        assertEquals(29, TotpGenerator.secondsRemaining(boundary + 1_000, 30))
        assertEquals(1, TotpGenerator.secondsRemaining(boundary + 29_500, 30))
        assertEquals(1f, TotpGenerator.progressRemaining(boundary, 30), 0.0001f)
        assertEquals(0.5f, TotpGenerator.progressRemaining(boundary + 15_000, 30), 0.0001f)
        assertEquals(boundary + 30_000, TotpGenerator.expiresAt(boundary + 12_345, 30))
        assertEquals(60, TotpGenerator.secondsRemaining(1_700_000_040_000L, 60)) // 1700000040 % 60 == 0
    }

    @Test
    fun customPeriodsUseTheirOwnTimeStep() {
        assertEquals(59L / 60, TotpGenerator.timeStep(59_000, 60))
        assertEquals(
            HotpGenerator.generate(sha1Seed, 1_234_567_890L / 60),
            TotpGenerator.generate(sha1Seed, 1_234_567_890_000L, period = 60),
        )
    }

    @Test
    fun clockGoingBackwardsYieldsTheCodeForThatTime() {
        val now = 1_234_567_890_000L
        val earlier = now - 3_600_000
        assertEquals(TotpGenerator.generate(sha1Seed, earlier), TotpGenerator.generate(sha1Seed, earlier))
        assertNotEquals(TotpGenerator.generate(sha1Seed, now), TotpGenerator.generate(sha1Seed, earlier))
    }
}
