package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TikTokDarkColorScheme = darkColorScheme(
    primary = TikTokCyan,
    onPrimary = Color(0xFF061316),
    secondary = TikTokMagenta,
    onSecondary = Color.White,
    tertiary = TikTokCyan,
    background = TikTokObsidian,
    onBackground = TikTokTextPrimary,
    surface = TikTokSurface,
    onSurface = TikTokTextPrimary,
    surfaceVariant = TikTokSurfaceHigh,
    onSurfaceVariant = TikTokTextSecondary,
    error = TikTokMagenta,
    onError = Color.White
)

@Composable
fun TikTokPCViewTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TikTokDarkColorScheme,
        typography = Typography,
        content = content
    )
}
