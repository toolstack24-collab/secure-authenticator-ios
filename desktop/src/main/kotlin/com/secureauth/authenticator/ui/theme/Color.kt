package com.secureauth.authenticator.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object Palette {
    val Midnight = Color(0xFF080B18)
    val DeepNavy = Color(0xFF11162A)
    val CardNavy = Color(0xFF171D32)
    val Indigo = Color(0xFF6557FF)
    val Cyan = Color(0xFF00C8FF)
    val Violet = Color(0xFFA855F7)
    val White = Color(0xFFFFFFFF)
    val Mist = Color(0xFFA6AEC5)
    val Success = Color(0xFF18C99A)
    val Warning = Color(0xFFFFB547)
    val Error = Color(0xFFFF5364)

    val LightBackground = Color(0xFFF4F6FC)
    val LightSurface = Color(0xFFEAEEF8)
    val LightCard = Color(0xFFFFFFFF)
    val Ink = Color(0xFF0D1224)
    val Slate = Color(0xFF5B6480)
}

@Immutable
data class SecureColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val card: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val cyan: Color,
    val violet: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val glass: Color,
    val divider: Color,
) {
    val accentGradient: Brush get() = Brush.linearGradient(listOf(accent, violet))
    val heroGradient: Brush get() = Brush.linearGradient(listOf(cyan, accent, violet))
    val ringGradient: List<Color> get() = listOf(cyan, accent, violet, cyan)
}

val DarkSecureColors = SecureColors(
    isDark = true,
    background = Palette.Midnight,
    surface = Palette.DeepNavy,
    card = Palette.CardNavy,
    cardBorder = Color.White.copy(alpha = 0.07f),
    textPrimary = Palette.White,
    textSecondary = Palette.Mist,
    accent = Palette.Indigo,
    cyan = Palette.Cyan,
    violet = Palette.Violet,
    success = Palette.Success,
    warning = Palette.Warning,
    error = Palette.Error,
    glass = Color(0xFF171D32).copy(alpha = 0.72f),
    divider = Color.White.copy(alpha = 0.06f),
)

val LightSecureColors = SecureColors(
    isDark = false,
    background = Palette.LightBackground,
    surface = Palette.LightSurface,
    card = Palette.LightCard,
    cardBorder = Color(0xFF0D1224).copy(alpha = 0.07f),
    textPrimary = Palette.Ink,
    textSecondary = Palette.Slate,
    accent = Color(0xFF5546F0),
    cyan = Color(0xFF009FD6),
    violet = Color(0xFF9333EA),
    success = Color(0xFF0FA67E),
    warning = Color(0xFFC77700),
    error = Color(0xFFE03348),
    glass = Color.White.copy(alpha = 0.82f),
    divider = Color(0xFF0D1224).copy(alpha = 0.06f),
)

val LocalSecureColors = staticCompositionLocalOf { DarkSecureColors }

/** Selectable account colours (ARGB). */
val AccountColorChoices: List<Long> = listOf(
    0xFF6557FF, 0xFF00C8FF, 0xFFA855F7, 0xFF18C99A, 0xFFFFB547,
    0xFFFF5364, 0xFFFF7AC6, 0xFF3B82F6, 0xFF14B8A6, 0xFFF97316,
)
