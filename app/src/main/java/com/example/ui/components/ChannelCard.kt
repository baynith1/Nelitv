package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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

private val CinemaTileBottomScrim = Brush.verticalGradient(
    colors = listOf(
        Color.Transparent,
        Color(0x55000000),
        Color(0xEE000000)
    )
)

/**
 * Clean Netflix-style cinematic 16:10 Live TV channel tile:
 * - Pure dark OLED surface with subtle atmospheric category mood backdrop
 * - Crisp centered channel logo (no harsh white box or flashy neon borders)
 * - Top-right crimson LIVE badge + optional top-left LOCKED badge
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
    channelNumber: Int? = null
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
        val isPremiumActive = subState.isActiveNow
        remember(
            channel.id,
            lockAllForFree,
            lockAllAzamForFree,
            lockedChannelIds,
            isPremiumActive,
            isTvDevice
        ) {
            !isTvDevice && NeliAdminManager.isChannelLockedForUser(
                channelId = channel.id,
                channelObj = channel,
                isPremiumActive = isPremiumActive,
                context = context
            )
        }
    }

    val tileShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .testTag("channel_card_${channel.id}")
            .fillMaxWidth()
            .aspectRatio(1.25f)
            .tvGeminiFocusable(
                shape = tileShape,
                focusScale = 1.07f,
                borderWidth = 2.dp,
                onClick = onClick
            )
            .clip(tileShape)
            .background(Color(0xFF0A0A0A))
            .border(1.dp, Color(0xFF282832), tileShape)
            .clickable(onClick = onClick)
    ) {
        // Atmospheric dark cinema logo stage filling full tile edge-to-edge
        LuminousChannelLogoStage(
            channel = channel,
            modifier = Modifier.fillMaxSize(),
            stageCornerRadius = 0.dp,
            outerPadding = 0.dp,
            logoPadding = 0.dp,
            compact = false,
            decodeWidthPx = 300,
            decodeHeightPx = 240,
            tagPrefix = "channel_logo_stage"
        )

        // Subtle dark vignette at bottom for razor-sharp channel name legibility
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(48.dp)
                .background(CinemaTileBottomScrim)
        )

        // Top-left LOCKED badge (unpaid mobile) OR Smart TV remote channel number (#1, #2, ...)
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
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xDD0A0C14))
                    .border(0.9.dp, Color(0x9900E5FF), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 2.5.dp)
                    .testTag("channel_number_badge_${channel.id}")
            ) {
                Text(
                    text = "#$channelNumber",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.4.sp
                )
            }
        }

        // Top-right NeliTv logo-colored LIVE pill
        LiveIndicatorBadge(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        )

        // Bottom-centered crisp bold channel name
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
