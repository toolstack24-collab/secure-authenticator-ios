import SwiftUI

struct OnboardingView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var settings: SettingsStore
    @Environment(\.colors) private var c
    @State private var page = 0
    @State private var showPinSetup = false

    private let pages: [(icon: String, title: String, text: String)] = [
        ("lock.shield.fill", "Two-factor codes, done right",
         "Generate time-based and counter-based one-time codes for any service that supports authenticator apps."),
        ("iphone.gen3", "Stays on your device",
         "Secrets are encrypted with a key in the iOS Keychain. The app has no accounts, no servers, no analytics and no tracking."),
        ("externaldrive.fill.badge.checkmark", "Backups you control",
         "Export an encrypted backup protected by your own password (Argon2id + AES-256-GCM) and restore it on iPhone or Android."),
    ]

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                BrandLogo(size: 28)
                Text("Secure Authenticator").font(.system(size: 17, weight: .bold, design: .rounded)).foregroundColor(c.textPrimary)
                Spacer()
                if page < pages.count - 1 {
                    Button("Skip") { withAnimation { page = pages.count - 1 } }.foregroundColor(c.textSecondary)
                }
            }
            .padding(.horizontal, 24)
            .padding(.top, 12)

            TabView(selection: $page) {
                ForEach(Array(pages.enumerated()), id: \.offset) { i, p in
                    VStack(spacing: 26) {
                        Spacer()
                        ZStack {
                            Circle().fill(RadialGradient(colors: [c.accent.opacity(0.35), .clear], center: .center, startRadius: 0, endRadius: 130))
                                .frame(width: 260, height: 260)
                            RoundedRectangle(cornerRadius: 40, style: .continuous)
                                .fill(c.heroGradient)
                                .frame(width: 130, height: 130)
                                .shadow(color: c.accent.opacity(0.5), radius: 30, y: 12)
                            Image(systemName: p.icon).font(.system(size: 56, weight: .semibold)).foregroundColor(.white)
                        }
                        Text(p.title).font(AppFont.title(28)).multilineTextAlignment(.center).foregroundColor(c.textPrimary)
                        Text(p.text).font(.system(size: 17)).multilineTextAlignment(.center).foregroundColor(c.textSecondary)
                            .padding(.horizontal, 12)
                        Spacer()
                    }
                    .padding(.horizontal, 24)
                    .tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))

            HStack(spacing: 8) {
                ForEach(0..<pages.count, id: \.self) { i in
                    Capsule().fill(i == page ? AnyShapeStyle(c.accentGradient) : AnyShapeStyle(c.textSecondary.opacity(0.3)))
                        .frame(width: i == page ? 26 : 8, height: 8)
                        .animation(.spring(), value: page)
                }
            }
            .padding(.bottom, 24)

            VStack(spacing: 12) {
                if page < pages.count - 1 {
                    GradientButton(title: "Continue", systemImage: "arrow.right") { withAnimation { page += 1 } }
                } else {
                    GradientButton(title: "Set up a PIN", systemImage: "lock.fill") { showPinSetup = true }
                    SecondaryButton(title: "Not now") { finish() }
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 24)
        }
        .screenBackground()
        .sheet(isPresented: $showPinSetup) {
            PinSetupView(requireCurrent: false) { finish() }
                .environmentObject(model)
                .themedSheet()
        }
    }

    private func finish() {
        settings.update { $0.onboardingDone = true }
    }
}
