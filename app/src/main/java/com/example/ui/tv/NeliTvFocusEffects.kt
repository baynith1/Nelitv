package com.example.ui.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import com.example.ui.theme.NeliThemeManager

@Immutable
data class NeliTvConfiguration(
    val isTelevision: Boolean = false,
    val isHardwareTv: Boolean = false,
    val uiScaleMultiplier: Float = 1.0f,
    val buttonScaleMultiplier: Float = 1.18f,
    val buttonMinHeight: Dp = 48.dp,
    val cardPaddingMultiplier: Float = 1.0f,
    val defaultGrowScale: Float = 1.08f,
    val safeOverscanPadding: Dp = 0.dp
) {
    val isTvDevice: Boolean get() = isTelevision || isHardwareTv
}

val LocalTvConfiguration = compositionLocalOf { NeliTvConfiguration() }

object NeliTvDetector {
    /**
     * Accurately detects whether the running environment is hardware Android Smart TV / TV Box / Leanback / Fire TV.
     * Strictly verifies android.hardware.type.television and related TV system features.
     */
    fun isHardwareTelevision(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val config = context.resources.configuration
        if ((config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val pm = context.packageManager
        if (pm.hasSystemFeature("android.hardware.type.television") ||
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature("android.software.leanback") ||
            pm.hasSystemFeature("amazon.hardware.fire_tv")
        ) {
            return true
        }
        // TV boxes (e.g., Amlogic, Allwinner, Rockchip) that lack touchscreens and are wide screens
        val hasNoTouch = !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        if (hasNoTouch && config.screenWidthDp >= 600) {
            return true
        }
        return false
    }

    /**
     * Automatically detects whether the running device is a Smart TV / TV Box or a Mobile Phone/Tablet.
     */
    fun isTelevision(context: Context): Boolean {
        return NeliThemeManager.forceTvMode ?: isHardwareTelevision(context)
    }

    /**
     * Resolves the complete TV layout configuration for UI scaling and remote ergonomics.
     */
    fun resolveConfiguration(context: Context): NeliTvConfiguration {
        val isHardware = isHardwareTelevision(context)
        val isTv = isTelevision(context)
        return NeliTvConfiguration(
            isTelevision = isTv,
            isHardwareTv = isHardware,
            uiScaleMultiplier = if (isTv) 1.20f else 1.0f,
            buttonScaleMultiplier = if (isTv) 1.25f else 1.0f,
            buttonMinHeight = if (isTv) 56.dp else 48.dp,
            cardPaddingMultiplier = if (isTv) 1.25f else 1.0f,
            defaultGrowScale = if (isTv) 1.10f else 1.06f,
            safeOverscanPadding = if (isTv) 20.dp else 0.dp
        )
    }
}

/**
 * Animated Gemini Halo Gradient palette for Smart TV Remote focus boundaries:
 * Matches 3D Neon Logo: Orange -> Magenta -> Purple -> Blue -> Cyan -> Orange wrap.
 */
val GeminiFocusGradientColors = listOf(
    Color(0xFFFF2A85), // Vivid Neli Pink
    Color(0xFFFF4F64), // Sunset Coral
    Color(0xFFFF6D1A), // Radiant Ember Orange
    Color(0xFFFF984A), // Warm Apricot Orange
    Color(0xFF3B6FD8), // Subtle Black-Blue Glow
    Color(0xFFFF2A85)  // Wrap
)

/**
 * Universal growing effect modifier for Smart TV D-Pad focus & touch interaction:
 * 1. Scales up dynamically when focused (e.g., 1.08x) or pressed (1.04x).
 * 2. Elevated zIndex so the item hovers above neighboring cards/elements.
 * 3. Animated breathing Neon Halo boundary on focus.
 * 4. Triggers [onClick] on TV remote D-Pad Center/Enter key.
 */
@Composable
fun Modifier.growingInteractiveEffect(
    shape: Shape = RoundedCornerShape(14.dp),
    focusScale: Float = 1.08f,
    pressScale: Float = 1.04f,
    borderWidth: Dp = 2.dp,
    showHaloGlow: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: (() -> Unit)? = null
): Modifier {
    if (!LocalTvConfiguration.current.isTvDevice) return this

    var isFocused by remember { mutableStateOf(false) }
    val isPressed by interactionSource.collectIsPressedAsState()

    val targetScale = when {
        isFocused -> focusScale
        isPressed -> pressScale
        else -> 1.0f
    }

    // Smooth non-overshooting tween prevents TV D-Pad bounce/jitter ("kuchezacheza")
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "neli_growing_scale"
    )

    val staticHaloBrush = remember {
        Brush.linearGradient(colors = GeminiFocusGradientColors)
    }

    return this
        .zIndex(if (isFocused || isPressed) 12f else 0f)
        .graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
        }
        .onFocusChanged { state ->
            isFocused = state.isFocused || state.hasFocus
        }
        .focusable(interactionSource = interactionSource)
        .then(
            if (isFocused && showHaloGlow) {
                Modifier
                    .shadow(
                        elevation = 8.dp,
                        shape = shape,
                        spotColor = Color(0xFFFF6D1A),
                        ambientColor = Color(0xFFFF2A85)
                    )
                    .border(
                        width = borderWidth,
                        brush = staticHaloBrush,
                        shape = shape
                    )
            } else if (isPressed) {
                Modifier.border(
                    width = 1.5.dp,
                    color = Color(0xFFFF2A85).copy(alpha = 0.85f),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
        .onKeyEvent { keyEvent ->
            if (keyEvent.type == KeyEventType.KeyUp &&
                (keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
            ) {
                onClick?.invoke()
                true
            } else {
                false
            }
        }
}

/**
 * Rock-solid card grow effect with smooth 1.04x expansion & crisp neon border (zero TV jitter).
 */
@Composable
fun Modifier.tvCardGrow(
    shape: Shape = RoundedCornerShape(16.dp),
    focusScale: Float = 1.04f,
    onClick: (() -> Unit)? = null
): Modifier = growingInteractiveEffect(
    shape = shape,
    focusScale = focusScale,
    pressScale = 1.02f,
    borderWidth = 2.dp,
    showHaloGlow = true,
    onClick = onClick
)

/**
 * Remote-friendly button grow effect with 1.06x smooth expansion.
 */
@Composable
fun Modifier.tvButtonGrow(
    shape: Shape = RoundedCornerShape(12.dp),
    focusScale: Float = 1.06f,
    onClick: (() -> Unit)? = null
): Modifier = growingInteractiveEffect(
    shape = shape,
    focusScale = focusScale,
    pressScale = 1.02f,
    borderWidth = 2.dp,
    showHaloGlow = true,
    onClick = onClick
)

/**
 * Dedicated Android TV Player Control growing focus modifier.
 * Gives every player button a crisp, unmistakable grow + neon ring when navigated by TV remote.
 */
@Composable
fun Modifier.tvPlayerControlFocus(
    shape: Shape = RoundedCornerShape(50),
    focusScale: Float = 1.14f,
    borderWidth: Dp = 2.2.dp,
    onClick: (() -> Unit)? = null
): Modifier = growingInteractiveEffect(
    shape = shape,
    focusScale = focusScale,
    pressScale = 1.05f,
    borderWidth = borderWidth,
    showHaloGlow = true,
    onClick = onClick
)

/**
 * Tile/menu item grow effect with calm 1.03x expansion for settings & list items.
 */
@Composable
fun Modifier.tvTileGrow(
    shape: Shape = RoundedCornerShape(14.dp),
    focusScale: Float = 1.03f,
    onClick: (() -> Unit)? = null
): Modifier = growingInteractiveEffect(
    shape = shape,
    focusScale = focusScale,
    pressScale = 1.01f,
    borderWidth = 1.5.dp,
    showHaloGlow = true,
    onClick = onClick
)

/**
 * High-performance Compose modifier for Smart TV D-Pad focusability without jitter or overshoot.
 */
@Composable
fun Modifier.tvGeminiFocusable(
    shape: Shape = RoundedCornerShape(14.dp),
    focusScale: Float = 1.04f,
    borderWidth: Dp = 2.dp,
    onClick: (() -> Unit)? = null
): Modifier = growingInteractiveEffect(
    shape = shape,
    focusScale = focusScale,
    pressScale = 1.02f,
    borderWidth = borderWidth,
    showHaloGlow = true,
    onClick = onClick
)
