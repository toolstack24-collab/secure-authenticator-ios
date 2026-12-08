import Foundation

enum DuplicateReason { case sameSecret, sameLabel }

struct DuplicateMatch: Equatable {
    let existing: Account
    let reason: DuplicateReason

    var message: String {
        switch reason {
        case .sameSecret: return "This key is already saved as \(existing.displayTitle)."
        case .sameLabel: return "An account named \(existing.displayTitle) \(existing.accountName) already exists."
        }
    }
}

/// An account is a duplicate if it uses exactly the same secret (whatever its label),
/// or if both issuer and account name match an existing account (case-insensitive).
enum DuplicateDetector {
    static func sameLabel(_ a: Account, issuer: String, accountName: String) -> Bool {
        a.issuer.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare(issuer.trimmingCharacters(in: .whitespaces)) == .orderedSame &&
            a.accountName.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare(accountName.trimmingCharacters(in: .whitespaces)) == .orderedSame
    }

    static func find(issuer: String, accountName: String, secret: Data,
                     existing: [Account], secretOf: (Account) throws -> Data) -> DuplicateMatch? {
        var labelMatch: DuplicateMatch?
        for account in existing {
            if var s = try? secretOf(account) {
                let same = constantTimeEquals(s, secret)
                s.wipe()
                if same { return DuplicateMatch(existing: account, reason: .sameSecret) }
            }
            if labelMatch == nil && sameLabel(account, issuer: issuer, accountName: accountName) {
                labelMatch = DuplicateMatch(existing: account, reason: .sameLabel)
            }
        }
        return labelMatch
    }

    static func find(issuer: String, accountName: String, secret: Data, in repo: AccountRepository) -> DuplicateMatch? {
        find(issuer: issuer, accountName: accountName, secret: secret, existing: repo.accounts()) { try repo.secret($0.id) }
    }

    private static func constantTimeEquals(_ a: Data, _ b: Data) -> Bool {
        guard a.count == b.count else { return false }
        var diff: UInt8 = 0
        for (x, y) in zip(a, b) { diff |= x ^ y }
        return diff == 0
    }
}
