package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CutLiteColorScheme = darkColorScheme(
    primary = StudioMistTeal,
    onPrimary = OnStudioMistTeal,
    primaryContainer = StudioMistTealDim,
    onPrimaryContainer = TextPrimary,
    secondary = StudioBrassSand,
    onSecondary = OnStudioBrassSand,
    secondaryContainer = StudioBrassSandDim,
    onSecondaryContainer = TextPrimary,
    tertiary = StudioSage,
    onTertiary = OnStudioSage,
    background = StudioCanvas,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle,
    error = StudioRose,
    onError = OnStudioRose
)

private val CutLiteShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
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
