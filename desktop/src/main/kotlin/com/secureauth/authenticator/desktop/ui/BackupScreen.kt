package com.secureauth.authenticator.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.backup.BackupFormat
import com.secureauth.authenticator.backup.RestorePreviewItem
import com.secureauth.authenticator.desktop.AppState
import com.secureauth.authenticator.ui.components.GlassCard
import com.secureauth.authenticator.ui.components.GradientButton
import com.secureauth.authenticator.ui.components.IconBadge
import com.secureauth.authenticator.ui.components.InfoBanner
import com.secureauth.authenticator.ui.components.ScreenTopBar
import com.secureauth.authenticator.ui.components.SecondaryButton
import com.secureauth.authenticator.ui.components.StatusChip
import com.secureauth.authenticator.ui.theme.SecureTheme
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun BackupScreen(state: AppState) {
    val c = SecureTheme.colors
    val settings by state.settings.settings.collectAsState()
    var preview by remember { mutableStateOf<List<RestorePreviewItem>?>(null) }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTopBar("Backup & restore")
        PageColumn {
            Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val p = preview
                if (p != null) {
                    RestorePreview(state, p, onClose = { preview = null })
                } else {
                    InfoBanner(
                        if (settings.lastBackupAt > 0) "Last backup: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(settings.lastBackupAt))
                        else "You haven't made a backup yet. If this computer fails, accounts without a backup are lost.",
                        if (settings.lastBackupAt > 0) Icons.Rounded.Info else Icons.Rounded.Warning,
                        if (settings.lastBackupAt > 0) c.success else c.warning,
                    )
                    ExportCard(state)
                    ImportCard(state) { preview = it }
                }
            }
        }
    }
}

@Composable
private fun ExportCard(state: AppState) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    val window = LocalAppWindow.current
    var pw by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Save, c.accent)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Create encrypted backup", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("Saves all accounts to a .sabackup file protected by a password you choose. Works with the Android and iPhone apps too.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
        Spacer(Modifier.height(14.dp))
        PasswordField(pw, { pw = it; error = null }, "Backup password")
        Spacer(Modifier.height(6.dp))
        StrengthMeter(pw)
        Spacer(Modifier.height(6.dp))
        PasswordField(confirm, { confirm = it; error = null }, "Confirm backup password", error = error)
        Spacer(Modifier.height(10.dp))
        GradientButton("Save backup file…", {
            when {
                pw.length < BackupFormat.MIN_PASSWORD_LENGTH -> error = "Use at least ${BackupFormat.MIN_PASSWORD_LENGTH} characters"
                pw != confirm -> error = "Passwords don't match"
                state.accounts.isEmpty() -> error = "There are no accounts to back up yet"
                else -> {
                    val name = "SecureAuthenticator-" + SimpleDateFormat("yyyy-MM-dd").format(Date()) + ".sabackup"
                    var file = FileDialogs.save(window, "Save encrypted backup", name) ?: return@GradientButton
                    if (!file.name.endsWith(".sabackup")) file = File(file.parentFile, file.name + ".sabackup")
                    scope.launch {
                        error = state.exportBackup(file, pw.toCharArray())
                        if (error == null) { pw = ""; confirm = "" }
                    }
                }
            }
        }, Modifier.fillMaxWidth(), loading = state.busy, icon = Icons.Rounded.Save)
        Spacer(Modifier.height(8.dp))
        Text("Keep the file and its password separately. Without the password the backup can't be opened by anyone, including you.",
            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}

@Composable
private fun ImportCard(state: AppState, onPreview: (List<RestorePreviewItem>) -> Unit) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    val window = LocalAppWindow.current
    var file by remember { mutableStateOf<File?>(null) }
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Restore, c.cyan)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Restore from backup", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text("Import accounts from a .sabackup file made by Secure Authenticator on any device. Existing accounts are kept.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
        Spacer(Modifier.height(14.dp))
        SecondaryButton(file?.name ?: "Choose backup file…", {
            FileDialogs.open(window, "Choose a backup file", listOf(".sabackup", ".json"))?.let { file = it; error = null }
        }, Modifier.fillMaxWidth(), icon = Icons.Rounded.CloudDownload)
        if (file != null) {
            Spacer(Modifier.height(10.dp))
            PasswordField(pw, { pw = it; error = null }, "Backup password", error = error)
            Spacer(Modifier.height(10.dp))
            GradientButton("Decrypt and preview", {
                val f = file ?: return@GradientButton
                scope.launch {
                    try {
                        onPreview(state.readBackup(f, pw.toCharArray()))
                        pw = ""; file = null
                    } catch (e: Exception) {
                        error = e.message ?: "Could not open that backup"
                    }
                }
            }, Modifier.fillMaxWidth(), loading = state.busy, enabled = pw.isNotEmpty(), icon = Icons.Rounded.Restore)
        }
    }
}

@Composable
private fun RestorePreview(state: AppState, items: List<RestorePreviewItem>, onClose: () -> Unit) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    val selected = remember { mutableStateListOf<Int>().apply { addAll(items.filter { it.duplicate == null }.map { it.index }) } }
    var importing by remember { mutableStateOf(false) }

    Text("${items.size} account${if (items.size == 1) "" else "s"} in this backup", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
    Text("Choose which to import. Accounts you already have are unticked.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    GlassCard(Modifier.fillMaxWidth(), contentPadding = 8.dp) {
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(
                    item.index in selected,
                    { if (it) selected.add(item.index) else selected.remove(item.index) },
                    colors = CheckboxDefaults.colors(checkedColor = c.accent),
                )
                Column(Modifier.weight(1f)) {
                    Text(item.account.issuer.ifBlank { item.account.accountName }, color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
                    if (item.account.issuer.isNotBlank() && item.account.accountName.isNotBlank()) {
                        Text(item.account.accountName, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (item.duplicate != null) StatusChip("Already added", c.warning)
                Spacer(Modifier.width(8.dp))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryButton("Cancel", onClose, Modifier.weight(1f))
        GradientButton("Import ${selected.size}", {
            importing = true
            scope.launch {
                try {
                    state.importAccounts(items.filter { it.index in selected }.map { it.account })
                    onClose()
                } catch (e: Exception) {
                    state.showToast(e.message ?: "Import failed", error = true)
                } finally {
                    importing = false
                }
            }
        }, Modifier.weight(1f), enabled = selected.isNotEmpty(), loading = importing, icon = Icons.Rounded.Restore)
    }
}
