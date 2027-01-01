package com.example.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliWarmOrange

/**
 * Exact Android TV Global Navigation order (centered beneath the NeliPlay logo, zero left sidebar):
 * 1. Home  2. Movies  3. Series  4. Shorts  5. Live TV  6. Midnight  7. Search  8. QR Install
 */
enum class TvNavDestination(val label: String) {
    HOME("Home"),
    MOVIES("Movies"),
    SERIES("Series"),
    SHORTS("Shorts"),
    LIVE_TV("Live TV"),
    MIDNIGHT("Midnight"),
    SEARCH("Search"),
    QR_INSTALL("QR Install")
}

/**
 * Shared global Android TV header used consistently across Home and Search pages.
 * Never rendered over video playback.
 */
@Composable
fun NeliTvGlobalHeader(
    selectedDestination: TvNavDestination,
    onSelectDestination: (TvNavDestination) -> Unit,
    modifier: Modifier = Modifier,
    initialFocusDestination: TvNavDestination? = null,
    initialFocusRequester: FocusRequester? = null
) {
    val tvCelebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
    val tvHolidayTheme = tvCelebrationState.effectiveThemeId
    val isTvHolidayActive = tvHolidayTheme != com.example.celebration.CelebrationThemeId.DEFAULT
    val tvHeaderTopColor = if (isTvHolidayActive) Color(tvHolidayTheme.bannerStartHex) else NeliBlackBlueDeep

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        tvHeaderTopColor.copy(alpha = 0.96f),
                        tvHeaderTopColor.copy(alpha = 0.84f),
                        Color.Transparent
                    )
                )
            )
            .padding(top = 18.dp, bottom = 12.dp, start = 28.dp, end = 28.dp)
            .testTag("tv_global_header"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Centered official NeliPlay logo + wordmark (shows seasonal emblem & festive pill automatically during holidays)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.testTag("tv_global_logo")
        ) {
            com.example.celebration.NeliDynamicBrandLogo(
                size = 34.dp,
                themeId = tvCelebrationState.effectiveLogoId,
                cornerRadius = 9.dp,
                contentDescription = "NeliPlay Icon"
            )
            Image(
                painter = painterResource(id = R.drawable.neliplay_wordmark_logo),
                contentDescription = "NeliPlay Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.height(32.dp)
            )
            if (isTvHolidayActive) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(tvHolidayTheme.accentHex).copy(alpha = 0.25f),
                                    Color(tvHolidayTheme.secondaryHex).copy(alpha = 0.22f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = Color(tvHolidayTheme.accentHex).copy(alpha = 0.72f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("tv_holiday_theme_badge")
                ) {
                    Text(
                        text = "✨ ${tvHolidayTheme.badgeLabel}",
                        color = Color(tvHolidayTheme.secondaryHex),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Centered horizontal navigation row directly beneath logo
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("tv_global_nav_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvNavDestination.entries.forEach { destination ->
                val isSelected = destination == selectedDestination
                val itemModifier = if (initialFocusRequester != null && destination == initialFocusDestination) {
                    Modifier.focusRequester(initialFocusRequester)
                } else {
                    Modifier
                }
                val leadingIcon: ImageVector? = when (destination) {
                    TvNavDestination.LIVE_TV -> Icons.Default.LiveTv
                    TvNavDestination.SEARCH -> Icons.Default.Search
                    TvNavDestination.QR_INSTALL -> Icons.Default.QrCode2
                    else -> null
                }

                TvGlobalNavPill(
                    label = destination.label,
                    icon = leadingIcon,
                    isSelected = isSelected,
                    isAccentAction = destination == TvNavDestination.QR_INSTALL,
                    onClick = { onSelectDestination(destination) },
                    modifier = itemModifier.testTag("tv_nav_${destination.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
private fun TvGlobalNavPill(
    label: String,
    icon: ImageVector?,
    isSelected: Boolean,
    isAccentAction: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    val scale = if (isFocused) 1.06f else 1.0f
    val containerColor = when {
        isFocused -> Color.White
        isSelected -> NeliBlackBlueElevated.copy(alpha = 0.96f)
        isAccentAction -> Color(0xFF161D36)
        else -> Color.Transparent
    }
    val contentColor = when {
        isFocused -> NeliBlackBlueDeep
        isSelected -> Color.White
        else -> Color(0xFFD0D8EE)
    }

    val shape = RoundedCornerShape(50)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .zIndex(if (isFocused) 10f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                val nextFocused = state.isFocused || state.hasFocus
                if (isFocused != nextFocused) isFocused = nextFocused
            }
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
    ) {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(containerColor)
                .then(
                    when {
                        isFocused -> Modifier.border(2.dp, NeliPinkOrangeBrush, shape)
                        isSelected -> Modifier.border(1.5.dp, NeliPinkOrangeBrush, shape)
                        isAccentAction -> Modifier.border(1.dp, NeliBlackBlueBorder, shape)
                        else -> Modifier
                    }
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isFocused) {
                        NeliPink
                    } else if (isSelected) {
                        NeliWarmOrange
                    } else {
                        contentColor
                    },
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                color = contentColor,
                fontSize = 14.sp,
                fontWeight = if (isSelected || isFocused) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Crisp Pink->Orange active destination indicator bar
        Box(
            modifier = Modifier
                .width(if (isSelected) 28.dp else 0.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(NeliPinkOrangeBrush)
        )
    }
}
