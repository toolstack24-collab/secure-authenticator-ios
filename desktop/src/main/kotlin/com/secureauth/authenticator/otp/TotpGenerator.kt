package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.OtpAlgorithm

/** TOTP as specified in RFC 6238 (T0 = 0, step = period). All maths uses the current Unix time. */
object TotpGenerator {

    fun timeStep(epochMillis: Long, period: Int): Long {
        require(period > 0) { "Period must be positive" }
        return Math.floorDiv(epochMillis / 1000L, period.toLong())
    }

    fun generate(
        secret: ByteArray,
        epochMillis: Long,
        period: Int = 30,
        digits: Int = 6,
        algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    ): String = HotpGenerator.generate(secret, timeStep(epochMillis, period), digits, algorithm)

    /** Whole seconds (1..period) until the code for [epochMillis] expires. */
    fun secondsRemaining(epochMillis: Long, period: Int): Int {
        val elapsed = Math.floorMod(epochMillis / 1000L, period.toLong()).toInt()
        return period - elapsed
    }

    /** Fraction of the validity window that is still left, 1.0 (fresh) .. 0.0 (expired). */
    fun progressRemaining(epochMillis: Long, period: Int): Float {
        val periodMillis = period * 1000L
        val elapsed = Math.floorMod(epochMillis, periodMillis)
        return (periodMillis - elapsed).toFloat() / periodMillis
    }

    /** Unix millis at which the current code stops being valid. */
    fun expiresAt(epochMillis: Long, period: Int): Long = (timeStep(epochMillis, period) + 1) * period * 1000L
}
