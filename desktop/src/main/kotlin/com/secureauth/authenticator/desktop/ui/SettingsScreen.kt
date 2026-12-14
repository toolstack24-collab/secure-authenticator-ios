package com.secureauth.authenticator.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ScreenLockLandscape
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.desktop.AppState
import com.secureauth.authenticator.desktop.platform.AppPaths
import com.secureauth.authenticator.desktop.vault.VaultStore
import com.secureauth.authenticator.ui.components.ChoiceChips
import com.secureauth.authenticator.ui.components.ConfirmDialog
import com.secureauth.authenticator.ui.components.GlassCard
import com.secureauth.authenticator.ui.components.GradientButton
import com.secureauth.authenticator.ui.components.ScreenTopBar
import com.secureauth.authenticator.ui.components.SectionHeader
import com.secureauth.authenticator.ui.components.SettingsRow
import com.secureauth.authenticator.ui.components.SwitchRow
import com.secureauth.authenticator.ui.theme.SecureTheme
import com.secureauth.authenticator.utils.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(state: AppState) {
    val c = SecureTheme.colors
    val s by state.settings.settings.collectAsState()
    var changePassword by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    fun update(t: (com.secureauth.authenticator.utils.AppSettings) -> com.secureauth.authenticator.utils.AppSettings) = state.settings.update(t)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTopBar("Settings")
        PageColumn {
            Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ScoreCard(state.securityScore())

                SectionHeader("Appearance")
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Theme", color = c.textPrimary, modifier = Modifier.weight(1f))
                        ChoiceChips(ThemeMode.entries, s.themeMode, { it.name.lowercase().replaceFirstChar(Char::uppercase) }, { m -> update { it.copy(themeMode = m) } })
                    }
                }

                SectionHeader("Locking")
                GlassCard(Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                    OptionRow(Icons.Rounded.Timer, "Lock after inactivity", listOf(60 to "1 min", 120 to "2 min", 300 to "5 min", 900 to "15 min", 0 to "Never"),
                        s.inactivityLockSeconds) { v -> update { it.copy(inactivityLockSeconds = v) } }
                    OptionRow(Icons.Rounded.Minimize, "Lock when minimized", listOf(0 to "Immediately", 60 to "After 1 min", 300 to "After 5 min", -1 to "Never"),
                        s.lockOnBackgroundSeconds) { v -> update { it.copy(lockOnBackgroundSeconds = v) } }
                    SettingsRow(Icons.Rounded.Key, "Change master password", "Re-encrypts the vault with a new password", onClick = { changePassword = true })
                }

                SectionHeader("Privacy")
                GlassCard(Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                    OptionRow(Icons.Rounded.ContentPaste, "Clear copied codes", listOf(15 to "15 s", 30 to "30 s", 60 to "60 s", 0 to "Never"),
                        s.clipboardClearSeconds) { v -> update { it.copy(clipboardClearSeconds = v) } }
                    SwitchRow(Icons.Rounded.VisibilityOff, "Hide codes until clicked", "Useful when sharing your screen", s.hideCodes, { v -> update { it.copy(hideCodes = v) } })
                    SwitchRow(Icons.Rounded.ScreenLockLandscape, "Screen-capture protection",
                        "Window appears blank in screenshots, recordings and screen sharing (Windows 10 2004 or later)",
                        s.secureScreen, { v -> update { it.copy(secureScreen = v) } })
                }

                SectionHeader("About")
                GlassCard(Modifier.fillMaxWidth(), contentPadding = 8.dp) {
                    SettingsRow(Icons.Rounded.Info, "About & privacy", "Version ${state.appVersion}", onClick = { about = true })
                    SettingsRow(Icons.Rounded.DeleteForever, "Erase all data", "Delete the vault and settings from this computer", tint = c.error, onClick = { erase = true })
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (changePassword) ChangePasswordDialog(state) { changePassword = false }
    if (erase) ConfirmDialog(
        title = "Erase all data?",
        text = "Every account and setting on this computer is permanently deleted. Accounts can only come back from an encrypted backup file.",
        confirmText = "Erase everything", destructive = true,
        onConfirm = { erase = false; state.eraseEverything() },
        onDismiss = { erase = false },
    )
    if (about) AlertDialog(
        onDismissRequest = { about = false },
        confirmButton = { TextButton(onClick = { about = false }) { Text("Close") } },
        title = { Text("Secure Authenticator ${state.appVersion}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("• Works completely offline. It never connects to the internet and has no analytics or tracking.")
                Text("• Accounts are stored only on this computer, in an encrypted vault (AES-256-GCM, key derived from your master password with Argon2id).")
                Text("• Copied codes are kept out of Windows clipboard history and cloud clipboard sync.")
                Text("• Data folder: ${AppPaths.dataDir.absolutePath}")
            }
        },
    )
}

@Composable
private fun OptionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, options: List<Pair<Int, String>>, value: Int, onSelect: (Int) -> Unit) {
    val c = SecureTheme.colors
    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(icon, null, tint = c.accent)
            Spacer(Modifier.width(12.dp))
            Text(title, color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(6.dp))
        val selected = options.firstOrNull { it.first == value } ?: options.first()
        ChoiceChips(options, selected, { it.second }, { onSelect(it.first) }, Modifier.padding(start = 36.dp))
    }
}

@Composable
private fun ScoreCard(score: AppState.Score) {
    val c = SecureTheme.colors
    val pct = (score.value * 100).toInt()
    val color = when {
        pct >= 90 -> c.success
        pct >= 70 -> c.cyan
        else -> c.warning
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Security score", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(if (score.tips.isEmpty()) "Everything recommended is turned on." else "A few changes would improve it.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Text("$pct%", style = MaterialTheme.typography.headlineMedium, color = color, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(progress = { score.value }, color = color, trackColor = c.textSecondary.copy(alpha = 0.18f),
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
        if (score.tips.isNotEmpty()) Spacer(Modifier.height(10.dp))
        score.tips.forEach { tip ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                androidx.compose.material3.Icon(Icons.Rounded.Lightbulb, null, tint = c.warning, modifier = Modifier.padding(end = 8.dp))
                Text(tip, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
            }
        }
        if (score.tips.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            androidx.compose.material3.Icon(Icons.Rounded.CheckCircle, null, tint = c.success, modifier = Modifier.padding(end = 8.dp))
            Text("Keep your master password and backup password somewhere safe.", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        }
    }
}

@Composable
private fun ChangePasswordDialog(state: AppState, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!state.busy) onClose() },
        title = { Text("Change master password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(400.dp)) {
                PasswordField(current, { current = it; error = null }, "Current password")
                PasswordField(new, { new = it; error = null }, "New password (at least ${VaultStore.MIN_PASSWORD_LENGTH} characters)")
                StrengthMeter(new)
                PasswordField(confirm, { confirm = it; error = null }, "Confirm new password", error = error)
            }
        },
        confirmButton = {
            GradientButton("Change password", {
                scope.launch {
                    error = state.changeMasterPassword(current.toCharArray(), new.toCharArray(), confirm.toCharArray())
                    if (error == null) onClose()
                }
            }, loading = state.busy, enabled = current.isNotEmpty() && new.isNotEmpty())
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !state.busy) { Text("Cancel") } },
    )
}
