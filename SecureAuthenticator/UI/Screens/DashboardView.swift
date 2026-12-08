import SwiftUI

enum AddRoute: Identifiable {
    case scan, manual, confirm(OtpAuthData)
    var id: String {
        switch self {
        case .scan: return "scan"
        case .manual: return "manual"
        case .confirm: return "confirm"
        }
    }
}

struct DashboardView: View {
    @EnvironmentObject private var model: AppModel
    @EnvironmentObject private var settings: SettingsStore
    @Environment(\.colors) private var c
    @State private var query = ""
    @State private var filter: AccountFilter = .all
    @State private var showAddMenu = false
    @State private var route: AddRoute?
    @State private var pendingDelete: Account?
    @State private var detail: Account?
    @State private var editing: Account?

    var body: some View {
        let list = model.sortedFiltered(query: query, filter: filter)
        ScrollView {
            VStack(spacing: 16) {
                header
                if !model.accounts.isEmpty {
                    searchField
                    filterChips
                }
                if model.accounts.isEmpty {
                    emptyState
                } else if list.isEmpty {
                    Text("No accounts match.").foregroundColor(c.textSecondary).padding(.top, 40)
                } else {
                    TimelineView(.periodic(from: .now, by: 1)) { context in
                        LazyVStack(spacing: 14) {
                            ForEach(list) { account in
                                AccountCardView(
                                    account: account, now: context.date,
                                    canReorder: settings.settings.sortMode == .manual && query.isEmpty && filter == .all,
                                    onDetails: { detail = account },
                                    onEdit: { editing = account },
                                    onDelete: { pendingDelete = account })
                            }
                        }
                    }
                }
                Color.clear.frame(height: 110)
            }
            .padding(.horizontal, 20)
            .padding(.top, 8)
        }
        .scrollDismissesKeyboard(.interactively)
        .screenBackground()
        .toolbar(.hidden, for: .navigationBar)
        .overlay(alignment: .bottomTrailing) { addButton }
        .confirmationDialog("Add account", isPresented: $showAddMenu, titleVisibility: .visible) {
            Button("Scan QR code") { route = .scan }
            Button("Enter setup key manually") { route = .manual }
            Button("Cancel", role: .cancel) {}
        }
        .sheet(item: $route) { r in
            Group {
                switch r {
                case .scan:
                    ScannerScreen { data in
                        route = nil
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45) { route = .confirm(data) }
                    }
                case .manual:
                    AddAccountView(prefill: nil)
                case let .confirm(data):
                    AddAccountView(prefill: data)
                }
            }
            .environmentObject(model)
            .environmentObject(settings)
            .themedSheet()
        }
        .sheet(item: $detail) { a in
            AccountDetailView(accountId: a.id).environmentObject(model).environmentObject(settings).themedSheet()
        }
        .sheet(item: $editing) { a in
            EditAccountView(account: a).environmentObject(model).themedSheet()
        }
        .alert("Delete account?", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), presenting: pendingDelete) { a in
            Button("Delete", role: .destructive) { model.delete(a) }
            Button("Cancel", role: .cancel) {}
        } message: { a in
            Text("\(a.displayTitle) will be removed from this device. Make sure you have another way to sign in (for example backup codes) before deleting it.")
        }
    }

    private var header: some View {
        HStack(spacing: 12) {
            BrandLogo(size: 30)
            VStack(alignment: .leading, spacing: 2) {
                Text("Secure Authenticator").font(AppFont.title(22)).foregroundColor(c.textPrimary)
                Text(model.accounts.isEmpty ? "No accounts yet" : "\(model.accounts.count) account\(model.accounts.count == 1 ? "" : "s") protected")
                    .font(.system(size: 13)).foregroundColor(c.textSecondary)
            }
            Spacer()
            if model.pinEnabled {
                Button { model.lockNow() } label: {
                    Image(systemName: "lock.fill").font(.system(size: 17, weight: .semibold)).foregroundColor(c.textPrimary)
                        .frame(width: 44, height: 44).background(c.card).clipShape(Circle())
                        .overlay(Circle().stroke(c.cardBorder, lineWidth: 1))
                }
                .accessibilityLabel("Lock now")
            }
        }
        .padding(.top, 8)
    }

    private var searchField: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass").foregroundColor(c.textSecondary)
            TextField("Search accounts", text: $query)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .foregroundColor(c.textPrimary)
            if !query.isEmpty {
                Button { query = "" } label: { Image(systemName: "xmark.circle.fill").foregroundColor(c.textSecondary) }
            }
        }
        .padding(.horizontal, 16)
        .frame(height: 50)
        .background(c.card)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(c.cardBorder, lineWidth: 1))
    }

    private var filterChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(AccountFilter.allCases) { f in
                    Button { withAnimation(.spring(response: 0.3)) { filter = f } } label: {
                        Text(f.rawValue)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundColor(filter == f ? .white : c.textSecondary)
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .background(Group {
                                if filter == f { Capsule().fill(c.accentGradient) } else { Capsule().fill(c.card) }
                            })
                            .overlay(Capsule().stroke(filter == f ? Color.clear : c.cardBorder, lineWidth: 1))
                    }
                }
            }
        }
    }

    private var emptyState: some View {
        VStack(spacing: 18) {
            EmptyIllustration(size: 200).padding(.top, 30)
            Text("Add your first account").font(AppFont.title(24)).foregroundColor(c.textPrimary)
            Text("Open the security settings of a website or app, choose “authenticator app”, then scan the QR code it shows.")
                .multilineTextAlignment(.center).foregroundColor(c.textSecondary).padding(.horizontal, 10)
            GradientButton(title: "Scan QR code", systemImage: "qrcode.viewfinder") { route = .scan }
            SecondaryButton(title: "Enter setup key", systemImage: "keyboard") { route = .manual }
        }
    }

    private var addButton: some View {
        Group {
            if !model.accounts.isEmpty {
                Button { showAddMenu = true } label: {
                    Image(systemName: "plus").font(.system(size: 26, weight: .bold)).foregroundColor(.white)
                        .frame(width: 64, height: 64)
                        .background(c.accentGradient)
                        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                        .shadow(color: c.accent.opacity(0.5), radius: 18, y: 8)
                }
                .buttonStyle(PressableStyle())
                .accessibilityLabel("Add account")
                .padding(.trailing, 22)
                .padding(.bottom, 96)
            }
        }
    }
}

struct AccountCardView: View {
    let account: Account
    let now: Date
    let canReorder: Bool
    let onDetails: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c

    var body: some View {
        let tint = OtpFormat.color(account)
        let code = model.currentCode(account)
        let masked = model.isMasked(account)
        let seconds = Totp.secondsRemaining(at: now, period: account.period)
        let progress = Totp.progressRemaining(at: now, period: account.period)
        let unavailable = account.type == .totp && code == nil

        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 14) {
                AccountAvatar(account: account, size: 46)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(account.displayTitle.uppercased())
                            .font(.system(size: 14, weight: .bold, design: .rounded)).tracking(0.6)
                            .foregroundColor(c.textPrimary).lineLimit(1)
                        if account.favorite {
                            Image(systemName: "star.fill").font(.system(size: 12)).foregroundColor(c.warning)
                                .accessibilityLabel("Favorite")
                        }
                    }
                    if !account.accountName.isEmpty && !account.issuer.isEmpty {
                        Text(account.accountName).font(.system(size: 13)).foregroundColor(c.textSecondary).lineLimit(1)
                    }
                }
                Spacer()
                menu
            }
            HStack(spacing: 8) {
                Group {
                    if unavailable {
                        Text("Unavailable").font(.system(size: 18, weight: .semibold)).foregroundColor(c.error)
                    } else {
                        Text(code == nil || masked ? OtpFormat.masked(account.digits) : OtpFormat.format(code!))
                            .font(AppFont.code(32))
                            .foregroundColor(code == nil || masked ? c.textSecondary
                                             : (account.type == .totp && seconds <= 5 ? c.error : c.textPrimary))
                            .contentTransition(.numericText())
                            .animation(.easeInOut(duration: 0.3), value: code)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityLabel(code == nil || masked ? "Code hidden" : "Code \(code!.map(String.init).joined(separator: " "))")

                if account.type == .totp {
                    if masked {
                        roundButton("eye.fill", "Reveal code") { model.reveal(account) }
                    }
                    CountdownRing(progress: progress, secondsLeft: seconds)
                    roundButton("doc.on.doc.fill", "Copy code") { model.copyCode(account) }
                } else {
                    Text("#\(account.counter)").font(.system(size: 13, weight: .semibold)).foregroundColor(c.textSecondary)
                    roundButton("arrow.clockwise", "Generate next code") { model.generateHotp(account) }
                    if code != nil { roundButton("doc.on.doc.fill", "Copy code") { model.copyCode(account) } }
                }
            }
        }
        .padding(.leading, 18)
        .padding(.trailing, 10)
        .padding(.vertical, 16)
        .background(
            ZStack {
                c.card.opacity(c.isDark ? 0.9 : 1)
                RadialGradient(colors: [tint.opacity(c.isDark ? 0.22 : 0.12), .clear], center: .topLeading, startRadius: 0, endRadius: 220)
            }
        )
        .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .stroke(LinearGradient(colors: [tint.opacity(0.35), c.cardBorder, c.cardBorder], startPoint: .topLeading, endPoint: .bottomTrailing), lineWidth: 1)
        )
        .contentShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
        .onTapGesture {
            if account.type == .hotp && code == nil { model.generateHotp(account) }
            else if masked { model.reveal(account) }
            else { model.copyCode(account) }
        }
        .contextMenu { menuItems }
        .accessibilityElement(children: .contain)
    }

    private var menu: some View {
        Menu { menuItems } label: {
            Image(systemName: "ellipsis").font(.system(size: 17, weight: .bold)).foregroundColor(c.textSecondary)
                .frame(width: 40, height: 40)
        }
        .accessibilityLabel("More options")
    }

    @ViewBuilder
    private var menuItems: some View {
        if account.type == .totp || model.currentCode(account) != nil {
            Button { model.copyCode(account) } label: { Label("Copy code", systemImage: "doc.on.doc") }
        }
        Button(action: onDetails) { Label("Details", systemImage: "info.circle") }
        Button(action: onEdit) { Label("Edit", systemImage: "pencil") }
        Button { model.toggleFavorite(account) } label: {
            Label(account.favorite ? "Remove favorite" : "Add to favorites", systemImage: account.favorite ? "star.slash" : "star")
        }
        if canReorder {
            Button { model.move(account, up: true) } label: { Label("Move up", systemImage: "arrow.up") }
            Button { model.move(account, up: false) } label: { Label("Move down", systemImage: "arrow.down") }
        }
        Button(role: .destructive, action: onDelete) { Label("Delete", systemImage: "trash") }
    }

    private func roundButton(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 16, weight: .semibold)).foregroundColor(c.accent)
                .frame(width: 38, height: 38)
                .background(c.accent.opacity(0.14))
                .clipShape(Circle())
        }
        .buttonStyle(PressableStyle())
        .accessibilityLabel(label)
    }
}
