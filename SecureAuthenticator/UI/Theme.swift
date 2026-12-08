import SwiftUI

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB,
                  red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255,
                  opacity: alpha)
    }

    /// From an Android-style 0xAARRGGBB value (as stored in backups).
    init(argb: Int64) {
        let v = UInt32(truncatingIfNeeded: argb)
        self.init(hex: v & 0xFFFFFF, alpha: Double((v >> 24) & 0xFF) / 255)
    }
}

enum Palette {
    static let midnight = Color(hex: 0x080B18)
    static let deepNavy = Color(hex: 0x11162A)
    static let cardNavy = Color(hex: 0x171D32)
    static let indigo = Color(hex: 0x6557FF)
    static let cyan = Color(hex: 0x00C8FF)
    static let violet = Color(hex: 0xA855F7)
    static let mist = Color(hex: 0xA6AEC5)
    static let success = Color(hex: 0x18C99A)
    static let warning = Color(hex: 0xFFB547)
    static let error = Color(hex: 0xFF5364)

    static let lightBackground = Color(hex: 0xF4F6FC)
    static let lightSurface = Color(hex: 0xEAEEF8)
    static let ink = Color(hex: 0x0D1224)
    static let slate = Color(hex: 0x5B6480)

    /// Same choices, in the same order, as the Android app.
    static let accountColorChoices: [Int64] = [
        0xFF6557FF, 0xFF00C8FF, 0xFFA855F7, 0xFF18C99A, 0xFFFFB547,
        0xFFFF5364, 0xFFFF7AC6, 0xFF3B82F6, 0xFF14B8A6, 0xFFF97316,
    ]
}

struct SecureColors {
    let isDark: Bool
    let background: Color
    let surface: Color
    let card: Color
    let cardBorder: Color
    let textPrimary: Color
    let textSecondary: Color
    let accent: Color
    let cyan: Color
    let violet: Color
    let success: Color
    let warning: Color
    let error: Color
    let divider: Color

    var accentGradient: LinearGradient {
        LinearGradient(colors: [accent, violet], startPoint: .topLeading, endPoint: .bottomTrailing)
    }
    var heroGradient: LinearGradient {
        LinearGradient(colors: [cyan, accent, violet], startPoint: .topLeading, endPoint: .bottomTrailing)
    }

    static let dark = SecureColors(
        isDark: true, background: Palette.midnight, surface: Palette.deepNavy, card: Palette.cardNavy,
        cardBorder: Color.white.opacity(0.07), textPrimary: .white, textSecondary: Palette.mist,
        accent: Palette.indigo, cyan: Palette.cyan, violet: Palette.violet, success: Palette.success,
        warning: Palette.warning, error: Palette.error, divider: Color.white.opacity(0.08))

    static let light = SecureColors(
        isDark: false, background: Palette.lightBackground, surface: Palette.lightSurface, card: .white,
        cardBorder: Palette.ink.opacity(0.08), textPrimary: Palette.ink, textSecondary: Palette.slate,
        accent: Palette.indigo, cyan: Color(hex: 0x0096C7), violet: Palette.violet, success: Color(hex: 0x0FA37F),
        warning: Color(hex: 0xD98A00), error: Color(hex: 0xE5384A), divider: Palette.ink.opacity(0.08))
}

private struct SecureColorsKey: EnvironmentKey {
    static let defaultValue = SecureColors.dark
}

extension EnvironmentValues {
    var colors: SecureColors {
        get { self[SecureColorsKey.self] }
        set { self[SecureColorsKey.self] = newValue }
    }
}

/// Picks the palette from the effective colour scheme.
struct ThemedContainer<Content: View>: View {
    @Environment(\.colorScheme) private var scheme
    @ViewBuilder var content: Content

    var body: some View {
        content
            .environment(\.colors, scheme == .dark ? .dark : .light)
            .tint(Palette.indigo)
    }
}

enum AppFont {
    static func title(_ size: CGFloat = 28) -> Font { .system(size: size, weight: .bold, design: .rounded) }
    static func code(_ size: CGFloat = 34) -> Font { .system(size: size, weight: .semibold, design: .monospaced) }
}
