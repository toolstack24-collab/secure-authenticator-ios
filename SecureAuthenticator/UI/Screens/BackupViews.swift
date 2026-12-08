import SwiftUI
import UniformTypeIdentifiers

extension UTType {
    static let secureAuthBackup = UTType(exportedAs: "com.secureauth.backup")
}

struct BackupDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.secureAuthBackup, .data] }
    var data: Data
    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        data = configuration.file.regularFileContents ?? Data()
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

enum PasswordStrength {
    /// Rough estimate for the strength meter (0...1) and a label.
    static func evaluate(_ p: String) -> (Double, String) {
        var score = 0.0
        if p.count >= 8 { score += 0.25 }
        if p.count >= 12 { score += 0.2 }
        if p.count >= 16 { score += 0.15 }
        if p.rangeOfCharacter(from: .lowercaseLetters) != nil && p.rangeOfCharacter(from: .uppercaseLetters) != nil { score += 0.15 }
        if p.rangeOfCharacter(from: .decimalDigits) != nil { score += 0.1 }
        if p.rangeOfCharacter(from: CharacterSet.alphanumerics.inverted) != nil { score += 0.15 }
        let s = min(score, 1)
        let label = s < 0.4 ? "Weak" : s < 0.7 ? "Fair" : s < 0.9 ? "Strong" : "Very strong"
        return (s, label)
    }
}

struct BackupView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss
    @State private var password = ""
    @State private var confirm = ""
    @State private var working = false
    @State private var error: String?
    @State private var document: BackupDocument?
    @State private var exporting = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    IconBadge(systemImage: "lock.doc.fill", tint: c.success, size: 64).padding(.top, 8)
                    Text("Encrypted backup").font(AppFont.title(24)).foregroundColor(c.textPrimary)
                    Text("All \(model.accounts.count) account\(model.accounts.count == 1 ? "" : "s") are encrypted with a password only you know. Keep the file somewhere safe, such as Files or a USB drive.")
                        .multilineTextAlignment(.center).foregroundColor(c.textSecondary)

                    FieldBox(label: "Backup password") {
                        SecureField("At least \(BackupFormat.minPasswordLength) characters", text: $password).textContentType(.newPassword)
                    }
                    let strength = PasswordStrength.evaluate(password)
                    if !password.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(c.textSecondary.opacity(0.2))
                                    Capsule().fill(strength.0 < 0.4 ? c.error : strength.0 < 0.7 ? c.warning : c.success)
                                        .frame(width: geo.size.width * strength.0)
                                }
                            }
                            .frame(height: 6)
                            Text(strength.1).font(.footnote).foregroundColor(c.textSecondary)
                        }
                    }
                    FieldBox(label: "Confirm password") {
                        SecureField("Repeat the password", text: $confirm).textContentType(.newPassword)
                    }
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: "exclamationmark.triangle.fill").foregroundColor(c.warning)
                        Text("If you forget this password the backup can't be opened. Nobody, including us, can recover it.")
                            .font(.footnote).foregroundColor(c.textSecondary)
                    }
                    .secureCard(padding: 14)
                    if let error { Text(error).foregroundColor(c.error).font(.footnote) }
                    GradientButton(title: working ? "Encrypting…" : "Create backup", systemImage: "lock.fill",
                                   enabled: !model.accounts.isEmpty, loading: working) { create() }
                    if model.accounts.isEmpty {
                        Text("Add an account first.").font(.footnote).foregroundColor(c.textSecondary)
                    }
                }
                .padding(20)
            }
            .screenBackground()
            .navigationTitle("Backup")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .fileExporter(isPresented: $exporting, document: document, contentType: .secureAuthBackup,
                          defaultFilename: "SecureAuthenticator-\(Self.stamp()).\(BackupFormat.fileExtension)") { result in
                switch result {
                case .success:
                    model.markBackupDone()
                    model.showToast("Backup saved")
                    dismiss()
                case let .failure(e):
                    error = e.localizedDescription
                }
                document = nil
            }
        }
    }

    private static func stamp() -> String {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: Date())
    }

    private func create() {
        error = nil
        guard password.count >= BackupFormat.minPasswordLength else {
            error = "Password must be at least \(BackupFormat.minPasswordLength) characters"
            return
        }
        guard password == confirm else { error = "Passwords don't match"; return }
        working = true
        let pw = password
        Task {
            do {
                let data = try await model.createBackup(password: pw)
                document = BackupDocument(data: data)
                password = ""
                confirm = ""
                model.lock.expectExternalActivity()
                exporting = true
            } catch {
                self.error = error.localizedDescription
            }
            working = false
        }
    }
}

struct RestoreView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss
    @State private var importing = false
    @State private var fileData: Data?
    @State private var fileName = ""
    @State private var password = ""
    @State private var working = false
    @State private var error: String?
    @State private var items: [RestorePreviewItem] = []
    @State private var selected: Set<Int> = []

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    IconBadge(systemImage: "arrow.down.doc.fill", tint: c.cyan, size: 64).padding(.top, 8)
                    Text("Restore backup").font(AppFont.title(24)).foregroundColor(c.textPrimary)
                    if items.isEmpty { pickAndUnlock } else { preview }
                    if let error { Text(error).foregroundColor(c.error).font(.footnote).multilineTextAlignment(.center) }
                }
                .padding(20)
            }
            .screenBackground()
            .navigationTitle("Restore")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.secureAuthBackup, .json, .data]) { result in
                switch result {
                case let .success(url):
                    let scoped = url.startAccessingSecurityScopedResource()
                    defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                    do {
                        let values = try url.resourceValues(forKeys: [.fileSizeKey])
                        if (values.fileSize ?? 0) > 10 * 1024 * 1024 { error = "That file is too large to be a backup."; return }
                        fileData = try Data(contentsOf: url)
                        fileName = url.lastPathComponent
                        error = nil
                    } catch {
                        self.error = "The file couldn't be read."
                    }
                case let .failure(e):
                    error = e.localizedDescription
                }
            }
        }
    }

    private var pickAndUnlock: some View {
        VStack(spacing: 16) {
            Text("Choose a .sabackup file created by Secure Authenticator on iPhone or Android, then enter its password.")
                .multilineTextAlignment(.center).foregroundColor(c.textSecondary)
            Button {
                model.lock.expectExternalActivity()
                importing = true
            } label: {
                SettingsRow(icon: "folder.fill", tint: c.cyan, title: fileData == nil ? "Choose backup file" : fileName,
                            subtitle: fileData == nil ? "From Files, iCloud Drive or a USB drive" : "Tap to choose a different file")
            }
            .secureCard(padding: 14)
            if fileData != nil {
                FieldBox(label: "Backup password") {
                    SecureField("Password", text: $password).textContentType(.password)
                }
                GradientButton(title: working ? "Decrypting…" : "Unlock backup", systemImage: "lock.open.fill",
                               enabled: !password.isEmpty, loading: working) { unlock() }
            }
        }
    }

    private var preview: some View {
        VStack(spacing: 12) {
            Text("\(items.count) account\(items.count == 1 ? "" : "s") found. Choose which to import.")
                .foregroundColor(c.textSecondary)
            ForEach(items) { item in
                Button {
                    if selected.contains(item.id) { selected.remove(item.id) } else { selected.insert(item.id) }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: selected.contains(item.id) ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 22)).foregroundColor(selected.contains(item.id) ? c.accent : c.textSecondary)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.account.issuer.isEmpty ? item.account.accountName : item.account.issuer)
                                .font(.system(size: 16, weight: .semibold)).foregroundColor(c.textPrimary)
                            if !item.account.issuer.isEmpty && !item.account.accountName.isEmpty {
                                Text(item.account.accountName).font(.system(size: 13)).foregroundColor(c.textSecondary)
                            }
                            if let dup = item.duplicate {
                                Text(dup.reason == .sameSecret ? "Already in this app" : "Same name as an existing account")
                                    .font(.system(size: 12, weight: .semibold)).foregroundColor(c.warning)
                            }
                        }
                        Spacer()
                        Text(item.account.type).font(.system(size: 12, weight: .bold)).foregroundColor(c.textSecondary)
                    }
                }
                .secureCard(padding: 14)
            }
            GradientButton(title: "Import \(selected.count) account\(selected.count == 1 ? "" : "s")", systemImage: "square.and.arrow.down",
                           enabled: !selected.isEmpty) { importSelected() }
        }
    }

    private func unlock() {
        guard let data = fileData else { return }
        working = true
        error = nil
        let pw = password
        Task {
            do {
                let payload = try await model.decryptBackup(data, password: pw)
                items = model.preview(payload)
                // Pre-select everything except exact duplicates (same secret).
                selected = Set(items.filter { $0.duplicate?.reason != .sameSecret }.map(\.id))
                password = ""
                if items.isEmpty { error = "This backup contains no accounts." }
            } catch {
                self.error = (error as? LocalizedError)?.errorDescription ?? "The backup couldn't be opened."
                Haptics.error(enabled: model.settings.current.haptics)
            }
            working = false
        }
    }

    private func importSelected() {
        let chosen = items.filter { selected.contains($0.id) }.map(\.account)
        let summary = model.importAccounts(chosen)
        items = []
        fileData = nil
        model.showToast(summary.skipped == 0 ? "Imported \(summary.imported) account\(summary.imported == 1 ? "" : "s")"
                        : "Imported \(summary.imported), skipped \(summary.skipped)")
        dismiss()
    }
}
