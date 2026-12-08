import CryptoKit
import XCTest
@testable import SecureAuthenticator

final class Argon2Tests: XCTestCase {
    /// RFC 9106 section 5.3 Argon2id test vector.
    func testRfc9106Vector() throws {
        let tag = try BackupCrypto.argon2id(
            password: Data(repeating: 0x01, count: 32), salt: Data(repeating: 0x02, count: 16),
            iterations: 3, memoryKiB: 32, parallelism: 4, length: 32,
            secret: Data(repeating: 0x03, count: 8), ad: Data(repeating: 0x04, count: 12))
        XCTAssertEqual(tag.map { String(format: "%02x", $0) }.joined(),
                       "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659")
    }
}

final class BackupTests: XCTestCase {
    private let fast = Argon2Config(memoryKiB: 8192, iterations: 1, parallelism: 1)

    private func repo() throws -> AccountRepository {
        let key = SymmetricKey(size: .bits256)
        return try AccountRepository(storage: InMemoryDatabaseStorage(), cipher: AesGcmSecretCipher { key })
    }

    private func samplePayload() -> BackupPayload {
        BackupPayload(createdAt: 1_700_000_000_000, appVersion: "1.0.0", accounts: [
            BackupAccount(issuer: "GitHub", accountName: "alice", secret: "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
                          type: "TOTP", algorithm: "SHA1", digits: 6, period: 30, counter: 0, favorite: true, iconKey: "code"),
        ])
    }

    func testRoundTrip() throws {
        let file = try BackupService.encryptPayload(samplePayload(), password: "hunter2hunter2", config: fast)
        let text = String(decoding: file, as: UTF8.self)
        XCTAssertFalse(text.contains("GEZDGNBV"), "secret must not appear in the file")
        XCTAssertFalse(text.contains("GitHub"), "labels must not appear in the file")
        XCTAssertEqual(try BackupService.decrypt(file, password: "hunter2hunter2"), samplePayload())
    }

    func testWrongPassword() throws {
        let file = try BackupService.encryptPayload(samplePayload(), password: "hunter2hunter2", config: fast)
        XCTAssertThrowsError(try BackupService.decrypt(file, password: "wrong-password")) { e in
            XCTAssertEqual(e as? RestoreError, .wrongPasswordOrCorrupted)
        }
    }

    func testHeaderTamperingDetected() throws {
        let file = try BackupService.encryptPayload(samplePayload(), password: "hunter2hunter2", config: fast)
        var json = try JSONDecoder().decode(BackupFile.self, from: file)
        json.kdf.iterations = 2   // still within limits, but authenticated as AAD
        let tampered = try JSONEncoder().encode(json)
        XCTAssertThrowsError(try BackupService.decrypt(tampered, password: "hunter2hunter2")) { e in
            XCTAssertEqual(e as? RestoreError, .wrongPasswordOrCorrupted)
        }
    }

    func testRejectsAbusiveParametersAndGarbage() throws {
        XCTAssertThrowsError(try BackupService.decrypt(Data("not json".utf8), password: "x")) {
            XCTAssertEqual($0 as? RestoreError, .invalidFile)
        }
        let file = try BackupService.encryptPayload(samplePayload(), password: "hunter2hunter2", config: fast)
        var json = try JSONDecoder().decode(BackupFile.self, from: file)
        json.kdf.memoryKiB = 4 * 1024 * 1024
        XCTAssertThrowsError(try BackupService.decrypt(try JSONEncoder().encode(json), password: "hunter2hunter2")) {
            XCTAssertEqual($0 as? RestoreError, .invalidFile)
        }
        json = try JSONDecoder().decode(BackupFile.self, from: file)
        json.version = 2
        XCTAssertThrowsError(try BackupService.decrypt(try JSONEncoder().encode(json), password: "hunter2hunter2")) {
            XCTAssertEqual($0 as? RestoreError, .unsupportedVersion(2))
        }
    }

    func testAssociatedDataFormatMatchesAndroid() {
        let f = BackupFile(format: "secure-authenticator-backup", version: 1,
                           kdf: KdfParams(name: "argon2id", memoryKiB: 65536, iterations: 3, parallelism: 1, salt: "c2FsdA=="),
                           cipher: CipherParams(name: "AES-256-GCM", nonce: "bm9uY2U="), payload: "ignored")
        XCTAssertEqual(String(decoding: BackupFormat.associatedData(f), as: UTF8.self),
                       "secure-authenticator-backup|1|argon2id|65536|3|1|c2FsdA==|AES-256-GCM|bm9uY2U=")
    }

    func testRepositoryBackupAndImport() throws {
        let source = try repo()
        try source.add(NewAccount(issuer: "GitHub", accountName: "alice", secret: Data("12345678901234567890".utf8)))
        try source.add(NewAccount(issuer: "Bank", accountName: "bob", secret: Data(repeating: 9, count: 20), type: .hotp, counter: 7))
        let file = try BackupService.createBackup(repository: source, password: "long enough pw", appVersion: "1.0.0", config: fast)
        XCTAssertThrowsError(try BackupService.createBackup(repository: source, password: "short", appVersion: "1.0.0", config: fast))

        let payload = try BackupService.decrypt(file, password: "long enough pw")
        let target = try repo()
        let summary = BackupService.importAccounts(payload.accounts, into: target)
        XCTAssertEqual(summary, ImportSummary(imported: 2, skipped: 0))
        XCTAssertEqual(target.accounts().map(\.issuer), ["GitHub", "Bank"])
        XCTAssertEqual(target.accounts().last?.counter, 7)

        // Importing the same file again flags exact duplicates.
        let preview = BackupService.preview(payload, repository: target)
        XCTAssertTrue(preview.allSatisfy { $0.duplicate?.reason == .sameSecret })
    }

    /// A backup written by the Android app (see CrossPlatformFixtureTest.kt) restores on iOS.
    func testRestoresAndroidBackup() throws {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "android-backup", withExtension: "sabackup"))
        let payload = try BackupService.decrypt(try Data(contentsOf: url), password: "correct horse battery")
        XCTAssertEqual(payload.appVersion, "1.0.0")
        XCTAssertEqual(payload.createdAt, 1_700_000_000_000)
        XCTAssertEqual(payload.accounts.count, 3)

        let github = payload.accounts[0]
        XCTAssertEqual(github.issuer, "GitHub")
        XCTAssertEqual(github.accountName, "alice@example.com")
        XCTAssertTrue(github.favorite)
        XCTAssertEqual(github.iconKey, "code")
        let key = try Base32.decode(github.secret)
        XCTAssertEqual(try Totp.generate(secret: key, at: Date(timeIntervalSince1970: 59)), "287082")

        let cafe = payload.accounts[1]
        XCTAssertEqual(cafe.issuer, "Café ☕")
        XCTAssertEqual(cafe.algorithm, "SHA256")
        XCTAssertEqual(cafe.digits, 8)
        XCTAssertEqual(cafe.period, 60)
        XCTAssertEqual(cafe.colorArgb, 0xFF18C99A)

        let hotp = payload.accounts[2]
        XCTAssertEqual(hotp.type, "HOTP")
        XCTAssertEqual(hotp.counter, 5)
        XCTAssertEqual(try Hotp.generate(secret: try Base32.decode(hotp.secret), counter: hotp.counter), "254676")

        XCTAssertThrowsError(try BackupService.decrypt(try Data(contentsOf: url), password: "wrong horse battery"))
    }
}
