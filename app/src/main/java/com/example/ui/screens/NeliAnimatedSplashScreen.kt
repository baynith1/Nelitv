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

    LaunchedEffect(Unit) {
        // Preload local catalog + run fast background sync during splash so content is ready immediately on entry
        launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                com.example.data.MediaContentRepository.initializeAndPrewarmFromCache(context.applicationContext)
                com.example.data.MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                    context = context.applicationContext,
                    forceRefresh = false
                )
            }
        }
        // Ambient OLED dual-tone aura wakes smoothly
        launch {
            ambientGlowAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
            )
        }
        // Smooth 5-second progress bar animation across active display window
        launch {
            loadingProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 4_550, easing = LinearEasing)
            )
        }
        // Logo emerges with crisp pop-in and subtle settle
        launch {
            delay(100L)
            logoAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(100L)
            logoScale.animateTo(
                targetValue = 1.05f,
                animationSpec = tween(durationMillis = 560, easing = easeOut)
            )
            logoScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
        }
        // Subtle expanding neon ring pulse around the logo
        launch {
            delay(320L)
            shockwaveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 950, easing = easeOut)
            )
        }
        // Brand wordmark slides up & fades in
        launch {
            delay(620L)
            wordmarkAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(620L)
            wordmarkOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 560, easing = easeOut)
            )
        }
        // Tagline reveals softly beneath the brand
        launch {
            delay(1_050L)
            taglineAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }

        // Hold cleanly until 4,600ms, then perform 400ms zoom-fade exit = exact 5,000ms total
        delay(4_600L)
        launch {
            exitScale.animateTo(
                targetValue = 1.04f,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            )
        }
        exitAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
        )
        onSplashFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
            .testTag("animated_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        // Ambient OLED nebula atmosphere + logo pulse ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glow = ambientGlowAlpha.value.coerceIn(0f, 1f)

            drawRect(color = Color.Black)

            // Upper-left warm magenta-orange glow matching NeliTv logo palette
            val topLeftCenter = Offset(w * 0.28f, h * 0.36f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to NeliPink.copy(alpha = 0.24f * glow),
                        0.45f to NeliWarmOrange.copy(alpha = 0.09f * glow),
                        1.0f to Color.Transparent
                    ),
                    center = topLeftCenter,
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = topLeftCenter
            )

            // Lower-right electric cyan-violet glow
            val bottomRightCenter = Offset(w * 0.74f, h * 0.60f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to NeliNeonCyan.copy(alpha = 0.20f * glow),
                        0.45f to NeliNeonPurple.copy(alpha = 0.10f * glow),
                        1.0f to Color.Transparent
                    ),
                    center = bottomRightCenter,
                    radius = w * 0.70f
                ),
                radius = w * 0.70f,
                center = bottomRightCenter
            )

            // Expanding neon halo shockwave around centered logo
            val burst = shockwaveProgress.value
            if (burst in 0.01f..0.99f) {
                val center = Offset(w * 0.5f, h * 0.45f)
                val baseRadius = 56.dp.toPx()
                val ringRadius = baseRadius + 92.dp.toPx() * burst
                val ringAlpha = (1f - burst).coerceIn(0f, 1f) * 0.55f
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(NeliGold, NeliPink, NeliNeonPurple, NeliNeonCyan, NeliGold),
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
                                NeliPink.copy(alpha = 0.42f),
                                NeliNeonBlue.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            radius = size.minDimension * 0.85f
                        ),
                        radius = size.minDimension * 0.85f
                    )
                }

                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xFF0A0A0A))
                        .border(2.dp, NeliLogoGradientBrush, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.neli_logo),
                        contentDescription = stringResource(id = R.string.splash_logo_content_description),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(26.dp))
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
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .width(180.dp)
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
