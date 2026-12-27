package com.micloud.gallery.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF111114),
    onPrimary = Color.White,
    secondary = Color(0xFF6B6B70),
    onSecondary = Color.White,
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF111114),
    surface = Color.White,
    onSurface = Color(0xFF111114),
    surfaceVariant = Color(0xFFF4F4F6),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFFE5E5EA),
    error = Color(0xFFE5484D),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2F3F7),
    onPrimary = Color(0xFF111114),
    secondary = Color(0xFF9A9EA9),
    onSecondary = Color(0xFF111114),
    background = Color(0xFF0E1015),
    onBackground = Color(0xFFF2F3F7),
    surface = Color(0xFF171A21),
    onSurface = Color(0xFFF2F3F7),
    surfaceVariant = Color(0xFF1B1D24),
    onSurfaceVariant = Color(0xFF9A9EA9),
    outline = Color(0xFF2A2D36),
    error = Color(0xFFFF6B6F),
    onError = Color.White,
)

@Composable
fun MiCloudTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (AppTheme.dark) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
