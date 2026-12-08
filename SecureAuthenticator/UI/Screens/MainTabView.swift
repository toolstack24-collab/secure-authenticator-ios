import SwiftUI

enum MainTab: Hashable { case codes, security, settings }

struct MainTabView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.colors) private var c
    @State private var tab: MainTab = .codes

    var body: some View {
        ZStack(alignment: .bottom) {
            Group {
                switch tab {
                case .codes: NavigationStack { DashboardView() }
                case .security: NavigationStack { SecurityView() }
                case .settings: NavigationStack { SettingsView() }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            BottomBar(tab: $tab)
        }
        .ignoresSafeArea(.keyboard)
    }
}

private struct BottomBar: View {
    @Binding var tab: MainTab
    @Environment(\.colors) private var c

    var body: some View {
        HStack(spacing: 0) {
            item(.codes, "Codes", "square.grid.2x2.fill")
            item(.security, "Security", "lock.shield.fill")
            item(.settings, "Settings", "gearshape.fill")
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(.ultraThinMaterial)
        .background(c.surface.opacity(0.85))
        .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 26, style: .continuous).stroke(c.cardBorder, lineWidth: 1))
        .shadow(color: .black.opacity(c.isDark ? 0.4 : 0.1), radius: 20, y: 10)
        .padding(.horizontal, 20)
        .padding(.bottom, 6)
    }

    private func item(_ t: MainTab, _ title: String, _ icon: String) -> some View {
        let selected = tab == t
        return Button {
            withAnimation(.spring(response: 0.3, dampingFraction: 0.8)) { tab = t }
        } label: {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 19, weight: .semibold))
                Text(title).font(.system(size: 11, weight: .semibold))
            }
            .foregroundColor(selected ? .white : c.textSecondary)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(
                Group {
                    if selected {
                        RoundedRectangle(cornerRadius: 18, style: .continuous).fill(c.accentGradient)
                    }
                }
            )
        }
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
