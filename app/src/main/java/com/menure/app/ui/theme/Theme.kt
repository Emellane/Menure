package com.menure.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AmoledColorScheme = darkColorScheme(
    primary = TextPrimary,
    onPrimary = AmoledBlack,
    primaryContainer = SurfaceCard,
    onPrimaryContainer = TextPrimary,
    secondary = TextSecondary,
    onSecondary = AmoledBlack,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = TextSecondary,
    onTertiary = AmoledBlack,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = AmoledBlack,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = SurfaceElevated,
    surfaceContainer = SurfaceElevated,
    surfaceContainerHigh = SurfaceCard,
    surfaceContainerHighest = BorderSubtle,
    outline = BorderSubtle,
    outlineVariant = BorderSubtle,
    error = ErrorMonochrome,
    onError = AmoledBlack,
    errorContainer = ErrorContainerDark,
    onErrorContainer = TextPrimary,
)

@Composable
fun MenureTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AmoledColorScheme,
        shapes = MenureShapes,
        content = content,
    )
}
