import CryptoKit
import Foundation

/// HOTP as specified in RFC 4226 using CryptoKit's HMAC. TOTP (RFC 6238) reuses it with a time-derived counter.
enum Hotp {
    private static let powers: [UInt32] = [1, 10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000]

    enum Failure: Error { case invalidDigits, negativeCounter, emptySecret }

    static func generate(secret: Data, counter: Int64, digits: Int = 6, algorithm: OtpAlgorithm = .sha1) throws -> String {
        guard (6...8).contains(digits) else { throw Failure.invalidDigits }
        guard counter >= 0 else { throw Failure.negativeCounter }
        guard !secret.isEmpty else { throw Failure.emptySecret }

        var bigEndian = UInt64(counter).bigEndian
        let message = Data(bytes: &bigEndian, count: 8)
        let key = SymmetricKey(data: secret)
        let hash: [UInt8]
        switch algorithm {
        case .sha1: hash = Array(HMAC<Insecure.SHA1>.authenticationCode(for: message, using: key))
        case .sha256: hash = Array(HMAC<SHA256>.authenticationCode(for: message, using: key))
        case .sha512: hash = Array(HMAC<SHA512>.authenticationCode(for: message, using: key))
        }
        // Dynamic truncation (RFC 4226 section 5.3)
        let offset = Int(hash[hash.count - 1] & 0x0F)
        let binary = (UInt32(hash[offset] & 0x7F) << 24)
            | (UInt32(hash[offset + 1]) << 16)
            | (UInt32(hash[offset + 2]) << 8)
            | UInt32(hash[offset + 3])
        let otp = binary % powers[digits]
        let s = String(otp)
        return String(repeating: "0", count: max(0, digits - s.count)) + s
    }
}

/// TOTP as specified in RFC 6238 (T0 = 0, step = period). All maths uses the current Unix time.
enum Totp {
    static func timeStep(at date: Date, period: Int) -> Int64 {
        let seconds = Int64(floor(date.timeIntervalSince1970))
        return floorDiv(seconds, Int64(period))
    }

    static func generate(secret: Data, at date: Date, period: Int = 30, digits: Int = 6, algorithm: OtpAlgorithm = .sha1) throws -> String {
        try Hotp.generate(secret: secret, counter: timeStep(at: date, period: period), digits: digits, algorithm: algorithm)
    }

    /// Whole seconds (1...period) until the code valid at `date` expires.
    static func secondsRemaining(at date: Date, period: Int) -> Int {
        let seconds = Int64(floor(date.timeIntervalSince1970))
        return period - Int(floorMod(seconds, Int64(period)))
    }

    /// Fraction of the validity window that is still left, 1.0 (fresh) ... 0.0 (expired).
    static func progressRemaining(at date: Date, period: Int) -> Double {
        let p = Double(period)
        let elapsed = date.timeIntervalSince1970.truncatingRemainder(dividingBy: p)
        let e = elapsed < 0 ? elapsed + p : elapsed
        return (p - e) / p
    }

    /// The moment the code valid at `date` stops being valid.
    static func expiresAt(_ date: Date, period: Int) -> Date {
        Date(timeIntervalSince1970: TimeInterval((timeStep(at: date, period: period) + 1) * Int64(period)))
    }

    private static func floorDiv(_ a: Int64, _ b: Int64) -> Int64 {
        let q = a / b
        return (a % b != 0 && (a < 0) != (b < 0)) ? q - 1 : q
    }

    private static func floorMod(_ a: Int64, _ b: Int64) -> Int64 {
        let m = a % b
        return m < 0 ? m + b : m
    }
}
