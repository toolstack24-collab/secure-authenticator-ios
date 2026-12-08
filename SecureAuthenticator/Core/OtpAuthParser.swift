import Foundation

/// Result of parsing an otpauth:// provisioning URI. The secret stays in its Base32 text form.
struct OtpAuthData: Equatable, CustomStringConvertible, CustomDebugStringConvertible {
    var type: OtpType
    var issuer: String
    var accountName: String
    var secret: String
    var algorithm: OtpAlgorithm
    var digits: Int
    var period: Int
    var counter: Int64

    var description: String { "OtpAuthData(type: \(type), issuer: \(issuer), account: \(accountName), secret: <redacted>)" }
    var debugDescription: String { description }
}

struct OtpAuthParseError: Error, LocalizedError, Equatable {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

/// Parses Key URI Format provisioning links:
///   otpauth://totp/Issuer:account?secret=BASE32&issuer=Issuer&algorithm=SHA1&digits=6&period=30
///   otpauth://hotp/Issuer:account?secret=BASE32&counter=0
/// Same rules as the Android app: in the label "+" is literal, in query values "+" means space.
enum OtpAuthParser {
    private static let scheme = "otpauth://"
    private static let maxUriLength = 4096

    static func parse(_ raw: String) throws -> OtpAuthData {
        let uri = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if uri.count > maxUriLength { throw OtpAuthParseError("QR code content is too long") }
        guard uri.lowercased().hasPrefix(scheme) else {
            if uri.lowercased().hasPrefix("otpauth-migration://") {
                throw OtpAuthParseError("Bulk-export (otpauth-migration) QR codes are not supported. Scan each account's own QR code.")
            }
            throw OtpAuthParseError("This QR code is not an authenticator code")
        }
        let rest = String(uri.dropFirst(scheme.count))
        guard let slash = rest.firstIndex(of: "/"), slash != rest.startIndex else {
            throw OtpAuthParseError("Missing OTP type")
        }
        let type: OtpType
        switch rest[..<slash].lowercased() {
        case "totp": type = .totp
        case "hotp": type = .hotp
        default: throw OtpAuthParseError("Unsupported OTP type")
        }
        let afterType = String(rest[rest.index(after: slash)...])
        let rawLabel: String
        var query = ""
        if let q = afterType.firstIndex(of: "?") {
            rawLabel = String(afterType[..<q])
            query = String(afterType[afterType.index(after: q)...])
            if let hash = query.firstIndex(of: "#") { query = String(query[..<hash]) }
        } else {
            rawLabel = afterType
        }

        var params: [String: String] = [:]
        for pair in query.split(separator: "&", omittingEmptySubsequences: true) {
            let pairStr = String(pair)
            let key: String
            let value: String
            if let eq = pairStr.firstIndex(of: "=") {
                key = try percentDecode(String(pairStr[..<eq]), plusAsSpace: true).lowercased()
                value = try percentDecode(String(pairStr[pairStr.index(after: eq)...]), plusAsSpace: true)
            } else {
                key = try percentDecode(pairStr, plusAsSpace: true).lowercased()
                value = ""
            }
            if params[key] == nil { params[key] = value }
        }

        let label = try percentDecode(rawLabel, plusAsSpace: false).trimmingCharacters(in: .whitespaces)
        var labelIssuer = ""
        var accountName = label
        if let colon = label.firstIndex(of: ":") {
            labelIssuer = label[..<colon].trimmingCharacters(in: .whitespaces)
            accountName = label[label.index(after: colon)...].trimmingCharacters(in: .whitespaces)
        }
        let issuerParam = params["issuer"]?.trimmingCharacters(in: .whitespaces) ?? ""
        let issuer = issuerParam.isEmpty ? labelIssuer : issuerParam

        guard let secretRaw = params["secret"] else { throw OtpAuthParseError("QR code has no secret key") }
        let secret = Base32.normalize(secretRaw)
        if let e = OtpValidator.validateSecret(secret) { throw OtpAuthParseError(e) }

        var algorithm = OtpAlgorithm.sha1
        if let a = params["algorithm"] {
            guard let parsed = OtpAlgorithm.fromUriName(a) else { throw OtpAuthParseError("Unsupported algorithm: \(a)") }
            algorithm = parsed
        }

        var digits = 6
        if let d = params["digits"] {
            guard let v = Int(d) else { throw OtpAuthParseError("Invalid digits value") }
            digits = v
        }
        if let e = OtpValidator.validateDigits(digits) { throw OtpAuthParseError(e) }

        var period = 30
        if let p = params["period"] {
            guard let v = Int(p) else { throw OtpAuthParseError("Invalid period value") }
            period = v
        }
        if type == .totp, let e = OtpValidator.validatePeriod(period) { throw OtpAuthParseError(e) }

        var counter: Int64 = 0
        if let c = params["counter"] {
            guard let v = Int64(c) else { throw OtpAuthParseError("Invalid counter value") }
            counter = v
        }
        if type == .hotp, let e = OtpValidator.validateCounter(counter) { throw OtpAuthParseError(e) }

        if let e = OtpValidator.validateLabel(issuer: issuer, accountName: accountName) { throw OtpAuthParseError(e) }

        return OtpAuthData(type: type, issuer: issuer, accountName: accountName, secret: secret,
                           algorithm: algorithm, digits: digits, period: type == .totp ? period : 30, counter: counter)
    }

    static func parseOrNil(_ raw: String) -> OtpAuthData? { try? parse(raw) }

    private static func percentDecode(_ s: String, plusAsSpace: Bool) throws -> String {
        if !s.contains("%") && (!plusAsSpace || !s.contains("+")) { return s }
        var out = [UInt8]()
        let bytes = Array(s.utf8)
        var i = 0
        while i < bytes.count {
            let c = bytes[i]
            if c == UInt8(ascii: "%") {
                guard i + 2 < bytes.count,
                      let v = UInt8(String(decoding: bytes[(i + 1)...(i + 2)], as: UTF8.self), radix: 16) else {
                    throw OtpAuthParseError("Malformed escape sequence")
                }
                out.append(v)
                i += 3
                continue
            }
            out.append(c == UInt8(ascii: "+") && plusAsSpace ? UInt8(ascii: " ") : c)
            i += 1
        }
        return String(decoding: out, as: UTF8.self)
    }

    /// Builds a provisioning URI (used for round-trip tests).
    static func build(_ data: OtpAuthData) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        func enc(_ v: String) -> String { v.addingPercentEncoding(withAllowedCharacters: allowed) ?? v }
        let label = data.issuer.isEmpty ? enc(data.accountName) : "\(enc(data.issuer)):\(enc(data.accountName))"
        var s = "otpauth://\(data.type.rawValue.lowercased())/\(label)?secret=\(data.secret)"
        if !data.issuer.isEmpty { s += "&issuer=\(enc(data.issuer))" }
        s += "&algorithm=\(data.algorithm.rawValue)&digits=\(data.digits)"
        s += data.type == .totp ? "&period=\(data.period)" : "&counter=\(data.counter)"
        return s
    }
}
