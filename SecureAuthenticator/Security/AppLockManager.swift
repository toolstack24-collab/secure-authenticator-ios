import Foundation

struct LockPolicy {
    static let never: TimeInterval = -1
    var enabled: Bool
    /// Lock when the app was in the background at least this long. 0 = immediately, `never` = never.
    var backgroundTimeout: TimeInterval
    /// Lock after this much foreground inactivity. 0 = disabled.
    var inactivityTimeout: TimeInterval
}

/// Pure state machine for automatic app locking (ported from the Android app). Scene phase
/// changes and touches are fed in by the UI layer.
final class AppLockManager: ObservableObject {
    @Published private(set) var locked: Bool

    private let clock: () -> Date
    private let policy: () -> LockPolicy
    private var backgroundedAt: Date?
    private var lastInteraction: Date
    private var externalActivityUntil: Date = .distantPast

    init(clock: @escaping () -> Date = Date.init, policy: @escaping () -> LockPolicy) {
        self.clock = clock
        self.policy = policy
        self.locked = policy().enabled
        self.lastInteraction = clock()
    }

    func onBackgrounded() {
        if backgroundedAt == nil { backgroundedAt = clock() }
    }

    func onForegrounded() {
        let now = clock()
        let since = backgroundedAt
        backgroundedAt = nil
        lastInteraction = now
        let p = policy()
        guard p.enabled, let since else { return }
        if now < externalActivityUntil {
            // We opened a system sheet (file picker, share sheet) ourselves; don't lock for that.
            externalActivityUntil = .distantPast
            return
        }
        if p.backgroundTimeout == LockPolicy.never { return }
        if now.timeIntervalSince(since) >= p.backgroundTimeout { locked = true }
    }

    func onUserInteraction() { lastInteraction = clock() }

    /// Call periodically while in the foreground.
    func checkInactivity() {
        let p = policy()
        guard p.enabled, p.inactivityTimeout > 0, !locked, backgroundedAt == nil else { return }
        if clock().timeIntervalSince(lastInteraction) >= p.inactivityTimeout { locked = true }
    }

    func expectExternalActivity(grace: TimeInterval = 5 * 60) {
        externalActivityUntil = clock().addingTimeInterval(grace)
    }

    func lockNow() { if policy().enabled { locked = true } }

    func unlock() {
        lastInteraction = clock()
        locked = false
    }

    func onLockDisabled() { locked = false }
}
