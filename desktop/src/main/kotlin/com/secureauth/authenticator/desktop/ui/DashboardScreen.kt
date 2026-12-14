package com.secureauth.authenticator.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secureauth.authenticator.desktop.AccountFilter
import com.secureauth.authenticator.desktop.AppState
import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.domain.model.SortMode
import com.secureauth.authenticator.ui.components.AccountAvatar
import com.secureauth.authenticator.ui.components.AppTextField
import com.secureauth.authenticator.ui.components.ChoiceChips
import com.secureauth.authenticator.ui.components.ConfirmDialog
import com.secureauth.authenticator.ui.components.CountdownRing
import com.secureauth.authenticator.ui.components.EmptyIllustration
import com.secureauth.authenticator.ui.components.GlassCard
import com.secureauth.authenticator.ui.components.GradientButton
import com.secureauth.authenticator.ui.components.formatCode
import com.secureauth.authenticator.ui.components.maskedCode
import com.secureauth.authenticator.ui.theme.SecureTheme

@Composable
fun DashboardScreen(state: AppState, onAdd: () -> Unit, onEdit: (Account) -> Unit) {
    val c = SecureTheme.colors
    val settings by state.settings.settings.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AccountFilter.ALL) }
    var toDelete by remember { mutableStateOf<Account?>(null) }
    // Reading these keeps the list in step with settings changes.
    settings.sortMode; settings.hideCodes
    val visible = state.visibleAccounts(query, filter)

    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Accounts", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, fontWeight = FontWeight.Bold)
                Text(
                    "${state.accounts.size} account${if (state.accounts.size == 1) "" else "s"} · click a card to copy its code",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                )
            }
            GradientButton("Add account", onAdd, icon = Icons.Rounded.Add)
        }
        Spacer(Modifier.height(18.dp))
        if (state.accounts.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AppTextField(query, { query = it }, "Search", leading = Icons.Rounded.Search, modifier = Modifier.weight(1f))
                SortMenu(settings.sortMode) { m -> state.settings.update { it.copy(sortMode = m) } }
            }
            Spacer(Modifier.height(8.dp))
            ChoiceChips(AccountFilter.entries, filter, { it.label }, { filter = it })
            Spacer(Modifier.height(12.dp))
        }

        when {
            state.accounts.isEmpty() -> EmptyState(onAdd)
            visible.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No accounts match", color = c.textSecondary)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(330.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(visible, key = { it.id }) { a ->
                    AccountCard(
                        state, a,
                        canMove = settings.sortMode == SortMode.MANUAL && filter == AccountFilter.ALL && query.isBlank(),
                        onEdit = { onEdit(a) },
                        onDelete = { toDelete = a },
                    )
                }
            }
        }
    }

    toDelete?.let { a ->
        ConfirmDialog(
            title = "Delete ${a.displayTitle}?",
            text = "The secret key is removed from this computer. Make sure you can still sign in to this account another way " +
                "(another authenticator or recovery codes) before deleting it.",
            confirmText = "Delete", destructive = true,
            onConfirm = { state.delete(a); toDelete = null },
            onDismiss = { toDelete = null },
        )
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    val c = SecureTheme.colors
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        EmptyIllustration(size = 180.dp)
        Spacer(Modifier.height(20.dp))
        Text("No accounts yet", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            "Add one by scanning a QR code on your screen, opening a QR image, pasting a setup link, or typing the key.",
            color = c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.width(420.dp),
        )
        Spacer(Modifier.height(20.dp))
        GradientButton("Add your first account", onAdd, icon = Icons.Rounded.Add)
    }
}

@Composable
private fun SortMenu(mode: SortMode, onSelect: (SortMode) -> Unit) {
    val c = SecureTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        androidx.compose.material3.TextButton(onClick = { open = true }) {
            Text("Sort: " + label(mode), color = c.textSecondary)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            SortMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text(label(m)) }, onClick = { onSelect(m); open = false })
            }
        }
    }
}

private fun label(m: SortMode) = when (m) {
    SortMode.MANUAL -> "Custom order"
    SortMode.ALPHABETICAL -> "Name (A–Z)"
    SortMode.RECENT -> "Recently added"
}

@Composable
private fun AccountCard(state: AppState, a: Account, canMove: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val c = SecureTheme.colors
    val code = state.currentCode(a)
    val masked = state.isMasked(a)
    var menu by remember { mutableStateOf(false) }
    val secs = state.secondsLeft(a)
    val urgent = a.type == OtpType.TOTP && secs <= 5

    GlassCard(
        Modifier.fillMaxWidth(),
        onClick = { if (masked && code != null) state.reveal(a) else state.copy(a) },
        contentPadding = 18.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccountAvatar(a, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.displayTitle, color = c.textPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (a.issuer.isNotBlank() && a.accountName.isNotBlank()) {
                    Text(a.accountName, color = c.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = { state.toggleFavorite(a) }, Modifier.size(36.dp)) {
                Icon(if (a.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (a.favorite) "Unfavorite" else "Favorite",
                    tint = if (a.favorite) c.warning else c.textSecondary)
            }
            Box {
                IconButton(onClick = { menu = true }, Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.MoreVert, "More", tint = c.textSecondary)
                }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onEdit() })
                    if (canMove) {
                        DropdownMenuItem(text = { Text("Move up") }, leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null) }, onClick = { menu = false; state.move(a, true) })
                        DropdownMenuItem(text = { Text("Move down") }, leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null) }, onClick = { menu = false; state.move(a, false) })
                    }
                    DropdownMenuItem(text = { Text("Delete", color = c.error) }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = c.error) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val shown = when {
                code == null -> maskedCode(a.digits)
                masked -> maskedCode(a.digits)
                else -> formatCode(code)
            }
            Text(
                shown,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (a.digits > 6) 28.sp else 32.sp,
                letterSpacing = 2.sp,
                color = when {
                    code == null || masked -> c.textSecondary
                    urgent -> c.error
                    else -> c.textPrimary
                },
                modifier = Modifier.weight(1f),
            )
            if (a.type == OtpType.TOTP) {
                CountdownRing(state.progress(a), secs, size = 40.dp)
            } else {
                IconButton(onClick = { state.generateHotp(a) }) {
                    Icon(Icons.Rounded.Refresh, "Generate next code", tint = c.accent)
                }
            }
            IconButton(onClick = { state.copy(a) }) {
                Icon(Icons.Rounded.ContentCopy, "Copy code", tint = c.textSecondary)
            }
        }
        val hint = when {
            a.type == OtpType.HOTP && code == null -> "Counter-based · press ↻ to generate a code"
            masked && code != null -> "Hidden · click to reveal"
            else -> null
        }
        if (hint != null) Text(hint, color = c.textSecondary, style = MaterialTheme.typography.labelSmall)
    }
}
