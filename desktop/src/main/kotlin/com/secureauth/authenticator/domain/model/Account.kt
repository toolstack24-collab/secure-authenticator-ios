package com.secureauth.authenticator.domain.model

enum class OtpType { TOTP, HOTP }

enum class OtpAlgorithm(val macName: String, val uriName: String) {
    SHA1("HmacSHA1", "SHA1"),
    SHA256("HmacSHA256", "SHA256"),
    SHA512("HmacSHA512", "SHA512");

    companion object {
        fun fromUriName(value: String): OtpAlgorithm? =
            entries.firstOrNull { it.uriName.equals(value.replace("-", ""), ignoreCase = true) }
    }
}

/** An account as shown in the app. The secret is deliberately NOT part of this model. */
data class Account(
    val id: Long,
    val issuer: String,
    val accountName: String,
    val type: OtpType,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val period: Int,
    val counter: Long,
    val createdAt: Long,
    val favorite: Boolean,
    val sortOrder: Long,
    val iconKey: String?,
    val colorArgb: Long?,
) {
    val displayTitle: String get() = issuer.ifBlank { accountName }
}

/** Everything needed to create an account. [secret] holds raw key bytes and should be wiped after use. */
class NewAccount(
    val issuer: String,
    val accountName: String,
    val secret: ByteArray,
    val type: OtpType = OtpType.TOTP,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val counter: Long = 0,
    val favorite: Boolean = false,
    val iconKey: String? = null,
    val colorArgb: Long? = null,
) {
    fun wipe() = secret.fill(0)
}

enum class SortMode { MANUAL, ALPHABETICAL, RECENT }
