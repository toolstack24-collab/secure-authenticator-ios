package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.OtpType

/** Input validation for anything that becomes an account. Returns null when valid, otherwise a user-facing message. */
object OtpValidator {
    const val MAX_ISSUER_LENGTH = 64
    const val MAX_ACCOUNT_LENGTH = 128
    /** 80 bits: the smallest secret commonly issued (16 Base32 characters). RFC 4226 requires at least 128 bits recommended 160. */
    const val MIN_SECRET_BYTES = 10
    const val MAX_SECRET_BYTES = 256
    val SUPPORTED_DIGITS = 6..8
    val SUPPORTED_PERIODS = 10..300

    fun validateIssuer(issuer: String): String? = when {
        issuer.length > MAX_ISSUER_LENGTH -> "Issuer must be at most $MAX_ISSUER_LENGTH characters"
        issuer.any { it.isISOControl() } -> "Issuer contains invalid characters"
        else -> null
    }

    fun validateAccountName(name: String): String? = when {
        name.length > MAX_ACCOUNT_LENGTH -> "Account name must be at most $MAX_ACCOUNT_LENGTH characters"
        name.any { it.isISOControl() } -> "Account name contains invalid characters"
        else -> null
    }

    fun validateLabel(issuer: String, accountName: String): String? =
        validateIssuer(issuer) ?: validateAccountName(accountName)
            ?: if (issuer.isBlank() && accountName.isBlank()) "Enter an issuer or an account name" else null

    fun validateSecret(secret: String): String? {
        val clean = Base32.normalize(secret)
        if (clean.isEmpty()) return "Secret key is required"
        val bytes = try {
            Base32.decode(clean)
        } catch (e: Base32.InvalidBase32Exception) {
            return "Secret key must be valid Base32 (letters A–Z and digits 2–7)"
        }
        return try {
            when {
                bytes.size < MIN_SECRET_BYTES -> "Secret key is too short (at least 16 characters)"
                bytes.size > MAX_SECRET_BYTES -> "Secret key is too long"
                else -> null
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun validateDigits(digits: Int): String? =
        if (digits in SUPPORTED_DIGITS) null else "Digits must be between 6 and 8"

    fun validatePeriod(period: Int): String? =
        if (period in SUPPORTED_PERIODS) null else "Time interval must be between 10 and 300 seconds"

    fun validateCounter(counter: Long): String? = if (counter >= 0) null else "Counter must be 0 or greater"

    fun validateAll(
        issuer: String, accountName: String, secret: String, type: OtpType, digits: Int, period: Int, counter: Long,
    ): String? = validateLabel(issuer, accountName)
        ?: validateSecret(secret)
        ?: validateDigits(digits)
        ?: (if (type == OtpType.TOTP) validatePeriod(period) else validateCounter(counter))
}
