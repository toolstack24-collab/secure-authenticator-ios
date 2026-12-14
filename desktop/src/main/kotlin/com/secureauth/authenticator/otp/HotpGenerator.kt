package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.OtpAlgorithm
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HOTP as specified in RFC 4226, using the platform's standard JCA HMAC implementation.
 * TOTP (RFC 6238) reuses this with a time-derived counter.
 */
object HotpGenerator {
    private val POWERS = intArrayOf(1, 10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000)

    fun generate(secret: ByteArray, counter: Long, digits: Int = 6, algorithm: OtpAlgorithm = OtpAlgorithm.SHA1): String {
        require(digits in 6..8) { "Digits must be between 6 and 8" }
        require(counter >= 0) { "Counter must not be negative" }
        require(secret.isNotEmpty()) { "Secret must not be empty" }
        val mac = Mac.getInstance(algorithm.macName)
        mac.init(SecretKeySpec(secret, "RAW"))
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array())
        // Dynamic truncation (RFC 4226 section 5.3)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % POWERS[digits]
        return otp.toString().padStart(digits, '0')
    }
}
