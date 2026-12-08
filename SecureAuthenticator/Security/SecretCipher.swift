import CryptoKit
import Foundation

/// Encrypts account secrets with AES-256-GCM before they touch disk.
/// Blob layout (same as the Android app): [version 1 byte][nonce 12][ciphertext][tag 16].
/// The key is a random 256-bit key kept in the Keychain (this-device-only, never in backups).
protocol SecretCipher {
    func encrypt(_ plaintext: Data) throws -> Data
    func decrypt(_ blob: Data) throws -> Data
}

struct AesGcmSecretCipher: SecretCipher {
    static let version: UInt8 = 1
    static let aad = Data("com.secureauth.account-secret.v1".utf8)

    enum Failure: Error, LocalizedError {
        case malformed, unsupportedVersion
        var errorDescription: String? {
            switch self {
            case .malformed: return "Stored secret is damaged"
            case .unsupportedVersion: return "Stored secret uses an unknown format"
            }
        }
    }

    private let keyProvider: () throws -> SymmetricKey

    init(keyProvider: @escaping () throws -> SymmetricKey) {
        self.keyProvider = keyProvider
    }

    /// Production cipher: key lives in the Keychain.
    static func keychainBacked() -> AesGcmSecretCipher {
        AesGcmSecretCipher { SymmetricKey(data: try Keychain.symmetricKey("secret-encryption-key")) }
    }

    func encrypt(_ plaintext: Data) throws -> Data {
        let box = try AES.GCM.seal(plaintext, using: try keyProvider(), nonce: AES.GCM.Nonce(), authenticating: Self.aad)
        var out = Data([Self.version])
        out.append(contentsOf: box.nonce)
        out.append(box.ciphertext)
        out.append(box.tag)
        return out
    }

    func decrypt(_ blob: Data) throws -> Data {
        guard blob.count >= 1 + 12 + 16 else { throw Failure.malformed }
        let bytes = [UInt8](blob)
        guard bytes[0] == Self.version else { throw Failure.unsupportedVersion }
        let nonce = try AES.GCM.Nonce(data: Data(bytes[1..<13]))
        let ct = Data(bytes[13..<(bytes.count - 16)])
        let tag = Data(bytes[(bytes.count - 16)...])
        let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: ct, tag: tag)
        return try AES.GCM.open(box, using: try keyProvider(), authenticating: Self.aad)
    }
}
