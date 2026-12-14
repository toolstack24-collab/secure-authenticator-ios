package com.secureauth.authenticator.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CurrencyBitcoin
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.ui.theme.AccountColorChoices
import com.secureauth.authenticator.ui.theme.SecureTheme

/** Built-in account icons (no network logos: everything is bundled and offline). */
object AccountIcons {
    val all: List<Pair<String, ImageVector>> = listOf(
        "shield" to Icons.Rounded.Shield,
        "mail" to Icons.Rounded.Email,
        "cloud" to Icons.Rounded.Cloud,
        "code" to Icons.Rounded.Code,
        "work" to Icons.Rounded.Work,
        "bank" to Icons.Rounded.AccountBalance,
        "crypto" to Icons.Rounded.CurrencyBitcoin,
        "shop" to Icons.Rounded.ShoppingBag,
        "game" to Icons.Rounded.SportsEsports,
        "chat" to Icons.Rounded.Forum,
        "school" to Icons.Rounded.School,
        "server" to Icons.Rounded.Storage,
        "key" to Icons.Rounded.Key,
        "lock" to Icons.Rounded.Lock,
        "web" to Icons.Rounded.Public,
    )
    fun forKey(key: String?): ImageVector? = all.firstOrNull { it.first == key }?.second
}

fun accountColor(account: Account): Color = Color(
    (account.colorArgb ?: AccountColorChoices[Math.floorMod((account.issuer + account.accountName).lowercase().hashCode(), AccountColorChoices.size)]).toInt()
)

fun initials(title: String): String {
    val words = title.trim().substringBefore('@').split(Regex("[\\s._@-]+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/** Groups a code for readability: 6 -> "123 456", 7 -> "123 4567", 8 -> "1234 5678". */
fun formatCode(code: String): String = when (code.length) {
    6 -> code.substring(0, 3) + " " + code.substring(3)
    7 -> code.substring(0, 3) + " " + code.substring(3)
    8 -> code.substring(0, 4) + " " + code.substring(4)
    else -> code
}

fun maskedCode(digits: Int): String = formatCode("•".repeat(digits))

@Composable
fun AccountAvatar(account: Account, size: Dp = 48.dp) {
    val base = accountColor(account)
    val icon = AccountIcons.forKey(account.iconKey)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.55f).compositeOverBlack()))),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(initials(account.displayTitle), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
        }
    }
}

private fun Color.compositeOverBlack() = Color(red * alpha, green * alpha, blue * alpha, 1f)

/**
 * Circular countdown. [progress] is the fraction of the validity window left. The sweep animates
 * linearly between ticks; when a new window starts it snaps back to full.
 */
@Composable
fun CountdownRing(progress: Float, secondsLeft: Int, modifier: Modifier = Modifier, size: Dp = 44.dp, strokeWidth: Dp = 4.dp) {
    val c = SecureTheme.colors
    val animated = remember { Animatable(progress) }
    LaunchedEffect(progress) {
        if (progress > animated.value + 0.01f) animated.snapTo(progress)
        else animated.animateTo(progress, tween(durationMillis = 1000, easing = LinearEasing))
    }
    val urgent = secondsLeft <= 10
    val urgentColor by animateColorAsState(
        when {
            secondsLeft <= 5 -> c.error
            urgent -> c.warning
            else -> c.textPrimary
        }, label = "ringColor",
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = strokeWidth.toPx()
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            val topLeft = Offset(sw / 2, sw / 2)
            drawArc(c.textSecondary.copy(alpha = 0.15f), 0f, 360f, false, topLeft, arcSize, style = Stroke(sw))
            val brush = if (urgent) Brush.linearGradient(listOf(urgentColor, urgentColor))
            else Brush.sweepGradient(c.ringGradient)
            rotate(-90f) {
                drawArc(brush, 0f, 360f * animated.value.coerceIn(0f, 1f), false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            }
        }
        Text(
            secondsLeft.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
            color = urgentColor,
        )
    }
}
