import CryptoKit
import XCTest
@testable import SecureAuthenticator

final class PinManagerTests: XCTestCase {
    private var now = Date(timeIntervalSince1970: 1_000_000)
    private let pepperKey = SymmetricKey(size: .bits256)

    private func makeManager(_ store: KeyValueStore = InMemoryKeyValueStore()) -> PinManager {
        PinManager(store: store,
                   pepper: { [pepperKey] in Data(HMAC<SHA256>.authenticationCode(for: $0, using: pepperKey)) },
                   clock: { [unowned self] in self.now },
                   iterations: 1_000)
    }

    func testSetAndVerify() throws {
        let m = makeManager()
        XCTAssertFalse(m.isPinSet)
        XCTAssertEqual(m.verify("123456"), .notSet)
        try m.setPin("482915")
        XCTAssertTrue(m.isPinSet)
        XCTAssertEqual(m.verify("482915"), .success)
        XCTAssertEqual(m.verify("000000"), .invalid(attemptsBeforeLockout: 4))
    }

    func testVerifierIsNotThePin() throws {
        let store = InMemoryKeyValueStore()
        let m = makeManager(store)
        try m.setPin("482915")
        let stored = store.data("pin_hash")!
        XCTAssertEqual(stored.count, 32)
        XCTAssertNotEqual(stored, Data("482915".utf8))
    }

    func testExponentialLockout() throws {
        let m = makeManager()
        try m.setPin("482915")
        for left in stride(from: 4, through: 1, by: -1) {
            XCTAssertEqual(m.verify("111111"), .invalid(attemptsBeforeLockout: left))
        }
        XCTAssertEqual(m.verify("111111"), .lockedOut(remaining: 30))
        // Even the right PIN is refused while locked out.
        if case .lockedOut = m.verify("482915") {} else { XCTFail("expected lockout") }
        now = now.addingTimeInterval(31)
        XCTAssertEqual(m.verify("111111"), .lockedOut(remaining: 60))
        now = now.addingTimeInterval(61)
        XCTAssertEqual(m.verify("482915"), .success)
        XCTAssertEqual(m.verify("111111"), .invalid(attemptsBeforeLockout: 4))
    }

    func testLockoutDurations() {
        XCTAssertEqual(PinManager.lockoutDuration(failedAttempts: 5), 30)
        XCTAssertEqual(PinManager.lockoutDuration(failedAttempts: 6), 60)
        XCTAssertEqual(PinManager.lockoutDuration(failedAttempts: 30), 3600)
    }

    func testFormat() {
        XCTAssertTrue(PinManager.isValidFormat("012345"))
        XCTAssertFalse(PinManager.isValidFormat("12345"))
        XCTAssertFalse(PinManager.isValidFormat("12345a"))
    }

    func testClear() throws {
        let m = makeManager()
        try m.setPin("482915")
        m.clearPin()
        XCTAssertFalse(m.isPinSet)
    }

    func testPbkdf2KnownVector() throws {
        // RFC 7914 section 11: PBKDF2-HMAC-SHA256("passwd", "salt", 1, 64)
        let out = try PinManager.pbkdf2SHA256(password: Data("passwd".utf8), salt: Data("salt".utf8), iterations: 1, length: 64)
        XCTAssertEqual(out.map { String(format: "%02x", $0) }.joined(),
                       "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783")
    }
}

final class AppLockManagerTests: XCTestCase {
    private var now = Date(timeIntervalSince1970: 0)
    private var policy = LockPolicy(enabled: true, backgroundTimeout: 30, inactivityTimeout: 120)

    private func make() -> AppLockManager {
        AppLockManager(clock: { [unowned self] in self.now }, policy: { [unowned self] in self.policy })
    }

    func testStartsLockedWhenEnabled() {
        XCTAssertTrue(make().locked)
        policy.enabled = false
        XCTAssertFalse(make().locked)
    }

    func testBackgroundTimeout() {
        let m = make()
        m.unlock()
        m.onBackgrounded(); now += 10; m.onForegrounded()
        XCTAssertFalse(m.locked)
        m.onBackgrounded(); now += 31; m.onForegrounded()
        XCTAssertTrue(m.locked)
    }

    func testInactivity() {
        let m = make()
        m.unlock()
        now += 100; m.checkInactivity()
        XCTAssertFalse(m.locked)
        m.onUserInteraction()
        now += 119; m.checkInactivity()
        XCTAssertFalse(m.locked)
        now += 2; m.checkInactivity()
        XCTAssertTrue(m.locked)
    }

    func testExternalActivityGrace() {
        let m = make()
        m.unlock()
        m.expectExternalActivity()
        m.onBackgrounded(); now += 60; m.onForegrounded()
        XCTAssertFalse(m.locked)
    }

    func testNeverLockInBackground() {
        policy.backgroundTimeout = LockPolicy.never
        let m = make()
        m.unlock()
        m.onBackgrounded(); now += 10_000; m.onForegrounded()
        XCTAssertFalse(m.locked)
    }
}

final class StorageTests: XCTestCase {
    private func cipher() -> AesGcmSecretCipher {
        let key = SymmetricKey(size: .bits256)
        return AesGcmSecretCipher { key }
    }

    func testSecretCipherRoundTripAndTamper() throws {
        let c = cipher()
        let secret = Data("12345678901234567890".utf8)
        let blob = try c.encrypt(secret)
        XCTAssertEqual(blob.first, 1)
        XCTAssertEqual(blob.count, 1 + 12 + secret.count + 16)
        XCTAssertNil(blob.range(of: secret))
        XCTAssertEqual(try c.decrypt(blob), secret)
        var tampered = blob
        tampered[tampered.count - 1] ^= 0x01
        XCTAssertThrowsError(try c.decrypt(tampered))
        XCTAssertNotEqual(try c.encrypt(secret), blob, "nonce must be random")
    }

    func testRepositoryCrudAndPersistence() throws {
        let storage = InMemoryDatabaseStorage()
        let c = cipher()
        let repo = try AccountRepository(storage: storage, cipher: c)
        let secret = Data("12345678901234567890".utf8)
        let a = try repo.add(NewAccount(issuer: " GitHub ", accountName: "alice", secret: secret))
        let b = try repo.add(NewAccount(issuer: "Bank", accountName: "bob", secret: secret, type: .hotp, counter: 3))
        XCTAssertEqual(repo.accounts().map(\.issuer), ["GitHub", "Bank"])
        XCTAssertEqual(try repo.secret(a.id), secret)

        // The plaintext secret must not appear in what is written to disk.
        XCTAssertNil(storage.data!.range(of: secret))
        XCTAssertNil(storage.data!.range(of: Data(Base32.encode(secret).utf8)))

        XCTAssertEqual(try repo.consumeHotpCounter(b.id), 3)
        XCTAssertEqual(repo.account(b.id)?.counter, 4)

        try repo.move(b.id, up: true)
        XCTAssertEqual(repo.accounts().map(\.issuer), ["Bank", "GitHub"])

        var edited = repo.account(a.id)!
        edited.issuer = "GitHub Inc"
        edited.favorite = true
        try repo.update(edited)

        // Reload from storage.
        let reopened = try AccountRepository(storage: storage, cipher: c)
        XCTAssertEqual(reopened.accounts().count, 2)
        XCTAssertEqual(reopened.account(a.id)?.issuer, "GitHub Inc")
        XCTAssertEqual(reopened.account(a.id)?.favorite, true)
        XCTAssertEqual(reopened.account(b.id)?.counter, 4)

        try reopened.delete(a.id)
        XCTAssertEqual(reopened.accounts().count, 1)
    }

    func testRefusesNewerSchema() {
        let storage = InMemoryDatabaseStorage()
        storage.data = Data(#"{"schemaVersion": 99, "accounts": []}"#.utf8)
        XCTAssertThrowsError(try AccountRepository(storage: storage, cipher: cipher())) { e in
            XCTAssertEqual(e as? RepositoryError, .newerSchema(99))
        }
    }

    func testDuplicateDetection() throws {
        let repo = try AccountRepository(storage: InMemoryDatabaseStorage(), cipher: cipher())
        let secret = Data("12345678901234567890".utf8)
        try repo.add(NewAccount(issuer: "GitHub", accountName: "alice", secret: secret))
        XCTAssertEqual(DuplicateDetector.find(issuer: "Other", accountName: "x", secret: secret, in: repo)?.reason, .sameSecret)
        XCTAssertEqual(DuplicateDetector.find(issuer: "github", accountName: "ALICE", secret: Data(repeating: 7, count: 20), in: repo)?.reason, .sameLabel)
        XCTAssertNil(DuplicateDetector.find(issuer: "GitLab", accountName: "alice", secret: Data(repeating: 7, count: 20), in: repo))
    }
}

extension RepositoryError: Equatable {
    static func == (l: RepositoryError, r: RepositoryError) -> Bool {
        switch (l, r) {
        case (.notFound, .notFound), (.corruptDatabase, .corruptDatabase): return true
        case let (.newerSchema(a), .newerSchema(b)): return a == b
        default: return false
        }
    }
}
