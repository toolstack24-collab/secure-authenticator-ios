import Foundation

/// RFC 4648 Base32 (the encoding used by otpauth:// secrets).
enum Base32 {
    private static let alphabet = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZ234567")
    private static let lookup: [Character: UInt8] = {
        var m: [Character: UInt8] = [:]
        for (i, c) in alphabet.enumerated() { m[c] = UInt8(i) }
        return m
    }()

    struct InvalidBase32: Error, LocalizedError {
        let message: String
        var errorDescription: String? { message }
    }

    /// Removes the cosmetic characters users commonly paste (spaces, dashes, padding) and upper-cases.
    static func normalize(_ input: String) -> String {
        String(input.filter { !$0.isWhitespace && $0 != "-" && $0 != "=" }).uppercased()
    }

    static func decode(_ input: String) throws -> Data {
        let clean = Array(normalize(input))
        if clean.isEmpty { throw InvalidBase32(message: "Secret is empty") }
        // Lengths of 1, 3 or 6 (mod 8) cannot be produced by a valid encoder.
        if [1, 3, 6].contains(clean.count % 8) { throw InvalidBase32(message: "Secret has an invalid length") }
        var out = Data(capacity: clean.count * 5 / 8)
        var buffer: UInt32 = 0
        var bits = 0
        for c in clean {
            guard let value = lookup[c] else { throw InvalidBase32(message: "Secret contains an invalid character") }
            buffer = (buffer << 5) | UInt32(value)
            bits += 5
            if bits >= 8 {
                out.append(UInt8(truncatingIfNeeded: buffer >> UInt32(bits - 8)))
                bits -= 8
            }
            buffer &= (UInt32(1) << UInt32(bits)) - 1
        }
        return out
    }

    static func encode(_ data: Data) -> String {
        var result = ""
        result.reserveCapacity((data.count * 8 + 4) / 5)
        var buffer: UInt32 = 0
        var bits = 0
        for b in data {
            buffer = (buffer << 8) | UInt32(b)
            bits += 8
            while bits >= 5 {
                result.append(alphabet[Int((buffer >> UInt32(bits - 5)) & 31)])
                bits -= 5
            }
            buffer &= (UInt32(1) << UInt32(bits)) - 1
        }
        if bits > 0 { result.append(alphabet[Int((buffer << UInt32(5 - bits)) & 31)]) }
        return result
    }

    static func isValid(_ input: String) -> Bool { (try? decode(input)) != nil }
}
