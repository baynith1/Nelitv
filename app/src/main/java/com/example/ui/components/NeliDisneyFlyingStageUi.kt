package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LiveMatchScheduleItem
import com.example.data.NeliMatchAlertsManager
import com.example.model.LiveChannel
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliBlackBlueGlow
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoVerticalBarBrush
import com.example.ui.theme.NeliOrangeLight
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliSunsetCoral
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.tv.tvGeminiFocusable
import kotlin.math.PI
import kotlin.math.sin

private data class SoaringBirdSpec(
    val startProgress: Float,
    val yFraction: Float,
    val speedMultiplier: Float,
    val wingSpanPx: Float,
    val flapFrequency: Float,
    val flapPhaseOffset: Float,
    val glideAmplitudePx: Float,
    val alpha: Float,
    val accentTint: Color
)

private data class DisneyHubTileSpec(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val glowColor: Color,
    val borderStart: Color,
    val borderEnd: Color,
    val targetTab: String,
    val openLiveTv: Boolean = false
)

/**
 * GPU-accelerated 3D levitation modifier ("Flying Cards") that gently floats and tilts
 * featured cards without triggering any Compose layout pass or recomposition overhead.
 */
fun Modifier.neliFlyingCardMotion(
    phaseOffset: Float = 0f,
    amplitudeDp: Float = 4.5f,
    tiltDegrees: Float = 1.5f,
    isActive: Boolean = true
): Modifier = composed {
    if (!isActive) return@composed this
    val density = LocalDensity.current
    val ampPx = remember(amplitudeDp, density) { with(density) { amplitudeDp.dp.toPx() } }
    val infiniteTransition = rememberInfiniteTransition(label = "neli_flying_card")
    val orbitRadians by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "flying_card_phase"
    )
    this.graphicsLayer {
        val wave = sin((orbitRadians + phaseOffset).toDouble()).toFloat()
        val counterWave = sin((orbitRadians * 0.7f + phaseOffset + 1.1f).toDouble()).toFloat()
        translationY = wave * ampPx
        rotationX = -wave * tiltDegrees
        rotationZ = counterWave * (tiltDegrees * 0.45f)
        cameraDistance = 16f * density.density
    }
}

/**
 * Smooth 60fps Canvas sky overlay of graceful soaring birds with animated flapping wings
 * gliding across the top cinematic Hero canopy. Purely decorative (touch-passthrough) and
 * tinted strictly with NeliPlay's exact Sunset Pink / Warm Orange / Obsidian palette.
 */
@Composable
fun NeliFlyingBirdsSkyOverlay(
    isActive: Boolean,
    isLightMode: Boolean = NeliThemeManager.isLightMode,
    modifier: Modifier = Modifier
) {
    if (!isActive) return

    val birds = remember(isLightMode) {
        val primaryTint = if (isLightMode) NeliBlackBlueElevated else Color.White
        val pinkTint = if (isLightMode) NeliPink else Color(0xFFFFD1E6)
        val orangeTint = if (isLightMode) NeliWarmOrange else Color(0xFFFFD8B8)
        listOf(
            SoaringBirdSpec(0.06f, 0.24f, 1.00f, 34f, 3.8f, 0.0f, 11f, 0.88f, primaryTint),
            SoaringBirdSpec(0.22f, 0.16f, 0.86f, 25f, 4.3f, 1.3f, 9f, 0.76f, pinkTint),
            SoaringBirdSpec(0.41f, 0.34f, 1.15f, 38f, 3.4f, 2.4f, 13f, 0.84f, orangeTint),
            SoaringBirdSpec(0.58f, 0.20f, 0.78f, 21f, 4.7f, 3.5f, 8f, 0.68f, primaryTint),
            SoaringBirdSpec(0.73f, 0.42f, 1.08f, 30f, 3.9f, 4.4f, 10f, 0.74f, pinkTint),
            SoaringBirdSpec(0.87f, 0.28f, 0.92f, 24f, 4.2f, 5.2f, 9f, 0.70f, orangeTint),
            SoaringBirdSpec(0.32f, 0.48f, 0.72f, 18f, 5.0f, 1.9f, 7f, 0.58f, primaryTint)
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "neli_flying_birds_sky")
    val flightProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "birds_flight_progress"
    )
    val wingClock by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_550, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "birds_wing_clock"
    )

    Canvas(
        modifier = modifier.testTag("neli_flying_birds_sky_overlay")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val travelSpan = w + 140f
        birds.forEach { bird ->
            val t = (bird.startProgress + flightProgress * bird.speedMultiplier) % 1f
            val centerX = -70f + t * travelSpan
            val soarWave = sin((t * 2.0 * PI + bird.flapPhaseOffset).toDouble()).toFloat()
            val centerY = (h * bird.yFraction) + soarWave * bird.glideAmplitudePx

            val wingAngle = sin((wingClock * (bird.flapFrequency / 3.8f) + bird.flapPhaseOffset).toDouble()).toFloat()
            val span = bird.wingSpanPx * (density / 2.6f).coerceIn(0.85f, 1.35f)
            val wingLift = wingAngle * (span * 0.44f)
            val archHeight = (span * 0.24f) + (wingAngle * span * 0.14f)

            val birdPath = Path().apply {
                // Left wing tip -> curved upper shoulder -> body center
                moveTo(centerX - span, centerY - wingLift)
                quadraticTo(
                    centerX - span * 0.48f,
                    centerY - archHeight - (span * 0.18f),
                    centerX,
                    centerY + (span * 0.08f)
                )
                // Body center -> curved upper shoulder -> right wing tip
                quadraticTo(
                    centerX + span * 0.48f,
                    centerY - archHeight - (span * 0.18f),
                    centerX + span,
                    centerY - wingLift * 0.92f
                )
            }

            // Soft dusk sunset glow aura behind each soaring bird (keeps exact NeliPlay colors)
            drawPath(
                path = birdPath,
                color = NeliPink.copy(alpha = bird.alpha * 0.26f),
                style = Stroke(
                    width = (span * 0.20f).coerceAtLeast(3.5f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            // Crisp bird silhouette stroke
            drawPath(
                path = birdPath,
                color = bird.accentTint.copy(alpha = bird.alpha),
                style = Stroke(
                    width = (span * 0.095f).coerceAtLeast(2.0f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            // Subtle tail/body accent dot
            drawCircle(
                color = NeliWarmOrange.copy(alpha = bird.alpha * 0.65f),
                radius = (span * 0.06f).coerceAtLeast(1.6f),
                center = Offset(centerX, centerY + span * 0.07f)
            )
        }
    }
}

/**
 * Bold Disney+-inspired glossy flying Hub tiles strip placed directly beneath the Hero
 * carousel. Preserves 100% of NeliPlay's exact Obsidian Black-Blue, Sunset Pink, and Warm Orange
 * palette while adding 3D flying levitation, top specular highlights, and bold display typography.
 */
@Composable
fun NeliDisneyFlyingHubStrip(
    isSwahiliRegion: Boolean,
    isScreenActive: Boolean,
    onSelectTopTab: (String) -> Unit,
    onOpenLiveTv: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val hubs = remember(isSwahiliRegion) {
        buildList {
            add(
                DisneyHubTileSpec(
                    id = "live_tv",
                    label = "LIVE TV",
                    subtitle = "Azam & World",
                    icon = Icons.Default.LiveTv,
                    glowColor = NeliPink,
                    borderStart = NeliPink,
                    borderEnd = NeliWarmOrange,
                    targetTab = "Trending",
                    openLiveTv = true
                )
            )
            add(
                DisneyHubTileSpec(
                    id = "movies",
                    label = "MOVIES",
                    subtitle = "4K Cinema",
                    icon = Icons.Default.Movie,
                    glowColor = NeliWarmOrange,
                    borderStart = NeliWarmOrange,
                    borderEnd = NeliGold,
                    targetTab = "Movie"
                )
            )
            add(
                DisneyHubTileSpec(
                    id = "series",
                    label = "SERIES",
                    subtitle = "Binge Shows",
                    icon = Icons.Default.Tv,
                    glowColor = NeliSunsetCoral,
                    borderStart = NeliPink,
                    borderEnd = NeliBlackBlueGlow,
                    targetTab = "Series"
                )
            )
            add(
                DisneyHubTileSpec(
                    id = "anime",
                    label = "ANIME",
                    subtitle = "Top Studios",
                    icon = Icons.Default.AutoAwesome,
                    glowColor = NeliBlackBlueGlow,
                    borderStart = NeliBlackBlueGlow,
                    borderEnd = NeliPink,
                    targetTab = "Anime"
                )
            )
            add(
                DisneyHubTileSpec(
                    id = "kids",
                    label = "KIDS",
                    subtitle = "Family Safe",
                    icon = Icons.Default.ChildCare,
                    glowColor = NeliGold,
                    borderStart = NeliGold,
                    borderEnd = NeliWarmOrange,
                    targetTab = "Kids"
                )
            )
            if (isSwahiliRegion) {
                add(
                    DisneyHubTileSpec(
                        id = "swahili",
                        label = "SWAHILI",
                        subtitle = "Bongo & Dubs",
                        icon = Icons.Default.WorkspacePremium,
                        glowColor = NeliPink,
                        borderStart = NeliSunsetCoral,
                        borderEnd = NeliOrangeLight,
                        targetTab = "Swahili"
                    )
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("disney_flying_hub_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(hubs, key = { _, h -> "hub_${h.id}" }) { index, hub ->
                val shape = RoundedCornerShape(16.dp)
                val clickAction: () -> Unit = {
                    if (hub.openLiveTv) onOpenLiveTv() else onSelectTopTab(hub.targetTab)
                }
                val tileBgBrush = if (isLightMode) {
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFFFEFE9)
                        )
                    )
                } else {
                    Brush.verticalGradient(
                        listOf(
                            NeliBlackBlueElevated,
                            NeliBlackBlueSurface,
                            NeliBlackBlueDeep
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .neliFlyingCardMotion(
                            phaseOffset = index * 0.95f,
                            amplitudeDp = 3.8f,
                            tiltDegrees = 1.6f,
                            isActive = isScreenActive
                        )
                        .width(114.dp)
                        .height(74.dp)
                        .shadow(
                            elevation = if (isLightMode) 6.dp else 12.dp,
                            shape = shape,
                            ambientColor = hub.glowColor.copy(alpha = 0.45f),
                            spotColor = hub.glowColor.copy(alpha = 0.55f)
                        )
                        .clip(shape)
                        .background(tileBgBrush)
                        .border(
                            width = 1.25.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    hub.borderStart.copy(alpha = 0.85f),
                                    hub.borderEnd.copy(alpha = 0.65f),
                                    NeliBlackBlueBorder.copy(alpha = 0.5f)
                                )
                            ),
                            shape = shape
                        )
                        .tvGeminiFocusable(shape = shape, onClick = clickAction)
                        .clickable(onClick = clickAction)
                        .testTag("disney_hub_tile_${hub.id}")
                ) {
                    // Ambient Disney-like internal radial stage light in NeliPlay's exact colors
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        hub.glowColor.copy(alpha = if (isLightMode) 0.16f else 0.28f),
                                        Color.Transparent
                                    ),
                                    center = Offset(120f, 16f),
                                    radius = 190f
                                )
                            )
                    )
                    // Specular glossy top-edge glass rim
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(0.84f)
                            .height(1.5.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = if (isLightMode) 0.7f else 0.48f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            hub.borderStart.copy(alpha = 0.26f),
                                            hub.borderEnd.copy(alpha = 0.20f)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = hub.icon,
                                contentDescription = hub.label,
                                tint = if (isLightMode) hub.borderStart else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = hub.label,
                                color = NeliTextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.0.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = hub.subtitle,
                                color = NeliTextSecondary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Live TV Sports Schedule & 1-Tap Match Alerts flying-card deck.
 * Lets users see today's Azam Sports & ZBC2 matches and arm/cancel real AlarmManager
 * kickoff alerts with a single tap while keeping NeliPlay's exact colors and layout.
 */
@Composable
fun NeliLiveSportsMatchAlertsStrip(
    channels: List<LiveChannel>,
    isScreenActive: Boolean,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLightMode = NeliThemeManager.isLightMode
    LaunchedEffect(Unit) {
        NeliMatchAlertsManager.initialize(context)
    }
    val remindedIds by NeliMatchAlertsManager.remindedMatchIds.collectAsState()
    val schedule = NeliMatchAlertsManager.dailySportsSchedule

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp)
            .testTag("live_sports_match_alerts_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(NeliLogoVerticalBarBrush)
                )
                Icon(
                    imageVector = Icons.Default.SportsSoccer,
                    contentDescription = "Live Match Alerts",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Live Match Alerts",
                    color = NeliTextPrimary,
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.2).sp
                )
            }
            Text(
                text = if (remindedIds.isNotEmpty()) "${remindedIds.size} alert${if (remindedIds.size == 1) "" else "s"} set" else "Tap bell to remind",
                color = if (remindedIds.isNotEmpty()) NeliWarmOrange else NeliTextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(schedule, key = { _, item -> "match_${item.id}" }) { index, item ->
                val isReminded = item.id in remindedIds
                val isLiveNow = remember(item.id) { NeliMatchAlertsManager.isMatchLiveNow(item) }
                val statusLabel = remember(item.id) { NeliMatchAlertsManager.formatMatchStatusLabel(item) }
                val matchedChannel = remember(channels, item.id) {
                    NeliMatchAlertsManager.findMatchingChannel(channels, item)
                }
                val shape = RoundedCornerShape(16.dp)

                Column(
                    modifier = Modifier
                        .neliFlyingCardMotion(
                            phaseOffset = index * 1.15f,
                            amplitudeDp = 3.2f,
                            tiltDegrees = 1.2f,
                            isActive = isScreenActive
                        )
                        .width(248.dp)
                        .clip(shape)
                        .background(
                            if (isLightMode) {
                                Brush.verticalGradient(listOf(NeliSurface, Color(0xFFFFEFE9)))
                            } else {
                                Brush.verticalGradient(listOf(NeliBlackBlueElevated, NeliBlackBlueSurface))
                            }
                        )
                        .border(
                            width = if (isLiveNow || isReminded) 1.3.dp else 1.dp,
                            brush = if (isLiveNow || isReminded) {
                                NeliPinkOrangeBrush
                            } else {
                                Brush.horizontalGradient(listOf(NeliBlackBlueBorder, NeliBlackBlueBorder))
                            },
                            shape = shape
                        )
                        .clickable {
                            if (matchedChannel != null) {
                                onSelectChannel(matchedChannel)
                            }
                        }
                        .padding(12.dp)
                        .testTag("match_alert_card_${item.id}"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isLiveNow) NeliPink else NeliWarmOrange.copy(alpha = 0.20f)
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = item.leagueLabel,
                                color = if (isLiveNow) Color.White else NeliWarmOrange,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = statusLabel,
                            color = if (isLiveNow) NeliPink else NeliTextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }

                    Text(
                        text = item.matchTitle,
                        color = NeliTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Watch ${item.channelName}",
                                tint = NeliPink,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = item.channelName,
                                color = NeliTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isReminded) NeliPink.copy(alpha = 0.22f)
                                    else NeliBlackBlueDeep.copy(alpha = if (isLightMode) 0.08f else 0.72f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isReminded) NeliPink else NeliWarmOrange.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    NeliMatchAlertsManager.toggleMatchReminder(context, item)
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("match_alert_toggle_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isReminded) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                                contentDescription = if (isReminded) "Cancel alert for ${item.matchTitle}" else "Remind me for ${item.matchTitle}",
                                tint = if (isReminded) NeliPink else NeliWarmOrange,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isReminded) "Alert Set" else "Remind Me",
                                color = if (isReminded) NeliPink else NeliTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}
