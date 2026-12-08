import XCTest
@testable import SecureAuthenticator

final class OtpAuthParserTests: XCTestCase {
    private let secret = "JBSWY3DPEHPK3PXP"

    func testParsesFullTotpUri() throws {
        let d = try OtpAuthParser.parse("otpauth://totp/ACME%20Co:john.doe@email.com?secret=\(secret)&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60")
        XCTAssertEqual(d.type, .totp)
        XCTAssertEqual(d.issuer, "ACME Co")
        XCTAssertEqual(d.accountName, "john.doe@email.com")
        XCTAssertEqual(d.secret, secret)
        XCTAssertEqual(d.algorithm, .sha256)
        XCTAssertEqual(d.digits, 8)
        XCTAssertEqual(d.period, 60)
    }

    func testDefaults() throws {
        let d = try OtpAuthParser.parse("otpauth://totp/alice?secret=\(secret)")
        XCTAssertEqual(d.issuer, "")
        XCTAssertEqual(d.accountName, "alice")
        XCTAssertEqual(d.algorithm, .sha1)
        XCTAssertEqual(d.digits, 6)
        XCTAssertEqual(d.period, 30)
    }

    func testIssuerParameterOverridesLabel() throws {
        let d = try OtpAuthParser.parse("otpauth://totp/Old:alice?secret=\(secret)&issuer=New")
        XCTAssertEqual(d.issuer, "New")
        XCTAssertEqual(d.accountName, "alice")
    }

    func testPlusHandlingMatchesAndroid() throws {
        // '+' is literal in the label but a space in query values.
        let d = try OtpAuthParser.parse("otpauth://totp/A+B:me+you@x.com?secret=\(secret)&issuer=A+B")
        XCTAssertEqual(d.accountName, "me+you@x.com")
        XCTAssertEqual(d.issuer, "A B")
    }

    func testHotp() throws {
        let d = try OtpAuthParser.parse("otpauth://hotp/Service:bob?secret=\(secret)&counter=42")
        XCTAssertEqual(d.type, .hotp)
        XCTAssertEqual(d.counter, 42)
    }

    func testCaseInsensitiveSchemeAndLowercaseSecret() throws {
        let d = try OtpAuthParser.parse("OTPAUTH://TOTP/x?secret=jbsw y3dp ehpk 3pxp&algorithm=sha-512")
        XCTAssertEqual(d.secret, secret)
        XCTAssertEqual(d.algorithm, .sha512)
    }

    func testRejections() {
        let bad: [(String, String)] = [
            ("https://example.com", "not an authenticator code"),
            ("otpauth-migration://offline?data=abc", "Bulk-export"),
            ("otpauth://totp/x?issuer=a", "no secret"),
            ("otpauth://totp/x?secret=ABC", "Base32"),
            ("otpauth://totp/x?secret=MZXW6YTB", "too short"),
            ("otpauth://totp/x?secret=\(secret)&digits=5", "Digits"),
            ("otpauth://totp/x?secret=\(secret)&period=5", "interval"),
            ("otpauth://totp/x?secret=\(secret)&algorithm=MD5", "Unsupported algorithm"),
            ("otpauth://hotp/x?secret=\(secret)&counter=-1", "Counter"),
            ("otpauth://foo/x?secret=\(secret)", "Unsupported OTP type"),
            ("otpauth://totp/?secret=\(secret)", "issuer or an account"),
            ("otpauth://totp/a%2?secret=\(secret)", "Malformed"),
        ]
        for (uri, fragment) in bad {
            XCTAssertThrowsError(try OtpAuthParser.parse(uri), uri) { e in
                XCTAssertTrue((e as? OtpAuthParseError)?.message.contains(fragment) == true, "\(uri): \(e)")
            }
        }
    }

    func testRoundTrip() throws {
        let original = OtpAuthData(type: .totp, issuer: "Big Corp", accountName: "a+b@c.d", secret: secret,
                                   algorithm: .sha512, digits: 7, period: 45, counter: 0)
        XCTAssertEqual(try OtpAuthParser.parse(OtpAuthParser.build(original)), original)
    }

    func testDescriptionRedactsSecret() throws {
        let d = try OtpAuthParser.parse("otpauth://totp/x?secret=\(secret)")
        XCTAssertFalse(String(describing: d).contains(secret))
    }
}

final class ValidatorTests: XCTestCase {
    func testValidation() {
        XCTAssertNil(OtpValidator.validateAll(issuer: "A", accountName: "b", secret: "JBSWY3DPEHPK3PXP", type: .totp, digits: 6, period: 30, counter: 0))
        XCTAssertNotNil(OtpValidator.validateLabel(issuer: "", accountName: " "))
        XCTAssertNotNil(OtpValidator.validateIssuer(String(repeating: "x", count: 65)))
        XCTAssertNotNil(OtpValidator.validateAccountName("bad\u{0007}"))
        XCTAssertNotNil(OtpValidator.validatePeriod(301))
        XCTAssertNil(OtpValidator.validateCounter(0))
    }
}
