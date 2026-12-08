import Foundation
import SwiftUI

enum ThemeMode: String, CaseIterable, Identifiable {
    case dark = "DARK", light = "LIGHT", system = "SYSTEM"
    var id: String { rawValue }
    var label: String {
        switch self {
        case .dark: return "Dark"
        case .light: return "Light"
        case .system: return "System"
        }
    }
    var colorScheme: ColorScheme? {
        switch self {
        case .dark: return .dark
        case .light: return .light
        case .system: return nil
        }
    }
}

struct AppSettings: Equatable {
    var themeMode: ThemeMode = .dark
    var haptics = true
    var clipboardClearSeconds = 30
    var expiryNotifications = false
    var hideCodes = false
    var privacyBlur = true
    var lockOnBackgroundSeconds = 0
    var inactivityLockSeconds = 120
    var sortMode: SortMode = .manual
    var onboardingDone = false
    var lastBackupAt: Date?
}

/// Non-secret preferences in UserDefaults.
final class SettingsStore: ObservableObject {
    @Published private(set) var settings: AppSettings
    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        var s = AppSettings()
        func int(_ k: String, _ d: Int) -> Int { defaults.object(forKey: k) as? Int ?? d }
        func bool(_ k: String, _ d: Bool) -> Bool { defaults.object(forKey: k) as? Bool ?? d }
        s.themeMode = ThemeMode(rawValue: defaults.string(forKey: "theme") ?? "") ?? .dark
        s.haptics = bool("haptics", true)
        s.clipboardClearSeconds = int("clipboard_clear", 30)
        s.expiryNotifications = bool("expiry_notifications", false)
        s.hideCodes = bool("hide_codes", false)
        s.privacyBlur = bool("privacy_blur", true)
        s.lockOnBackgroundSeconds = int("lock_background", 0)
        s.inactivityLockSeconds = int("lock_inactivity", 120)
        s.sortMode = SortMode(rawValue: defaults.string(forKey: "sort_mode") ?? "") ?? .manual
        s.onboardingDone = bool("onboarding_done", false)
        let last = defaults.double(forKey: "last_backup_at")
        s.lastBackupAt = last > 0 ? Date(timeIntervalSince1970: last) : nil
        settings = s
    }

    var current: AppSettings { settings }

    func update(_ change: (inout AppSettings) -> Void) {
        var s = settings
        change(&s)
        defaults.set(s.themeMode.rawValue, forKey: "theme")
        defaults.set(s.haptics, forKey: "haptics")
        defaults.set(s.clipboardClearSeconds, forKey: "clipboard_clear")
        defaults.set(s.expiryNotifications, forKey: "expiry_notifications")
        defaults.set(s.hideCodes, forKey: "hide_codes")
        defaults.set(s.privacyBlur, forKey: "privacy_blur")
        defaults.set(s.lockOnBackgroundSeconds, forKey: "lock_background")
        defaults.set(s.inactivityLockSeconds, forKey: "lock_inactivity")
        defaults.set(s.sortMode.rawValue, forKey: "sort_mode")
        defaults.set(s.onboardingDone, forKey: "onboarding_done")
        defaults.set(s.lastBackupAt?.timeIntervalSince1970 ?? 0, forKey: "last_backup_at")
        settings = s
    }

    func lockPolicy(pinEnabled: Bool) -> LockPolicy {
        let s = settings
        return LockPolicy(enabled: pinEnabled,
                          backgroundTimeout: s.lockOnBackgroundSeconds < 0 ? LockPolicy.never : TimeInterval(s.lockOnBackgroundSeconds),
                          inactivityTimeout: TimeInterval(max(0, s.inactivityLockSeconds)))
    }

    func reset() {
        if let id = Bundle.main.bundleIdentifier { defaults.removePersistentDomain(forName: id) }
        settings = AppSettings()
    }
}
