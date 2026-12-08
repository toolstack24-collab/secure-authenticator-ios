import Foundation

/// On-disk account record. `encryptedSecret` is the AES-GCM blob from `SecretCipher`;
/// the plaintext secret is never written anywhere.
struct StoredAccount: Codable, Equatable {
    var id: UUID
    var issuer: String
    var accountName: String
    var encryptedSecret: Data
    var type: OtpType
    var algorithm: OtpAlgorithm
    var digits: Int
    var period: Int
    var counter: Int64
    var createdAt: Date
    var favorite: Bool
    var sortOrder: Int
    var iconKey: String?
    var colorArgb: Int64?

    var account: Account {
        Account(id: id, issuer: issuer, accountName: accountName, type: type, algorithm: algorithm,
                digits: digits, period: period, counter: counter, createdAt: createdAt, favorite: favorite,
                sortOrder: sortOrder, iconKey: iconKey, colorArgb: colorArgb)
    }
}

/// Versioned container so future app versions can migrate the file.
struct AccountDatabase: Codable {
    static let currentSchema = 1
    var schemaVersion: Int = AccountDatabase.currentSchema
    var accounts: [StoredAccount] = []
}

/// Where the database bytes live. File-backed in the app, in-memory in tests.
protocol DatabaseStorage {
    func load() throws -> Data?
    func save(_ data: Data) throws
    func destroy() throws
}

/// Application Support/accounts.json with `.completeFileProtection` (encrypted by iOS whenever
/// the phone is locked) and excluded from iCloud/iTunes backups.
struct FileDatabaseStorage: DatabaseStorage {
    let url: URL

    static func defaultLocation() throws -> FileDatabaseStorage {
        let dir = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
            .appendingPathComponent("SecureAuthenticator", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true,
                                                    attributes: [.protectionKey: FileProtectionType.complete])
        }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var mutableDir = dir
        try? mutableDir.setResourceValues(values)
        return FileDatabaseStorage(url: dir.appendingPathComponent("accounts.json"))
    }

    func load() throws -> Data? {
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        return try Data(contentsOf: url)
    }

    func save(_ data: Data) throws {
        try data.write(to: url, options: [.atomic, .completeFileProtection])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var u = url
        try? u.setResourceValues(values)
    }

    func destroy() throws {
        if FileManager.default.fileExists(atPath: url.path) { try FileManager.default.removeItem(at: url) }
    }
}

final class InMemoryDatabaseStorage: DatabaseStorage {
    var data: Data?
    func load() throws -> Data? { data }
    func save(_ data: Data) throws { self.data = data }
    func destroy() throws { data = nil }
}

enum RepositoryError: Error, LocalizedError, Equatable {
    case notFound
    case corruptDatabase
    case newerSchema(Int)

    var errorDescription: String? {
        switch self {
        case .notFound: return "Account not found"
        case .corruptDatabase: return "The account database could not be read"
        case let .newerSchema(v): return "Accounts were saved by a newer app version (schema \(v)). Update the app."
        }
    }
}

/// All account persistence. Serialises access on its own queue; every mutation is written
/// through to storage before returning.
final class AccountRepository {
    private let storage: DatabaseStorage
    private let cipher: SecretCipher
    private let clock: () -> Date
    private let queue = DispatchQueue(label: "com.secureauth.accounts")
    private var db: AccountDatabase

    init(storage: DatabaseStorage, cipher: SecretCipher, clock: @escaping () -> Date = Date.init) throws {
        self.storage = storage
        self.cipher = cipher
        self.clock = clock
        if let data = try storage.load() {
            let decoder = JSONDecoder()
            guard let probe = try? decoder.decode(SchemaProbe.self, from: data) else { throw RepositoryError.corruptDatabase }
            if probe.schemaVersion > AccountDatabase.currentSchema { throw RepositoryError.newerSchema(probe.schemaVersion) }
            guard let loaded = try? decoder.decode(AccountDatabase.self, from: data) else { throw RepositoryError.corruptDatabase }
            db = Self.migrate(loaded)
        } else {
            db = AccountDatabase()
        }
    }

    private struct SchemaProbe: Decodable { let schemaVersion: Int }

    /// Hook for future schema changes; version 1 needs no migration.
    private static func migrate(_ db: AccountDatabase) -> AccountDatabase {
        var d = db
        d.schemaVersion = AccountDatabase.currentSchema
        return d
    }

    private func persist() throws {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        try storage.save(try encoder.encode(db))
    }

    func accounts() -> [Account] {
        queue.sync { db.accounts.sorted { $0.sortOrder < $1.sortOrder }.map(\.account) }
    }

    func account(_ id: UUID) -> Account? {
        queue.sync { db.accounts.first { $0.id == id }?.account }
    }

    @discardableResult
    func add(_ new: NewAccount) throws -> Account {
        try queue.sync {
            let blob = try cipher.encrypt(new.secret)
            let nextOrder = (db.accounts.map(\.sortOrder).max() ?? -1) + 1
            let stored = StoredAccount(
                id: UUID(), issuer: new.issuer.trimmingCharacters(in: .whitespaces),
                accountName: new.accountName.trimmingCharacters(in: .whitespaces), encryptedSecret: blob,
                type: new.type, algorithm: new.algorithm, digits: new.digits, period: new.period,
                counter: new.counter, createdAt: clock(), favorite: new.favorite, sortOrder: nextOrder,
                iconKey: new.iconKey, colorArgb: new.colorArgb)
            db.accounts.append(stored)
            do { try persist() } catch { db.accounts.removeLast(); throw error }
            return stored.account
        }
    }

    /// Updates the editable, non-secret fields of an account.
    func update(_ account: Account) throws {
        try mutate(account.id) {
            $0.issuer = account.issuer.trimmingCharacters(in: .whitespaces)
            $0.accountName = account.accountName.trimmingCharacters(in: .whitespaces)
            $0.favorite = account.favorite
            $0.iconKey = account.iconKey
            $0.colorArgb = account.colorArgb
            // Type, algorithm, digits, period and secret are fixed by the issuing service:
            // changing them would silently produce wrong codes, so they are not editable.
        }
    }

    func setFavorite(_ id: UUID, _ favorite: Bool) throws {
        try mutate(id) { $0.favorite = favorite }
    }

    func delete(_ id: UUID) throws {
        try queue.sync {
            let before = db
            db.accounts.removeAll { $0.id == id }
            do { try persist() } catch { db = before; throw error }
        }
    }

    func deleteAll() throws {
        try queue.sync {
            db = AccountDatabase()
            try storage.destroy()
        }
    }

    /// Moves an account one place up or down in the manual order.
    func move(_ id: UUID, up: Bool) throws {
        try queue.sync {
            var sorted = db.accounts.sorted { $0.sortOrder < $1.sortOrder }
            guard let i = sorted.firstIndex(where: { $0.id == id }) else { throw RepositoryError.notFound }
            let j = up ? i - 1 : i + 1
            guard sorted.indices.contains(j) else { return }
            sorted.swapAt(i, j)
            let before = db
            for (order, var item) in sorted.enumerated() {
                item.sortOrder = order
                sorted[order] = item
            }
            db.accounts = sorted
            do { try persist() } catch { db = before; throw error }
        }
    }

    /// Decrypts the raw secret. Callers should wipe it when done.
    func secret(_ id: UUID) throws -> Data {
        let blob: Data = try queue.sync {
            guard let s = db.accounts.first(where: { $0.id == id }) else { throw RepositoryError.notFound }
            return s.encryptedSecret
        }
        return try cipher.decrypt(blob)
    }

    /// Persists counter + 1 first, then returns the counter value to use for this HOTP code,
    /// so a crash can never cause the same code to be shown twice.
    func consumeHotpCounter(_ id: UUID) throws -> Int64 {
        try queue.sync {
            guard let i = db.accounts.firstIndex(where: { $0.id == id }) else { throw RepositoryError.notFound }
            let current = db.accounts[i].counter
            db.accounts[i].counter = current + 1
            do { try persist() } catch { db.accounts[i].counter = current; throw error }
            return current
        }
    }

    private func mutate(_ id: UUID, _ change: (inout StoredAccount) -> Void) throws {
        try queue.sync {
            guard let i = db.accounts.firstIndex(where: { $0.id == id }) else { throw RepositoryError.notFound }
            let before = db.accounts[i]
            change(&db.accounts[i])
            do { try persist() } catch { db.accounts[i] = before; throw error }
        }
    }
}
