package com.secureauth.authenticator.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

private fun scheme(c: SecureColors) = if (c.isDark) {
    darkColorScheme(
        primary = c.accent, onPrimary = Palette.White, secondary = c.cyan, onSecondary = Palette.Midnight,
        tertiary = c.violet, background = c.background, onBackground = c.textPrimary,
        surface = c.surface, onSurface = c.textPrimary, surfaceVariant = c.card, onSurfaceVariant = c.textSecondary,
        surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerHighest = c.card,
        surfaceContainerLow = c.surface, error = c.error, outline = c.cardBorder, outlineVariant = c.divider,
    )
} else {
    lightColorScheme(
        primary = c.accent, onPrimary = Palette.White, secondary = c.cyan, tertiary = c.violet,
        background = c.background, onBackground = c.textPrimary, surface = c.card, onSurface = c.textPrimary,
        surfaceVariant = c.surface, onSurfaceVariant = c.textSecondary, surfaceContainer = c.card,
        surfaceContainerHigh = c.card, surfaceContainerHighest = c.card, surfaceContainerLow = c.surface,
        error = c.error, outline = c.cardBorder, outlineVariant = c.divider,
    )
}

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun SecureAuthTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkSecureColors else LightSecureColors
    CompositionLocalProvider(LocalSecureColors provides colors) {
        MaterialTheme(colorScheme = scheme(colors), typography = AppTypography, shapes = AppShapes, content = content)
    }
}

object SecureTheme {
    val colors: SecureColors @Composable get() = LocalSecureColors.current
}
