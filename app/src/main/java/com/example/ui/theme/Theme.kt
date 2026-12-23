package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PulseDarkColorScheme = darkColorScheme(
    primary = PulseCyan,
    onPrimary = Color(0xFF001F29),
    primaryContainer = Color(0xFF003B4E),
    onPrimaryContainer = Color(0xFFB3F0FF),
    secondary = PulseCobalt,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF172D5E),
    onSecondaryContainer = Color(0xFFC8DCFF),
    tertiary = PulseEmerald,
    onTertiary = Color(0xFF002112),
    tertiaryContainer = Color(0xFF0B3A26),
    onTertiaryContainer = Color(0xFFA7F8D1),
    background = PulseObsidian,
    onBackground = PulseTextPrimary,
    surface = PulseSurface,
    onSurface = PulseTextPrimary,
    surfaceVariant = PulseSurfaceHigh,
    onSurfaceVariant = PulseTextSecondary,
    surfaceContainerLowest = Color(0xFF080C14),
    surfaceContainerLow = Color(0xFF0F1522),
    surfaceContainer = PulseSurface,
    surfaceContainerHigh = PulseSurfaceHigh,
    surfaceContainerHighest = PulseSurfaceBright,
    outline = PulseBorder,
    outlineVariant = Color(0xFF1C263B),
    error = PulseRose,
    onError = Color.White,
    errorContainer = Color(0xFF471622),
    onErrorContainer = Color(0xFFFFD0D8)
)

private val PulseLightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E6FF),
    onPrimaryContainer = Color(0xFF001B3F),
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFF4FC),
    onSecondaryContainer = Color(0xFF002026),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceHigh,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    error = Color(0xFFE11D48),
    onError = Color.White
)

private val PulseShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PulseDLTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    // Dark-first high-craft utility aesthetic; light scheme supported if toggled
    val colorScheme = if (darkTheme) PulseDarkColorScheme else PulseLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = PulseShapes,
        content = content
    )
}
