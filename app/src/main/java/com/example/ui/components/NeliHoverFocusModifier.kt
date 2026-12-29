package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Unified subtle hover & D-pad/keyboard focus feedback modifier for cards, tiles, pills, and CTAs.
 * - Uses GPU-only [graphicsLayer] scale so hover/focus NEVER causes layout shift.
 * - Adds a crisp subtle border highlight on pointer hover (tablets/Chromebooks/desktop) and focus (Android TV/keyboard).
 * - Touch-safe on mobile phones without blocking clicks or ripples.
 */
fun Modifier.neliHoverAndFocus(
    shape: Shape = RoundedCornerShape(14.dp),
    accentBorderColor: Color = Color(0xCCFF2A85),
    hoverScale: Float = 1.022f,
    focusScale: Float = 1.032f,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled) return@composed this
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var isFocused by remember { mutableStateOf(false) }

    val targetScale = when {
        isFocused -> focusScale
        isHovered -> hoverScale
        else -> 1f
    }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 150),
        label = "neli_hover_focus_scale"
    )
    val borderAlpha by animateFloatAsState(
        targetValue = when {
            isFocused -> 0.92f
            isHovered -> 0.65f
            else -> 0f
        },
        animationSpec = tween(durationMillis = 150),
        label = "neli_hover_focus_border"
    )

    this
        .hoverable(interactionSource = interactionSource, enabled = enabled)
        .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
        .graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
        }
        .then(
            if (borderAlpha > 0.01f) {
                Modifier.border(
                    width = if (isFocused) 1.8.dp else 1.2.dp,
                    color = accentBorderColor.copy(alpha = borderAlpha),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
}
