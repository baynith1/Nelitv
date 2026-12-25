package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliLogoGradientColors
import com.example.ui.theme.NeliNeonBlue
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliNeonPurple
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val NELI_SPLASH_TOTAL_DURATION_MS = 5_000L

/**
 * Polished 5-second OLED Splash Screen for NeliTv (Mobile & Tablet).
 * Automatically delegates to [NeliTvCinematicSplashScreen] (also 5 seconds) on Android TV / Smart TV.
 */
@Composable
fun NeliAnimatedSplashScreen(
    onSplashFinished: () -> Unit
) {
    val context = LocalContext.current
    val tvConfig = com.example.ui.tv.LocalTvConfiguration.current
    val isTvMode = tvConfig.isTvDevice || com.example.ui.tv.NeliTvDetector.isTelevision(context)
    if (isTvMode) {
        NeliTvCinematicSplashScreen(onSplashFinished = onSplashFinished)
        return
    }

    val easeOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }

    val ambientGlowAlpha = remember { Animatable(0f) }
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.76f) }
    val shockwaveProgress = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkOffsetY = remember { Animatable(24f) }
    val taglineAlpha = remember { Animatable(0f) }
    val loadingProgress = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    val syncStatusLabel by com.example.data.NeliStartupSyncManager.syncStatusLabel.collectAsState()
    val syncProgress by com.example.data.NeliStartupSyncManager.syncProgress.collectAsState()

    LaunchedEffect(syncProgress) {
        loadingProgress.animateTo(
            targetValue = syncProgress.coerceIn(0.15f, 1f),
            animationSpec = tween(durationMillis = 360, easing = LinearEasing)
        )
    }

    LaunchedEffect(Unit) {
        // Brand reveal animation runs in parallel while NeliStartupSyncManager syncs ALL content + TMDB + Updates
        launch {
            ambientGlowAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 360, easing = easeOut)
            )
        }
        launch {
            delay(100L)
            shockwaveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = easeOut)
            )
        }
        launch {
            delay(140L)
            wordmarkAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(140L)
            wordmarkOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 320, easing = easeOut)
            )
        }
        launch {
            delay(240L)
            taglineAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }

        // Ironclad Splash exit ceiling: hydrate local/cached catalog immediately and wait at most
        // 1.8s on cold install (0.65s cached), wrapped in a hard 2.1s wall-clock guard so Splash can NEVER freeze.
        try {
            kotlinx.coroutines.withTimeoutOrNull(2_100L) {
                com.example.data.NeliStartupSyncManager.awaitStartupSyncForSplash(
                    context = context.applicationContext,
                    minDisplayMs = 450L,
                    cachedMaxWaitMs = 650L,
                    coldStartMaxWaitMs = 1_800L
                )
            }
        } catch (_: Throwable) {
        }
        loadingProgress.animateTo(1f, animationSpec = tween(durationMillis = 120))

        launch {
            exitScale.animateTo(
                targetValue = 1.03f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            )
        }
        exitAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
        )
        onSplashFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050814))
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
            .testTag("animated_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        // Ambient Pink & Orange cinema atmosphere on subtle Black-Blue backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glow = ambientGlowAlpha.value.coerceIn(0f, 1f)

            drawRect(color = Color(0xFF050814))

            // Upper-left vivid Pink glow
            val topLeftCenter = Offset(w * 0.28f, h * 0.36f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to NeliPink.copy(alpha = 0.28f * glow),
                        0.48f to NeliWarmOrange.copy(alpha = 0.12f * glow),
                        1.0f to Color.Transparent
                    ),
                    center = topLeftCenter,
                    radius = w * 0.75f
                ),
                radius = w * 0.75f,
                center = topLeftCenter
            )

            // Lower-right radiant Orange + subtle Black-Blue shimmer
            val bottomRightCenter = Offset(w * 0.74f, h * 0.60f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to NeliWarmOrange.copy(alpha = 0.24f * glow),
                        0.50f to NeliNeonBlue.copy(alpha = 0.12f * glow),
                        1.0f to Color.Transparent
                    ),
                    center = bottomRightCenter,
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = bottomRightCenter
            )

            // Expanding Pink-Orange-Blue halo shockwave around centered logo
            val burst = shockwaveProgress.value
            if (burst in 0.01f..0.99f) {
                val center = Offset(w * 0.5f, h * 0.45f)
                val baseRadius = 56.dp.toPx()
                val ringRadius = baseRadius + 92.dp.toPx() * burst
                val ringAlpha = (1f - burst).coerceIn(0f, 1f) * 0.58f
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(NeliPink, NeliWarmOrange, NeliGold, com.example.ui.theme.NeliBlackBlueGlow, NeliPink),
                        center = center
                    ),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = (3.dp.toPx() * (1f - burst)).coerceAtLeast(1f)),
                    alpha = ringAlpha
                )
            }
        }

        // Centered Logo & Wordmark Lockup
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 32.dp)
                .padding(bottom = 44.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .graphicsLayer {
                        alpha = logoAlpha.value
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                NeliPink.copy(alpha = 0.46f),
                                NeliWarmOrange.copy(alpha = 0.26f),
                                Color.Transparent
                            ),
                            radius = size.minDimension * 0.85f
                        ),
                        radius = size.minDimension * 0.85f
                    )
                }

                val splashCelebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xFF0A1022))
                        .border(2.dp, NeliLogoGradientBrush, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.celebration.NeliDynamicBrandLogo(
                        size = 108.dp,
                        themeId = splashCelebrationState.effectiveLogoId,
                        cornerRadius = 26.dp,
                        contentDescription = stringResource(id = R.string.splash_logo_content_description)
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = wordmarkAlpha.value
                    translationY = wordmarkOffsetY.value
                }
            ) {
                Text(
                    text = stringResource(id = R.string.splash_brand_prefix),
                    color = Color.White,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.8).sp
                )
                Text(
                    text = stringResource(id = R.string.splash_brand_suffix),
                    style = TextStyle(
                        brush = NeliLogoGradientBrush,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.8).sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(id = R.string.splash_tagline),
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.2.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = taglineAlpha.value
                }
            )
        }

        // Sleek bottom rainbow gradient progress bar respecting system navigation bar insets
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp)
        ) {
            Text(
                text = syncStatusLabel,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Canvas(
                modifier = Modifier
                    .width(196.dp)
                    .height(4.dp)
            ) {
                val trackRadius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.14f),
                    cornerRadius = trackRadius
                )
                val fillWidth = (size.width * loadingProgress.value.coerceIn(0f, 1f))
                if (fillWidth > 1f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(colors = NeliLogoGradientColors),
                        size = Size(fillWidth, size.height),
                        cornerRadius = trackRadius
                    )
                }
            }
        }
    }
}
