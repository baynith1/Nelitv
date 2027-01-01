package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
    val celebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
    val holidayTheme = celebrationState.effectiveThemeId
    val isLight = NeliThemeManager.isLightMode

    val activeColorScheme = androidx.compose.runtime.remember(isLight, holidayTheme) {
        if (holidayTheme == com.example.celebration.CelebrationThemeId.DEFAULT) {
            if (isLight) NeliLightColorScheme else NeliDarkColorScheme
        } else {
            val accent = Color(holidayTheme.accentHex)
            val secondary = Color(holidayTheme.secondaryHex)
            val bannerStart = Color(holidayTheme.bannerStartHex)
            val bannerEnd = Color(holidayTheme.bannerEndHex)
            if (isLight) {
                NeliLightColorScheme.copy(
                    primary = accent,
                    secondary = secondary,
                    primaryContainer = accent.copy(alpha = 0.16f),
                    secondaryContainer = secondary.copy(alpha = 0.18f),
                    outline = accent.copy(alpha = 0.35f)
                )
            } else {
                NeliDarkColorScheme.copy(
                    primary = accent,
                    secondary = secondary,
                    primaryContainer = bannerEnd,
                    secondaryContainer = bannerStart,
                    tertiary = secondary,
                    tertiaryContainer = bannerEnd,
                    background = bannerStart,
                    surface = bannerStart,
                    surfaceVariant = bannerEnd,
                    outline = accent.copy(alpha = 0.45f)
                )
            }
        }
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
