package com.secureauth.authenticator.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.desktop.AppState
import com.secureauth.authenticator.desktop.vault.VaultStore
import com.secureauth.authenticator.ui.components.BrandLogo
import com.secureauth.authenticator.ui.components.ConfirmDialog
import com.secureauth.authenticator.ui.components.GlassCard
import com.secureauth.authenticator.ui.components.GradientButton
import com.secureauth.authenticator.ui.components.InfoBanner
import com.secureauth.authenticator.ui.theme.SecureTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun CenteredCard(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.width(460.dp).padding(vertical = 32.dp), contentPadding = 32.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                content()
            }
        }
    }
}

/** First run: choose the master password that encrypts the vault. */
@Composable
fun SetupScreen(state: AppState) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun submit() {
        if (state.busy) return
        scope.launch {
            error = state.createVault(password.toCharArray(), confirm.toCharArray())
            if (error == null) { password = ""; confirm = "" }
        }
    }

    CenteredCard {
        BrandLogo(size = 72.dp)
        Text("Welcome to Secure Authenticator", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center)
        Text(
            "Choose a master password. It encrypts your accounts on this computer and is needed every time you open the app.",
            style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        PasswordField(password, { password = it; error = null }, "Master password", focusRequester = focus, onSubmit = ::submit)
        StrengthMeter(password)
        PasswordField(confirm, { confirm = it; error = null }, "Confirm master password", error = error, onSubmit = ::submit)
        InfoBanner(
            "There is no way to recover a forgotten master password. Use at least ${VaultStore.MIN_PASSWORD_LENGTH} characters — a phrase of several words is easiest to remember.",
            Icons.Rounded.Info, c.warning,
        )
        GradientButton("Create secure vault", ::submit, Modifier.fillMaxWidth(), loading = state.busy, icon = Icons.Rounded.Shield,
            enabled = password.isNotEmpty() && confirm.isNotEmpty())
    }
}

/** Locked: ask for the master password, with escalating lockouts after repeated failures. */
@Composable
fun UnlockScreen(state: AppState) {
    val c = SecureTheme.colors
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockout by remember { mutableLongStateOf(state.lockoutRemainingMillis()) }
    var confirmErase by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(lockout > 0) {
        while (lockout > 0) {
            delay(250)
            lockout = state.lockoutRemainingMillis()
        }
    }

    fun submit() {
        if (state.busy || lockout > 0 || password.isEmpty()) return
        scope.launch {
            error = state.unlock(password.toCharArray())
            password = ""
            lockout = state.lockoutRemainingMillis()
            runCatching { focus.requestFocus() }
        }
    }

    CenteredCard {
        BrandLogo(size = 72.dp)
        Text("Secure Authenticator is locked", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary, textAlign = TextAlign.Center)
        Text("Enter your master password to unlock.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        Spacer(Modifier.height(4.dp))
        PasswordField(password, { password = it; error = null }, "Master password", error = error, focusRequester = focus, onSubmit = ::submit)
        if (lockout > 0) {
            InfoBanner("Too many wrong attempts. Try again in ${AppState.formatDuration(lockout)}.", Icons.Rounded.LockClock, c.error)
        }
        GradientButton("Unlock", ::submit, Modifier.fillMaxWidth(), loading = state.busy, icon = Icons.Rounded.LockOpen,
            enabled = lockout == 0L && password.isNotEmpty())
        TextButton(onClick = { confirmErase = true }) {
            Text("Forgot password?", color = c.textSecondary, style = MaterialTheme.typography.labelLarge)
        }
    }

    if (confirmErase) ConfirmDialog(
        title = "Reset Secure Authenticator?",
        text = "A forgotten master password cannot be recovered. Resetting permanently deletes every account stored on this computer. " +
            "You can then restore them from an encrypted backup file if you have one.",
        confirmText = "Delete everything",
        destructive = true,
        onConfirm = { confirmErase = false; state.eraseEverything() },
        onDismiss = { confirmErase = false },
    )
}
