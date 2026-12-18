package com.example.ads

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.UserLocationManager
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.delay

private val WhatsAppGreenStart = Color(0xFF25D366)
private val WhatsAppGreenEnd = Color(0xFF128C7E)
private val SponsorGoldAccent = Color(0xFFFFD54F)

/**
 * 5-second animated in-player overlay ad (MovieBox style) for Tanzania direct sponsors.
 * - Smooth spring + Ken Burns zoom entrance and pulsing WhatsApp CTA button (replacing "Install").
 * - Auto-skips cleanly after 5 seconds (or immediately when tapping "Skip Ad").
 * - Tapping the ad or WhatsApp button opens WhatsApp directly to +255789287889 with pre-filled Swahili text.
 */
@Composable
fun NeliDirectPlayerOverlayAd(
    ad: NeliDirectAdItem,
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isTv = remember(context) { com.example.ui.tv.NeliTvDetector.isTelevision(context) }
    val totalSeconds = ad.durationSeconds.coerceIn(3, 5)
    var remainingSeconds by remember(ad.id, visible) { mutableIntStateOf(totalSeconds) }
    val smoothProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 950, easing = androidx.compose.animation.core.LinearEasing),
        label = "direct_ad_smooth_progress"
    )

    LaunchedEffect(ad.id, visible) {
        if (!visible) return@LaunchedEffect
        remainingSeconds = totalSeconds
        while (remainingSeconds > 0) {
            delay(1_000L)
            remainingSeconds -= 1
        }
        onDismiss()
    }

    val infiniteTransition = rememberInfiniteTransition(label = "direct_player_ad_motion")
    val kenBurnsScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.045f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ken_burns_scale"
    )
    val ctaPulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "whatsapp_cta_pulse"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + scaleIn(
            initialScale = 0.97f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
        ),
        exit = fadeOut(tween(220)) + scaleOut(targetScale = 1.02f, animationSpec = tween(200)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0E))
                .then(
                    if (isTv) Modifier else Modifier.clickable {
                        NeliDirectAdsManager.openDirectAdAction(context, ad)
                    }
                )
                .testTag("tz_direct_player_overlay_ad")
        ) {
            // Crisp full-frame artwork with subtle Ken Burns animation
            AsyncImage(
                model = remember(ad.imageUrl) {
                    ImageRequest.Builder(context)
                        .data(ad.resolvedImageModel())
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build()
                },
                contentDescription = ad.advertiserName.ifBlank { "Sponsored Ad" },
                contentScale = if (isTv) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = kenBurnsScale
                        scaleY = kenBurnsScale
                    }
            )

            // Subtle corner gradients so countdown & CTA stay crisp without hiding poster details
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.42f),
                            0.28f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.56f)
                        )
                    )
            )

            // Top-left "Ad" disclosure pill
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = if (isTv) 24.dp else 10.dp, top = if (isTv) 20.dp else 10.dp)
            ) {
                Text(
                    text = "Ad • TZ",
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = if (isTv) 12.sp else 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            // Top-right countdown pill: non-clickable view-only badge on Android TV (auto-skips after 5s), interactive Skip Ad on Mobile
            if (isTv) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 24.dp, top = 20.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("tz_direct_player_tv_countdown"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Ad ends in",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${remainingSeconds}s",
                        color = SponsorGoldAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 6.dp, top = 4.dp)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = onDismiss)
                        .testTag("tz_direct_player_skip_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${remainingSeconds}s",
                            color = SponsorGoldAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "|",
                            color = Color.White.copy(alpha = 0.35f),
                            fontSize = 11.sp
                        )
                        Text(
                            text = "Skip Ad",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Skip Ad",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Bottom-right CTA: Animated WhatsApp button on Mobile, crisp WhatsApp/Call badge on Android TV
            if (isTv) {
                if (ad.whatsappPhone.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = 20.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.horizontalGradient(listOf(WhatsAppGreenStart, WhatsAppGreenEnd)))
                            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = "WhatsApp",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "WhatsApp: ${ad.whatsappPhone}",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 10.dp)
                        .minimumInteractiveComponentSize()
                        .scale(ctaPulseScale)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(listOf(WhatsAppGreenStart, WhatsAppGreenEnd))
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .clickable { NeliDirectAdsManager.openDirectAdAction(context, ad) }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("tz_direct_player_whatsapp_cta"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = "WhatsApp",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = ad.ctaLabel.ifBlank { "WhatsApp" },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Bottom smooth continuous progress bar showing remaining 5s duration
            val progressFraction = smoothProgress
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(if (isTv) 3.5.dp else 2.5.dp)
                    .background(Color.White.copy(alpha = 0.18f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(1f - progressFraction)
                        .height(2.5.dp)
                        .background(
                            Brush.horizontalGradient(listOf(WhatsAppGreenStart, SponsorGoldAccent))
                        )
                )
            }
        }
    }
}

/**
 * Clean full-width 3:1 inline Tanzania sponsor banner card placed neatly inside Home
 * (zero text cropping, never adjacent to Unity Ads banners).
 */
@Composable
fun NeliDirectHomeBannerCard(
    ad: NeliDirectAdItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tz_direct_home_banner_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF1F222E)
                ) {
                    Text(
                        text = "Sponsored",
                        color = SponsorGoldAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = ad.advertiserName.ifBlank { "Featured Partner" },
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(WhatsAppGreenStart, WhatsAppGreenEnd)))
                    .clickable { NeliDirectAdsManager.openDirectAdAction(context, ad) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("tz_direct_banner_whatsapp_cta"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "Chat on WhatsApp",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = ad.ctaLabel.ifBlank { "WhatsApp" },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                .clickable { NeliDirectAdsManager.openDirectAdAction(context, ad) }
        ) {
            AsyncImage(
                model = remember(ad.imageUrl) {
                    ImageRequest.Builder(context)
                        .data(ad.resolvedImageModel())
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build()
                },
                contentDescription = ad.headline.ifBlank { ad.advertiserName },
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Home Hero Slider visual slide for Tanzania direct sponsor campaigns.
 * Framed with crisp image fit and subtle edge gradient so zero poster text is ever cut off.
 */
@Composable
fun NeliDirectHeroSliderSlide(
    ad: NeliDirectAdItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isTv = remember(context) { com.example.ui.tv.NeliTvDetector.isTelevision(context) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF12080A))
            .then(
                if (isTv) Modifier else Modifier.clickable {
                    NeliDirectAdsManager.openDirectAdAction(context, ad)
                }
            )
            .testTag("tz_direct_hero_slider_slide")
    ) {
        AsyncImage(
            model = remember(ad.imageUrl) {
                ImageRequest.Builder(context)
                    .data(ad.resolvedImageModel())
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
            },
            contentDescription = ad.advertiserName,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.22f),
                            0.45f to Color.Transparent,
                            0.82f to Color(0xFF0A0B10).copy(alpha = 0.84f),
                            1.0f to Color(0xFF0A0B10)
                        )
                    )
                )
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.68f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp)
        ) {
            Text(
                text = "Sponsored • TZ",
                color = SponsorGoldAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * Matching MovieBox bottom floating strip card when a Tanzania direct sponsor slide is active in the Hero Slider.
 */
@Composable
fun NeliDirectHeroFloatingStripCard(
    ad: NeliDirectAdItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isTv = remember(context) { com.example.ui.tv.NeliTvDetector.isTelevision(context) }
    Row(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xEE181822))
            .border(1.dp, WhatsAppGreenStart.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .then(
                if (isTv) Modifier else Modifier.clickable {
                    NeliDirectAdsManager.openDirectAdAction(context, ad)
                }
            )
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("tz_direct_hero_floating_strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AsyncImage(
            model = remember(ad.imageUrl) {
                ImageRequest.Builder(context)
                    .data(ad.resolvedImageModel())
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
            },
            contentDescription = ad.advertiserName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = ad.headline.ifBlank { ad.advertiserName },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Text(
                text = if (isTv) {
                    ad.subtitle.ifBlank { ad.whatsappPhone.ifBlank { "Sponsored • TZ" } }
                } else {
                    ad.subtitle.ifBlank { "Tap to chat on WhatsApp" }
                },
                color = Color.White.copy(alpha = 0.75f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isTv) {
            if (ad.whatsappPhone.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = ad.whatsappPhone,
                        color = SponsorGoldAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(listOf(WhatsAppGreenStart, WhatsAppGreenEnd)))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = "WhatsApp",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = ad.ctaLabel.ifBlank { "WhatsApp" },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

/**
 * MovieBox-style floating promotional popup host for Tanzania direct sponsor campaigns.
 * - Renders over dimmed Home with smooth spring scale-in animation, floating top-right 48dp X button,
 *   and zero collision with Unity Ads, Update Dialog, Sign-In, Midnight, or Video Player.
 */
@Composable
fun NeliDirectHomePopupHost(
    isHomeReadyAndIdle: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val ads by NeliDirectAdsManager.ads.collectAsState()
    val isUnityAdShowing by NeliAdManager.isAdCurrentlyDisplaying.collectAsState()

    var activePopupAd by remember { mutableStateOf<NeliDirectAdItem?>(null) }

    LaunchedEffect(isHomeReadyAndIdle, regionInfo.countryCode, ads, isUnityAdShowing) {
        if (!isHomeReadyAndIdle || isUnityAdShowing) return@LaunchedEffect
        if (activePopupAd != null) return@LaunchedEffect
        delay(1_800L)
        if (!isHomeReadyAndIdle || NeliAdManager.isAdCurrentlyDisplaying.value) return@LaunchedEffect
        val candidate = NeliDirectAdsManager.shouldShowLaunchPopup(context, regionInfo.countryCode)
        if (candidate != null) {
            NeliDirectAdsManager.markPopupVisible(context, true)
            activePopupAd = candidate
        }
    }

    LaunchedEffect(isUnityAdShowing) {
        if (isUnityAdShowing && activePopupAd != null) {
            activePopupAd = null
            NeliDirectAdsManager.markPopupVisible(context, false)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (activePopupAd != null) {
                NeliDirectAdsManager.markPopupVisible(context, false)
            }
        }
    }

    val popupAd = activePopupAd
    val dismissPopup = {
        activePopupAd = null
        NeliDirectAdsManager.markPopupVisible(context, false)
    }

    AnimatedVisibility(
        visible = popupAd != null && !isUnityAdShowing,
        enter = fadeIn(tween(260)) + scaleIn(
            initialScale = 0.86f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        ),
        exit = fadeOut(tween(200)) + scaleOut(targetScale = 0.90f, animationSpec = tween(180)),
        modifier = modifier.fillMaxSize()
    ) {
        if (popupAd != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable(onClick = dismissPopup)
                    .padding(horizontal = 22.dp, vertical = 32.dp)
                    .testTag("tz_direct_home_popup_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 340.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Floating MovieBox-style circular X button above top-right corner (48dp touch target)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.70f)
                        ) {
                            Text(
                                text = "Sponsored • TZ",
                                color = SponsorGoldAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        IconButton(
                            onClick = dismissPopup,
                            modifier = Modifier.testTag("tz_direct_home_popup_close")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC121218))
                                    .border(1.4.dp, Color.White.copy(alpha = 0.75f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close promotional popup",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Crisp golden-trimmed vertical promotional card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.67f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF160708))
                            .border(
                                width = 2.dp,
                                brush = Brush.linearGradient(
                                    listOf(SponsorGoldAccent, Color(0xFFFF8F00), SponsorGoldAccent)
                                ),
                                shape = RoundedCornerShape(24.dp)
                            )
                            .clickable {
                                NeliDirectAdsManager.openDirectAdAction(context, popupAd)
                                dismissPopup()
                            }
                            .testTag("tz_direct_home_popup_card")
                    ) {
                        val imageModifier = if (popupAd.cropOuterFrame) {
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.20f
                                    scaleY = 1.20f
                                }
                        } else {
                            Modifier.fillMaxSize()
                        }
                        AsyncImage(
                            model = remember(popupAd.imageUrl) {
                                ImageRequest.Builder(context)
                                    .data(popupAd.resolvedImageModel())
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED)
                                    .build()
                            },
                            contentDescription = popupAd.advertiserName,
                            contentScale = ContentScale.Crop,
                            modifier = imageModifier
                        )
                    }
                }
            }
        }
    }
}
