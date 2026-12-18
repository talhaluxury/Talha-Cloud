package com.talhacloud.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TalhaDarkColors = darkColorScheme(
    primary = Coral,
    onPrimary = Color.White,
    secondary = PurpleLight,
    onSecondary = Color.White,
    background = BackgroundTop,
    onBackground = TextPrimary,
    surface = BackgroundMid,
    onSurface = TextPrimary,
    surfaceVariant = CardBackground,
    onSurfaceVariant = TextSecondary,
    outline = GlassBorder,
    error = ErrorColor,
)

/** Dark-only theme. The stored theme preference is DARK in Part 1. */
@Composable
fun TalhaCloudTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TalhaDarkColors, typography = TalhaTypography, shapes = TalhaMaterialShapes, content = content)
}
