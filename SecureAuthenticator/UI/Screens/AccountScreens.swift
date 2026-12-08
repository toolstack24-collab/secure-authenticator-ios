import SwiftUI

/// Manual entry, or confirmation of a scanned QR code (prefilled).
struct AddAccountView: View {
    let prefill: OtpAuthData?
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss

    @State private var issuer = ""
    @State private var accountName = ""
    @State private var secret = ""
    @State private var type: OtpType = .totp
    @State private var algorithm: OtpAlgorithm = .sha1
    @State private var digits = 6
    @State private var period = 30
    @State private var counter = "0"
    @State private var showAdvanced = false
    @State private var showSecret = false
    @State private var error: String?
    @State private var duplicate: DuplicateMatch?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if prefill != nil {
                        HStack(spacing: 12) {
                            IconBadge(systemImage: "checkmark.seal.fill", tint: c.success)
                            Text("QR code recognised. Check the details and save.").foregroundColor(c.textPrimary)
                        }
                        .secureCard(padding: 14)
                    }
                    FieldBox(label: "Service / issuer") {
                        TextField("e.g. GitHub", text: $issuer).textInputAutocapitalization(.words)
                    }
                    FieldBox(label: "Account name") {
                        TextField("e.g. you@example.com", text: $accountName)
                            .textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.emailAddress)
                    }
                    if prefill == nil {
                        FieldBox(label: "Setup key") {
                            HStack {
                                Group {
                                    if showSecret { TextField("Base32 key from the website", text: $secret) }
                                    else { SecureField("Base32 key from the website", text: $secret) }
                                }
                                .textInputAutocapitalization(.characters).autocorrectionDisabled()
                                .font(.system(size: 16, design: .monospaced))
                                Button { showSecret.toggle() } label: {
                                    Image(systemName: showSecret ? "eye.slash" : "eye").foregroundColor(c.textSecondary)
                                }
                                .accessibilityLabel(showSecret ? "Hide key" : "Show key")
                            }
                        }
                        DisclosureGroup(isExpanded: $showAdvanced) {
                            VStack(spacing: 14) {
                                Picker("Type", selection: $type) {
                                    ForEach(OtpType.allCases) { Text($0.label).tag($0) }
                                }
                                .pickerStyle(.segmented)
                                Picker("Algorithm", selection: $algorithm) {
                                    ForEach(OtpAlgorithm.allCases) { Text($0.rawValue).tag($0) }
                                }
                                .pickerStyle(.segmented)
                                Picker("Digits", selection: $digits) {
                                    ForEach([6, 7, 8], id: \.self) { Text("\($0) digits").tag($0) }
                                }
                                .pickerStyle(.segmented)
                                if type == .totp {
                                    Stepper("Time interval: \(period)s", value: $period, in: 10...300, step: 5)
                                        .foregroundColor(c.textPrimary)
                                } else {
                                    FieldBox(label: "Initial counter") {
                                        TextField("0", text: $counter).keyboardType(.numberPad)
                                    }
                                }
                            }
                            .padding(.top, 12)
                        } label: {
                            Text("Advanced options").font(.system(size: 15, weight: .semibold)).foregroundColor(c.textPrimary)
                        }
                        .secureCard(padding: 16)
                    } else if let p = prefill {
                        VStack(alignment: .leading, spacing: 10) {
                            InfoRow(label: "Type", value: p.type.label)
                            InfoRow(label: "Algorithm", value: p.algorithm.rawValue)
                            InfoRow(label: "Digits", value: "\(p.digits)")
                            if p.type == .totp { InfoRow(label: "Interval", value: "\(p.period) seconds") }
                            else { InfoRow(label: "Counter", value: "\(p.counter)") }
                        }
                        .secureCard()
                    }
                    if let error {
                        Text(error).font(.system(size: 14, weight: .medium)).foregroundColor(c.error)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    GradientButton(title: "Save account", systemImage: "checkmark") { save(force: false) }
                        .padding(.top, 6)
                }
                .padding(20)
            }
            .screenBackground()
            .navigationTitle(prefill == nil ? "Enter setup key" : "Add account")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
            .alert("Possible duplicate", isPresented: Binding(get: { duplicate != nil }, set: { if !$0 { duplicate = nil } })) {
                Button("Add anyway") { save(force: true) }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text(duplicate?.message ?? "")
            }
        }
        .onAppear {
            if let p = prefill {
                issuer = p.issuer
                accountName = p.accountName
                secret = p.secret
                type = p.type
                algorithm = p.algorithm
                digits = p.digits
                period = p.period
                counter = String(p.counter)
            }
        }
        .onDisappear { secret = "" }
    }

    private func save(force: Bool) {
        let ctr = Int64(counter.trimmingCharacters(in: .whitespaces)) ?? -1
        if let e = OtpValidator.validateAll(issuer: issuer, accountName: accountName, secret: secret,
                                            type: type, digits: digits, period: period, counter: ctr) {
            error = e
            Haptics.error(enabled: model.settings.current.haptics)
            return
        }
        guard var bytes = try? Base32.decode(secret) else { error = "Secret key must be valid Base32"; return }
        defer { bytes.wipe() }
        if !force, let dup = model.duplicate(issuer: issuer, accountName: accountName, secret: bytes) {
            duplicate = dup
            return
        }
        let new = NewAccount(issuer: issuer, accountName: accountName, secret: bytes, type: type, algorithm: algorithm,
                             digits: digits, period: type == .totp ? period : 30, counter: type == .hotp ? ctr : 0)
        if model.addAccount(new) { dismiss() }
    }
}

struct InfoRow: View {
    let label: String
    let value: String
    @Environment(\.colors) private var c
    var body: some View {
        HStack {
            Text(label).foregroundColor(c.textSecondary)
            Spacer()
            Text(value).foregroundColor(c.textPrimary).fontWeight(.semibold).multilineTextAlignment(.trailing)
        }
        .font(.system(size: 15))
    }
}

struct AccountDetailView: View {
    let accountId: UUID
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss
    @State private var editing = false
    @State private var confirmDelete = false

    var body: some View {
        NavigationStack {
            Group {
                if let a = model.accounts.first(where: { $0.id == accountId }) {
                    ScrollView {
                        VStack(spacing: 18) {
                            AccountAvatar(account: a, size: 76).padding(.top, 10)
                            VStack(spacing: 4) {
                                Text(a.displayTitle).font(AppFont.title(24)).foregroundColor(c.textPrimary)
                                if !a.issuer.isEmpty && !a.accountName.isEmpty {
                                    Text(a.accountName).foregroundColor(c.textSecondary)
                                }
                            }
                            TimelineView(.periodic(from: .now, by: 1)) { ctx in
                                codePanel(a, now: ctx.date)
                            }
                            VStack(spacing: 12) {
                                InfoRow(label: "Type", value: a.type.label)
                                Divider().overlay(c.divider)
                                InfoRow(label: "Algorithm", value: a.algorithm.rawValue)
                                Divider().overlay(c.divider)
                                InfoRow(label: "Digits", value: "\(a.digits)")
                                Divider().overlay(c.divider)
                                if a.type == .totp { InfoRow(label: "Interval", value: "\(a.period) seconds") }
                                else { InfoRow(label: "Next counter", value: "\(a.counter)") }
                                Divider().overlay(c.divider)
                                InfoRow(label: "Added", value: a.createdAt.formatted(date: .abbreviated, time: .shortened))
                            }
                            .secureCard()
                            HStack(spacing: 12) {
                                SecondaryButton(title: "Edit", systemImage: "pencil") { editing = true }
                                SecondaryButton(title: "Delete", systemImage: "trash", tint: c.error) { confirmDelete = true }
                            }
                            Text("The secret key can't be viewed or exported from here. Use an encrypted backup to move accounts to another device.")
                                .font(.footnote).foregroundColor(c.textSecondary).multilineTextAlignment(.center)
                        }
                        .padding(20)
                    }
                    .sheet(isPresented: $editing) { EditAccountView(account: a).environmentObject(model).themedSheet() }
                    .alert("Delete account?", isPresented: $confirmDelete) {
                        Button("Delete", role: .destructive) { model.delete(a); dismiss() }
                        Button("Cancel", role: .cancel) {}
                    } message: {
                        Text("Make sure you have another way to sign in to \(a.displayTitle) before deleting it.")
                    }
                } else {
                    Text("This account no longer exists.").foregroundColor(c.textSecondary)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .screenBackground()
            .navigationTitle("Details")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }

    @ViewBuilder
    private func codePanel(_ a: Account, now: Date) -> some View {
        let code = model.currentCode(a)
        let masked = model.isMasked(a)
        VStack(spacing: 14) {
            Text(code == nil || masked ? OtpFormat.masked(a.digits) : OtpFormat.format(code!))
                .font(AppFont.code(44))
                .foregroundColor(code == nil || masked ? c.textSecondary : c.textPrimary)
                .contentTransition(.numericText())
            if a.type == .totp {
                CountdownRing(progress: Totp.progressRemaining(at: now, period: a.period),
                              secondsLeft: Totp.secondsRemaining(at: now, period: a.period), size: 56, lineWidth: 5)
            }
            HStack(spacing: 12) {
                if masked {
                    SecondaryButton(title: "Reveal", systemImage: "eye") { model.reveal(a) }
                }
                if a.type == .hotp {
                    SecondaryButton(title: "Next code", systemImage: "arrow.clockwise") { model.generateHotp(a) }
                }
                if a.type == .totp || code != nil {
                    GradientButton(title: "Copy", systemImage: "doc.on.doc") { model.copyCode(a) }
                }
            }
        }
        .secureCard(padding: 22)
    }
}

struct EditAccountView: View {
    @State var account: Account
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @Environment(\.dismiss) private var dismiss
    @State private var error: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 18) {
                    AccountAvatar(account: account, size: 72).padding(.top, 8)
                    FieldBox(label: "Service / issuer") { TextField("Issuer", text: $account.issuer) }
                    FieldBox(label: "Account name") {
                        TextField("Account", text: $account.accountName).textInputAutocapitalization(.never).autocorrectionDisabled()
                    }
                    Toggle(isOn: $account.favorite) {
                        Label("Favorite", systemImage: "star.fill").foregroundColor(c.textPrimary)
                    }
                    .secureCard(padding: 16)

                    SectionTitle(text: "Icon")
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 6), spacing: 10) {
                        iconCell(key: nil, symbol: "textformat")
                        ForEach(AccountIcons.all) { item in iconCell(key: item.key, symbol: item.symbol) }
                    }
                    SectionTitle(text: "Colour")
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 6), spacing: 10) {
                        colorCell(nil)
                        ForEach(Palette.accountColorChoices, id: \.self) { colorCell($0) }
                    }
                    if let error { Text(error).foregroundColor(c.error).font(.footnote) }
                    GradientButton(title: "Save changes", systemImage: "checkmark") { save() }
                    Text("Type, algorithm, digits and the secret key are set by the service and can't be changed.")
                        .font(.footnote).foregroundColor(c.textSecondary).multilineTextAlignment(.center)
                }
                .padding(20)
            }
            .screenBackground()
            .navigationTitle("Edit account")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }

    private func iconCell(key: String?, symbol: String) -> some View {
        let selected = account.iconKey == key
        return Button { account.iconKey = key } label: {
            Image(systemName: symbol).font(.system(size: 18, weight: .semibold))
                .foregroundColor(selected ? .white : c.textPrimary)
                .frame(maxWidth: .infinity, minHeight: 46)
                .background(selected ? AnyShapeStyle(c.accentGradient) : AnyShapeStyle(c.card))
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(c.cardBorder, lineWidth: 1))
        }
        .accessibilityLabel(key ?? "Initials")
    }

    private func colorCell(_ argb: Int64?) -> some View {
        let selected = account.colorArgb == argb
        let fill = argb.map { Color(argb: $0) } ?? Color(argb: OtpFormat.defaultColorArgb(account))
        return Button { account.colorArgb = argb } label: {
            ZStack {
                Circle().fill(fill).frame(width: 40, height: 40)
                if argb == nil { Image(systemName: "wand.and.stars").font(.system(size: 14)).foregroundColor(.white) }
                if selected { Circle().stroke(c.textPrimary, lineWidth: 3).frame(width: 48, height: 48) }
            }
            .frame(maxWidth: .infinity, minHeight: 50)
        }
        .accessibilityLabel(argb == nil ? "Automatic colour" : "Colour")
    }

    private func save() {
        if let e = OtpValidator.validateLabel(issuer: account.issuer, accountName: account.accountName) {
            error = e
            return
        }
        model.update(account)
        model.showToast("Changes saved")
        dismiss()
    }
}
