import SwiftUI

struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var settings: SettingsStore
    @Environment(\.colors) private var c
    @State private var showBackup = false
    @State private var showRestore = false
    @State private var showErase = false
    @State private var verifyErase = false

    private let clipboardOptions: [(Int, String)] = [(15, "15 seconds"), (30, "30 seconds"), (60, "1 minute"), (120, "2 minutes"), (0, "Never")]

    var body: some View {
        ScrollView {
            VStack(spacing: 16) {
                Text("Settings").font(AppFont.title(30)).foregroundColor(c.textPrimary)
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.top, 8)

                HStack(spacing: 14) {
                    BrandLogo(size: 36)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Secure Authenticator").font(.system(size: 18, weight: .bold, design: .rounded)).foregroundColor(c.textPrimary)
                        Text("Version \(model.appVersion) · offline · no tracking").font(.system(size: 13)).foregroundColor(c.textSecondary)
                    }
                    Spacer()
                }
                .secureCard()

                SectionTitle(text: "Backup")
                VStack(spacing: 6) {
                    Button { showBackup = true } label: {
                        SettingsRow(icon: "square.and.arrow.up.fill", tint: c.success, title: "Create encrypted backup",
                                    subtitle: lastBackupText)
                    }
                    Divider().overlay(c.divider)
                    Button { showRestore = true } label: {
                        SettingsRow(icon: "square.and.arrow.down.fill", tint: c.cyan, title: "Restore from backup",
                                    subtitle: "Import a .sabackup file from iPhone or Android")
                    }
                }
                .secureCard(padding: 14)

                SectionTitle(text: "Appearance")
                VStack(alignment: .leading, spacing: 12) {
                    Text("Theme").font(.system(size: 15, weight: .semibold)).foregroundColor(c.textPrimary)
                    Picker("Theme", selection: Binding(get: { settings.settings.themeMode }, set: { v in settings.update { $0.themeMode = v } })) {
                        ForEach(ThemeMode.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    Divider().overlay(c.divider)
                    HStack {
                        Text("Sort accounts by").font(.system(size: 15, weight: .semibold)).foregroundColor(c.textPrimary)
                        Spacer()
                        Picker("Sort", selection: Binding(get: { settings.settings.sortMode }, set: { v in settings.update { $0.sortMode = v }; model.reload() })) {
                            ForEach(SortMode.allCases) { Text($0.label).tag($0) }
                        }
                        .pickerStyle(.menu)
                    }
                    Text("Favorites always stay at the top.").font(.footnote).foregroundColor(c.textSecondary)
                }
                .secureCard()

                SectionTitle(text: "Codes")
                VStack(spacing: 10) {
                    HStack {
                        Text("Clear copied codes after").font(.system(size: 15, weight: .semibold)).foregroundColor(c.textPrimary)
                        Spacer()
                        Picker("Clipboard", selection: Binding(get: { settings.settings.clipboardClearSeconds }, set: { v in settings.update { $0.clipboardClearSeconds = v } })) {
                            ForEach(clipboardOptions.indices, id: \.self) { i in Text(clipboardOptions[i].1).tag(clipboardOptions[i].0) }
                        }
                        .pickerStyle(.menu)
                    }
                    Divider().overlay(c.divider)
                    SettingsRow(icon: "bell.badge.fill", tint: c.warning, title: "Expiry alerts",
                                subtitle: "Notify me when a copied code expires (the code is never shown)") {
                        Toggle("", isOn: Binding(get: { settings.settings.expiryNotifications }, set: { v in
                            if v {
                                Task {
                                    let granted = await ExpiryNotifier.requestPermission()
                                    settings.update { $0.expiryNotifications = granted }
                                    if !granted { model.showToast("Notifications are off for this app in iOS Settings", isError: true) }
                                }
                            } else {
                                ExpiryNotifier.cancel()
                                settings.update { $0.expiryNotifications = false }
                            }
                        })).labelsHidden().tint(c.accent)
                    }
                    Divider().overlay(c.divider)
                    SettingsRow(icon: "hand.tap.fill", title: "Haptic feedback", subtitle: "Vibrate when copying codes") {
                        Toggle("", isOn: Binding(get: { settings.settings.haptics }, set: { v in settings.update { $0.haptics = v } }))
                            .labelsHidden().tint(c.accent)
                    }
                }
                .secureCard(padding: 14)

                SectionTitle(text: "About")
                VStack(spacing: 6) {
                    NavigationLink { AboutView() } label: { SettingsRow(icon: "info.circle.fill", title: "About") }
                    Divider().overlay(c.divider)
                    NavigationLink { PrivacyView() } label: { SettingsRow(icon: "hand.raised.fill", tint: c.violet, title: "Privacy") }
                }
                .secureCard(padding: 14)

                SectionTitle(text: "Danger zone")
                Button {
                    if model.pinEnabled { verifyErase = true } else { showErase = true }
                } label: {
                    SettingsRow(icon: "trash.fill", tint: c.error, title: "Erase all data",
                                subtitle: "Delete every account, key and setting on this device")
                }
                .secureCard(padding: 14)

                Color.clear.frame(height: 100)
            }
            .padding(.horizontal, 20)
        }
        .screenBackground()
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $showBackup) { BackupView().environmentObject(model).environmentObject(settings).themedSheet() }
        .sheet(isPresented: $showRestore) { RestoreView().environmentObject(model).environmentObject(settings).themedSheet() }
        .sheet(isPresented: $verifyErase) {
            PinVerifyView(title: "Confirm to erase all data") {
                verifyErase = false
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { showErase = true }
            }
            .environmentObject(model).themedSheet()
        }
        .alert("Erase all data?", isPresented: $showErase) {
            Button("Erase everything", role: .destructive) { model.eraseAllData() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("All accounts will be permanently deleted from this device. Without a backup you may lose access to those services.")
        }
    }

    private var lastBackupText: String {
        if let d = settings.settings.lastBackupAt {
            return "Last backup \(d.formatted(.relative(presentation: .named)))"
        }
        return "No backup yet. Recommended."
    }
}

struct AboutView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c

    var body: some View {
        ScrollView {
            VStack(spacing: 18) {
                BrandLogo(size: 70).padding(.top, 20).shadow(color: c.accent.opacity(0.5), radius: 24)
                Text("Secure Authenticator").font(AppFont.title(26)).foregroundColor(c.textPrimary)
                Text("Version \(model.appVersion)").foregroundColor(c.textSecondary)
                VStack(alignment: .leading, spacing: 12) {
                    bullet("Time-based (TOTP, RFC 6238) and counter-based (HOTP, RFC 4226) codes")
                    bullet("SHA-1, SHA-256 and SHA-512 · 6 to 8 digits")
                    bullet("Secrets encrypted with AES-256-GCM, key kept in the iOS Keychain on this device only")
                    bullet("PIN with exponential lockout, optional Face ID / Touch ID")
                    bullet("Encrypted backups (Argon2id + AES-256-GCM), compatible with the Android app")
                }
                .secureCard()
                Text("Argon2 reference implementation © the Argon2 authors, used under CC0 / Apache 2.0.")
                    .font(.footnote).foregroundColor(c.textSecondary).multilineTextAlignment(.center)
            }
            .padding(20)
        }
        .screenBackground()
        .navigationTitle("About")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func bullet(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "checkmark.circle.fill").foregroundColor(c.success)
            Text(text).foregroundColor(c.textPrimary).font(.system(size: 15))
        }
    }
}

struct PrivacyView: View {
    @Environment(\.colors) private var c

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                section("No network access", "The app contains no networking code, no analytics, no advertising and no crash reporting. Your secrets are never sent anywhere.")
                section("What is stored", "Account names and settings are stored in the app's protected storage. Secret keys are additionally encrypted with AES-256-GCM using a key held in the iOS Keychain, marked “this device only”.")
                section("Not in iCloud", "The account database is excluded from iCloud and computer backups, and Keychain items never sync. To move to a new phone, create an encrypted backup.")
                section("Camera and photos", "The camera is used only while the scanner is open, to read QR codes on the device. Photos you choose are read once and not saved.")
                section("Limitations", "iOS does not allow apps to block screenshots or screen recording. If you delete the app, all accounts on this device are deleted with it.")
            }
            .padding(20)
        }
        .screenBackground()
        .navigationTitle("Privacy")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func section(_ title: String, _ text: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.system(size: 17, weight: .bold)).foregroundColor(c.textPrimary)
            Text(text).font(.system(size: 15)).foregroundColor(c.textSecondary).fixedSize(horizontal: false, vertical: true)
        }
        .secureCard()
    }
}
