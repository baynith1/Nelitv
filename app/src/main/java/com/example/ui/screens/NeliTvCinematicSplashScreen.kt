package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean Cinema-Grade Android TV Intro featuring the official transparent NeliPlay gradient wordmark:
 * - Obsidian pitch-black backdrop with soft magenta-orange & electric cyan cinema atmosphere.
 * - Crisp, centered NeliPlay wordmark emergence with expanding neon ring & specular light sheen.
 * - Pre-warms catalog in parallel on Dispatchers.IO so TV Home renders ready-to-watch rows immediately.
 */
@Composable
fun NeliTvCinematicSplashScreen(
    onSplashFinished: () -> Unit
) {
    val context = LocalContext.current
    val cinemaEaseOut = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }

    val ambientGlowAlpha = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkScale = remember { Animatable(0.82f) }
    val shockwaveProgress = remember { Animatable(0f) }
    val sheenProgress = remember { Animatable(-0.35f) }
    val taglineAlpha = remember { Animatable(0f) }
    val progressBeam = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    val syncStatusLabel by com.example.data.NeliStartupSyncManager.syncStatusLabel.collectAsState()
    val syncProgress by com.example.data.NeliStartupSyncManager.syncProgress.collectAsState()

    LaunchedEffect(syncProgress) {
        progressBeam.animateTo(
            targetValue = syncProgress.coerceIn(0.15f, 1f),
            animationSpec = tween(durationMillis = 420, easing = LinearEasing)
        )
    }

    LaunchedEffect(Unit) {
        launch {
            ambientGlowAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(100L)
            wordmarkAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(100L)
            wordmarkScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 680, easing = cinemaEaseOut)
            )
        }
        launch {
            delay(160L)
            NeliIntroAudioSynthesizer.playIntroChime()
        }
        launch {
            delay(220L)
            shockwaveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 820, easing = cinemaEaseOut)
            )
        }
        launch {
            delay(650L)
            taglineAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(820L)
            sheenProgress.animateTo(
                targetValue = 1.35f,
                animationSpec = tween(durationMillis = 850, easing = LinearEasing)
            )
        }

        // Snappy YouTube-TV-grade Splash exit ceiling: hydrate local/cached catalog immediately and wait at most
        // 0.9s on cold start (0.35s cached), wrapped in a hard 1.1s wall-clock guard so TV opens almost instantly.
        try {
            kotlinx.coroutines.withTimeoutOrNull(1_100L) {
                com.example.data.NeliStartupSyncManager.awaitStartupSyncForSplash(
                    context = context.applicationContext,
                    minDisplayMs = 280L,
                    cachedMaxWaitMs = 350L,
                    coldStartMaxWaitMs = 900L
                )
            }
        } catch (_: Throwable) {
        }
        progressBeam.animateTo(1f, animationSpec = tween(durationMillis = 100))

        launch {
            exitScale.animateTo(
                targetValue = 1.02f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
            )
        }
        exitAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
        )
        onSplashFinished()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050814))
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
            .testTag("tv_cinematic_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        val wordmarkWidth = (maxWidth * 0.42f).coerceIn(260.dp, 480.dp)
        val wordmarkHeight = (wordmarkWidth * 0.34f).coerceIn(92.dp, 168.dp)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glow = ambientGlowAlpha.value.coerceIn(0f, 1f)

            drawRect(color = Color(0xFF050814))

            // Warm left vivid Pink aura
            val leftAura = Offset(w * 0.38f, h * 0.48f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xFFFF2A85).copy(alpha = 0.28f * glow),
                        0.45f to Color(0xFFFF6D1A).copy(alpha = 0.12f * glow),
                        1.0f to Color.Transparent
                    ),
                    center = leftAura,
                    radius = w * 0.46f
                ),
                radius = w * 0.46f,
                center = leftAura
            )

            // Warm right Orange + subtle Black-Blue aura
            val rightAura = Offset(w * 0.64f, h * 0.50f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xFFFF6D1A).copy(alpha = 0.24f * glow),
                        0.50f to Color(0xFF1D4ED8).copy(alpha = 0.12f * glow),
                        1.0f to Color.Transparent
                    ),
                    center = rightAura,
                    radius = w * 0.46f
                ),
                radius = w * 0.44f,
                center = rightAura
            )

            // Subtle cinema pulse ring around centered wordmark
            val burst = shockwaveProgress.value
            if (burst in 0.01f..0.99f) {
                val center = Offset(w * 0.5f, h * 0.47f)
                val ringR = (size.minDimension * 0.18f) + (size.minDimension * 0.26f) * burst
                val ringAlpha = (1f - burst).coerceIn(0f, 1f) * 0.42f
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFFFF9800),
                            Color(0xFFFF007A),
                            Color(0xFF8B00FF),
                            Color(0xFF00D4FF),
                            Color(0xFFFF9800)
                        ),
                        center = center
                    ),
                    radius = ringR,
                    center = center,
                    style = Stroke(width = (3.dp.toPx() * (1f - burst)).coerceAtLeast(1f)),
                    alpha = ringAlpha
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(bottom = 28.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(wordmarkWidth)
                    .height(wordmarkHeight)
                    .graphicsLayer {
                        alpha = wordmarkAlpha.value
                        scaleX = wordmarkScale.value
                        scaleY = wordmarkScale.value
                    }
                    .drawWithContent {
                        drawContent()
                        val sheen = sheenProgress.value
                        if (sheen in -0.25f..1.25f) {
                            val bandW = size.width * 0.18f
                            val cx = size.width * sheen
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.20f),
                                        Color(0x3300E5FF),
                                        Color.Transparent
                                    ),
                                    start = Offset(cx - bandW, 0f),
                                    end = Offset(cx + bandW, size.height)
                                )
                            )
                        }
                    }
            ) {
                Image(
                    painter = painterResource(id = R.drawable.neliplay_wordmark_logo),
                    contentDescription = "NeliPlay",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Horizon accent bar
            Canvas(
                modifier = Modifier
                    .width(220.dp)
                    .height(2.5.dp)
                    .graphicsLayer { alpha = taglineAlpha.value }
            ) {
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFFFF9800),
                            Color(0xFFFF007A),
                            Color(0xFF7B2FFF),
                            Color(0xFF00D4FF),
                            Color.Transparent
                        )
                    ),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = size.height,
                    cap = StrokeCap.Round
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "MOVIES  •  SERIES  •  SHORT TV  •  LIVE TV",
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.2.sp,
                modifier = Modifier.graphicsLayer { alpha = taglineAlpha.value }
            )
        }

        // Sleek bottom loading progress bar with live sync label
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
        ) {
            Text(
                text = syncStatusLabel,
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Canvas(
                modifier = Modifier
                    .width(260.dp)
                    .height(3.5.dp)
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.14f),
                    cornerRadius = radius
                )
                val fillW = size.width * progressBeam.value.coerceIn(0f, 1f)
                if (fillW > 1f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFFFA800),
                                Color(0xFFFF007A),
                                Color(0xFF8B00FF),
                                Color(0xFF00E5FF)
                            )
                        ),
                        size = Size(fillW, size.height),
                        cornerRadius = radius
                    )
                }
            }
        }
    }
}
