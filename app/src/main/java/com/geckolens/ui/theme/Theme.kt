package com.geckolens.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val colors = darkColorScheme(
    primary = GeckoLime, onPrimary = Obsidian, secondary = SolanaViolet, tertiary = CautionAmber,
    background = Obsidian, onBackground = Ink, surface = Elevated, onSurface = Ink,
    surfaceContainer = Elevated, surfaceContainerHigh = Raised, surfaceContainerHighest = Raised,
    secondaryContainer = GeckoLime, onSecondaryContainer = Obsidian,
    surfaceVariant = Raised, onSurfaceVariant = Muted, outline = Muted, outlineVariant = Border,
    error = RiskCoral, inverseSurface = Ink, inverseOnSurface = Obsidian,
)

@Composable
fun GeckolensTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = Typography,
        shapes = Shapes(small = RoundedCornerShape(14.dp), extraSmall = RoundedCornerShape(14.dp)),
        content = content)
}
