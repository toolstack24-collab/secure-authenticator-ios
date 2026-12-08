import CommonCrypto
import CryptoKit
import Foundation

enum PinResult: Equatable {
    case success
    case invalid(attemptsBeforeLockout: Int)
    case lockedOut(remaining: TimeInterval)
    case notSet
}

/// PIN storage: PBKDF2-HMAC-SHA256(pin, random salt), then HMAC-SHA256 with a random 256-bit
/// "pepper" key held in the Keychain. The verifier is useless without that device-bound key.
/// Failed attempts trigger exponential lockouts that persist across restarts.
final class PinManager {
    static let pinLength = 6
    static let defaultIterations = 120_000
    static let freeAttempts = 5
    private static let baseLockout: TimeInterval = 30
    private static let maxLockout: TimeInterval = 60 * 60

    private let store: KeyValueStore
    private let pepper: (Data) throws -> Data
    private let clock: () -> Date
    private let iterations: Int

    init(store: KeyValueStore,
         pepper: @escaping (Data) throws -> Data,
         clock: @escaping () -> Date = Date.init,
         iterations: Int = PinManager.defaultIterations) {
        self.store = store
        self.pepper = pepper
        self.clock = clock
        self.iterations = iterations
    }

    /// Production pepper: HMAC-SHA256 keyed with a Keychain-held random key.
    static func keychainPepper(_ input: Data) throws -> Data {
        let key = SymmetricKey(data: try Keychain.symmetricKey("pin-pepper-key"))
        return Data(HMAC<SHA256>.authenticationCode(for: input, using: key))
    }

    var isPinSet: Bool { store.data(Keys.hash) != nil }

    static func isValidFormat(_ pin: String) -> Bool {
        pin.count == pinLength && pin.allSatisfy { ("0"..."9").contains($0) }
    }

    /// 5th failure: 30 s, then 60 s, 120 s ... capped at one hour.
    static func lockoutDuration(failedAttempts: Int) -> TimeInterval {
        let exponent = min(max(failedAttempts - freeAttempts, 0), 20)
        return min(baseLockout * pow(2, Double(exponent)), maxLockout)
    }

    func setPin(_ pin: String) throws {
        precondition(Self.isValidFormat(pin), "PIN must be \(Self.pinLength) digits")
        let salt = Keychain.randomBytes(16)
        let verifier = try derive(pin, salt: salt, iterations: iterations)
        store.set(Keys.salt, salt)
        store.set(Keys.hash, verifier)
        store.setInt(Keys.iterations, iterations)
        store.setInt(Keys.failed, 0)
        store.setDouble(Keys.lockoutUntil, 0)
    }

    func verify(_ pin: String) -> PinResult {
        guard let hash = store.data(Keys.hash), let salt = store.data(Keys.salt) else { return .notSet }
        let now = clock().timeIntervalSince1970
        let lockedUntil = store.double(Keys.lockoutUntil, default: 0)
        if lockedUntil > now { return .lockedOut(remaining: lockedUntil - now) }

        let iter = store.int(Keys.iterations, default: iterations)
        var ok = false
        if Self.isValidFormat(pin), let derived = try? derive(pin, salt: salt, iterations: iter) {
            ok = constantTimeEquals(derived, hash)
        }
        if ok {
            store.setInt(Keys.failed, 0)
            store.setDouble(Keys.lockoutUntil, 0)
            return .success
        }
        let failed = store.int(Keys.failed, default: 0) + 1
        store.setInt(Keys.failed, failed)
        if failed >= Self.freeAttempts {
            let lockout = Self.lockoutDuration(failedAttempts: failed)
            store.setDouble(Keys.lockoutUntil, now + lockout)
            return .lockedOut(remaining: lockout)
        }
        return .invalid(attemptsBeforeLockout: Self.freeAttempts - failed)
    }

    func lockoutRemaining() -> TimeInterval {
        max(0, store.double(Keys.lockoutUntil, default: 0) - clock().timeIntervalSince1970)
    }

    func clearPin() {
        [Keys.hash, Keys.salt, Keys.iterations, Keys.failed, Keys.lockoutUntil].forEach { store.set($0, nil) }
    }

    private func derive(_ pin: String, salt: Data, iterations: Int) throws -> Data {
        var stretched = try Self.pbkdf2SHA256(password: Data(pin.utf8), salt: salt, iterations: iterations, length: 32)
        defer { stretched.wipe() }
        return try pepper(stretched)
    }

    static func pbkdf2SHA256(password: Data, salt: Data, iterations: Int, length: Int) throws -> Data {
        var out = Data(count: length)
        let rc = out.withUnsafeMutableBytes { outPtr in
            password.withUnsafeBytes { pwPtr in
                salt.withUnsafeBytes { saltPtr in
                    CCKeyDerivationPBKDF(
                        CCPBKDFAlgorithm(kCCPBKDF2),
                        pwPtr.baseAddress?.assumingMemoryBound(to: CChar.self), password.count,
                        saltPtr.baseAddress?.assumingMemoryBound(to: UInt8.self), salt.count,
                        CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), UInt32(iterations),
                        outPtr.baseAddress?.assumingMemoryBound(to: UInt8.self), length
                    )
                }
            }
        }
        guard rc == kCCSuccess else { throw NSError(domain: "PBKDF2", code: Int(rc)) }
        return out
    }

    private func constantTimeEquals(_ a: Data, _ b: Data) -> Bool {
        guard a.count == b.count else { return false }
        var diff: UInt8 = 0
        for i in 0..<a.count { diff |= a[a.startIndex + i] ^ b[b.startIndex + i] }
        return diff == 0
    }

    private enum Keys {
        static let hash = "pin_hash"
        static let salt = "pin_salt"
        static let iterations = "pin_iterations"
        static let failed = "pin_failed_attempts"
        static let lockoutUntil = "pin_lockout_until"
    }
}
