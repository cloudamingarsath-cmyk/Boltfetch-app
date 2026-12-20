package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BoltFetchDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = TextOnAccent,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = ElectricCyan,
    secondary = VividAzure,
    onSecondary = TextOnAccent,
    secondaryContainer = ObsidianCardElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = EmeraldVerified,
    onTertiary = TextOnAccent,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldVerified,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = ObsidianCardElevated,
    surfaceContainerHighest = Color(0xFF212C3E),
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderSubtle,
    error = RoseError,
    onError = TextPrimary,
    errorContainer = RoseContainer,
    onErrorContainer = RoseError
)

private fun Color(value: Long) = androidx.compose.ui.graphics.Color(value)

val BoltFetchShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BoltFetchTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = BoltFetchDarkColorScheme,
        typography = BoltFetchTypography,
        shapes = BoltFetchShapes,
        content = content
    )
}
