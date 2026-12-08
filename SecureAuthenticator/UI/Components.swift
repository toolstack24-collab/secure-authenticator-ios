import SwiftUI

// MARK: - Brand

/// The Secure Authenticator mark: a shield designed on a 40 x 52 grid (same path as Android).
struct ShieldShape: Shape {
    func path(in rect: CGRect) -> Path {
        let s = min(rect.width / 40, rect.height / 52)
        let ox = rect.minX + (rect.width - 40 * s) / 2
        let oy = rect.minY + (rect.height - 52 * s) / 2
        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: ox + x * s, y: oy + y * s) }
        var path = Path()
        path.move(to: p(20, 0))
        path.addLine(to: p(40, 7.5))
        path.addLine(to: p(40, 24))
        path.addCurve(to: p(20, 52), control1: p(40, 37), control2: p(31.5, 47.5))
        path.addCurve(to: p(0, 24), control1: p(8.5, 47.5), control2: p(0, 37))
        path.addLine(to: p(0, 7.5))
        path.closeSubpath()
        return path
    }
}

private struct ShieldBevel: Shape {
    func path(in rect: CGRect) -> Path {
        let s = min(rect.width / 40, rect.height / 52)
        let ox = rect.minX + (rect.width - 40 * s) / 2
        let oy = rect.minY + (rect.height - 52 * s) / 2
        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: ox + x * s, y: oy + y * s) }
        var path = Path()
        path.move(to: p(20, 3.5))
        path.addLine(to: p(37, 10))
        path.addLine(to: p(37, 24))
        path.addCurve(to: p(20, 48.5), control1: p(37, 35.3), control2: p(29.8, 44.4))
        path.closeSubpath()
        return path
    }
}

private struct Keyhole: Shape {
    func path(in rect: CGRect) -> Path {
        let s = min(rect.width / 40, rect.height / 52)
        let ox = rect.minX + (rect.width - 40 * s) / 2
        let oy = rect.minY + (rect.height - 52 * s) / 2
        func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: ox + x * s, y: oy + y * s) }
        var path = Path()
        path.addEllipse(in: CGRect(x: ox + 14 * s, y: oy + 10 * s, width: 12 * s, height: 12 * s))
        path.move(to: p(17.2, 20))
        path.addLine(to: p(22.8, 20))
        path.addLine(to: p(24.5, 34))
        path.addLine(to: p(15.5, 34))
        path.closeSubpath()
        return path
    }
}

struct BrandLogo: View {
    var size: CGFloat = 40
    @Environment(\.colors) private var c

    var body: some View {
        ZStack {
            ShieldShape().fill(c.heroGradient)
            ShieldBevel().fill(Color.white.opacity(0.15))
            Keyhole().fill(Color.white)
        }
        .frame(width: size, height: size * 1.3)
        .accessibilityHidden(true)
    }
}

struct EmptyIllustration: View {
    var size: CGFloat = 180
    @Environment(\.colors) private var c

    var body: some View {
        ZStack {
            Circle().fill(RadialGradient(colors: [c.accent.opacity(0.30), .clear], center: .center, startRadius: 0, endRadius: size / 2))
            Ellipse()
                .stroke(LinearGradient(colors: [c.cyan.opacity(0.8), c.violet.opacity(0.15)], startPoint: .leading, endPoint: .trailing), lineWidth: 2)
                .frame(width: size * 0.9, height: size * 0.26)
            BrandLogo(size: size * 0.36)
            ForEach(Array([(0.18, 0.20, 3.0), (0.84, 0.16, 2.4), (0.88, 0.76, 3.4), (0.12, 0.82, 2.2)].enumerated()), id: \.offset) { _, d in
                Circle().fill(c.cyan.opacity(0.85))
                    .frame(width: d.2 * 2, height: d.2 * 2)
                    .position(x: size * d.0, y: size * d.1)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

// MARK: - Buttons & cards

struct GradientButton: View {
    let title: String
    var systemImage: String? = nil
    var enabled = true
    var loading = false
    let action: () -> Void
    @Environment(\.colors) private var c

    var body: some View {
        Button(action: action) {
            HStack(spacing: 10) {
                if loading {
                    ProgressView().tint(.white)
                } else if let systemImage {
                    Image(systemName: systemImage).font(.system(size: 17, weight: .semibold))
                }
                Text(title).font(.system(size: 17, weight: .semibold, design: .rounded))
            }
            .foregroundColor(.white)
            .frame(maxWidth: .infinity, minHeight: 56)
            .background(c.accentGradient.opacity(enabled ? 1 : 0.4))
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .shadow(color: c.accent.opacity(enabled ? 0.35 : 0), radius: 16, y: 8)
        }
        .disabled(!enabled || loading)
        .buttonStyle(PressableStyle())
    }
}

struct SecondaryButton: View {
    let title: String
    var systemImage: String? = nil
    var tint: Color? = nil
    let action: () -> Void
    @Environment(\.colors) private var c

    var body: some View {
        Button(action: action) {
            HStack(spacing: 10) {
                if let systemImage { Image(systemName: systemImage) }
                Text(title).font(.system(size: 16, weight: .semibold, design: .rounded))
            }
            .foregroundColor(tint ?? c.textPrimary)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(c.card)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(c.cardBorder, lineWidth: 1))
        }
        .buttonStyle(PressableStyle())
    }
}

struct PressableStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.spring(response: 0.25, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

struct CardModifier: ViewModifier {
    var padding: CGFloat = 18
    @Environment(\.colors) private var c

    func body(content: Content) -> some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(c.card.opacity(c.isDark ? 0.9 : 1))
            .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(c.cardBorder, lineWidth: 1))
    }
}

extension View {
    func secureCard(padding: CGFloat = 18) -> some View { modifier(CardModifier(padding: padding)) }

    /// Full-screen themed background with a soft glow at the top.
    func screenBackground() -> some View { modifier(ScreenBackground()) }
}

struct ScreenBackground: ViewModifier {
    @Environment(\.colors) private var c
    func body(content: Content) -> some View {
        content.background(
            ZStack(alignment: .top) {
                c.background
                RadialGradient(colors: [c.accent.opacity(c.isDark ? 0.22 : 0.10), .clear], center: .topLeading, startRadius: 0, endRadius: 420)
                RadialGradient(colors: [c.violet.opacity(c.isDark ? 0.14 : 0.06), .clear], center: .topTrailing, startRadius: 0, endRadius: 360)
            }
            .ignoresSafeArea()
        )
    }
}

struct SectionTitle: View {
    let text: String
    @Environment(\.colors) private var c
    var body: some View {
        Text(text.uppercased())
            .font(.system(size: 12, weight: .bold, design: .rounded))
            .tracking(1.2)
            .foregroundColor(c.textSecondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 4)
            .padding(.top, 8)
    }
}

struct IconBadge: View {
    let systemImage: String
    var tint: Color
    var size: CGFloat = 38
    var body: some View {
        Image(systemName: systemImage)
            .font(.system(size: size * 0.45, weight: .semibold))
            .foregroundColor(tint)
            .frame(width: size, height: size)
            .background(tint.opacity(0.15))
            .clipShape(RoundedRectangle(cornerRadius: size * 0.32, style: .continuous))
    }
}

/// A tappable settings row with icon, title, optional subtitle and trailing content.
struct SettingsRow<Trailing: View>: View {
    let icon: String
    var tint: Color? = nil
    let title: String
    var subtitle: String? = nil
    @ViewBuilder var trailing: Trailing
    @Environment(\.colors) private var c

    var body: some View {
        HStack(spacing: 14) {
            IconBadge(systemImage: icon, tint: tint ?? c.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.system(size: 16, weight: .semibold)).foregroundColor(c.textPrimary)
                if let subtitle {
                    Text(subtitle).font(.system(size: 13)).foregroundColor(c.textSecondary).fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: 8)
            trailing
        }
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}

extension SettingsRow where Trailing == AnyView {
    init(icon: String, tint: Color? = nil, title: String, subtitle: String? = nil, chevron: Bool = true) {
        self.icon = icon
        self.tint = tint
        self.title = title
        self.subtitle = subtitle
        self.trailing = AnyView(Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundColor(.secondary).opacity(chevron ? 1 : 0))
    }
}

/// Themed text field container.
struct FieldBox<Content: View>: View {
    let label: String
    var error: String? = nil
    @ViewBuilder var content: Content
    @Environment(\.colors) private var c

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.system(size: 13, weight: .semibold)).foregroundColor(c.textSecondary)
            content
                .padding(.horizontal, 16)
                .frame(minHeight: 54)
                .background(c.surface)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(error == nil ? c.cardBorder : c.error, lineWidth: 1))
                .foregroundColor(c.textPrimary)
            if let error {
                Text(error).font(.system(size: 12)).foregroundColor(c.error)
            }
        }
    }
}

// MARK: - Toast

struct ToastMessage: Equatable, Identifiable {
    let id = UUID()
    let text: String
    var systemImage: String = "checkmark.circle.fill"
    var isError = false
}

struct ToastView: View {
    let toast: ToastMessage
    @Environment(\.colors) private var c
    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: toast.systemImage).foregroundColor(toast.isError ? c.error : c.success)
            Text(toast.text).font(.system(size: 15, weight: .semibold)).foregroundColor(c.textPrimary)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .background(.ultraThinMaterial)
        .background(c.surface.opacity(0.8))
        .clipShape(Capsule())
        .overlay(Capsule().stroke(c.cardBorder, lineWidth: 1))
        .shadow(color: .black.opacity(0.25), radius: 18, y: 8)
    }
}

// MARK: - OTP visuals

struct AccountIcon: Identifiable {
    let key: String
    let symbol: String
    var id: String { key }
}

/// Built-in icons (same keys as Android; no network logos, everything is bundled).
enum AccountIcons {
    static let all: [AccountIcon] = [
        .init(key: "shield", symbol: "shield.fill"), .init(key: "mail", symbol: "envelope.fill"),
        .init(key: "cloud", symbol: "cloud.fill"), .init(key: "code", symbol: "chevron.left.forwardslash.chevron.right"),
        .init(key: "work", symbol: "briefcase.fill"), .init(key: "bank", symbol: "building.columns.fill"),
        .init(key: "crypto", symbol: "bitcoinsign.circle.fill"), .init(key: "shop", symbol: "bag.fill"),
        .init(key: "game", symbol: "gamecontroller.fill"), .init(key: "chat", symbol: "bubble.left.and.bubble.right.fill"),
        .init(key: "school", symbol: "graduationcap.fill"), .init(key: "server", symbol: "server.rack"),
        .init(key: "key", symbol: "key.fill"), .init(key: "lock", symbol: "lock.fill"), .init(key: "web", symbol: "globe"),
    ]

    static func symbol(for key: String?) -> String? {
        guard let key else { return nil }
        return all.first { $0.key == key }?.symbol
    }
}

enum OtpFormat {
    /// Java's String.hashCode, so an account gets the same default colour on both platforms.
    static func javaHash(_ s: String) -> Int32 {
        var h: Int32 = 0
        for u in s.utf16 { h = h &* 31 &+ Int32(u) }
        return h
    }

    static func defaultColorArgb(_ a: Account) -> Int64 {
        let n = Int32(Palette.accountColorChoices.count)
        var idx = javaHash((a.issuer + a.accountName).lowercased()) % n
        if idx < 0 { idx += n }
        return Palette.accountColorChoices[Int(idx)]
    }

    static func color(_ a: Account) -> Color { Color(argb: a.colorArgb ?? defaultColorArgb(a)) }

    static func initials(_ title: String) -> String {
        let base = title.trimmingCharacters(in: .whitespaces).components(separatedBy: "@").first ?? ""
        let words = base.components(separatedBy: CharacterSet(charactersIn: " \t._@-")).filter { !$0.isEmpty }
        switch words.count {
        case 0: return "?"
        case 1: return String(words[0].prefix(2)).uppercased()
        default: return (String(words[0].prefix(1)) + String(words[1].prefix(1))).uppercased()
        }
    }

    /// 6 -> "123 456", 7 -> "123 4567", 8 -> "1234 5678".
    static func format(_ code: String) -> String {
        let chars = Array(code)
        switch chars.count {
        case 6, 7: return String(chars[0..<3]) + " " + String(chars[3...])
        case 8: return String(chars[0..<4]) + " " + String(chars[4...])
        default: return code
        }
    }

    static func masked(_ digits: Int) -> String { format(String(repeating: "•", count: digits)) }
}

struct AccountAvatar: View {
    let account: Account
    var size: CGFloat = 46

    var body: some View {
        let base = OtpFormat.color(account)
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.3, style: .continuous)
                .fill(LinearGradient(colors: [base, base.opacity(0.55)], startPoint: .topLeading, endPoint: .bottomTrailing))
            if let symbol = AccountIcons.symbol(for: account.iconKey) {
                Image(systemName: symbol).font(.system(size: size * 0.42, weight: .semibold)).foregroundColor(.white)
            } else {
                Text(OtpFormat.initials(account.displayTitle))
                    .font(.system(size: size * 0.36, weight: .bold, design: .rounded))
                    .foregroundColor(.white)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Circular countdown; `progress` is the fraction of the validity window left.
struct CountdownRing: View {
    let progress: Double
    let secondsLeft: Int
    var size: CGFloat = 44
    var lineWidth: CGFloat = 4
    @Environment(\.colors) private var c

    var body: some View {
        let urgent = secondsLeft <= 5
        ZStack {
            Circle().stroke(c.textSecondary.opacity(0.18), lineWidth: lineWidth)
            Circle()
                .trim(from: 0, to: max(0, min(1, progress)))
                .stroke(urgent ? AnyShapeStyle(c.error) : AnyShapeStyle(AngularGradient(colors: [c.cyan, c.accent, c.violet, c.cyan], center: .center)),
                        style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .animation(.linear(duration: 1), value: progress)
            Text("\(secondsLeft)")
                .font(.system(size: size * 0.32, weight: .bold, design: .rounded))
                .foregroundColor(urgent ? c.error : c.textPrimary)
                .monospacedDigit()
        }
        .frame(width: size, height: size)
        .accessibilityLabel("\(secondsLeft) seconds left")
    }
}

// MARK: - PIN

struct PinDots: View {
    let count: Int
    var length: Int = PinManager.pinLength
    var error = false
    @Environment(\.colors) private var c

    var body: some View {
        HStack(spacing: 16) {
            ForEach(0..<length, id: \.self) { i in
                Circle()
                    .fill(i < count ? AnyShapeStyle(c.accentGradient) : AnyShapeStyle(Color.clear))
                    .overlay(Circle().stroke(error ? c.error : (i < count ? c.accent : c.textSecondary.opacity(0.5)), lineWidth: 2))
                    .frame(width: 16, height: 16)
                    .scaleEffect(i < count ? 1.1 : 1)
                    .animation(.spring(response: 0.25, dampingFraction: 0.6), value: count)
            }
        }
        .accessibilityElement()
        .accessibilityLabel("\(count) of \(length) digits entered")
    }
}

struct PinPad: View {
    var biometricSymbol: String? = nil
    var enabled = true
    let onDigit: (Character) -> Void
    let onDelete: () -> Void
    var onBiometric: (() -> Void)? = nil
    @Environment(\.colors) private var c

    private let rows: [[String]] = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], ["bio", "0", "del"]]

    var body: some View {
        VStack(spacing: 14) {
            ForEach(rows, id: \.self) { row in
                HStack(spacing: 22) {
                    ForEach(row, id: \.self) { key in keyView(key) }
                }
            }
        }
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.5)
    }

    @ViewBuilder
    private func keyView(_ key: String) -> some View {
        switch key {
        case "bio":
            if let biometricSymbol, let onBiometric {
                Button(action: onBiometric) {
                    Image(systemName: biometricSymbol).font(.system(size: 28)).foregroundColor(c.accent)
                        .frame(width: 76, height: 76)
                }
                .accessibilityLabel("Unlock with biometrics")
            } else {
                Color.clear.frame(width: 76, height: 76)
            }
        case "del":
            Button(action: onDelete) {
                Image(systemName: "delete.left").font(.system(size: 24)).foregroundColor(c.textSecondary)
                    .frame(width: 76, height: 76)
            }
            .accessibilityLabel("Delete")
        default:
            Button { onDigit(Character(key)) } label: {
                Text(key)
                    .font(.system(size: 30, weight: .medium, design: .rounded))
                    .foregroundColor(c.textPrimary)
                    .frame(width: 76, height: 76)
                    .background(c.card)
                    .clipShape(Circle())
                    .overlay(Circle().stroke(c.cardBorder, lineWidth: 1))
            }
            .buttonStyle(PressableStyle())
        }
    }
}
