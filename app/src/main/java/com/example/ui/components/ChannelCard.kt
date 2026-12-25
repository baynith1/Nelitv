package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.NeliAdminManager
import com.example.data.NeliSubscriptionManager
import com.example.model.LiveChannel
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.delay

private val CinemaTileBottomScrim = Brush.verticalGradient(
    colors = listOf(
        Color.Transparent,
        Color(0x55000000),
        Color(0xEE000000)
    )
)

private val LiveTileGlowBorderBrush = Brush.linearGradient(
    colors = listOf(
        Color(0xFF00E5FF),
        Color(0xFFFF2E7E),
        Color(0xFFFF8A00)
    )
)

private val LiveTileHoverAuraBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x4200E5FF),
        Color(0x18FF2E7E),
        Color.Transparent
    )
)

/**
 * Clean Netflix-style cinematic 16:10 Live TV channel tile:
 * - Pure dark OLED surface with subtle atmospheric category mood backdrop
 * - Smooth GPU-only staggered entrance animation
 * - Luminous glowing hover/focus/press border & top aura sheen
 * - Top-right LIVE badge + optional top-left LOCKED/channel number badge
 * - Centered crisp white channel name over subtle bottom scrim
 *
 * When [isLockedOverride] is provided (e.g. lifted once in HomeScreen), avoids per-card
 * StateFlow subscriptions for ultra-fast 60/120fps scrolling.
 */
@Composable
fun ChannelCard(
    channel: LiveChannel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLockedOverride: Boolean? = null,
    channelNumber: Int? = null,
    isTvMode: Boolean = false,
    entranceIndex: Int = 0
) {
    val isLockedForCurrentUser = if (isLockedOverride != null) {
        isLockedOverride
    } else {
        val context = LocalContext.current
        val isTvDevice = remember(context, com.example.ui.theme.NeliThemeManager.forceTvMode) {
            com.example.ui.tv.NeliTvDetector.isTelevision(context)
        }
        val lockedChannelIds by NeliAdminManager.lockedChannelIds.collectAsState()
        val lockAllForFree by NeliAdminManager.areAllChannelsLocked.collectAsState()
        val lockAllAzamForFree by NeliAdminManager.areAllAzamChannelsLocked.collectAsState()
        val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
        val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()
        val isPremiumActive = subState.isActiveNow
        remember(
            channel.id,
            lockAllForFree,
            lockAllAzamForFree,
            lockedChannelIds,
            isPremiumActive,
            isTvDevice,
            regionInfo.isTanzania
        ) {
            regionInfo.isTanzania && !isTvDevice && NeliAdminManager.isChannelLockedForUser(
                channelId = channel.id,
                channelObj = channel,
                isPremiumActive = isPremiumActive,
                context = context
            )
        }
    }

    val tileShape = RoundedCornerShape(16.dp)
    val categorySubtitle = remember(channel.category, channel.categories) {
        val primary = channel.category.trim()
            .ifBlank { channel.categories.firstOrNull { it.isNotBlank() }.orEmpty() }
            .ifBlank { "Live Broadcast" }
        "$primary • HD"
    }

    // GPU-only staggered entrance animation (capped at first 10 tiles so fast scrolling stays instant)
    val entranceProgress = remember(channel.id) { Animatable(0f) }
    LaunchedEffect(channel.id) {
        val staggerMs = (entranceIndex.coerceIn(0, 10)) * 28L
        if (staggerMs > 0L) delay(staggerMs)
        entranceProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        )
    }

    // Interactive glowing hover / focus / press states
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHighlighted = isHovered || isFocused || isPressed

    val interactiveScale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.985f
            isHovered || isFocused -> 1.032f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "channel_tile_scale"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
        label = "channel_tile_glow"
    )

    Box(
        modifier = modifier
            .testTag("channel_card_${channel.id}")
            .fillMaxWidth()
            .aspectRatio(if (isTvMode) 1.58f else 1.25f)
            .graphicsLayer {
                val p = entranceProgress.value
                alpha = p
                translationY = (1f - p) * 18f
                val combinedScale = (0.965f + 0.035f * p) * interactiveScale
                scaleX = combinedScale
                scaleY = combinedScale
            }
            .tvGeminiFocusable(
                shape = tileShape,
                focusScale = if (isTvMode) 1.04f else 1.05f,
                borderWidth = if (isTvMode) 2.2.dp else 2.dp,
                onClick = onClick
            )
            .clip(tileShape)
            .background(if (isTvMode) Color(0xFF0A1122) else Color(0xFF0B1122))
            .border(
                width = 1.dp,
                color = if (isTvMode) Color(0xFF23365E) else Color(0xFF1E2D50),
                shape = tileShape
            )
            .hoverable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
    ) {
        // Atmospheric dark cinema logo stage filling full tile edge-to-edge
        LuminousChannelLogoStage(
            channel = channel,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (isTvMode) 22.dp else 0.dp),
            stageCornerRadius = 0.dp,
            outerPadding = 0.dp,
            logoPadding = if (isTvMode) 14.dp else 0.dp,
            compact = false,
            decodeWidthPx = if (isTvMode) 420 else 300,
            decodeHeightPx = if (isTvMode) 266 else 240,
            tagPrefix = "channel_logo_stage"
        )

        // Luminous hover/focus top sheen & neon rim glow (composited on GPU without relayout)
        if (glowAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = glowAlpha }
                    .background(LiveTileHoverAuraBrush)
                    .border(
                        width = 1.75.dp,
                        brush = LiveTileGlowBorderBrush,
                        shape = tileShape
                    )
            )
        }

        // Subtle dark vignette at bottom for razor-sharp channel name legibility
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(if (isTvMode) 60.dp else 48.dp)
                .background(CinemaTileBottomScrim)
        )

        // Top-left LOCKED badge (unpaid mobile) OR Smart TV remote channel number (CH 01, CH 02, ...)
        if (isLockedForCurrentUser) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xDD111111))
                    .border(0.8.dp, Color(0x99FF0099), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.5.dp)
                    .testTag("channel_locked_badge_${channel.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked Channel",
                    tint = Color.White,
                    modifier = Modifier.size(10.dp)
                )
                Text(
                    text = "LOCKED",
                    color = Color.White,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.3.sp
                )
            }
        } else if (channelNumber != null && channelNumber > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xE6080C18))
                    .border(1.dp, Color(0xAA00E5FF), RoundedCornerShape(7.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("channel_number_badge_${channel.id}")
            ) {
                Text(
                    text = if (isTvMode) "CH ${channelNumber.toString().padStart(2, '0')}" else "#$channelNumber",
                    color = Color.White,
                    fontSize = if (isTvMode) 10.sp else 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Top-right Neliplay logo-colored LIVE pill
        LiveIndicatorBadge(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        )

        // Bottom caption: crisp broadcast metadata on Android TV, centered bold title on mobile
        if (isTvMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = channel.name,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = categorySubtitle,
                    color = Color(0xFFB4C0D4),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = channel.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

private val NeliLiveBadgeBrush = Brush.horizontalGradient(
    colors = listOf(
        Color(0xFFFF6A00),
        Color(0xFFFF0080)
    )
)

@Composable
fun LiveIndicatorBadge(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(NeliLiveBadgeBrush)
            .padding(horizontal = 6.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
        Text(
            text = "LIVE",
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp
        )
    }
}
