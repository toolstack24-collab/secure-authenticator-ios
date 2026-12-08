import CryptoKit
import Foundation
import LocalAuthentication

/// Face ID / Touch ID unlock that is bound to the Keychain, not just a yes/no callback:
/// enabling it stores a random token in a `.biometryCurrentSet` Keychain item. Unlocking
/// must read that item back (which only the Secure Enclave can authorise) and match its
/// hash. If biometrics are re-enrolled the item becomes unreadable and the PIN is required.
final class BiometricManager {
    enum Availability: Equatable {
        case available(kind: String)
        case notEnrolled
        case noPasscode
        case unavailable
    }

    private let tokenItem = "biometric-unlock-token"
    private let hashKey = "biometric_token_hash"
    private let store: KeyValueStore

    init(store: KeyValueStore) { self.store = store }

    var availability: Availability {
        let ctx = LAContext()
        var error: NSError?
        if ctx.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error) {
            return .available(kind: Self.kindName(ctx.biometryType))
        }
        switch LAError.Code(rawValue: error?.code ?? 0) {
        case .biometryNotEnrolled: return .notEnrolled
        case .passcodeNotSet: return .noPasscode
        default: return .unavailable
        }
    }

    var kindName: String {
        if case let .available(kind) = availability { return kind }
        return "Biometrics"
    }

    private static func kindName(_ t: LABiometryType) -> String {
        switch t {
        case .faceID: return "Face ID"
        case .touchID: return "Touch ID"
        default: return "Biometrics"
        }
    }

    var isEnabled: Bool { store.data(hashKey) != nil }

    /// Enables biometric unlock. Asks for biometrics once so the user confirms it works.
    func enable(reason: String) async throws {
        let ctx = LAContext()
        _ = try await ctx.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: reason)
        let token = Keychain.randomBytes(32)
        try Keychain.writeBiometric(tokenItem, data: token)
        store.set(hashKey, Data(SHA256.hash(data: token)))
    }

    func disable() {
        Keychain.delete(tokenItem)
        store.set(hashKey, nil)
    }

    enum UnlockResult { case success, cancelled, invalidated, failed(String) }

    /// Shows the system biometric prompt via a Keychain read and verifies the token.
    func unlock(reason: String) async -> UnlockResult {
        guard let expected = store.data(hashKey) else { return .invalidated }
        let ctx = LAContext()
        ctx.localizedReason = reason
        ctx.localizedFallbackTitle = "Use PIN"
        return await withCheckedContinuation { cont in
            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    guard let token = try Keychain.readBiometric(self.tokenItem, context: ctx) else {
                        cont.resume(returning: .invalidated)
                        return
                    }
                    let ok = Data(SHA256.hash(data: token)) == expected
                    cont.resume(returning: ok ? .success : .invalidated)
                } catch let e as Keychain.Failure where e.status == errSecUserCanceled || e.status == errSecAuthFailed {
                    cont.resume(returning: e.status == errSecUserCanceled ? .cancelled : .failed("Not recognised"))
                } catch {
                    cont.resume(returning: .failed(error.localizedDescription))
                }
            }
        }
    }
}
