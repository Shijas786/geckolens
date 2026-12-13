package com.geckolens.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val colors = darkColorScheme(
    primary = SolanaMint, onPrimary = Obsidian, secondary = SolanaViolet, tertiary = GeckoLime,
    background = Obsidian, onBackground = Ink, surface = Elevated, onSurface = Ink,
    surfaceVariant = Elevated, onSurfaceVariant = Muted, outline = Border, error = RiskCoral,
)

@Composable
fun GeckolensTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = Typography, content = content)
}
