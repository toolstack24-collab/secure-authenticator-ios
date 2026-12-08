import Foundation
import SwiftUI

enum AccountFilter: String, CaseIterable, Identifiable {
    case all = "All", favorites = "Favorites", totp = "Time-based", hotp = "Counter-based"
    var id: String { rawValue }
}

/// Central app state (MVVM: views observe this; persistence and crypto live in the services).
@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var accounts: [Account] = []
    @Published private(set) var hotpCodes: [UUID: String] = [:]
    @Published private(set) var revealed: Set<UUID> = []
    @Published var toast: ToastMessage?
    @Published private(set) var startupError: String?
    @Published private(set) var pinEnabled: Bool
    @Published private(set) var biometricsEnabled: Bool

    let settings: SettingsStore
    let pin: PinManager
    let biometrics: BiometricManager
    let lock: AppLockManager
    private(set) var repository: AccountRepository?
    let appVersion: String

    /// Decrypted secrets cached in memory only while unlocked; wiped on lock.
    private var secretCache: [UUID: Data] = [:]
    private var totpCache: [UUID: (step: Int64, code: String)] = [:]
    private var toastTask: Task<Void, Never>?

    init(settings: SettingsStore, pin: PinManager, biometrics: BiometricManager,
         repositoryFactory: () throws -> AccountRepository, appVersion: String) {
        self.settings = settings
        self.pin = pin
        self.biometrics = biometrics
        self.appVersion = appVersion
        let pinSet = pin.isPinSet
        pinEnabled = pinSet
        biometricsEnabled = pinSet && biometrics.isEnabled
        lock = AppLockManager(policy: { [settings, pin] in settings.lockPolicy(pinEnabled: pin.isPinSet) })
        do {
            repository = try repositoryFactory()
        } catch {
            startupError = error.localizedDescription
        }
        reload()
    }

    /// Production wiring.
    static func live() -> AppModel {
        let defaults = UserDefaults.standard
        // iOS keeps Keychain items after the app is deleted. On the first launch of a fresh
        // install, remove leftovers so an old PIN or key can't lock out the new install.
        if !defaults.bool(forKey: "install_marker") {
            Keychain.deleteAll()
            defaults.set(true, forKey: "install_marker")
        }
        let kv = KeychainKeyValueStore(prefix: "kv.")
        let version = (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0"
        return AppModel(
            settings: SettingsStore(defaults: defaults),
            pin: PinManager(store: kv, pepper: PinManager.keychainPepper),
            biometrics: BiometricManager(store: kv),
            repositoryFactory: {
                try AccountRepository(storage: try FileDatabaseStorage.defaultLocation(), cipher: AesGcmSecretCipher.keychainBacked())
            },
            appVersion: version)
    }

    // MARK: Accounts

    func reload() {
        accounts = repository?.accounts() ?? []
    }

    func sortedFiltered(query: String, filter: AccountFilter) -> [Account] {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        var list = accounts.filter { a in
            switch filter {
            case .all: return true
            case .favorites: return a.favorite
            case .totp: return a.type == .totp
            case .hotp: return a.type == .hotp
            }
        }
        if !q.isEmpty {
            list = list.filter { $0.issuer.lowercased().contains(q) || $0.accountName.lowercased().contains(q) }
        }
        switch settings.current.sortMode {
        case .manual: list.sort { $0.sortOrder < $1.sortOrder }
        case .alphabetical: list.sort { $0.displayTitle.localizedCaseInsensitiveCompare($1.displayTitle) == .orderedAscending }
        case .recent: list.sort { $0.createdAt > $1.createdAt }
        }
        // Favorites always stay at the top (stable).
        return list.filter(\.favorite) + list.filter { !$0.favorite }
    }

    func duplicate(issuer: String, accountName: String, secret: Data) -> DuplicateMatch? {
        guard let repository else { return nil }
        return DuplicateDetector.find(issuer: issuer, accountName: accountName, secret: secret, in: repository)
    }

    @discardableResult
    func addAccount(_ new: NewAccount) -> Bool {
        guard let repository else { return false }
        do {
            try repository.add(new)
            reload()
            showToast("Account added")
            Haptics.success(enabled: settings.current.haptics)
            return true
        } catch {
            showToast(error.localizedDescription, isError: true)
            return false
        }
    }

    func update(_ account: Account) {
        perform { try $0.update(account) }
    }

    func toggleFavorite(_ account: Account) {
        perform { try $0.setFavorite(account.id, !account.favorite) }
    }

    func move(_ account: Account, up: Bool) {
        perform { try $0.move(account.id, up: up) }
    }

    func delete(_ account: Account) {
        perform { try $0.delete(account.id) }
        evict(account.id)
        showToast("Account deleted", systemImage: "trash.fill")
    }

    private func perform(_ op: (AccountRepository) throws -> Void) {
        guard let repository else { return }
        do {
            try op(repository)
        } catch {
            showToast(error.localizedDescription, isError: true)
        }
        reload()
    }

    // MARK: Codes

    private func secret(_ id: UUID) throws -> Data {
        if let s = secretCache[id] { return s }
        guard let repository else { throw RepositoryError.notFound }
        let s = try repository.secret(id)
        secretCache[id] = s
        return s
    }

    /// TOTP code valid at `date`, or nil when the secret can't be decrypted.
    func totp(_ account: Account, at date: Date) -> String? {
        let step = Totp.timeStep(at: date, period: account.period)
        if let cached = totpCache[account.id], cached.step == step { return cached.code }
        guard let s = try? secret(account.id),
              let code = try? Hotp.generate(secret: s, counter: step, digits: account.digits, algorithm: account.algorithm) else { return nil }
        totpCache[account.id] = (step, code)
        return code
    }

    /// Persists counter + 1 first, then shows the code for the consumed counter.
    func generateHotp(_ account: Account) {
        guard let repository else { return }
        do {
            let counter = try repository.consumeHotpCounter(account.id)
            let code = try Hotp.generate(secret: try secret(account.id), counter: counter, digits: account.digits, algorithm: account.algorithm)
            hotpCodes[account.id] = code
            revealed.insert(account.id)
            Haptics.tap(enabled: settings.current.haptics)
        } catch {
            showToast("Could not generate a code", isError: true)
        }
        reload()
    }

    func isMasked(_ account: Account) -> Bool {
        settings.current.hideCodes && !revealed.contains(account.id)
    }

    func reveal(_ account: Account) {
        revealed.insert(account.id)
    }

    func currentCode(_ account: Account) -> String? {
        account.type == .totp ? totp(account, at: Date()) : hotpCodes[account.id]
    }

    func copyCode(_ account: Account) {
        guard let code = currentCode(account) else {
            if account.type == .hotp {
                generateHotp(account)
                if hotpCodes[account.id] != nil { copyCode(account) }
            }
            return
        }
        let s = settings.current
        Clipboard.copyCode(code, clearAfterSeconds: s.clipboardClearSeconds)
        Haptics.success(enabled: s.haptics)
        if s.expiryNotifications && account.type == .totp {
            ExpiryNotifier.schedule(accountTitle: account.displayTitle, expiresAt: Totp.expiresAt(Date(), period: account.period))
        }
        let suffix = s.clipboardClearSeconds > 0 ? " · clears in \(s.clipboardClearSeconds)s" : ""
        showToast("Code copied\(suffix)", systemImage: "doc.on.doc.fill")
    }

    private func evict(_ id: UUID) {
        secretCache[id]?.wipe()
        secretCache[id] = nil
        totpCache[id] = nil
        hotpCodes[id] = nil
    }

    private func clearSensitiveState() {
        for key in secretCache.keys { secretCache[key]?.wipe() }
        secretCache.removeAll()
        totpCache.removeAll()
        hotpCodes.removeAll()
        revealed.removeAll()
    }

    // MARK: Lock

    func handleScenePhase(_ phase: ScenePhase) {
        switch phase {
        case .background:
            lock.onBackgrounded()
            revealed.removeAll()
        case .active:
            lock.onForegrounded()
            if lock.locked { clearSensitiveState() }
        default:
            break
        }
    }

    func tick() {
        lock.checkInactivity()
        if lock.locked && !secretCache.isEmpty { clearSensitiveState() }
    }

    func lockNow() {
        lock.lockNow()
        clearSensitiveState()
    }

    func unlockWithPin(_ entered: String) -> PinResult {
        let r = pin.verify(entered)
        if r == .success { lock.unlock() }
        return r
    }

    func unlockWithBiometrics() async -> BiometricManager.UnlockResult {
        let r = await biometrics.unlock(reason: "Unlock your authenticator codes")
        switch r {
        case .success:
            lock.unlock()
        case .invalidated:
            biometrics.disable()
            biometricsEnabled = false
        default:
            break
        }
        return r
    }

    func setPin(_ newPin: String) throws {
        try pin.setPin(newPin)
        pinEnabled = true
        lock.unlock()
    }

    func removePin() {
        pin.clearPin()
        biometrics.disable()
        pinEnabled = false
        biometricsEnabled = false
        lock.onLockDisabled()
    }

    func setBiometrics(_ enabled: Bool) async {
        if enabled {
            do {
                try await biometrics.enable(reason: "Confirm to enable \(biometrics.kindName) unlock")
                biometricsEnabled = true
                showToast("\(biometrics.kindName) enabled")
            } catch {
                biometricsEnabled = false
                showToast("\(biometrics.kindName) was not enabled", isError: true)
            }
        } else {
            biometrics.disable()
            biometricsEnabled = false
        }
    }

    /// Security score shown on the Security screen (same weighting as Android).
    var securityScore: (score: Double, tips: [String]) {
        var score = 0.25
        var tips: [String] = []
        if pinEnabled { score += 0.30 } else { tips.append("Set an app PIN") }
        if biometricsEnabled { score += 0.15 } else if pinEnabled { tips.append("Turn on \(biometrics.kindName)") }
        if settings.current.lastBackupAt != nil { score += 0.15 } else { tips.append("Create an encrypted backup") }
        if (1...60).contains(settings.current.clipboardClearSeconds) { score += 0.10 } else { tips.append("Clear copied codes within a minute") }
        if settings.current.privacyBlur { score += 0.05 } else { tips.append("Hide codes in the app switcher") }
        return (min(score, 1), tips)
    }

    // MARK: Backup

    func createBackup(password: String) async throws -> Data {
        guard let repository else { throw RepositoryError.notFound }
        let version = appVersion
        let data = try await Task.detached(priority: .userInitiated) {
            try BackupService.createBackup(repository: repository, password: password, appVersion: version)
        }.value
        return data
    }

    func markBackupDone() {
        settings.update { $0.lastBackupAt = Date() }
        objectWillChange.send()
    }

    func decryptBackup(_ data: Data, password: String) async throws -> BackupPayload {
        try await Task.detached(priority: .userInitiated) {
            try BackupService.decrypt(data, password: password)
        }.value
    }

    func preview(_ payload: BackupPayload) -> [RestorePreviewItem] {
        guard let repository else { return [] }
        return BackupService.preview(payload, repository: repository)
    }

    func importAccounts(_ list: [BackupAccount]) -> ImportSummary {
        guard let repository else { return ImportSummary(imported: 0, skipped: list.count) }
        let summary = BackupService.importAccounts(list, into: repository)
        reload()
        return summary
    }

    // MARK: Reset

    /// Deletes every account, key, PIN and preference on this device.
    func eraseAllData() {
        clearSensitiveState()
        try? repository?.deleteAll()
        pin.clearPin()
        biometrics.disable()
        Keychain.deleteAll()
        settings.reset()
        UserDefaults.standard.set(true, forKey: "install_marker")
        pinEnabled = false
        biometricsEnabled = false
        lock.onLockDisabled()
        reload()
        objectWillChange.send()
    }

    // MARK: Toast

    func showToast(_ text: String, systemImage: String = "checkmark.circle.fill", isError: Bool = false) {
        toastTask?.cancel()
        withAnimation(.spring()) {
            toast = ToastMessage(text: text, systemImage: isError ? "exclamationmark.triangle.fill" : systemImage, isError: isError)
        }
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut) { self?.toast = nil }
        }
    }
}
