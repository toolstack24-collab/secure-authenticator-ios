package com.secureauth.authenticator.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.desktop.AppState
import com.secureauth.authenticator.desktop.platform.QrReader
import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.domain.usecase.DuplicateMatch
import com.secureauth.authenticator.domain.usecase.DuplicateReason
import com.secureauth.authenticator.otp.Base32
import com.secureauth.authenticator.otp.OtpAuthData
import com.secureauth.authenticator.otp.OtpAuthParseException
import com.secureauth.authenticator.otp.OtpAuthParser
import com.secureauth.authenticator.otp.OtpValidator
import com.secureauth.authenticator.ui.components.AppTextField
import com.secureauth.authenticator.ui.components.ChoiceChips
import com.secureauth.authenticator.ui.components.GlassCard
import com.secureauth.authenticator.ui.components.GradientButton
import com.secureauth.authenticator.ui.components.IconBadge
import com.secureauth.authenticator.ui.components.InfoBanner
import com.secureauth.authenticator.ui.components.ScreenTopBar
import com.secureauth.authenticator.ui.components.SecondaryButton
import com.secureauth.authenticator.ui.components.SectionHeader
import com.secureauth.authenticator.ui.theme.SecureTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Holds the form while the user reviews an account before saving. */
private class AccountForm(data: OtpAuthData?) {
    var issuer by mutableStateOf(data?.issuer.orEmpty())
    var accountName by mutableStateOf(data?.accountName.orEmpty())
    var secret by mutableStateOf(data?.secret.orEmpty())
    var type by mutableStateOf(data?.type ?: OtpType.TOTP)
    var algorithm by mutableStateOf(data?.algorithm ?: OtpAlgorithm.SHA1)
    var digits by mutableStateOf(data?.digits ?: 6)
    var period by mutableStateOf((data?.period ?: 30).toString())
    var counter by mutableStateOf((data?.counter ?: 0).toString())
    val fromQr = data != null
}

@Composable
fun AddAccountScreen(state: AppState, hideWindowWhile: suspend (suspend () -> List<String>) -> List<String>, onDone: () -> Unit) {
    var form by remember { mutableStateOf<AccountForm?>(null) }
    val current = form
    if (current == null) {
        ChooseMethod(state, hideWindowWhile, onParsed = { form = AccountForm(it) }, onManual = { form = AccountForm(null) }, onBack = onDone)
    } else {
        ReviewForm(state, current, onBack = { form = null }, onSaved = onDone)
    }
}

@Composable
private fun ChooseMethod(
    state: AppState,
    hideWindowWhile: suspend (suspend () -> List<String>) -> List<String>,
    onParsed: (OtpAuthData) -> Unit,
    onManual: () -> Unit,
    onBack: () -> Unit,
) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    val window = LocalAppWindow.current
    var link by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }

    fun handle(found: List<String>, emptyMessage: String) {
        if (found.isEmpty()) { state.showToast(emptyMessage, error = true); return }
        var firstError: String? = null
        for (raw in found) {
            try {
                onParsed(OtpAuthParser.parse(raw)); return
            } catch (e: OtpAuthParseException) {
                if (firstError == null) firstError = e.message
            }
        }
        state.showToast(firstError ?: "No authenticator QR code found", error = true)
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTopBar("Add account", onBack = onBack)
        PageColumn {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MethodCard(
                    Modifier.weight(1f), Icons.Rounded.QrCodeScanner, c.accent, "Scan QR code on screen",
                    "Show the website's QR code anywhere on your screen, then click. This window hides for a moment while the screen is read.",
                    if (scanning) "Scanning…" else "Scan screen",
                ) {
                    if (scanning) return@MethodCard
                    scanning = true
                    scope.launch {
                        try {
                            val found = hideWindowWhile { withContext(Dispatchers.Default) { QrReader.scanScreens() } }
                            handle(found, "No QR code found on screen. Make sure it is fully visible and not covered.")
                        } finally {
                            scanning = false
                        }
                    }
                }
                MethodCard(
                    Modifier.weight(1f), Icons.Rounded.Image, c.cyan, "Open QR image",
                    "Choose a screenshot or saved picture (PNG, JPG, BMP, GIF) that contains the QR code.",
                    "Choose image",
                ) {
                    val file = FileDialogs.open(window, "Choose a QR code image", listOf(".png", ".jpg", ".jpeg", ".bmp", ".gif")) ?: return@MethodCard
                    scope.launch {
                        val found = withContext(Dispatchers.IO) { runCatching { QrReader.decodeFile(file) } }
                        found.fold({ handle(it, "No QR code found in that image") }, { state.showToast(it.message ?: "Could not read that image", error = true) })
                    }
                }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Link, c.violet)
                    Spacer(Modifier.padding(start = 12.dp))
                    Column {
                        Text("Paste a setup link", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("Some sites offer a link starting with otpauth:// instead of a QR code.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                Spacer(Modifier.height(12.dp))
                AppTextField(link, { link = it.trim(); linkError = null }, "otpauth:// link", error = linkError, monospace = true,
                    trailing = {
                        TextButton(onClick = { state.clipboard.readText()?.let { link = it.trim(); linkError = null } }) {
                            Text("Paste", color = c.accent)
                        }
                    })
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Continue", {
                    try {
                        onParsed(OtpAuthParser.parse(link)); link = ""
                    } catch (e: OtpAuthParseException) {
                        linkError = e.message
                    }
                }, icon = Icons.Rounded.ContentPaste, enabled = link.isNotBlank())
            }

            GlassCard(Modifier.fillMaxWidth(), onClick = onManual) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Edit, c.success)
                    Spacer(Modifier.padding(start = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Enter setup key manually", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("Type the secret key the website shows under \"Can't scan the code?\"", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Text("›", style = MaterialTheme.typography.headlineSmall, color = c.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun MethodCard(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    text: String,
    button: String,
    onClick: () -> Unit,
) {
    val c = SecureTheme.colors
    GlassCard(modifier) {
        IconBadge(icon, tint, size = 48.dp)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.height(64.dp))
        Spacer(Modifier.height(12.dp))
        GradientButton(button, onClick, Modifier.fillMaxWidth(), icon = icon)
    }
}

@Composable
private fun ReviewForm(state: AppState, f: AccountForm, onBack: () -> Unit, onSaved: () -> Unit) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var duplicate by remember { mutableStateOf<DuplicateMatch?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(!f.fromQr) }

    // Re-check for duplicates whenever the label or key changes.
    LaunchedEffect(f.issuer, f.accountName, f.secret) {
        delay(250)
        duplicate = null
        if (OtpValidator.validateSecret(f.secret) != null) return@LaunchedEffect
        val bytes = Base32.decode(Base32.normalize(f.secret))
        try {
            duplicate = state.findDuplicate(f.issuer.trim(), f.accountName.trim(), bytes)
        } finally {
            bytes.fill(0)
        }
    }

    fun save() {
        val period = f.period.toIntOrNull() ?: -1
        val counter = f.counter.toLongOrNull() ?: -1
        val problem = OtpValidator.validateAll(f.issuer.trim(), f.accountName.trim(), f.secret, f.type, f.digits, period, counter)
        if (problem != null) { error = problem; return }
        saving = true
        scope.launch {
            val ok = state.addAccount(
                NewAccount(
                    issuer = f.issuer.trim(), accountName = f.accountName.trim(),
                    secret = Base32.decode(Base32.normalize(f.secret)),
                    type = f.type, algorithm = f.algorithm, digits = f.digits,
                    period = if (f.type == OtpType.TOTP) period else 30,
                    counter = if (f.type == OtpType.HOTP) counter else 0,
                ),
            )
            saving = false
            if (ok) { f.secret = ""; onSaved() }
        }
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTopBar(if (f.fromQr) "Review account" else "Enter setup key", onBack = onBack)
        PageColumn {
            Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (f.fromQr) InfoBanner("QR code read successfully. Check the name, then save.", Icons.Rounded.Info, c.success)
                AppTextField(f.issuer, { f.issuer = it; error = null }, "Issuer (e.g. GitHub)", leading = Icons.Rounded.Business)
                AppTextField(f.accountName, { f.accountName = it; error = null }, "Account (e.g. you@example.com)", leading = Icons.Rounded.Person)
                if (!f.fromQr) {
                    AppTextField(f.secret, { f.secret = it; error = null }, "Secret key", leading = Icons.Rounded.Key, monospace = true,
                        placeholder = "JBSW Y3DP EHPK 3PXP")
                }
                TextButton(onClick = { showAdvanced = !showAdvanced }) {
                    Text(if (showAdvanced) "Hide advanced options" else "Advanced options", color = c.accent)
                }
                if (showAdvanced) {
                    SectionHeader("Type")
                    ChoiceChips(OtpType.entries, f.type, { if (it == OtpType.TOTP) "Time-based (TOTP)" else "Counter-based (HOTP)" }, { f.type = it })
                    SectionHeader("Algorithm")
                    ChoiceChips(OtpAlgorithm.entries, f.algorithm, { it.name }, { f.algorithm = it })
                    SectionHeader("Digits")
                    ChoiceChips(listOf(6, 7, 8), f.digits, { "$it digits" }, { f.digits = it })
                    if (f.type == OtpType.TOTP) {
                        AppTextField(f.period, { v -> f.period = v.filter { it.isDigit() }.take(3) }, "Time interval (seconds)")
                    } else {
                        AppTextField(f.counter, { v -> f.counter = v.filter { it.isDigit() }.take(12) }, "Counter")
                    }
                    if (f.fromQr) Text("These came from the QR code. Change them only if the website says so.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                duplicate?.let { d ->
                    InfoBanner(
                        if (d.reason == DuplicateReason.SAME_SECRET) "This key is already saved as \"${d.existing.displayTitle}\". Saving creates a second copy."
                        else "An account named \"${d.existing.displayTitle}\" already exists. Save only if this is a different account.",
                        Icons.Rounded.Warning, c.warning,
                    )
                }
                error?.let { Text(it, color = c.error, fontWeight = FontWeight.Medium) }
                Spacer(Modifier.height(4.dp))
                GradientButton("Save account", ::save, Modifier.fillMaxWidth(), loading = saving, icon = Icons.Rounded.Save)
            }
        }
    }
}
