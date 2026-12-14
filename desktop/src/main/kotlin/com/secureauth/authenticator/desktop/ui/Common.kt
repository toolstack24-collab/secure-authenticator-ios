package com.secureauth.authenticator.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.desktop.Toast
import com.secureauth.authenticator.desktop.security.PasswordStrength
import com.secureauth.authenticator.ui.components.AppTextField
import com.secureauth.authenticator.ui.theme.SecureTheme
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** Masked password input with a show/hide toggle. Enter triggers [onSubmit]. */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    focusRequester: FocusRequester? = null,
    onSubmit: (() -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    AppTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        error = error,
        leading = Icons.Rounded.Lock,
        keyboardType = KeyboardType.Password,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    if (visible) "Hide password" else "Show password",
                    tint = SecureTheme.colors.textSecondary,
                )
            }
        },
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent {
                if (onSubmit != null && it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                    onSubmit(); true
                } else false
            },
    )
}

/** Four-segment strength bar with a label. */
@Composable
fun StrengthMeter(password: String, modifier: Modifier = Modifier) {
    val c = SecureTheme.colors
    val chars = password.toCharArray()
    val level = PasswordStrength.level(chars)
    chars.fill('\u0000')
    val color = when (level) {
        PasswordStrength.Level.WEAK -> c.error
        PasswordStrength.Level.FAIR -> c.warning
        PasswordStrength.Level.STRONG -> c.cyan
        PasswordStrength.Level.VERY_STRONG -> c.success
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        repeat(4) { i ->
            Box(
                Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (password.isNotEmpty() && i <= level.ordinal) color else c.textSecondary.copy(alpha = 0.18f)),
            )
            if (i < 3) Spacer(Modifier.width(6.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (password.isEmpty()) "Strength" else level.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (password.isEmpty()) c.textSecondary else color,
            modifier = Modifier.width(80.dp),
        )
    }
}

@Composable
fun ToastHost(toast: Toast?, modifier: Modifier = Modifier) {
    val c = SecureTheme.colors
    var last by remember { mutableStateOf<Toast?>(null) }
    if (toast != null) last = toast
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier,
    ) {
        val t = last ?: return@AnimatedVisibility
        Row(
            Modifier.shadow(12.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
                .background(c.surface).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (t.error) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, null,
                tint = if (t.error) c.error else c.success, modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(t.text, color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun PageColumn(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        content()
    }
}

/** Native file dialogs (the Windows common dialog on Windows). */
object FileDialogs {
    fun open(owner: Frame?, title: String, extensions: List<String>? = null): File? {
        val d = FileDialog(owner, title, FileDialog.LOAD)
        if (extensions != null) {
            d.setFilenameFilter { _, name -> extensions.any { name.lowercase().endsWith(it) } }
            if (isWindows) d.file = extensions.joinToString(";") { "*$it" }
        }
        d.isVisible = true
        val name = d.file ?: return null
        return File(d.directory, name)
    }

    fun save(owner: Frame?, title: String, suggested: String): File? {
        val d = FileDialog(owner, title, FileDialog.SAVE)
        d.file = suggested
        d.isVisible = true
        val name = d.file ?: return null
        return File(d.directory, name)
    }

    private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")
}

/** The main window, for parenting native dialogs. */
val LocalAppWindow = androidx.compose.runtime.staticCompositionLocalOf<java.awt.Frame?> { null }
