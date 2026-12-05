package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NeliDarkColorScheme = darkColorScheme(
    primary = NeliMagenta,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF230E24),
    onPrimaryContainer = Color.White,
    secondary = NeliNeonCyan,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF181818),
    onSecondaryContainer = Color(0xFFB3B3B3),
    tertiary = NeliWarmOrange,
    onTertiary = Color.White,
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF111111),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFB3B3B3),
    outline = Color(0xFF262626),
    error = Color(0xFFFF1744),
    onError = Color.White
)

private val NeliLightColorScheme = lightColorScheme(
    primary = NeliPink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFF2F0),
    onPrimaryContainer = Color(0xFF201526),
    secondary = NeliPaleBlue,
    onSecondary = Color(0xFF10283A),
    secondaryContainer = Color(0xFFFFF5F4),
    onSecondaryContainer = Color(0xFF6B5875),
    tertiary = NeliWarmOrange,
    onTertiary = Color.White,
    background = Color(0xFFFFF7F6),
    onBackground = Color(0xFF201526),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF201526),
    surfaceVariant = Color(0xFFFFF2F0),
    onSurfaceVariant = Color(0xFF6B5875),
    outline = Color(0xFFFFDED9),
    error = Color(0xFFE11D48),
    onError = Color.White
)

@Composable
fun NeliTVTheme(
    content: @Composable () -> Unit
) {
    val activeColorScheme = if (NeliThemeManager.isLightMode) {
        NeliLightColorScheme
    } else {
        NeliDarkColorScheme
    }
    val currentDensity = androidx.compose.ui.platform.LocalDensity.current
    val screenProfile = rememberNeliScreenProfile()
    val maxAllowedFontScale = if (screenProfile.isSmallPhone || screenProfile.widthDp < 380) 1.02f else 1.08f
    val adaptiveDensity = androidx.compose.runtime.remember(
        currentDensity.density,
        currentDensity.fontScale,
        maxAllowedFontScale
    ) {
        androidx.compose.ui.unit.Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale.coerceIn(0.85f, maxAllowedFontScale)
        )
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides adaptiveDensity
    ) {
        MaterialTheme(
            colorScheme = activeColorScheme,
            typography = Typography,
            content = content
        )
    }
}
