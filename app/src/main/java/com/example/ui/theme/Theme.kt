package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NeliDarkColorScheme = darkColorScheme(
    primary = NeliPink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2A1025),
    onPrimaryContainer = Color.White,
    secondary = NeliWarmOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF261510),
    onSecondaryContainer = Color(0xFFFFC9A8),
    tertiary = NeliBlackBlueGlow,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF0F1B36),
    onTertiaryContainer = Color(0xFFCBD8F5),
    background = Color(0xFF050814),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0B1122),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF121C34),
    onSurfaceVariant = Color(0xFFBCC6DD),
    outline = Color(0xFF1E2D50),
    error = Color(0xFFFF2A6D),
    onError = Color.White
)

private val NeliLightColorScheme = lightColorScheme(
    primary = NeliPink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5F0),
    onPrimaryContainer = Color(0xFF121A30),
    secondary = NeliWarmOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFECE0),
    onSecondaryContainer = Color(0xFF3A1A09),
    tertiary = NeliBlackBlueAccent,
    onTertiary = Color.White,
    background = Color(0xFFFFF6F3),
    onBackground = Color(0xFF0E1529),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E1529),
    surfaceVariant = Color(0xFFFFF0EA),
    onSurfaceVariant = Color(0xFF4B556E),
    outline = Color(0xFFFFD8CC),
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
