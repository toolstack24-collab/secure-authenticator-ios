package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import java.io.ByteArrayOutputStream

/** Result of parsing an otpauth:// provisioning URI. The secret stays in its Base32 text form. */
data class OtpAuthData(
    val type: OtpType,
    val issuer: String,
    val accountName: String,
    val secret: String,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val period: Int,
    val counter: Long,
) {
    override fun toString(): String = "OtpAuthData(type=$type, issuer=$issuer, account=$accountName, secret=<redacted>)"
}

class OtpAuthParseException(message: String) : IllegalArgumentException(message)

/**
 * Parses Key URI Format provisioning links:
 *   otpauth://totp/Issuer:account?secret=BASE32&issuer=Issuer&algorithm=SHA1&digits=6&period=30
 *   otpauth://hotp/Issuer:account?secret=BASE32&counter=0
 * Pure Kotlin (no android.net.Uri) so it is unit-testable and never touches the network.
 */
object OtpAuthParser {
    private const val SCHEME = "otpauth://"
    private const val MAX_URI_LENGTH = 4096

    fun parse(raw: String): OtpAuthData {
        val uri = raw.trim()
        if (uri.length > MAX_URI_LENGTH) throw OtpAuthParseException("QR code content is too long")
        if (!uri.startsWith(SCHEME, ignoreCase = true)) {
            if (uri.startsWith("otpauth-migration://", ignoreCase = true)) {
                throw OtpAuthParseException("Bulk-export (otpauth-migration) QR codes are not supported. Scan each account's own QR code.")
            }
            throw OtpAuthParseException("This QR code is not an authenticator code")
        }
        val rest = uri.substring(SCHEME.length)
        val slash = rest.indexOf('/')
        if (slash <= 0) throw OtpAuthParseException("Missing OTP type")
        val type = when (rest.substring(0, slash).lowercase()) {
            "totp" -> OtpType.TOTP
            "hotp" -> OtpType.HOTP
            else -> throw OtpAuthParseException("Unsupported OTP type")
        }
        val afterType = rest.substring(slash + 1)
        val queryStart = afterType.indexOf('?')
        val rawLabel = if (queryStart >= 0) afterType.substring(0, queryStart) else afterType
        val query = if (queryStart >= 0) afterType.substring(queryStart + 1).substringBefore('#') else ""

        val params = HashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = percentDecode(if (eq >= 0) pair.substring(0, eq) else pair, plusAsSpace = true).lowercase()
            val value = if (eq >= 0) percentDecode(pair.substring(eq + 1), plusAsSpace = true) else ""
            if (key !in params) params[key] = value
        }

        val label = percentDecode(rawLabel, plusAsSpace = false).trim()
        val labelIssuer: String
        val accountName: String
        val colon = label.indexOf(':')
        if (colon >= 0) {
            labelIssuer = label.substring(0, colon).trim()
            accountName = label.substring(colon + 1).trim()
        } else {
            labelIssuer = ""
            accountName = label
        }
        val issuer = params["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: labelIssuer

        val secretRaw = params["secret"] ?: throw OtpAuthParseException("QR code has no secret key")
        val secret = Base32.normalize(secretRaw)
        OtpValidator.validateSecret(secret)?.let { throw OtpAuthParseException(it) }

        val algorithm = params["algorithm"]?.let {
            OtpAlgorithm.fromUriName(it) ?: throw OtpAuthParseException("Unsupported algorithm: $it")
        } ?: OtpAlgorithm.SHA1

        val digits = params["digits"]?.let { it.toIntOrNull() ?: throw OtpAuthParseException("Invalid digits value") } ?: 6
        OtpValidator.validateDigits(digits)?.let { throw OtpAuthParseException(it) }

        val period = params["period"]?.let { it.toIntOrNull() ?: throw OtpAuthParseException("Invalid period value") } ?: 30
        if (type == OtpType.TOTP) OtpValidator.validatePeriod(period)?.let { throw OtpAuthParseException(it) }

        val counter = params["counter"]?.let { it.toLongOrNull() ?: throw OtpAuthParseException("Invalid counter value") } ?: 0L
        if (type == OtpType.HOTP) OtpValidator.validateCounter(counter)?.let { throw OtpAuthParseException(it) }

        OtpValidator.validateLabel(issuer, accountName)?.let { throw OtpAuthParseException(it) }

        return OtpAuthData(type, issuer, accountName, secret, algorithm, digits, if (type == OtpType.TOTP) period else 30, counter)
    }

    fun parseOrNull(raw: String): OtpAuthData? = runCatching { parse(raw) }.getOrNull()

    private fun percentDecode(s: String, plusAsSpace: Boolean): String {
        if (s.indexOf('%') < 0 && (!plusAsSpace || s.indexOf('+') < 0)) return s
        val out = ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '%' -> {
                    if (i + 2 >= s.length) throw OtpAuthParseException("Malformed escape sequence")
                    val v = s.substring(i + 1, i + 3).toIntOrNull(16) ?: throw OtpAuthParseException("Malformed escape sequence")
                    out.write(v)
                    i += 3
                    continue
                }
                c == '+' && plusAsSpace -> out.write(' '.code)
                else -> out.write(c.toString().toByteArray(Charsets.UTF_8))
            }
            i++
        }
        return out.toString(Charsets.UTF_8.name())
    }

    /** Builds a provisioning URI (used for round-trip tests). */
    fun build(data: OtpAuthData): String {
        fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val label = if (data.issuer.isNotEmpty()) "${enc(data.issuer)}:${enc(data.accountName)}" else enc(data.accountName)
        val sb = StringBuilder("otpauth://${data.type.name.lowercase()}/$label?secret=${data.secret}")
        if (data.issuer.isNotEmpty()) sb.append("&issuer=").append(enc(data.issuer))
        sb.append("&algorithm=").append(data.algorithm.uriName).append("&digits=").append(data.digits)
        if (data.type == OtpType.TOTP) sb.append("&period=").append(data.period) else sb.append("&counter=").append(data.counter)
        return sb.toString()
    }
}
