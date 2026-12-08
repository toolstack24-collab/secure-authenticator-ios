import Foundation
import LocalAuthentication
import Security

/// Thin wrapper around generic-password Keychain items. Every item is
/// `WhenUnlockedThisDeviceOnly`: never synced to iCloud Keychain, never included in
/// device backups, and only readable while the phone is unlocked.
enum Keychain {
    static let service = "com.secureauth.authenticator"

    struct Failure: Error, LocalizedError {
        let status: OSStatus
        var errorDescription: String? {
            (SecCopyErrorMessageString(status, nil) as String?) ?? "Keychain error \(status)"
        }
    }

    private static func baseQuery(_ account: String) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
    }

    static func read(_ account: String) throws -> Data? {
        var q = baseQuery(account)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: CFTypeRef?
        let status = SecItemCopyMatching(q as CFDictionary, &out)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else { throw Failure(status: status) }
        return out as? Data
    }

    static func write(_ account: String, data: Data) throws {
        let q = baseQuery(account)
        let attrs: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
        ]
        var status = SecItemUpdate(q as CFDictionary, attrs as CFDictionary)
        if status == errSecItemNotFound {
            var add = q
            attrs.forEach { add[$0.key] = $0.value }
            status = SecItemAdd(add as CFDictionary, nil)
        }
        guard status == errSecSuccess else { throw Failure(status: status) }
    }

    static func delete(_ account: String) {
        SecItemDelete(baseQuery(account) as CFDictionary)
    }

    /// Removes every item this app stored. iOS keeps Keychain items after an app is deleted,
    /// so this runs on the first launch of a fresh install to avoid stale PINs and keys.
    static func deleteAll() {
        let q: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
        ]
        SecItemDelete(q as CFDictionary)
    }

    /// Returns the existing 32-byte key stored under `account`, creating a random one on first use.
    static func symmetricKey(_ account: String) throws -> Data {
        if let existing = try read(account), existing.count == 32 { return existing }
        var key = Data(count: 32)
        let rc = key.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, 32, $0.baseAddress!) }
        guard rc == errSecSuccess else { throw Failure(status: rc) }
        try write(account, data: key)
        return key
    }

    // MARK: Biometry-bound items

    /// Stores `data` so that it can only be read after a successful Face ID / Touch ID check
    /// with the *currently enrolled* biometrics. Enrolling a new finger or face invalidates it.
    static func writeBiometric(_ account: String, data: Data) throws {
        delete(account)
        var error: Unmanaged<CFError>?
        guard let access = SecAccessControlCreateWithFlags(
            nil, kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, .biometryCurrentSet, &error
        ) else {
            throw error?.takeRetainedValue() ?? Failure(status: errSecParam)
        }
        var q = baseQuery(account)
        q[kSecValueData as String] = data
        q[kSecAttrAccessControl as String] = access
        let status = SecItemAdd(q as CFDictionary, nil)
        guard status == errSecSuccess else { throw Failure(status: status) }
    }

    /// Reads a biometry-bound item. The system shows the Face ID / Touch ID prompt.
    static func readBiometric(_ account: String, context: LAContext) throws -> Data? {
        var q = baseQuery(account)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        q[kSecUseAuthenticationContext as String] = context
        var out: CFTypeRef?
        let status = SecItemCopyMatching(q as CFDictionary, &out)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else { throw Failure(status: status) }
        return out as? Data
    }

    static func randomBytes(_ count: Int) -> Data {
        var d = Data(count: count)
        let rc = d.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, count, $0.baseAddress!) }
        precondition(rc == errSecSuccess, "SecRandomCopyBytes failed")
        return d
    }
}
