package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CutLiteColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = ElectricCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = StudioAmber,
    onSecondary = OnStudioAmber,
    secondaryContainer = StudioSurfaceHighlight,
    onSecondaryContainer = TextPrimary,
    tertiary = StudioEmerald,
    onTertiary = OnElectricCyan,
    background = StudioCanvas,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = StudioOutline,
    outlineVariant = StudioSurfaceHighlight,
    error = StudioCoral,
    onError = TextPrimary
)

private val CutLiteShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun CutLiteTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CutLiteColorScheme,
        typography = Typography,
        shapes = CutLiteShapes,
        content = content
    )
}
