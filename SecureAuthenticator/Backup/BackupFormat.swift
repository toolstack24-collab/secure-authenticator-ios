import Foundation

/// On-disk backup file (JSON), byte-compatible with the Android app:
/// {
///   "format": "secure-authenticator-backup", "version": 1,
///   "kdf": {"name": "argon2id", "memoryKiB": 65536, "iterations": 3, "parallelism": 1, "salt": "<b64>"},
///   "cipher": {"name": "AES-256-GCM", "nonce": "<b64>"},
///   "payload": "<b64 ciphertext+tag>"
/// }
/// The whole header is bound to the ciphertext as GCM associated data.
struct BackupFile: Codable, Equatable {
    var format: String
    var version: Int
    var kdf: KdfParams
    var cipher: CipherParams
    var payload: String
}

struct KdfParams: Codable, Equatable {
    var name: String
    var memoryKiB: Int
    var iterations: Int
    var parallelism: Int
    var salt: String
}

struct CipherParams: Codable, Equatable {
    var name: String
    var nonce: String
}

struct BackupPayload: Codable, Equatable {
    var createdAt: Int64
    var appVersion: String
    var accounts: [BackupAccount]
}

struct BackupAccount: Codable, Equatable, CustomStringConvertible {
    var issuer: String
    var accountName: String
    var secret: String
    var type: String
    var algorithm: String
    var digits: Int
    var period: Int
    var counter: Int64
    var favorite: Bool = false
    var iconKey: String? = nil
    var colorArgb: Int64? = nil

    var description: String { "BackupAccount(issuer: \(issuer), account: \(accountName), secret: <redacted>)" }

    enum CodingKeys: String, CodingKey {
        case issuer, accountName, secret, type, algorithm, digits, period, counter, favorite, iconKey, colorArgb
    }

    init(issuer: String, accountName: String, secret: String, type: String, algorithm: String,
         digits: Int, period: Int, counter: Int64, favorite: Bool = false, iconKey: String? = nil, colorArgb: Int64? = nil) {
        self.issuer = issuer
        self.accountName = accountName
        self.secret = secret
        self.type = type
        self.algorithm = algorithm
        self.digits = digits
        self.period = period
        self.counter = counter
        self.favorite = favorite
        self.iconKey = iconKey
        self.colorArgb = colorArgb
    }

    /// Tolerant decoding: optional fields may be missing, like kotlinx.serialization defaults.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        issuer = try c.decode(String.self, forKey: .issuer)
        accountName = try c.decode(String.self, forKey: .accountName)
        secret = try c.decode(String.self, forKey: .secret)
        type = try c.decode(String.self, forKey: .type)
        algorithm = try c.decode(String.self, forKey: .algorithm)
        digits = try c.decode(Int.self, forKey: .digits)
        period = try c.decode(Int.self, forKey: .period)
        counter = try c.decode(Int64.self, forKey: .counter)
        favorite = try c.decodeIfPresent(Bool.self, forKey: .favorite) ?? false
        iconKey = try c.decodeIfPresent(String.self, forKey: .iconKey)
        colorArgb = try c.decodeIfPresent(Int64.self, forKey: .colorArgb)
    }
}

enum BackupFormat {
    static let formatId = "secure-authenticator-backup"
    static let currentVersion = 1
    static let kdfArgon2id = "argon2id"
    static let cipherAesGcm = "AES-256-GCM"
    static let minPasswordLength = 8
    static let fileExtension = "sabackup"

    static func associatedData(_ f: BackupFile) -> Data {
        let k = f.kdf
        let s = "\(f.format)|\(f.version)|\(k.name)|\(k.memoryKiB)|\(k.iterations)|\(k.parallelism)|\(k.salt)|\(f.cipher.name)|\(f.cipher.nonce)"
        return Data(s.utf8)
    }
}
