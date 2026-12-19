package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val HarmonicDarkColorScheme = darkColorScheme(
    primary = WarmAmber,
    onPrimary = ObsidianBg,
    primaryContainer = WarmAmberDim,
    onPrimaryContainer = WarmAmberSoft,
    secondary = DolbyCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = DolbyCyanDim,
    onSecondaryContainer = IvoryText,
    tertiary = EmeraldActive,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = IvoryText,
    surface = ConsoleSurface,
    onSurface = IvoryText,
    surfaceVariant = ConsoleElevated,
    onSurfaceVariant = SlateSecondary,
    surfaceContainerLow = ConsoleSurface,
    surfaceContainer = ConsoleElevated,
    surfaceContainerHigh = ConsoleSurfaceHigh,
    outline = ConsoleBorder,
    outlineVariant = ConsoleBorder.copy(alpha = 0.55f),
    error = CoralAlert,
    onError = ObsidianBg
)

val HarmonicShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HarmonicTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HarmonicDarkColorScheme,
        typography = HarmonicTypography,
        shapes = HarmonicShapes,
        content = content
    )
}
