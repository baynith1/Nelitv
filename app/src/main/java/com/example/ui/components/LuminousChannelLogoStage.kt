package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.ChannelRepository
import com.example.model.LiveChannel

/**
 * Refined cinema-dark category mood palette for fast, cohesive broadcast cards
 * without flashy neon borders or heavy per-frame radial draws.
 */
data class ChannelGlowPalette(
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val badgeAccent: Color
)

fun resolveChannelGlowPalette(channel: LiveChannel): ChannelGlowPalette {
    val cats = channel.categories.joinToString(" ").lowercase()
    val name = channel.name.lowercase()
    return when {
        name.contains("azam one") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF4A2812),
            secondaryGlow = Color(0xFF1A0E08),
            badgeAccent = Color(0xFFEA580C)
        )
        name.contains("azam two") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF102A54),
            secondaryGlow = Color(0xFF071328),
            badgeAccent = Color(0xFF2563EB)
        )
        name.contains("sinema") || cats.contains("movie") || name.contains("kix") ||
            name.contains("mbc 2") || name.contains("mbc action") || name.contains("film") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF3E3A10),
            secondaryGlow = Color(0xFF141307),
            badgeAccent = Color(0xFFCA8A04)
        )
        cats.contains("sport") || name.contains("sport") || name.contains("espn") ||
            name.contains("bein") || name.contains("mutv") || name.contains("lfc") ||
            name.contains("epl") || name.contains("fifa") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF0D2E2A),
            secondaryGlow = Color(0xFF07141F),
            badgeAccent = Color(0xFF0F766E)
        )
        cats.contains("kid") || name.contains("tom") || name.contains("pop") ||
            name.contains("cartoon") || name.contains("baby") || name.contains("cbeebies") ||
            name.contains("mbc 3") || name.contains("fix") || name.contains("anime") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF2B2512),
            secondaryGlow = Color(0xFF11141E),
            badgeAccent = Color(0xFFD97706)
        )
        cats.contains("news") || name.contains("bbc") || name.contains("cnn") ||
            name.contains("jazeera") || name.contains("africa news") || name.contains("cgtn") ||
            name == "utv" || name.startsWith("utv ") || name.contains("ntv") || name.contains("tv47") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF3B1218),
            secondaryGlow = Color(0xFF14090B),
            badgeAccent = Color(0xFFE50914)
        )
        cats.contains("music") || name.contains("wasafi") || name.contains("crown") ||
            name.contains("trace") || name.contains("music") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF2F1729),
            secondaryGlow = Color(0xFF120A12),
            badgeAccent = Color(0xFFBE185D)
        )
        channel.isAzam || name.contains("azam") || cats.contains("tanzania") -> ChannelGlowPalette(
            primaryGlow = Color(0xFF17263D),
            secondaryGlow = Color(0xFF090E18),
            badgeAccent = Color(0xFF1D4ED8)
        )
        else -> ChannelGlowPalette(
            primaryGlow = Color(0xFF1E222A),
            secondaryGlow = Color(0xFF0A0B0E),
            badgeAccent = Color(0xFF3F3F46)
        )
    }
}

/**
 * Lightweight, ultra-fast OLED-black cinema studio stage for channel logos.
 * Uses a single hardware-accelerated vertical atmospheric gradient so white
 * and colored logos stay razor-sharp while scrolling at 60/120fps.
 */
@Composable
fun LuminousChannelLogoStage(
    channel: LiveChannel,
    modifier: Modifier = Modifier,
    stageCornerRadius: Dp = 12.dp,
    plaqueCornerRadius: Dp = 10.dp,
    outerPadding: Dp = 0.dp,
    logoPadding: Dp = 12.dp,
    compact: Boolean = false,
    decodeWidthPx: Int = 360,
    decodeHeightPx: Int = 220,
    tagPrefix: String = "channel_logo_stage"
) {
    val context = LocalContext.current
    val palette = remember(channel.id, channel.name, channel.categories) {
        resolveChannelGlowPalette(channel)
    }

    val primaryLogoUrl = remember(channel.id, channel.thumbnailUrl) {
        ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
    }
    val fallbackLogoUrl = remember(channel.id, channel.name) {
        ChannelRepository.resolveFallbackChannelLogoUrl(channel)
    }
    var activeLogoUrl by remember(channel.id, primaryLogoUrl) {
        mutableStateOf(primaryLogoUrl)
    }
    var isLogoFailed by remember(channel.id, activeLogoUrl) {
        mutableStateOf(activeLogoUrl.isBlank())
    }

    val channelInitials = remember(channel.name) {
        val parts = channel.name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.size >= 2) {
            "${parts[0].first()}${parts[1].first()}".uppercase()
        } else {
            channel.name.trim().take(3).uppercase()
        }
    }

    val logoRequest = remember(channel.id, activeLogoUrl, decodeWidthPx, decodeHeightPx) {
        ImageRequest.Builder(context)
            .data(activeLogoUrl.ifBlank { null })
            .addHeader(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            .size(decodeWidthPx, decodeHeightPx)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }

    val stageShape = RoundedCornerShape(stageCornerRadius)
    val backdropBrush = remember(palette) {
        Brush.verticalGradient(
            colors = listOf(
                palette.primaryGlow,
                palette.secondaryGlow,
                Color(0xFF050505)
            )
        )
    }

    Box(
        modifier = modifier
            .clip(stageShape)
            .background(backdropBrush)
            .padding(outerPadding)
            .testTag("${tagPrefix}_${channel.id}"),
        contentAlignment = Alignment.Center
    ) {
        if (activeLogoUrl.isBlank() || isLogoFailed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = "${channel.name} logo",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(if (compact) 16.dp else 22.dp)
                )
                Text(
                    text = channelInitials,
                    color = Color.White,
                    fontSize = if (compact) 12.sp else 16.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.8.sp
                )
            }
        } else {
            AsyncImage(
                model = logoRequest,
                contentDescription = "${channel.name} logo",
                contentScale = ContentScale.Fit,
                onSuccess = {
                    isLogoFailed = false
                },
                onError = {
                    if (activeLogoUrl != fallbackLogoUrl && fallbackLogoUrl.isNotBlank()) {
                        activeLogoUrl = fallbackLogoUrl
                    } else {
                        isLogoFailed = true
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (logoPadding > 0.dp) logoPadding else 18.dp,
                        end = if (logoPadding > 0.dp) logoPadding else 18.dp,
                        top = if (logoPadding > 0.dp) logoPadding else 20.dp,
                        bottom = if (logoPadding > 0.dp) logoPadding else 40.dp
                    )
            )
        }
    }
}

/**
 * Crisp dark-backed circular mini-logo avatar for compact lists & player channel switcher.
 */
@Composable
fun ChannelMiniLogoBadge(
    channel: LiveChannel,
    size: Dp = 34.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = remember(channel.id, channel.name, channel.categories) {
        resolveChannelGlowPalette(channel)
    }
    val primaryLogoUrl = remember(channel.id, channel.thumbnailUrl) {
        ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
    }
    val fallbackLogoUrl = remember(channel.id, channel.name) {
        ChannelRepository.resolveFallbackChannelLogoUrl(channel)
    }
    var activeLogoUrl by remember(channel.id, primaryLogoUrl) {
        mutableStateOf(primaryLogoUrl)
    }
    var isFailed by remember(channel.id, activeLogoUrl) {
        mutableStateOf(activeLogoUrl.isBlank())
    }
    val initials = remember(channel.name) {
        val parts = channel.name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.size >= 2) "${parts[0].first()}${parts[1].first()}".uppercase()
        else channel.name.trim().take(2).uppercase()
    }
    val badgeRequest = remember(channel.id, activeLogoUrl) {
        ImageRequest.Builder(context)
            .data(activeLogoUrl.ifBlank { null })
            .addHeader(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            .size(120, 120)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (isFailed || activeLogoUrl.isBlank()) palette.badgeAccent else Color(0xFF0A0A0A))
            .border(1.dp, Color(0xFF2E2E2E), CircleShape)
            .padding(if (isFailed || activeLogoUrl.isBlank()) 0.dp else 4.dp)
            .testTag("channel_avatar_logo_${channel.id}"),
        contentAlignment = Alignment.Center
    ) {
        if (isFailed || activeLogoUrl.isBlank()) {
            Text(
                text = initials,
                color = Color.White,
                fontSize = if (size <= 30.dp) 9.5.sp else 11.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false
            )
        } else {
            AsyncImage(
                model = badgeRequest,
                contentDescription = "${channel.name} avatar",
                contentScale = ContentScale.Fit,
                onError = {
                    if (activeLogoUrl != fallbackLogoUrl && fallbackLogoUrl.isNotBlank()) {
                        activeLogoUrl = fallbackLogoUrl
                    } else {
                        isFailed = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
