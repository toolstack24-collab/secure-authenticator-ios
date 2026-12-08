import SwiftUI

@main
struct SecureAuthenticatorApp: App {
    @StateObject private var model = AppModel.live()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .environmentObject(model.settings)
        }
    }
}

struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var settings: SettingsStore
    @Environment(\.scenePhase) private var scenePhase
    @State private var obscured = false
    @State private var showSplash = true

    var body: some View {
        LockObserver(lock: model.lock) { locked in
            ThemedContainer {
                ZStack {
                    content(locked: locked)
                    if let toast = model.toast {
                        VStack {
                            Spacer()
                            ToastView(toast: toast).padding(.bottom, 100)
                        }
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                        .zIndex(5)
                    }
                    if obscured && settings.settings.privacyBlur {
                        PrivacyCover().zIndex(10)
                    }
                    if showSplash {
                        SplashView().transition(.opacity).zIndex(20)
                    }
                }
            }
            .preferredColorScheme(settings.settings.themeMode.colorScheme)
        }
        .onChange(of: scenePhase) { phase in
            // Hide codes in the app switcher snapshot (iOS can't block screenshots).
            obscured = phase != .active
            model.handleScenePhase(phase)
        }
        .onReceive(Timer.publish(every: 5, on: .main, in: .common).autoconnect()) { _ in
            model.tick()
        }
        .simultaneousGesture(TapGesture().onEnded { model.lock.onUserInteraction() })
        .task {
            try? await Task.sleep(nanoseconds: 900_000_000)
            withAnimation(.easeOut(duration: 0.35)) { showSplash = false }
        }
    }

    @ViewBuilder
    private func content(locked: Bool) -> some View {
        if let error = model.startupError {
            StartupErrorView(message: error)
        } else if !settings.settings.onboardingDone {
            OnboardingView()
        } else if locked && model.pinEnabled {
            LockView()
        } else {
            MainTabView()
        }
    }
}

/// Re-renders its content whenever the lock state changes.
struct LockObserver<Content: View>: View {
    @ObservedObject var lock: AppLockManager
    @ViewBuilder var content: (Bool) -> Content
    var body: some View { content(lock.locked) }
}

struct PrivacyCover: View {
    @Environment(\.colors) private var c
    var body: some View {
        ZStack {
            Rectangle().fill(.ultraThinMaterial).ignoresSafeArea()
            c.background.opacity(0.85).ignoresSafeArea()
            VStack(spacing: 16) {
                BrandLogo(size: 64)
                Text("Secure Authenticator").font(AppFont.title(22)).foregroundColor(c.textPrimary)
            }
        }
    }
}

struct SplashView: View {
    @Environment(\.colors) private var c
    @State private var appear = false
    var body: some View {
        ZStack {
            c.background.ignoresSafeArea()
            RadialGradient(colors: [c.accent.opacity(0.35), .clear], center: .center, startRadius: 0, endRadius: 260).ignoresSafeArea()
            VStack(spacing: 18) {
                BrandLogo(size: 84)
                    .scaleEffect(appear ? 1 : 0.8)
                    .shadow(color: c.accent.opacity(0.6), radius: 30)
                Text("Secure Authenticator").font(AppFont.title(26)).foregroundColor(c.textPrimary)
                Text("Your codes. Your device. Nobody else.").font(.system(size: 15)).foregroundColor(c.textSecondary)
            }
            .opacity(appear ? 1 : 0)
        }
        .onAppear { withAnimation(.spring(response: 0.6, dampingFraction: 0.7)) { appear = true } }
    }
}

struct StartupErrorView: View {
    let message: String
    @EnvironmentObject private var model: AppModel
    @State private var confirm = false
    @Environment(\.colors) private var c

    var body: some View {
        VStack(spacing: 20) {
            Image(systemName: "exclamationmark.triangle.fill").font(.system(size: 52)).foregroundColor(c.warning)
            Text("Accounts can't be opened").font(AppFont.title(24)).foregroundColor(c.textPrimary)
            Text(message).multilineTextAlignment(.center).foregroundColor(c.textSecondary)
            Text("If you have a backup, you can erase this app's data and restore it.").font(.footnote)
                .multilineTextAlignment(.center).foregroundColor(c.textSecondary)
            SecondaryButton(title: "Erase app data", systemImage: "trash", tint: c.error) { confirm = true }
        }
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .screenBackground()
        .alert("Erase all data?", isPresented: $confirm) {
            Button("Erase", role: .destructive) { model.eraseAllData(); exit(0) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("All accounts on this device will be permanently deleted.")
        }
    }
}
