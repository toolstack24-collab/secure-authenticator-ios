import Foundation
import UIKit
import UniformTypeIdentifiers
import UserNotifications

/// Copies codes with `localOnly` (never sent to other devices via Universal Clipboard) and an
/// expiration date, so iOS removes the code from the pasteboard by itself even if the app is
/// suspended or killed before its own timer fires.
enum Clipboard {
    static func copyCode(_ code: String, clearAfterSeconds: Int) {
        var options: [UIPasteboard.OptionsKey: Any] = [.localOnly: true]
        if clearAfterSeconds > 0 {
            options[.expirationDate] = Date().addingTimeInterval(TimeInterval(clearAfterSeconds))
        }
        UIPasteboard.general.setItems([[UTType.utf8PlainText.identifier: code]], options: options)
    }
}

enum Haptics {
    static func success(enabled: Bool) {
        guard enabled else { return }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }

    static func tap(enabled: Bool) {
        guard enabled else { return }
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }

    static func error(enabled: Bool) {
        guard enabled else { return }
        UINotificationFeedbackGenerator().notificationOccurred(.error)
    }
}

/// Optional: after you copy a time-based code, a local notification tells you when that code
/// has expired. The notification never contains the code. Nothing is sent over the network.
enum ExpiryNotifier {
    private static let id = "otp-expiry"

    static func requestPermission() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
    }

    static func schedule(accountTitle: String, expiresAt: Date) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [id])
        let content = UNMutableNotificationContent()
        content.title = "Copied code expired"
        content.body = "The code you copied for \(accountTitle) is no longer valid. Open the app for a fresh one."
        content.sound = .default
        let interval = max(1, expiresAt.timeIntervalSinceNow)
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
        center.add(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
    }

    static func cancel() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [id])
    }
}
