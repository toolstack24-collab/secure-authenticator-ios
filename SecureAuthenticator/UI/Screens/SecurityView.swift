import SwiftUI

struct SecurityView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var settings: SettingsStore
    @Environment(\.colors) private var c
    @State private var pinSheet: PinSheet?
    @State private var confirmRemove = false
    @State private var verifyForRemoval = false

    enum PinSheet: Identifiable {
        case create, change
        var id: Int { self == .create ? 0 : 1 }
    }

    private let backgroundOptions: [(Int, String)] = [(0, "Immediately"), (30, "After 30 seconds"), (60, "After 1 minute"), (300, "After 5 minutes"), (-1, "Never")]
    private let inactivityOptions: [(Int, String)] = [(60, "1 minute"), (120, "2 minutes"), (300, "5 minutes"), (600, "10 minutes"), (0, "Never")]

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                Text("Security").font(AppFont.title(30)).foregroundColor(c.textPrimary)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.top, 8)
                scoreCard

                SectionTitle(text: "App lock")
                VStack(spacing: 6) {
                    if model.pinEnabled {
                        Button { pinSheet = .change } label: {
                            SettingsRow(icon: "lock.rotation", title: "Change PIN", subtitle: "6-digit PIN protects the app")
                        }
                        Divider().overlay(c.divider)
                        biometricRow
                        Divider().overlay(c.divider)
                        Button { verifyForRemoval = true } label: {
                            SettingsRow(icon: "lock.open.fill", tint: c.error, title: "Turn off PIN", subtitle: "Anyone with your phone could see your codes")
                        }
                    } else {
                        Button { pinSheet = .create } label: {
                            SettingsRow(icon: "lock.fill", title: "Set up a PIN", subtitle: "Require a PIN or \(model.biometrics.kindName) to open the app")
                        }
                    }
                }
                .secureCard(padding: 14)

                SectionTitle(text: "Automatic lock")
                VStack(spacing: 10) {
                    pickerRow("Lock after leaving the app", options: backgroundOptions,
                              selection: Binding(get: { settings.settings.lockOnBackgroundSeconds },
                                                 set: { v in settings.update { $0.lockOnBackgroundSeconds = v } }))
                    Divider().overlay(c.divider)
                    pickerRow("Lock after inactivity", options: inactivityOptions,
                              selection: Binding(get: { settings.settings.inactivityLockSeconds },
                                                 set: { v in settings.update { $0.inactivityLockSeconds = v } }))
                    if !model.pinEnabled {
                        Text("Automatic lock takes effect once a PIN is set.").font(.footnote).foregroundColor(c.warning)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .secureCard(padding: 16)

                SectionTitle(text: "Privacy")
                VStack(spacing: 6) {
                    toggleRow("eye.slash.fill", "Hide codes until tapped", "Codes show as dots until you reveal them",
                              Binding(get: { settings.settings.hideCodes }, set: { v in settings.update { $0.hideCodes = v } }))
                    Divider().overlay(c.divider)
                    toggleRow("rectangle.on.rectangle.slash", "Hide in app switcher", "Covers your codes when you leave the app",
                              Binding(get: { settings.settings.privacyBlur }, set: { v in settings.update { $0.privacyBlur = v } }))
                }
                .secureCard(padding: 14)

                Text("iOS does not let apps block screenshots or screen recording. Avoid recording your screen while codes are visible.")
                    .font(.footnote).foregroundColor(c.textSecondary).padding(.horizontal, 4)
                Color.clear.frame(height: 100)
            }
            .padding(.horizontal, 20)
        }
        .screenBackground()
        .toolbar(.hidden, for: .navigationBar)
        .sheet(item: $pinSheet) { s in
            PinSetupView(requireCurrent: s == .change).environmentObject(model).themedSheet()
        }
        .sheet(isPresented: $verifyForRemoval) {
            PinVerifyView(title: "Confirm to turn off PIN") {
                verifyForRemoval = false
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { confirmRemove = true }
            }
            .environmentObject(model).themedSheet()
        }
        .alert("Turn off PIN?", isPresented: $confirmRemove) {
            Button("Turn off", role: .destructive) { model.removePin(); model.showToast("PIN turned off") }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Your codes will be visible to anyone who can open this app.")
        }
    }

    private var scoreCard: some View {
        let s = model.securityScore
        return HStack(spacing: 18) {
            ZStack {
                Circle().stroke(c.textSecondary.opacity(0.18), lineWidth: 8)
                Circle().trim(from: 0, to: s.score)
                    .stroke(AngularGradient(colors: [c.cyan, c.accent, c.violet, c.cyan], center: .center),
                            style: StrokeStyle(lineWidth: 8, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                Text("\(Int(s.score * 100))%").font(.system(size: 20, weight: .bold, design: .rounded)).foregroundColor(c.textPrimary)
            }
            .frame(width: 84, height: 84)
            VStack(alignment: .leading, spacing: 6) {
                Text(s.score >= 0.9 ? "Excellent protection" : s.score >= 0.6 ? "Good protection" : "Needs attention")
                    .font(.system(size: 17, weight: .bold)).foregroundColor(c.textPrimary)
                if s.tips.isEmpty {
                    Text("Everything recommended is turned on.").font(.system(size: 13)).foregroundColor(c.textSecondary)
                } else {
                    ForEach(s.tips.prefix(3), id: \.self) { tip in
                        Label(tip, systemImage: "arrow.up.right.circle").font(.system(size: 13)).foregroundColor(c.textSecondary)
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .secureCard()
    }

    @ViewBuilder
    private var biometricRow: some View {
        switch model.biometrics.availability {
        case let .available(kind):
            toggleRow(kind == "Face ID" ? "faceid" : "touchid", "Unlock with \(kind)", "Your PIN is still needed after biometrics change",
                      Binding(get: { model.biometricsEnabled }, set: { v in Task { await model.setBiometrics(v) } }))
        case .notEnrolled:
            SettingsRow(icon: "faceid", tint: c.textSecondary, title: "Biometrics not set up", subtitle: "Add Face ID or Touch ID in iOS Settings first", chevron: false)
        case .noPasscode:
            SettingsRow(icon: "faceid", tint: c.textSecondary, title: "No device passcode", subtitle: "Set an iPhone passcode to use biometrics", chevron: false)
        case .unavailable:
            SettingsRow(icon: "faceid", tint: c.textSecondary, title: "Biometrics unavailable", subtitle: "This device doesn't support Face ID or Touch ID", chevron: false)
        }
    }

    private func toggleRow(_ icon: String, _ title: String, _ subtitle: String, _ binding: Binding<Bool>) -> some View {
        SettingsRow(icon: icon, title: title, subtitle: subtitle) {
            Toggle("", isOn: binding).labelsHidden().tint(c.accent)
        }
    }

    private func pickerRow(_ title: String, options: [(Int, String)], selection: Binding<Int>) -> some View {
        HStack {
            Text(title).font(.system(size: 15, weight: .semibold)).foregroundColor(c.textPrimary)
            Spacer()
            Picker(title, selection: selection) {
                ForEach(options.indices, id: \.self) { i in Text(options[i].1).tag(options[i].0) }
            }
            .pickerStyle(.menu)
            .tint(c.accent)
        }
    }
}

/// Verifies the current PIN, then calls `onSuccess`.
struct PinVerifyView: View {
    let title: String
    let onSuccess: () -> Void
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss
    @State private var entered = ""
    @State private var error: String?
    @State private var shake: CGFloat = 0

    var body: some View {
        VStack(spacing: 22) {
            HStack { Button("Cancel") { dismiss() }.foregroundColor(c.textSecondary); Spacer() }
            Spacer(minLength: 0)
            IconBadge(systemImage: "lock.fill", tint: c.accent, size: 64)
            Text(title).font(AppFont.title(24)).foregroundColor(c.textPrimary).multilineTextAlignment(.center)
            PinDots(count: entered.count, error: error != nil).modifier(ShakeEffect(animatableData: shake))
            Text(error ?? " ").font(.system(size: 14, weight: .medium)).foregroundColor(c.error).frame(minHeight: 20)
            Spacer(minLength: 0)
            PinPad(onDigit: { d in
                guard entered.count < PinManager.pinLength else { return }
                error = nil
                entered.append(d)
                if entered.count == PinManager.pinLength { check() }
            }, onDelete: { if !entered.isEmpty { entered.removeLast() } })
            Spacer(minLength: 10)
        }
        .padding(24)
        .screenBackground()
    }

    private func check() {
        switch model.pin.verify(entered) {
        case .success, .notSet:
            onSuccess()
        case let .invalid(left):
            fail("Wrong PIN. \(left) attempt\(left == 1 ? "" : "s") left.")
        case let .lockedOut(t):
            fail("Too many attempts. Try again in \(LockView.format(t)).")
        }
    }

    private func fail(_ text: String) {
        error = text
        Haptics.error(enabled: model.settings.current.haptics)
        withAnimation(.default) { shake += 1 }
        entered = ""
    }
}
