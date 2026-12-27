package com.example.celebration

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.MediaContent
import com.example.ui.tv.tvButtonGrow
import kotlinx.coroutines.delay

/**
 * A. ANDROID MOBILE CELEBRATION & WELCOME POPUP
 * - Centered premium card with holiday artwork, dynamic seasonal NeliPlay logo, personalized greeting
 * - Clearly visible top-right X close button (48.dp touch target)
 * - Real NeliPlay recommended movie card with FREE TODAY pill & WATCH NOW action
 * - Never interrupts active video playback
 */
@Composable
fun NeliMobileCelebrationPopup(
    state: CelebrationRuntimeState,
    recommendedMedia: MediaContent?,
    onWatchNow: (MediaContent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeWin = state.activeWindow
    val themeId = state.effectiveThemeId
    val greetingTitle = if (activeWin != null) {
        NeliCelebrationEngine.formatGreetingTitle(activeWin.event, state.personalizedUserName)
    } else if (state.isFirstTimeVisitor) {
        if (state.personalizedUserName == NeliCelebrationEngine.FALLBACK_USER_NAME) {
            "${state.personalizedUserName}, welcome to NeliPlay!"
        } else {
            "Welcome to NeliPlay, ${state.personalizedUserName}!"
        }
    } else {
        "Welcome back, ${state.personalizedUserName}!"
    }
    val greetingBody = activeWin?.event?.greetingBody
        ?: "Enjoy Swahili movies, trending series, Short TV and Live TV — all in one place."

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xB8030612))
            .clickable(onClick = onDismiss)
            .padding(20.dp)
            .testTag("mobile_celebration_popup"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(themeId.bannerStartHex),
                                Color(themeId.bannerEndHex),
                                Color(0xFF0A0F1F)
                            )
                        )
                    )
                    .border(
                        1.5.dp,
                        Brush.linearGradient(listOf(Color(themeId.accentHex), Color(themeId.secondaryHex))),
                        RoundedCornerShape(24.dp)
                    )
            ) {
                // Clearly visible top-right X close button (full 48.dp touch target)
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .testTag("mobile_celebration_close_x")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close celebration popup",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NeliDynamicBrandLogo(
                        size = if (hasDedicatedSeasonalLogoDrawable(state.effectiveLogoId)) 118.dp else 78.dp,
                        themeId = state.effectiveLogoId,
                        contentDescription = "NeliPlay Seasonal Logo"
                    )

                    if (activeWin != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(themeId.secondaryHex).copy(alpha = 0.22f))
                                .border(1.dp, Color(themeId.secondaryHex).copy(alpha = 0.65f), RoundedCornerShape(50))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = activeWin.event.name.uppercase(),
                                color = Color(0xFFFDE047),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }

                    Text(
                        text = greetingTitle,
                        color = Color(0xFFFDE047),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        lineHeight = 27.sp
                    )

                    Text(
                        text = greetingBody,
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )

                    // Compatible secondary overlapping greeting note (holiday collision support)
                    if (state.secondaryWindows.isNotEmpty()) {
                        Text(
                            text = "Also celebrating: ${state.secondaryWindows.joinToString(" • ") { it.event.name }}",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Active Free Celebration Access badge (only when real/simulated promo is active)
                    if (state.activePromotion != null && state.preferences.freeCelebrationAnnouncementsEnabled) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x33E11D48))
                                .border(1.dp, Color(0xFFE11D48), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFDE047),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "FREE CELEBRATION ACCESS ACTIVE",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Real occasion-based NeliPlay movie/series recommendation card
                    if (recommendedMedia != null && state.preferences.movieRecommendationsEnabled) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xAA0B1226))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = recommendedMedia.posterUrl,
                                contentDescription = recommendedMedia.cleanDisplayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 58.dp, height = 82.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1E293B))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (state.activePromotion != null) "SPECIAL PICK • FREE TODAY" else "SPECIAL PICK FOR YOU",
                                    color = Color(0xFFFDE047),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = recommendedMedia.cleanDisplayTitle,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            Brush.horizontalGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316)))
                                        )
                                        .clickable {
                                            onDismiss()
                                            onWatchNow(recommendedMedia)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .testTag("mobile_celebration_watch_now"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Watch now",
                                        tint = Color(0xFF0A0F1F),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Watch Now",
                                        color = Color(0xFF0A0F1F),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Your Home of Swahili Entertainment",
                        color = Color(0xFFFDE047).copy(alpha = 0.9f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(listOf(Color(themeId.accentHex), Color(themeId.secondaryHex)))
                            )
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 12.dp)
                            .testTag("mobile_celebration_thank_you"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Thank You!",
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * B. ANDROID TV DEDICATED CELEBRATION POPUP (Strictly login-free!)
 * - Positioned in the UPPER portion of the screen
 * - Large seasonal artwork, seasonal NeliPlay logo, large readable greeting
 * - Dedicated LARGE D-pad focusable CLOSE button BELOW the popup content (OK/ENTER selectable)
 * - Optional configurable auto-dismiss countdown timer that never interferes with playback or remote focus
 */
@Composable
fun NeliTvCelebrationPopup(
    state: CelebrationRuntimeState,
    recommendedMedia: MediaContent?,
    onWatchNow: (MediaContent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeWin = state.activeWindow
    val themeId = state.effectiveThemeId
    val closeFocusRequester = remember { FocusRequester() }
    val autoSeconds = state.preferences.tvPopupAutoDismissSeconds
    var remainingSec by remember(autoSeconds) { mutableIntStateOf(autoSeconds) }

    val greetingTitle = if (activeWin != null) {
        NeliCelebrationEngine.formatGreetingTitle(activeWin.event, state.personalizedUserName)
    } else {
        "Welcome to NeliPlay, ${state.personalizedUserName}!"
    }
    val greetingBody = activeWin?.event?.greetingBody
        ?: "Every Country. Every Celebration. One NeliPlay."

    LaunchedEffect(Unit) {
        delay(120L)
        runCatching { closeFocusRequester.requestFocus() }
    }

    LaunchedEffect(autoSeconds) {
        if (autoSeconds > 0) {
            while (remainingSec > 0) {
                delay(1000L)
                remainingSec--
            }
            onDismiss()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x9E030612))
            .padding(top = 34.dp, start = 48.dp, end = 48.dp)
            .testTag("tv_celebration_popup"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Upper TV Celebration Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(themeId.bannerStartHex),
                                Color(themeId.bannerEndHex),
                                Color(0xFF0A1024)
                            )
                        )
                    )
                    .border(
                        2.dp,
                        Brush.linearGradient(listOf(Color(themeId.accentHex), Color(themeId.secondaryHex))),
                        RoundedCornerShape(24.dp)
                    )
                    .padding(26.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                NeliDynamicBrandLogo(
                    size = if (hasDedicatedSeasonalLogoDrawable(state.effectiveLogoId)) 126.dp else 96.dp,
                    themeId = state.effectiveLogoId,
                    contentDescription = "NeliPlay TV Seasonal Logo"
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = activeWin?.event?.name?.uppercase() ?: "NELIPLAY CELEBRATION",
                        color = Color(themeId.secondaryHex),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = greetingTitle,
                        color = Color(0xFFFDE047),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 33.sp
                    )
                    Text(
                        text = greetingBody,
                        color = Color(0xFFE2E8F0),
                        fontSize = 16.sp,
                        lineHeight = 22.sp
                    )
                    Text(
                        text = "Every Country. Every Celebration. One NeliPlay.",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (recommendedMedia != null && state.preferences.movieRecommendationsEnabled) {
                    AsyncImage(
                        model = recommendedMedia.posterUrl,
                        contentDescription = recommendedMedia.cleanDisplayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 96.dp, height = 136.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, Color(themeId.secondaryHex), RoundedCornerShape(14.dp))
                    )
                }
            }

            // Dedicated Large D-pad Focusable Action Row BELOW Popup Content
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (recommendedMedia != null && state.preferences.movieRecommendationsEnabled) {
                    Row(
                        modifier = Modifier
                            .tvButtonGrow(
                                shape = RoundedCornerShape(50),
                                focusScale = 1.08f,
                                onClick = {
                                    onDismiss()
                                    onWatchNow(recommendedMedia)
                                }
                            )
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFFBBF24), Color(0xFFF97316))))
                            .clickable {
                                onDismiss()
                                onWatchNow(recommendedMedia)
                            }
                            .padding(horizontal = 28.dp, vertical = 14.dp)
                            .testTag("tv_celebration_watch_now_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Watch special movie",
                            tint = Color(0xFF0A0F1F),
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "WATCH NOW",
                            color = Color(0xFF0A0F1F),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // Required Primary TV Dismissal Mechanism: Large, D-pad Focusable CLOSE button below content
                Row(
                    modifier = Modifier
                        .focusRequester(closeFocusRequester)
                        .tvButtonGrow(
                            shape = RoundedCornerShape(50),
                            focusScale = 1.08f,
                            onClick = onDismiss
                        )
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF1E293B))
                        .border(2.dp, Color.White, RoundedCornerShape(50))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 36.dp, vertical = 14.dp)
                        .testTag("tv_celebration_close_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close celebration popup",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (autoSeconds > 0 && remainingSec > 0) "CLOSE (${remainingSec}s)" else "CLOSE",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

/**
 * PHASE 16: NELIPLAY SUPER THANKS (Animated Appreciation Popup)
 * - No social sharing, no mandatory login, no payment required, never interrupts playback.
 */
@Composable
fun NeliSuperThanksPopup(
    milestone: SuperThanksMilestone,
    userName: String,
    logoThemeId: CelebrationThemeId,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val headline = milestone.headline.replace("{name}", userName)
    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xAD040814))
                .clickable(onClick = onDismiss)
                .padding(24.dp)
                .testTag("super_thanks_popup"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 400.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF1B1038), Color(0xFF0A0F24)))
                    )
                    .border(
                        1.5.dp,
                        Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFFF2E7E))),
                        RoundedCornerShape(24.dp)
                    )
                    .clickable(enabled = false) {}
                    .padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NeliDynamicBrandLogo(size = 68.dp, themeId = logoThemeId)
                    Text(
                        text = "NELIPLAY SUPER THANKS",
                        color = Color(0xFFFDE047),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = headline,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = milestone.message,
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 19.sp
                    )
                    Text(
                        text = "Your Home of Swahili Entertainment.",
                        color = Color(0xFFFDE047),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFFBBF24), Color(0xFFFF2E7E))))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 12.dp)
                            .testTag("super_thanks_dismiss_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Thank You!",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}
