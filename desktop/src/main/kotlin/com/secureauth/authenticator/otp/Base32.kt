package com.secureauth.authenticator.otp

/** RFC 4648 Base32 (the encoding used by otpauth:// secrets). */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    class InvalidBase32Exception(message: String) : IllegalArgumentException(message)

    /** Removes the cosmetic characters users commonly paste (spaces, dashes, padding) and upper-cases. */
    fun normalize(input: String): String =
        input.filterNot { it.isWhitespace() || it == '-' || it == '=' }.uppercase()

    fun decode(input: String): ByteArray {
        val clean = normalize(input)
        if (clean.isEmpty()) throw InvalidBase32Exception("Secret is empty")
        // Lengths of 1, 3 or 6 (mod 8) cannot be produced by a valid encoder.
        if (clean.length % 8 in setOf(1, 3, 6)) throw InvalidBase32Exception("Secret has an invalid length")
        val out = ByteArray(clean.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var index = 0
        for (c in clean) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) throw InvalidBase32Exception("Secret contains an invalid character")
            buffer = (buffer shl 5) or value
            bits += 5
            if (bits >= 8) {
                out[index++] = (buffer shr (bits - 8)).toByte()
                bits -= 8
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        return out
    }

    fun encode(data: ByteArray): String {
        val sb = StringBuilder((data.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    fun isValid(input: String): Boolean = runCatching { decode(input) }.isSuccess
}
