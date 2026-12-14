package com.secureauth.authenticator.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.secureauth.authenticator.desktop.platform.AppPaths
import com.secureauth.authenticator.desktop.platform.WindowsNative
import com.secureauth.authenticator.desktop.ui.AddAccountScreen
import com.secureauth.authenticator.desktop.ui.BackupScreen
import com.secureauth.authenticator.desktop.ui.DashboardScreen
import com.secureauth.authenticator.desktop.ui.EditAccountScreen
import com.secureauth.authenticator.desktop.ui.LocalAppWindow
import com.secureauth.authenticator.desktop.ui.SettingsScreen
import com.secureauth.authenticator.desktop.ui.SetupScreen
import com.secureauth.authenticator.desktop.ui.ToastHost
import com.secureauth.authenticator.desktop.ui.UnlockScreen
import com.secureauth.authenticator.ui.components.AppBackground
import com.secureauth.authenticator.ui.components.BrandLogo
import com.secureauth.authenticator.ui.theme.SecureAuthTheme
import com.secureauth.authenticator.ui.theme.SecureTheme
import com.secureauth.authenticator.utils.ThemeMode
import kotlinx.coroutines.delay
import java.awt.Dimension
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

const val APP_VERSION = "1.0.0"

internal sealed interface Screen {
    data object Accounts : Screen
    data object Add : Screen
    data class Edit(val id: Long) : Screen
    data object Backup : Screen
    data object Settings : Screen
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() = application {
    val scope = rememberCoroutineScope()
    val state = remember { AppState(AppPaths.dataDir, scope, APP_VERSION) }
    val windowState = rememberWindowState(size = DpSize(1120.dp, 780.dp), position = WindowPosition(Alignment.Center))

    fun quit() {
        state.lock()
        state.clipboard.clearIfOurs()
        exitApplication()
    }

    Window(
        onCloseRequest = ::quit,
        state = windowState,
        title = "Secure Authenticator",
        icon = painterResource("icon.png"),
        onPreviewKeyEvent = {
            state.onUserActivity()
            if (it.type == KeyEventType.KeyDown && it.isCtrlPressed && it.key == Key.L && state.phase == Phase.UNLOCKED) {
                state.lock(); true
            } else false
        },
    ) {
        val settings by state.settings.settings.collectAsState()

        DisposableEffect(window) {
            window.minimumSize = Dimension(820, 600)
            WindowsNative.ownerWindow = window
            val listener = object : WindowAdapter() {
                override fun windowIconified(e: WindowEvent) = state.onMinimized()
                override fun windowDeiconified(e: WindowEvent) = state.onRestored()
            }
            window.addWindowListener(listener)
            onDispose { window.removeWindowListener(listener); WindowsNative.ownerWindow = null }
        }
        // Keep the window out of screenshots, recordings and screen sharing (Windows only).
        LaunchedEffect(settings.secureScreen) {
            delay(100)
            WindowsNative.setCaptureProtection(window, settings.secureScreen)
        }

        val dark = when (settings.themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
        CompositionLocalProvider(LocalAppWindow provides window) {
            SecureAuthTheme(darkTheme = dark) {
                AppBackground(
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                state.onUserActivity()
                            }
                        }
                    },
                ) {
                    when (state.phase) {
                        Phase.SETUP -> SetupScreen(state)
                        Phase.LOCKED -> UnlockScreen(state)
                        Phase.UNLOCKED -> Shell(state, hideWindowWhile = { work ->
                            // Hide this window so it isn't in the screenshot, then bring it back.
                            window.isVisible = false
                            try {
                                delay(450)
                                work()
                            } finally {
                                window.isVisible = true
                                window.toFront()
                                WindowsNative.setCaptureProtection(window, state.settings.current.secureScreen)
                            }
                        })
                    }
                    ToastHost(state.toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp))
                }
            }
        }
    }
}

@Composable
internal fun Shell(state: AppState, hideWindowWhile: suspend (suspend () -> List<String>) -> List<String>, initial: Screen = Screen.Accounts) {
    var screen by remember { mutableStateOf(initial) }
    Row(Modifier.fillMaxSize()) {
        Sidebar(screen, onSelect = { screen = it }, onLock = state::lock)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (val s = screen) {
                Screen.Accounts -> DashboardScreen(state, onAdd = { screen = Screen.Add }, onEdit = { screen = Screen.Edit(it.id) })
                Screen.Add -> AddAccountScreen(state, hideWindowWhile, onDone = { screen = Screen.Accounts })
                is Screen.Edit -> {
                    val account = state.accounts.firstOrNull { it.id == s.id }
                    if (account == null) screen = Screen.Accounts
                    else EditAccountScreen(state, account, onDone = { screen = Screen.Accounts })
                }
                Screen.Backup -> BackupScreen(state)
                Screen.Settings -> SettingsScreen(state)
            }
        }
    }
}

@Composable
private fun Sidebar(current: Screen, onSelect: (Screen) -> Unit, onLock: () -> Unit) {
    val c = SecureTheme.colors
    Column(
        Modifier.width(248.dp).fillMaxHeight().background(c.surface.copy(alpha = if (c.isDark) 0.7f else 0.9f)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 22.dp)) {
            BrandLogo(size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Secure", style = MaterialTheme.typography.titleSmall, color = c.textPrimary, fontWeight = FontWeight.Bold)
                Text("Authenticator", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            }
        }
        NavItem(Icons.Rounded.Shield, "Accounts", current == Screen.Accounts || current is Screen.Edit) { onSelect(Screen.Accounts) }
        NavItem(Icons.Rounded.AddCircle, "Add account", current == Screen.Add) { onSelect(Screen.Add) }
        NavItem(Icons.Rounded.Backup, "Backup & restore", current == Screen.Backup) { onSelect(Screen.Backup) }
        NavItem(Icons.Rounded.Settings, "Settings", current == Screen.Settings) { onSelect(Screen.Settings) }
        Spacer(Modifier.weight(1f))
        NavItem(Icons.Rounded.Lock, "Lock now", false, tint = c.warning, onClick = onLock)
        Text("Ctrl+L", style = MaterialTheme.typography.labelSmall, color = c.textSecondary, modifier = Modifier.padding(start = 48.dp))
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, tint: Color? = null, onClick: () -> Unit) {
    val c = SecureTheme.colors
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp))
            .background(if (selected) c.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint ?: if (selected) c.accent else c.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = if (selected) c.textPrimary else c.textSecondary, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
