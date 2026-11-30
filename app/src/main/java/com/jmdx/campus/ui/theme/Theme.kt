package com.jmdx.campus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = HuebBlue,
    onPrimary = Color.White,
    primaryContainer = HuebBlueLight,
    onPrimaryContainer = HuebBlueDark,
    secondary = Color(0xFF3D6BB3),
    onSecondary = Color.White,
    background = PageBackground,
    onBackground = TextPrimary,
    surface = Color.White,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFFEFF1F4),
    onSurfaceVariant = TextSecondary,
    outline = DividerColor
)

@Composable
fun CampusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
