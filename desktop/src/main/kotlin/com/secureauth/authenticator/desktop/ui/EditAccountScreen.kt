package com.secureauth.authenticator.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.secureauth.authenticator.desktop.AppState
import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.otp.OtpValidator
import com.secureauth.authenticator.ui.components.AccountAvatar
import com.secureauth.authenticator.ui.components.AccountIcons
import com.secureauth.authenticator.ui.components.AppTextField
import com.secureauth.authenticator.ui.components.GlassCard
import com.secureauth.authenticator.ui.components.GradientButton
import com.secureauth.authenticator.ui.components.ScreenTopBar
import com.secureauth.authenticator.ui.components.SectionHeader
import com.secureauth.authenticator.ui.theme.AccountColorChoices
import com.secureauth.authenticator.ui.theme.SecureTheme
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditAccountScreen(state: AppState, original: Account, onDone: () -> Unit) {
    val c = SecureTheme.colors
    var issuer by remember { mutableStateOf(original.issuer) }
    var name by remember { mutableStateOf(original.accountName) }
    var iconKey by remember { mutableStateOf(original.iconKey) }
    var color by remember { mutableStateOf(original.colorArgb) }
    var error by remember { mutableStateOf<String?>(null) }
    val preview = original.copy(issuer = issuer, accountName = name, iconKey = iconKey, colorArgb = color)

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        ScreenTopBar("Edit account", onBack = onDone)
        PageColumn {
            Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccountAvatar(preview, 56.dp)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(preview.displayTitle, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                            Text(
                                (if (original.type == OtpType.TOTP) "Time-based · every ${original.period}s" else "Counter-based") +
                                    " · ${original.digits} digits · ${original.algorithm.name}",
                                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                            )
                            Text("Added " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(original.createdAt)),
                                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                    }
                }
                AppTextField(issuer, { issuer = it; error = null }, "Issuer", leading = Icons.Rounded.Business, error = error)
                AppTextField(name, { name = it; error = null }, "Account", leading = Icons.Rounded.Person)

                SectionHeader("Icon")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(selected = iconKey == null, onClick = { iconKey = null }) {
                        Text("Aa", color = c.textPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                    AccountIcons.all.forEach { (key, vector) ->
                        Choice(selected = iconKey == key, onClick = { iconKey = key }) {
                            Icon(vector, key, tint = c.textPrimary, modifier = Modifier.size(22.dp))
                        }
                    }
                }
                SectionHeader("Color")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(selected = color == null, onClick = { color = null }) {
                        Text("Auto", color = c.textPrimary, style = MaterialTheme.typography.labelSmall)
                    }
                    AccountColorChoices.forEach { argb ->
                        Choice(selected = color == argb, onClick = { color = argb }) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(Color(argb.toInt())))
                        }
                    }
                }
                Text(
                    "The secret key and code settings can't be changed after saving. To change them, add the account again.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
                GradientButton("Save changes", {
                    val problem = OtpValidator.validateLabel(issuer.trim(), name.trim())
                    if (problem != null) error = problem
                    else { state.update(preview.copy(issuer = issuer.trim(), accountName = name.trim())); onDone() }
                }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Save)
            }
        }
    }
}

@Composable
private fun Choice(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val c = SecureTheme.colors
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.card)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.cardBorder), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
