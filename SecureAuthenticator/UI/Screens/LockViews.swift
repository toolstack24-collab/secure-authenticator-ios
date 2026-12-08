import SwiftUI

/// Shown whenever the app is locked. PIN pad plus optional Face ID / Touch ID.
struct LockView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @State private var entered = ""
    @State private var message: String?
    @State private var error = false
    @State private var lockoutRemaining: TimeInterval = 0
    @State private var shake: CGFloat = 0
    @State private var triedBiometrics = false

    private let timer = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack(spacing: 24) {
            Spacer(minLength: 20)
            BrandLogo(size: 54).shadow(color: c.accent.opacity(0.5), radius: 24)
            Text("Enter your PIN").font(AppFont.title(26)).foregroundColor(c.textPrimary)
            PinDots(count: entered.count, error: error)
                .modifier(ShakeEffect(animatableData: shake))
            Text(statusText)
                .font(.system(size: 14, weight: .medium))
                .foregroundColor(error || lockoutRemaining > 0 ? c.error : c.textSecondary)
                .frame(minHeight: 20)
            Spacer(minLength: 10)
            PinPad(
                biometricSymbol: model.biometricsEnabled ? biometricSymbol : nil,
                enabled: lockoutRemaining <= 0,
                onDigit: append,
                onDelete: { if !entered.isEmpty { entered.removeLast() } },
                onBiometric: model.biometricsEnabled ? { Task { await tryBiometrics() } } : nil)
            Spacer(minLength: 20)
        }
        .padding(.horizontal, 24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .screenBackground()
        .onAppear {
            lockoutRemaining = model.pin.lockoutRemaining()
            if model.biometricsEnabled && !triedBiometrics && lockoutRemaining <= 0 {
                triedBiometrics = true
                Task { await tryBiometrics() }
            }
        }
        .onReceive(timer) { _ in
            lockoutRemaining = model.pin.lockoutRemaining()
        }
    }

    private var biometricSymbol: String {
        model.biometrics.kindName == "Touch ID" ? "touchid" : "faceid"
    }

    private var statusText: String {
        if lockoutRemaining > 0 { return "Too many attempts. Try again in \(Self.format(lockoutRemaining))" }
        return message ?? "Your codes are locked"
    }

    static func format(_ t: TimeInterval) -> String {
        let s = Int(t.rounded(.up))
        return s >= 60 ? String(format: "%d:%02d", s / 60, s % 60) : "\(s)s"
    }

    private func append(_ d: Character) {
        guard entered.count < PinManager.pinLength else { return }
        error = false
        entered.append(d)
        Haptics.tap(enabled: model.settings.current.haptics)
        if entered.count == PinManager.pinLength { submit() }
    }

    private func submit() {
        let pin = entered
        switch model.unlockWithPin(pin) {
        case .success:
            entered = ""
        case let .invalid(left):
            fail("Wrong PIN. \(left) attempt\(left == 1 ? "" : "s") left before a timeout.")
        case let .lockedOut(remaining):
            lockoutRemaining = remaining
            fail(nil)
        case .notSet:
            model.lock.unlock()
        }
    }

    private func fail(_ text: String?) {
        message = text
        error = true
        Haptics.error(enabled: model.settings.current.haptics)
        withAnimation(.default) { shake += 1 }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { entered = "" }
    }

    private func tryBiometrics() async {
        switch await model.unlockWithBiometrics() {
        case .success, .cancelled:
            break
        case .invalidated:
            message = "Biometrics changed on this device. Enter your PIN, then turn \(model.biometrics.kindName) on again."
        case let .failed(reason):
            message = reason
        }
    }
}

struct ShakeEffect: GeometryEffect {
    var animatableData: CGFloat
    func effectValue(size: CGSize) -> ProjectionTransform {
        ProjectionTransform(CGAffineTransform(translationX: 10 * sin(animatableData * .pi * 4), y: 0))
    }
}

/// Create (and confirm) a 6-digit PIN. With `requireCurrent`, the existing PIN is checked first.
struct PinSetupView: View {
    let requireCurrent: Bool
    var onDone: () -> Void = {}
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss

    private enum Step { case current, create, confirm }
    @State private var step: Step
    @State private var entered = ""
    @State private var first = ""
    @State private var error: String?
    @State private var shake: CGFloat = 0

    init(requireCurrent: Bool, onDone: @escaping () -> Void = {}) {
        self.requireCurrent = requireCurrent
        self.onDone = onDone
        _step = State(initialValue: requireCurrent ? .current : .create)
    }

    var body: some View {
        VStack(spacing: 22) {
            HStack {
                Button("Cancel") { dismiss() }.foregroundColor(c.textSecondary)
                Spacer()
            }
            Spacer(minLength: 0)
            IconBadge(systemImage: "lock.fill", tint: c.accent, size: 64)
            Text(title).font(AppFont.title(24)).foregroundColor(c.textPrimary)
            Text(subtitle).font(.system(size: 15)).foregroundColor(c.textSecondary).multilineTextAlignment(.center)
            PinDots(count: entered.count, error: error != nil).modifier(ShakeEffect(animatableData: shake))
            Text(error ?? " ").font(.system(size: 14, weight: .medium)).foregroundColor(c.error).frame(minHeight: 20)
            Spacer(minLength: 0)
            PinPad(onDigit: append, onDelete: { if !entered.isEmpty { entered.removeLast() } })
            Spacer(minLength: 10)
        }
        .padding(24)
        .screenBackground()
    }

    private var title: String {
        switch step {
        case .current: return "Enter current PIN"
        case .create: return "Create a PIN"
        case .confirm: return "Confirm your PIN"
        }
    }

    private var subtitle: String {
        switch step {
        case .current: return "Confirm it's you before changing your PIN."
        case .create: return "Choose 6 digits. You'll need them to open the app."
        case .confirm: return "Enter the same 6 digits again."
        }
    }

    private func append(_ d: Character) {
        guard entered.count < PinManager.pinLength else { return }
        error = nil
        entered.append(d)
        Haptics.tap(enabled: model.settings.current.haptics)
        guard entered.count == PinManager.pinLength else { return }
        let value = entered
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) { advance(value) }
    }

    private func advance(_ value: String) {
        switch step {
        case .current:
            switch model.pin.verify(value) {
            case .success, .notSet:
                step = .create
                entered = ""
            case let .invalid(left):
                fail("Wrong PIN. \(left) attempt\(left == 1 ? "" : "s") left.")
            case let .lockedOut(t):
                fail("Too many attempts. Try again in \(LockView.format(t)).")
            }
        case .create:
            if Set(value).count == 1 || "0123456789".contains(value) || "9876543210".contains(value) {
                fail("That PIN is too easy to guess. Pick another one.")
                return
            }
            first = value
            entered = ""
            step = .confirm
        case .confirm:
            guard value == first else {
                first = ""
                step = .create
                fail("PINs didn't match. Start again.")
                return
            }
            do {
                try model.setPin(value)
                Haptics.success(enabled: model.settings.current.haptics)
                model.showToast("PIN saved")
                onDone()
                dismiss()
            } catch {
                fail("Could not save the PIN.")
            }
        }
    }

    private func fail(_ text: String) {
        error = text
        Haptics.error(enabled: model.settings.current.haptics)
        withAnimation(.default) { shake += 1 }
        entered = ""
    }
}

extension View {
    /// Sheets get their own environment; re-apply the theme inside them.
    func themedSheet() -> some View { ThemedContainer { self } }
}
