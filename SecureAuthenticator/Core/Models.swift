import Foundation

enum OtpType: String, Codable, CaseIterable, Identifiable {
    case totp = "TOTP"
    case hotp = "HOTP"
    var id: String { rawValue }
    var label: String { self == .totp ? "Time-based (TOTP)" : "Counter-based (HOTP)" }
}

enum OtpAlgorithm: String, Codable, CaseIterable, Identifiable {
    case sha1 = "SHA1"
    case sha256 = "SHA256"
    case sha512 = "SHA512"
    var id: String { rawValue }

    /// Accepts "SHA1", "sha-256", "SHA512" etc. as used in otpauth:// links.
    static func fromUriName(_ value: String) -> OtpAlgorithm? {
        let v = value.replacingOccurrences(of: "-", with: "").uppercased()
        return OtpAlgorithm(rawValue: v)
    }
}

enum SortMode: String, Codable, CaseIterable, Identifiable {
    case manual = "MANUAL"
    case alphabetical = "ALPHABETICAL"
    case recent = "RECENT"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .manual: return "Custom order"
        case .alphabetical: return "Name (A–Z)"
        case .recent: return "Recently added"
        }
    }
}

/// An account as shown in the app. The secret is deliberately NOT part of this model:
/// it lives encrypted in `StoredAccount.encryptedSecret` and is only decrypted on demand.
struct Account: Identifiable, Equatable, Hashable {
    let id: UUID
    var issuer: String
    var accountName: String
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

    var displayTitle: String {
        issuer.trimmingCharacters(in: .whitespaces).isEmpty ? accountName : issuer
    }
}

/// Everything needed to create an account. `secret` holds raw key bytes.
struct NewAccount {
    var issuer: String
    var accountName: String
    var secret: Data
    var type: OtpType = .totp
    var algorithm: OtpAlgorithm = .sha1
    var digits: Int = 6
    var period: Int = 30
    var counter: Int64 = 0
    var favorite: Bool = false
    var iconKey: String? = nil
    var colorArgb: Int64? = nil
}

extension Data {
    /// Best-effort zeroing of a buffer we own. Swift may have made copies, so this is hygiene, not a guarantee.
    mutating func wipe() {
        guard !isEmpty else { return }
        resetBytes(in: 0..<count)
    }
}
