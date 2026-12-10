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
        get() = if (isLightMode) "White Pink Cream (Light)" else "Black Cinema (Dark)"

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

// Pure OLED Black Cinema Surfaces + NeliTv App Logo Brand Palette
val NeliCinemaBlack = Color(0xFF000000)
val NeliCinemaSurface = Color(0xFF111111)
val NeliCinemaSurfaceElevated = Color(0xFF181818)
val NeliCinemaBorder = Color(0xFF262626)
val NeliCinemaRed = Color(0xFFFF007F)
val NeliCinemaRedDark = Color(0xFFD6006B)

// Exact NeliTv App Logo Signature Colors (Gold -> Orange -> Magenta -> Violet -> Blue -> Cyan)
val NeliGold = Color(0xFFFFC400)
val NeliWarmOrange = Color(0xFFFF7A00)
val NeliPink = Color(0xFFFF0099)
val NeliNeonPurple = Color(0xFF8B00FF)
val NeliNeonBlue = Color(0xFF0066FF)
val NeliPaleBlue = Color(0xFF38BDF8)
val NeliNeonCyan = Color(0xFF00E5FF)

// Reactive Clean Light <-> Pure OLED Black Cinema Palette
val NeliBackground: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF7F6) else Color(0xFF000000)

val NeliBackgroundDeep: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF0EE) else Color(0xFF000000)

val NeliBackgroundMid: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFFDFC) else Color(0xFF0B0B0B)

val NeliBackgroundLight: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFDEAE7) else Color(0xFF161616)

val NeliSurface: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFFFFF) else Color(0xFF121212)

val NeliSurfaceVariant: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF2F0) else Color(0xFF1A1A1A)

val NeliSurfaceHighlight: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFE8E4) else Color(0xFF242424)

val NeliCardPurple: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF5F4) else Color(0xFF111111)

val NeliCardPurpleLight: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFFFF0EE) else Color(0xFF1A1A1A)

// Legacy Logo Accent Aliases
val NeliNeonOrange = Color(0xFFFF7A00)
val NeliNeonMagenta = Color(0xFFFF0099)

val NeliLogoGradientColors = listOf(
    NeliGold,
    NeliWarmOrange,
    NeliPink,
    NeliNeonPurple,
    NeliNeonBlue,
    NeliNeonCyan
)

val NeliLogoGradientBrush: Brush
    get() = Brush.horizontalGradient(NeliLogoGradientColors)

val NeliLogoButtonBrush: Brush
    get() = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFFFF7A00),
            Color(0xFFFF0099),
            Color(0xFF8B00FF),
            Color(0xFF0077FF)
        )
    )

val NeliLogoVerticalBarBrush: Brush
    get() = Brush.verticalGradient(
        colors = listOf(
            NeliGold,
            NeliPink,
            NeliNeonPurple,
            NeliNeonCyan
        )
    )

val NeliLogoSweepBrush: Brush
    get() = Brush.sweepGradient(NeliLogoGradientColors + NeliGold)

// Primary Streaming Accent (NeliTv Signature Logo Magenta)
val NeliMagenta = Color(0xFFFF0099)
val NeliMagentaDark = Color(0xFFD6007A)
val NeliMagentaLight = Color(0xFFFF5EC4)
val NeliMagentaGlow = Color(0x55FF0099)

// Pill Badge Accents
val NeliGenreCyan: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF0077B6) else Color(0xFF00E5FF)

val NeliDurationViolet = Color(0xFFB388FF)
val NeliRatingPink = Color(0xFFFF0099)

// Aliases used across components
val NeliCyan = Color(0xFF00E5FF)
val NeliCyanDark = Color(0xFF0077FF)
val NeliLiveRed = Color(0xFFFF006E)
val NeliLiveRedGlow = Color(0x66FF006E)

val NeliTextPrimary: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF18181B) else Color(0xFFFFFFFF)

val NeliTextSecondary: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF52525B) else Color(0xFFB3B3B3)

val NeliTextMuted: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFF71717A) else Color(0xFF808080)

val NeliAccentGreen = Color(0xFF22C55E)
val NeliAccentPurple = Color(0xFF8B00FF)

val NeliBorder: Color
    get() = if (NeliThemeManager.isLightMode) Color(0xFFE4E4E7) else Color(0xFF262626)

val NeliMainBackgroundBrush: Brush
    get() = if (NeliThemeManager.isLightMode) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFFDFD),
                Color(0xFFFFF4F2),
                Color(0xFFFFF0EE)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF000000),
                Color(0xFF050505),
                Color(0xFF000000)
            )
        )
    }

val NeliCardGradientBrush: Brush
    get() = if (NeliThemeManager.isLightMode) {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFFFFFFF),
                Color(0xFFFFF2F0)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF151515),
                Color(0xFF0D0D0D)
            )
        )
    }
