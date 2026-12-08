import XCTest
@testable import SecureAuthenticator

final class Base32Tests: XCTestCase {
    func testRfc4648Vectors() throws {
        let vectors: [(String, String)] = [
            ("", ""), ("f", "MY"), ("fo", "MZXQ"), ("foo", "MZXW6"), ("foob", "MZXW6YQ"),
            ("fooba", "MZXW6YTB"), ("foobar", "MZXW6YTBOI"),
        ]
        for (plain, encoded) in vectors {
            XCTAssertEqual(Base32.encode(Data(plain.utf8)), encoded)
            if !encoded.isEmpty { XCTAssertEqual(try Base32.decode(encoded), Data(plain.utf8)) }
        }
    }

    func testNormalizesUserInput() throws {
        XCTAssertEqual(try Base32.decode("mzxw 6ytb-oi=="), Data("foobar".utf8))
        XCTAssertEqual(Base32.encode(Data("12345678901234567890".utf8)), "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
    }

    func testRejectsInvalidInput() {
        XCTAssertThrowsError(try Base32.decode(""))
        XCTAssertThrowsError(try Base32.decode("MZXW1"))  // '1' is not in the alphabet
        XCTAssertThrowsError(try Base32.decode("A"))      // impossible length
        XCTAssertFalse(Base32.isValid("ABC"))
    }
}

final class HotpTests: XCTestCase {
    /// RFC 4226 Appendix D.
    func testRfc4226Vectors() throws {
        let secret = Data("12345678901234567890".utf8)
        let expected = ["755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489"]
        for (counter, code) in expected.enumerated() {
            XCTAssertEqual(try Hotp.generate(secret: secret, counter: Int64(counter)), code)
        }
    }

    func testRejectsBadParameters() {
        let s = Data("12345678901234567890".utf8)
        XCTAssertThrowsError(try Hotp.generate(secret: s, counter: 0, digits: 5))
        XCTAssertThrowsError(try Hotp.generate(secret: s, counter: 0, digits: 9))
        XCTAssertThrowsError(try Hotp.generate(secret: s, counter: -1))
        XCTAssertThrowsError(try Hotp.generate(secret: Data(), counter: 0))
    }
}

final class TotpTests: XCTestCase {
    private let sha1Key = Data("12345678901234567890".utf8)
    private let sha256Key = Data("12345678901234567890123456789012".utf8)
    private let sha512Key = Data("1234567890123456789012345678901234567890123456789012345678901234".utf8)

    /// RFC 6238 Appendix B (8 digits, 30 s).
    func testRfc6238Vectors() throws {
        let vectors: [(TimeInterval, String, String, String)] = [
            (59, "94287082", "46119246", "90693936"),
            (1_111_111_109, "07081804", "68084774", "25091201"),
            (1_111_111_111, "14050471", "67062674", "99943326"),
            (1_234_567_890, "89005924", "91819424", "93441116"),
            (2_000_000_000, "69279037", "90698825", "38618901"),
            (20_000_000_000, "65353130", "77737706", "47863826"),
        ]
        for (t, s1, s256, s512) in vectors {
            let d = Date(timeIntervalSince1970: t)
            XCTAssertEqual(try Totp.generate(secret: sha1Key, at: d, digits: 8, algorithm: .sha1), s1, "SHA1 @ \(t)")
            XCTAssertEqual(try Totp.generate(secret: sha256Key, at: d, digits: 8, algorithm: .sha256), s256, "SHA256 @ \(t)")
            XCTAssertEqual(try Totp.generate(secret: sha512Key, at: d, digits: 8, algorithm: .sha512), s512, "SHA512 @ \(t)")
        }
    }

    func testSixDigitCodeIsSuffix() throws {
        XCTAssertEqual(try Totp.generate(secret: sha1Key, at: Date(timeIntervalSince1970: 59)), "287082")
    }

    func testCountdownHelpers() {
        XCTAssertEqual(Totp.secondsRemaining(at: Date(timeIntervalSince1970: 60), period: 30), 30)
        XCTAssertEqual(Totp.secondsRemaining(at: Date(timeIntervalSince1970: 89), period: 30), 1)
        XCTAssertEqual(Totp.progressRemaining(at: Date(timeIntervalSince1970: 75), period: 30), 0.5, accuracy: 0.0001)
        XCTAssertEqual(Totp.expiresAt(Date(timeIntervalSince1970: 61), period: 30), Date(timeIntervalSince1970: 90))
        XCTAssertEqual(Totp.timeStep(at: Date(timeIntervalSince1970: 59), period: 30), 1)
    }
}

final class FormattingTests: XCTestCase {
    func testCodeGrouping() {
        XCTAssertEqual(OtpFormat.format("123456"), "123 456")
        XCTAssertEqual(OtpFormat.format("1234567"), "123 4567")
        XCTAssertEqual(OtpFormat.format("12345678"), "1234 5678")
        XCTAssertEqual(OtpFormat.masked(6), "••• •••")
    }

    func testInitialsMatchAndroid() {
        XCTAssertEqual(OtpFormat.initials("GitHub"), "GI")
        XCTAssertEqual(OtpFormat.initials("Bank of Earth"), "BO")
        XCTAssertEqual(OtpFormat.initials("john.example@mail.com"), "JE")
        XCTAssertEqual(OtpFormat.initials("   "), "?")
    }

    func testJavaHashMatchesJvm() {
        // Values from java.lang.String.hashCode().
        XCTAssertEqual(OtpFormat.javaHash(""), 0)
        XCTAssertEqual(OtpFormat.javaHash("hello"), 99_162_322)
        XCTAssertEqual(OtpFormat.javaHash("githubalice@example.com"), "githubalice@example.com".utf16.reduce(Int32(0)) { $0 &* 31 &+ Int32($1) })
    }
}
