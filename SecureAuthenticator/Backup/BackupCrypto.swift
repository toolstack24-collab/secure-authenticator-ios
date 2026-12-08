import CArgon2
import CryptoKit
import Foundation

struct Argon2Config: Equatable {
    var memoryKiB: Int
    var iterations: Int
    var parallelism: Int

    /// 64 MiB, 3 passes: OWASP-recommended Argon2id range; same defaults as Android.
    static let `default` = Argon2Config(memoryKiB: 64 * 1024, iterations: 3, parallelism: 1)
    /// Refuse files that ask for absurd work factors (denial of service via a crafted file).
    static let maxMemoryKiB = 256 * 1024
    static let minMemoryKiB = 8 * 1024
    static let maxIterations = 10
    static let maxParallelism = 4
}

enum BackupCrypto {
    static let saltBytes = 16
    static let nonceBytes = 12
    static let keyBytes = 32

    struct Argon2Failure: Error, LocalizedError {
        let code: Int32
        var errorDescription: String? {
            "Key derivation failed (\(String(cString: argon2_error_message(code))))"
        }
    }

    /// Argon2id v1.3 over the password's UTF-8 bytes (reference C implementation).
    static func deriveKey(password: String, salt: Data, config: Argon2Config) throws -> Data {
        var pw = Data(password.utf8)
        defer { pw.wipe() }
        return try argon2id(password: pw, salt: salt, iterations: config.iterations,
                            memoryKiB: config.memoryKiB, parallelism: config.parallelism, length: keyBytes)
    }

    /// Raw Argon2id with optional secret / associated data (used for the RFC 9106 test vector).
    static func argon2id(password: Data, salt: Data, iterations: Int, memoryKiB: Int, parallelism: Int,
                         length: Int, secret: Data = Data(), ad: Data = Data()) throws -> Data {
        var out = Data(count: length)
        var pwd = [UInt8](password)
        var saltBytes = [UInt8](salt)
        var secretBytes = [UInt8](secret)
        var adBytes = [UInt8](ad)
        defer {
            for i in pwd.indices { pwd[i] = 0 }
            for i in secretBytes.indices { secretBytes[i] = 0 }
        }
        let rc: Int32 = out.withUnsafeMutableBytes { outPtr in
            pwd.withUnsafeMutableBufferPointer { pwdPtr in
                saltBytes.withUnsafeMutableBufferPointer { saltPtr in
                    secretBytes.withUnsafeMutableBufferPointer { secPtr in
                        adBytes.withUnsafeMutableBufferPointer { adPtr in
                            var ctx = argon2_context()
                            ctx.out = outPtr.baseAddress?.assumingMemoryBound(to: UInt8.self)
                            ctx.outlen = UInt32(length)
                            ctx.pwd = pwdPtr.baseAddress
                            ctx.pwdlen = UInt32(pwdPtr.count)
                            ctx.salt = saltPtr.baseAddress
                            ctx.saltlen = UInt32(saltPtr.count)
                            ctx.secret = secPtr.count > 0 ? secPtr.baseAddress : nil
                            ctx.secretlen = UInt32(secPtr.count)
                            ctx.ad = adPtr.count > 0 ? adPtr.baseAddress : nil
                            ctx.adlen = UInt32(adPtr.count)
                            ctx.t_cost = UInt32(iterations)
                            ctx.m_cost = UInt32(memoryKiB)
                            ctx.lanes = UInt32(parallelism)
                            ctx.threads = UInt32(parallelism)
                            ctx.version = UInt32(ARGON2_VERSION_13.rawValue)
                            ctx.allocate_cbk = nil
                            ctx.free_cbk = nil
                            ctx.flags = 0 // ARGON2_DEFAULT_FLAGS
                            return argon2_ctx(&ctx, Argon2_id)
                        }
                    }
                }
            }
        }
        guard rc == 0 /* ARGON2_OK */ else { throw Argon2Failure(code: rc) }
        return out
    }

    /// AES-256-GCM. Returns ciphertext || 16-byte tag (the layout Java's Cipher produces).
    static func encrypt(key: Data, nonce: Data, aad: Data, plaintext: Data) throws -> Data {
        let box = try AES.GCM.seal(plaintext, using: SymmetricKey(data: key), nonce: try AES.GCM.Nonce(data: nonce), authenticating: aad)
        return box.ciphertext + box.tag
    }

    static func decrypt(key: Data, nonce: Data, aad: Data, ciphertextAndTag: Data) throws -> Data {
        guard ciphertextAndTag.count >= 16 else { throw CryptoKitError.authenticationFailure }
        let bytes = [UInt8](ciphertextAndTag)
        let box = try AES.GCM.SealedBox(nonce: try AES.GCM.Nonce(data: nonce),
                                        ciphertext: Data(bytes[..<(bytes.count - 16)]),
                                        tag: Data(bytes[(bytes.count - 16)...]))
        return try AES.GCM.open(box, using: SymmetricKey(data: key), authenticating: aad)
    }
}
