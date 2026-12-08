import Foundation

/// Input validation for anything that becomes an account. Returns nil when valid, otherwise a user-facing message.
enum OtpValidator {
    static let maxIssuerLength = 64
    static let maxAccountLength = 128
    /// 80 bits: the smallest secret commonly issued (16 Base32 characters).
    static let minSecretBytes = 10
    static let maxSecretBytes = 256
    static let supportedDigits = 6...8
    static let supportedPeriods = 10...300

    private static func hasControl(_ s: String) -> Bool {
        s.unicodeScalars.contains { CharacterSet.controlCharacters.contains($0) }
    }

    static func validateIssuer(_ issuer: String) -> String? {
        if issuer.count > maxIssuerLength { return "Issuer must be at most \(maxIssuerLength) characters" }
        if hasControl(issuer) { return "Issuer contains invalid characters" }
        return nil
    }

    static func validateAccountName(_ name: String) -> String? {
        if name.count > maxAccountLength { return "Account name must be at most \(maxAccountLength) characters" }
        if hasControl(name) { return "Account name contains invalid characters" }
        return nil
    }

    static func validateLabel(issuer: String, accountName: String) -> String? {
        if let e = validateIssuer(issuer) { return e }
        if let e = validateAccountName(accountName) { return e }
        if issuer.trimmingCharacters(in: .whitespaces).isEmpty && accountName.trimmingCharacters(in: .whitespaces).isEmpty {
            return "Enter an issuer or an account name"
        }
        return nil
    }

    static func validateSecret(_ secret: String) -> String? {
        let clean = Base32.normalize(secret)
        if clean.isEmpty { return "Secret key is required" }
        guard var bytes = try? Base32.decode(clean) else {
            return "Secret key must be valid Base32 (letters A–Z and digits 2–7)"
        }
        defer { bytes.wipe() }
        if bytes.count < minSecretBytes { return "Secret key is too short (at least 16 characters)" }
        if bytes.count > maxSecretBytes { return "Secret key is too long" }
        return nil
    }

    static func validateDigits(_ digits: Int) -> String? {
        supportedDigits.contains(digits) ? nil : "Digits must be between 6 and 8"
    }

    static func validatePeriod(_ period: Int) -> String? {
        supportedPeriods.contains(period) ? nil : "Time interval must be between 10 and 300 seconds"
    }

    static func validateCounter(_ counter: Int64) -> String? {
        counter >= 0 ? nil : "Counter must be 0 or greater"
    }

    static func validateAll(issuer: String, accountName: String, secret: String, type: OtpType,
                            digits: Int, period: Int, counter: Int64) -> String? {
        validateLabel(issuer: issuer, accountName: accountName)
            ?? validateSecret(secret)
            ?? validateDigits(digits)
            ?? (type == .totp ? validatePeriod(period) : validateCounter(counter))
    }
}
