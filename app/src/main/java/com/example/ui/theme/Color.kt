package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Manages Nelitv's dynamic Black (Dark Cinema) <-> White (Clean Light) theme switching.
 * Backed by Compose Snapshot state so all screens & components recompose instantaneously.
 */
object NeliThemeManager {
    private const val PREFS_NAME = "nelitv_theme_prefs"
    private const val KEY_IS_LIGHT_MODE = "is_light_white_mode"
    private const val KEY_IS_PIP_ALLOWED = "is_pip_background_allowed"
    private const val KEY_FORCE_TV_MODE = "key_force_tv_mode_pref"
    private const val KEY_FAMILY_MODE = "key_family_mode_pref"

    var isLightMode by mutableStateOf(false)
        private set

    var isPipModeAllowed by mutableStateOf(true)
        private set

    var isFamilyModeEnabled by mutableStateOf(false)
        private set

    // null = Auto-detect hardware; true = Always TV Layout; false = Always Mobile Layout
    var forceTvMode by mutableStateOf<Boolean?>(null)
        private set

    val currentThemeLabel: String
        get() = if (isLightMode) "Pink & Orange Pearl (Light)" else "Pink & Orange Midnight (Dark)"

    val currentPipStatusLabel: String
        get() = if (isPipModeAllowed) "Allowed • Plays in Background PiP when leaving app" else "Disallowed • Background PiP Off"

    val tvModeStatusLabel: String
        get() = when (forceTvMode) {
            null -> "Automatic (Detect TV or Mobile)"
            true -> "Smart TV Mode (Forced)"
            false -> "Mobile Mode (Forced)"
        }

    fun initialize(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            isLightMode = prefs.getBoolean(KEY_IS_LIGHT_MODE, false)
            isPipModeAllowed = prefs.getBoolean(KEY_IS_PIP_ALLOWED, true)
            isFamilyModeEnabled = prefs.getBoolean(KEY_FAMILY_MODE, false)
            if (prefs.contains(KEY_FORCE_TV_MODE)) {
                forceTvMode = prefs.getBoolean(KEY_FORCE_TV_MODE, false)
            }
        } catch (_: Exception) {
        }
    }

    fun setFamilyModeEnabled(context: Context, enabled: Boolean) {
        isFamilyModeEnabled = enabled
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FAMILY_MODE, enabled)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun setThemeMode(context: Context, lightWhiteMode: Boolean) {
        isLightMode = lightWhiteMode
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_IS_LIGHT_MODE, lightWhiteMode)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun setPipModeAllowed(context: Context, allowed: Boolean) {
        isPipModeAllowed = allowed
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_IS_PIP_ALLOWED, allowed)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun setTvModeSetting(context: Context, mode: Boolean?) {
        forceTvMode = mode
        try {
            val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            if (mode == null) {
                editor.remove(KEY_FORCE_TV_MODE)
            } else {
                editor.putBoolean(KEY_FORCE_TV_MODE, mode)
            }
            editor.apply()
        } catch (_: Exception) {
        }
    }

    fun toggleTheme(context: Context) {
        setThemeMode(context, !isLightMode)
    }
}

// Subtle Black-Blue Obsidian Cinema Surfaces + Pink & Orange Main Brand Palette
val NeliBlackBlueDeep = Color(0xFF040712)
val NeliBlackBlueSurface = Color(0xFF0A1022)
val NeliBlackBlueElevated = Color(0xFF111B33)
val NeliBlackBlueBorder = Color(0xFF1D2C4F)
val NeliBlackBlueAccent = Color(0xFF284B8C)
val NeliBlackBlueGlow = Color(0xFF3B6FD8)

val NeliCinemaBlack = NeliBlackBlueDeep
val NeliCinemaSurface = NeliBlackBlueSurface
val NeliCinemaSurfaceElevated = NeliBlackBlueElevated
val NeliCinemaBorder = NeliBlackBlueBorder
val NeliCinemaRed = Color(0xFFFF2A85)
val NeliCinemaRedDark = Color(0xFFD81B6B)

// Primary Brand Colors: Vibrant Sunset Pink + Radiant Ember Orange (with subtle Black-Blue)
val NeliPink = Color(0xFFFF2A85)
val NeliSunsetCoral = Color(0xFFFF4F64)
val NeliWarmOrange = Color(0xFFFF6D1A)
val NeliOrangeLight = Color(0xFFFF984A)
val NeliOrangeDark = Color(0xFFD94F04)
val NeliGold = Color(0xFFFFB830)
val NeliNeonPurple = Color(0xFFFF4D8D)
val NeliNeonBlue = Color(0xFF1D4ED8)
val NeliPaleBlue = Color(0xFF60A5FA)
val NeliNeonCyan = Color(0xFFFF8427)

// Reactive Clean Warm Light <-> Subtle Black-Blue Midnight Cinema Palette
val NeliBackground: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF6F3) else Color(0xFF050814)

val NeliBackgroundDeep: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFECE6) else Color(0xFF040610)

val NeliBackgroundMid: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFFBF9) else Color(0xFF090F20)

val NeliBackgroundLight: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFDE4DB) else Color(0xFF131E38)

val NeliSurface: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFFFFF) else Color(0xFF0B1122)

val NeliSurfaceVariant: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF0EA) else Color(0xFF121C34)

val NeliSurfaceHighlight: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFE3D9) else Color(0xFF1A2847)

val NeliCardPurple: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF4F0) else Color(0xFF0B1224)

val NeliCardPurpleLight: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFECE5) else Color(0xFF131D36)

// Main Brand Accent Aliases (Pink & Orange)
val NeliNeonOrange = Color(0xFFFF6D1A)
val NeliNeonMagenta = Color(0xFFFF2A85)

val NeliPinkOrangeColors = listOf(
    NeliPink,
    NeliSunsetCoral,
    NeliWarmOrange
)

val NeliPinkOrangeBrush: Brush
    get() = Brush.horizontalGradient(NeliPinkOrangeColors)

val NeliLogoGradientColors = listOf(
    NeliPink,
    NeliSunsetCoral,
    NeliWarmOrange,
    NeliOrangeLight,
    NeliBlackBlueGlow
)

val NeliLogoGradientBrush: Brush
    get() = Brush.horizontalGradient(
        colors = listOf(
            NeliPink,
            NeliSunsetCoral,
            NeliWarmOrange
        )
    )

val NeliLogoButtonBrush: Brush
    get() = Brush.horizontalGradient(
        colors = listOf(
            NeliPink,
            NeliSunsetCoral,
            NeliWarmOrange
        )
    )

val NeliLogoVerticalBarBrush: Brush
    get() = Brush.verticalGradient(
        colors = listOf(
            NeliPink,
            NeliWarmOrange,
            NeliBlackBlueGlow
        )
    )

val NeliLogoSweepBrush: Brush
    get() = Brush.sweepGradient(
        listOf(
            NeliPink,
            NeliWarmOrange,
            NeliOrangeLight,
            NeliBlackBlueGlow,
            NeliPink
        )
    )

// Primary Streaming Accents (Main Pink + Main Orange)
val NeliMagenta = Color(0xFFFF2A85)
val NeliMagentaDark = Color(0xFFD81B6B)
val NeliMagentaLight = Color(0xFFFF70B0)
val NeliMagentaGlow = Color(0x55FF2A85)
val NeliOrangeGlow = Color(0x55FF6D1A)

// Secondary Highlight Accents (Vibrant Orange paired with Main Pink)
val NeliGenreCyan: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFE05200) else Color(0xFFFF7A18)

val NeliDurationViolet = Color(0xFFFF964F)
val NeliRatingPink = Color(0xFFFF2A85)

// Aliases used across components
val NeliCyan = Color(0xFFFF7A18)
val NeliCyanDark = Color(0xFF1E3A8A)
val NeliLiveRed = Color(0xFFFF2A6D)
val NeliLiveRedGlow = Color(0x66FF2A6D)

val NeliTextPrimary: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF0E1529) else Color(0xFFFFFFFF)

val NeliTextSecondary: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF4B556E) else Color(0xFFBCC6DD)

val NeliTextMuted: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF6E7891) else Color(0xFF7D8BA8)

val NeliAccentGreen = Color(0xFF22C55E)
val NeliAccentPurple = Color(0xFFFF6D1A)

val NeliBorder: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFD8CC) else Color(0xFF1E2D50)

val NeliMainBackgroundBrush: Brush
    get() = if (NeliThemeManager.isLightMode) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFFBF9),
                Color(0xFFFFF2EC),
                Color(0xFFFFEBE3)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF081024),
                Color(0xFF050814),
                Color(0xFF060B1A)
            )
        )
    }

val NeliCardGradientBrush: Brush
    get() = if (NeliThemeManager.isLightMode) {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFFFEFE9)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF121C36),
                Color(0xFF091022)
            )
        )
    }
