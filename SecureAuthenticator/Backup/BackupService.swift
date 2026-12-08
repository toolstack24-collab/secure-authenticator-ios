import CryptoKit
import Foundation

enum RestoreError: Error, LocalizedError, Equatable {
    case invalidFile
    case unsupportedVersion(Int)
    case wrongPasswordOrCorrupted
    case invalidContent(String)

    var errorDescription: String? {
        switch self {
        case .invalidFile: return "This file is not a Secure Authenticator backup"
        case let .unsupportedVersion(v): return "Backup version \(v) is not supported by this app version"
        case .wrongPasswordOrCorrupted: return "Wrong password, or the backup file was modified or damaged"
        case let .invalidContent(d): return "Backup contains invalid data: \(d)"
        }
    }
}

struct RestorePreviewItem: Identifiable {
    let id: Int
    let account: BackupAccount
    let duplicate: DuplicateMatch?
}

struct ImportSummary: Equatable {
    let imported: Int
    let skipped: Int
}

/// Encrypted backup export and restore. Plaintext secrets only exist in memory while (de)crypting.
enum BackupService {
    static func createBackup(repository: AccountRepository, password: String, appVersion: String,
                             config: Argon2Config = .default, now: Date = Date()) throws -> Data {
        guard password.count >= BackupFormat.minPasswordLength else {
            throw RestoreError.invalidContent("password must be at least \(BackupFormat.minPasswordLength) characters")
        }
        let accounts: [BackupAccount] = try repository.accounts().map { a in
            var secret = try repository.secret(a.id)
            defer { secret.wipe() }
            return BackupAccount(issuer: a.issuer, accountName: a.accountName, secret: Base32.encode(secret),
                                 type: a.type.rawValue, algorithm: a.algorithm.rawValue, digits: a.digits,
                                 period: a.period, counter: a.counter, favorite: a.favorite,
                                 iconKey: a.iconKey, colorArgb: a.colorArgb)
        }
        let payload = BackupPayload(createdAt: Int64(now.timeIntervalSince1970 * 1000), appVersion: appVersion, accounts: accounts)
        return try encryptPayload(payload, password: password, config: config)
    }

    static func encryptPayload(_ payload: BackupPayload, password: String, config: Argon2Config) throws -> Data {
        let salt = Keychain.randomBytes(BackupCrypto.saltBytes)
        let nonce = Keychain.randomBytes(BackupCrypto.nonceBytes)
        var header = BackupFile(
            format: BackupFormat.formatId, version: BackupFormat.currentVersion,
            kdf: KdfParams(name: BackupFormat.kdfArgon2id, memoryKiB: config.memoryKiB, iterations: config.iterations,
                           parallelism: config.parallelism, salt: salt.base64EncodedString()),
            cipher: CipherParams(name: BackupFormat.cipherAesGcm, nonce: nonce.base64EncodedString()),
            payload: "")
        var key = try BackupCrypto.deriveKey(password: password, salt: salt, config: config)
        defer { key.wipe() }
        var plaintext = try JSONEncoder().encode(payload)
        defer { plaintext.wipe() }
        let ct = try BackupCrypto.encrypt(key: key, nonce: nonce, aad: BackupFormat.associatedData(header), plaintext: plaintext)
        header.payload = ct.base64EncodedString()
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes]
        return try encoder.encode(header)
    }

    /// Decrypts and validates a backup. Throws `RestoreError` with a user-facing message.
    static func decrypt(_ fileBytes: Data, password: String) throws -> BackupPayload {
        guard let file = try? JSONDecoder().decode(BackupFile.self, from: fileBytes) else { throw RestoreError.invalidFile }
        guard file.format == BackupFormat.formatId else { throw RestoreError.invalidFile }
        guard file.version == BackupFormat.currentVersion else { throw RestoreError.unsupportedVersion(file.version) }
        guard file.kdf.name == BackupFormat.kdfArgon2id, file.cipher.name == BackupFormat.cipherAesGcm else { throw RestoreError.invalidFile }
        let k = file.kdf
        guard (Argon2Config.minMemoryKiB...Argon2Config.maxMemoryKiB).contains(k.memoryKiB),
              (1...Argon2Config.maxIterations).contains(k.iterations),
              (1...Argon2Config.maxParallelism).contains(k.parallelism) else { throw RestoreError.invalidFile }
        guard let salt = Data(base64Encoded: k.salt), let nonce = Data(base64Encoded: file.cipher.nonce),
              let ct = Data(base64Encoded: file.payload) else { throw RestoreError.invalidFile }
        guard salt.count >= 16, nonce.count == BackupCrypto.nonceBytes, ct.count >= 16 else { throw RestoreError.invalidFile }

        var key = try BackupCrypto.deriveKey(password: password, salt: salt,
                                             config: Argon2Config(memoryKiB: k.memoryKiB, iterations: k.iterations, parallelism: k.parallelism))
        defer { key.wipe() }
        var header = file
        header.payload = ""
        var plaintext: Data
        do {
            plaintext = try BackupCrypto.decrypt(key: key, nonce: nonce, aad: BackupFormat.associatedData(header), ciphertextAndTag: ct)
        } catch {
            throw RestoreError.wrongPasswordOrCorrupted
        }
        defer { plaintext.wipe() }
        guard let payload = try? JSONDecoder().decode(BackupPayload.self, from: plaintext) else {
            throw RestoreError.invalidContent("unreadable account list")
        }
        for (i, acc) in payload.accounts.enumerated() {
            if let e = validate(acc) { throw RestoreError.invalidContent("account \(i + 1): \(e)") }
        }
        return payload
    }

    static func validate(_ acc: BackupAccount) -> String? {
        guard let type = OtpType(rawValue: acc.type) else { return "unknown type" }
        guard OtpAlgorithm(rawValue: acc.algorithm) != nil else { return "unknown algorithm" }
        return OtpValidator.validateAll(issuer: acc.issuer, accountName: acc.accountName, secret: acc.secret,
                                        type: type, digits: acc.digits, period: acc.period, counter: acc.counter)
    }

    static func preview(_ payload: BackupPayload, repository: AccountRepository) -> [RestorePreviewItem] {
        payload.accounts.enumerated().map { i, acc in
            var dup: DuplicateMatch?
            if var secret = try? Base32.decode(acc.secret) {
                dup = DuplicateDetector.find(issuer: acc.issuer, accountName: acc.accountName, secret: secret, in: repository)
                secret.wipe()
            }
            return RestorePreviewItem(id: i, account: acc, duplicate: dup)
        }
    }

    static func newAccount(from acc: BackupAccount) throws -> NewAccount {
        guard let type = OtpType(rawValue: acc.type), let alg = OtpAlgorithm(rawValue: acc.algorithm) else {
            throw RestoreError.invalidContent("unknown type")
        }
        return NewAccount(issuer: acc.issuer, accountName: acc.accountName, secret: try Base32.decode(acc.secret),
                          type: type, algorithm: alg, digits: acc.digits, period: acc.period, counter: acc.counter,
                          favorite: acc.favorite, iconKey: acc.iconKey, colorArgb: acc.colorArgb)
    }

    static func importAccounts(_ accounts: [BackupAccount], into repository: AccountRepository) -> ImportSummary {
        var imported = 0
        var skipped = 0
        for acc in accounts {
            guard var new = try? newAccount(from: acc) else { skipped += 1; continue }
            if (try? repository.add(new)) != nil { imported += 1 } else { skipped += 1 }
            new.secret.wipe()
        }
        return ImportSummary(imported: imported, skipped: skipped)
    }
}
