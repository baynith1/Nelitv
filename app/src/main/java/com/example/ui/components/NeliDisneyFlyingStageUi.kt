package com.example.ui.components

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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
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
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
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
 * Clean, steady card modifier — keeps cards crisp, straight, and jitter-free
 * (no crooked wobbling or dizzying constant rocking).
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.neliFlyingCardMotion(
    phaseOffset: Float = 0f,
    amplitudeDp: Float = 0f,
    tiltDegrees: Float = 0f,
    isActive: Boolean = true
): Modifier = this

/**
 * Refined, ultra-subtle 60fps sky overlay of distant soaring birds gliding calmly across
 * the upper Hero canopy. Touch-passthrough, pauses automatically when inactive, and keeps
 * NeliPlay's exact colors without cluttering the screen.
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
        val pinkTint = if (isLightMode) NeliPink else Color(0xFFFFD8EA)
        val orangeTint = if (isLightMode) NeliWarmOrange else Color(0xFFFFE0C2)
        listOf(
            SoaringBirdSpec(0.10f, 0.24f, 0.90f, 22f, 3.0f, 0.0f, 6f, 0.56f, primaryTint),
            SoaringBirdSpec(0.36f, 0.18f, 0.78f, 17f, 3.4f, 1.4f, 5f, 0.46f, pinkTint),
            SoaringBirdSpec(0.62f, 0.30f, 1.00f, 24f, 2.8f, 2.6f, 7f, 0.52f, orangeTint),
            SoaringBirdSpec(0.84f, 0.22f, 0.82f, 16f, 3.5f, 3.9f, 5f, 0.44f, primaryTint)
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "neli_flying_birds_sky")
    val flightProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "birds_flight_progress"
    )
    val wingClock by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900, easing = LinearEasing),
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

        val travelSpan = w + 120f
        birds.forEach { bird ->
            val t = (bird.startProgress + flightProgress * bird.speedMultiplier) % 1f
            val centerX = -60f + t * travelSpan
            val soarWave = sin((t * 2.0 * PI + bird.flapPhaseOffset).toDouble()).toFloat()
            val centerY = (h * bird.yFraction) + soarWave * bird.glideAmplitudePx

            val wingAngle = sin((wingClock * (bird.flapFrequency / 3.2f) + bird.flapPhaseOffset).toDouble()).toFloat()
            val span = bird.wingSpanPx * (density / 2.6f).coerceIn(0.85f, 1.25f)
            val wingLift = wingAngle * (span * 0.36f)
            val archHeight = (span * 0.22f) + (wingAngle * span * 0.10f)

            val birdPath = Path().apply {
                moveTo(centerX - span, centerY - wingLift)
                quadraticTo(
                    centerX - span * 0.48f,
                    centerY - archHeight - (span * 0.14f),
                    centerX,
                    centerY + (span * 0.06f)
                )
                quadraticTo(
                    centerX + span * 0.48f,
                    centerY - archHeight - (span * 0.14f),
                    centerX + span,
                    centerY - wingLift * 0.94f
                )
            }

            drawPath(
                path = birdPath,
                color = bird.accentTint.copy(alpha = bird.alpha),
                style = Stroke(
                    width = (span * 0.09f).coerceAtLeast(1.8f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

/**
 * Bold Disney+-inspired glossy Hub tiles strip placed directly beneath the Hero carousel.
 * Preserves 100% of NeliPlay's exact Obsidian Black-Blue, Sunset Pink, and Warm Orange palette.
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
                    id = "matches",
                    label = "MATCHES",
                    subtitle = "Live & Fixtures",
                    icon = Icons.Default.SportsSoccer,
                    glowColor = NeliWarmOrange,
                    borderStart = NeliWarmOrange,
                    borderEnd = NeliPink,
                    targetTab = "Matches"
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
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(hubs, key = { _, h -> "hub_${h.id}" }) { _, hub ->
                val shape = RoundedCornerShape(16.dp)
                val clickAction: () -> Unit = {
                    if (hub.openLiveTv) onOpenLiveTv() else onSelectTopTab(hub.targetTab)
                }
                val tileBgBrush = if (isLightMode) {
                    Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFEFE9)))
                } else {
                    Brush.verticalGradient(listOf(NeliBlackBlueElevated, NeliBlackBlueSurface, NeliBlackBlueDeep))
                }
                Box(
                    modifier = Modifier
                        .width(112.dp)
                        .height(72.dp)
                        .shadow(
                            elevation = if (isLightMode) 5.dp else 10.dp,
                            shape = shape,
                            ambientColor = hub.glowColor.copy(alpha = 0.35f),
                            spotColor = hub.glowColor.copy(alpha = 0.45f)
                        )
                        .clip(shape)
                        .background(tileBgBrush)
                        .border(
                            width = 1.2.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    hub.borderStart.copy(alpha = 0.80f),
                                    hub.borderEnd.copy(alpha = 0.60f),
                                    NeliBlackBlueBorder.copy(alpha = 0.45f)
                                )
                            ),
                            shape = shape
                        )
                        .tvGeminiFocusable(shape = shape, onClick = clickAction)
                        .clickable(onClick = clickAction)
                        .testTag("disney_hub_tile_${hub.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        hub.glowColor.copy(alpha = if (isLightMode) 0.14f else 0.24f),
                                        Color.Transparent
                                    ),
                                    center = Offset(112f, 14f),
                                    radius = 180f
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(0.84f)
                            .height(1.2.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = if (isLightMode) 0.65f else 0.42f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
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
                                            hub.borderStart.copy(alpha = 0.24f),
                                            hub.borderEnd.copy(alpha = 0.18f)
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
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.9.sp,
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
 * Stadium VS Match Banner Card recreated cleanly in NeliPlay's exact Obsidian Black-Blue,
 * Sunset Pink, and Warm Orange style:
 * - Dual ambient team crest spotlights (Team A on left, Team B on right)
 * - Hexagonal metallic VS medallion in the center with exact 24h EAT time & date
 * - Automatic expiration (never shown after match finishes)
 * - Tap banner to open the exact Live TV channel; tap Bell for exact date+time alarm!
 */
@Composable
fun NeliStadiumMatchBannerCard(
    item: LiveMatchScheduleItem,
    nowMs: Long,
    isReminded: Boolean,
    onOpenChannel: () -> Unit,
    onToggleReminder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val isEnded = NeliMatchAlertsManager.isMatchFinished(item, nowMs)
    val isLiveNow = !isEnded && NeliMatchAlertsManager.isMatchLiveNow(item, nowMs)
    val dateLabel = NeliMatchAlertsManager.formatMatchDateLabel(item, nowMs)
    val statusLabel = if (isEnded) "ENDED" else NeliMatchAlertsManager.formatMatchStatusLabel(item, nowMs)
    val shape = RoundedCornerShape(16.dp)

    val cardBg = if (isLightMode) {
        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFF0EA)))
    } else {
        Brush.verticalGradient(listOf(NeliBlackBlueElevated, NeliBlackBlueSurface, NeliBlackBlueDeep))
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = if (isLightMode) 6.dp else 12.dp,
                shape = shape,
                ambientColor = NeliPink.copy(alpha = 0.30f),
                spotColor = NeliWarmOrange.copy(alpha = 0.38f)
            )
            .clip(shape)
            .background(cardBg)
            .border(
                width = if (isLiveNow || isReminded) 1.4.dp else 1.dp,
                brush = if (isLiveNow || isReminded) {
                    NeliPinkOrangeBrush
                } else {
                    Brush.horizontalGradient(
                        listOf(
                            NeliBlackBlueGlow.copy(alpha = 0.55f),
                            NeliPink.copy(alpha = 0.45f),
                            NeliWarmOrange.copy(alpha = 0.55f)
                        )
                    )
                },
                shape = shape
            )
            .tvGeminiFocusable(shape = shape, onClick = onOpenChannel)
            .clickable(onClick = onOpenChannel)
            .testTag("stadium_match_banner_${item.id}")
    ) {
        // Dual Stadium Crest Spotlights matching the VS reference backdrop in NeliPlay colors
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeliBlackBlueGlow.copy(alpha = if (isLightMode) 0.14f else 0.30f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.22f, h * 0.48f),
                    radius = w * 0.34f
                ),
                radius = w * 0.34f,
                center = Offset(w * 0.22f, h * 0.48f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeliPink.copy(alpha = if (isLightMode) 0.13f else 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.78f, h * 0.48f),
                    radius = w * 0.34f
                ),
                radius = w * 0.34f,
                center = Offset(w * 0.78f, h * 0.48f)
            )
        }

        // Top glossy highlight edge
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.86f)
                .height(1.2.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (isLightMode) 0.75f else 0.38f),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Header: Competition Badge + Live / Countdown Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isLiveNow) NeliPink
                                else NeliWarmOrange.copy(alpha = 0.20f)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = item.leagueLabel.uppercase(),
                            color = if (isLiveNow) Color.White else NeliWarmOrange,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.7.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            when {
                                isLiveNow -> NeliPink.copy(alpha = 0.24f)
                                isEnded -> Color(0xFF475569).copy(alpha = if (isLightMode) 0.16f else 0.34f)
                                else -> NeliBlackBlueDeep.copy(alpha = if (isLightMode) 0.08f else 0.72f)
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = when {
                                isLiveNow -> NeliPink
                                isEnded -> Color(0xFF64748B).copy(alpha = 0.65f)
                                else -> NeliBlackBlueBorder
                            },
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = when {
                            isLiveNow -> "● LIVE NOW"
                            isEnded -> "ENDED"
                            else -> statusLabel
                        },
                        color = when {
                            isLiveNow -> NeliPink
                            isEnded -> NeliTextSecondary
                            else -> NeliTextSecondary
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }

            // Center Stadium VS Stage: Team A Crest <-> Hexagonal VS Medallion <-> Team B Crest
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TeamCrestBadgeColumn(
                    teamName = item.teamA,
                    logoUrl = item.teamALogo,
                    ringStart = NeliBlackBlueGlow,
                    ringEnd = NeliPink,
                    modifier = Modifier.weight(1f)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    HexagonalVsMedallion()
                    Text(
                        text = item.kickoffLabelEat,
                        color = NeliWarmOrange,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.4.sp,
                        maxLines = 1
                    )
                    Text(
                        text = dateLabel.substringBefore(" •"),
                        color = NeliTextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                TeamCrestBadgeColumn(
                    teamName = item.teamB,
                    logoUrl = item.teamBLogo,
                    ringStart = NeliPink,
                    ringEnd = NeliWarmOrange,
                    modifier = Modifier.weight(1f)
                )
            }

            // Bottom Broadcast Channel Ribbon + Exact Date/Time Alarm Button (48dp touch target)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isLightMode) Color(0xFFFFEAE2) else NeliBlackBlueDeep.copy(alpha = 0.84f)
                    )
                    .border(
                        width = 0.8.dp,
                        color = if (isLightMode) Color(0xFFFFD3C4) else NeliBlackBlueBorder,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(NeliPinkOrangeBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Watch on ${item.channelName}",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.channelName,
                            color = NeliTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                isEnded -> "Full Time • Match Ended"
                                isLiveNow -> "Tap to watch live"
                                else -> "Tap to open channel"
                            },
                            color = NeliTextSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                if (isEnded) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF475569).copy(alpha = 0.22f))
                            .border(1.dp, Color(0xFF64748B).copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Ended",
                            color = NeliTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isReminded) NeliPink.copy(alpha = 0.22f)
                                else NeliWarmOrange.copy(alpha = 0.14f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isReminded) NeliPink else NeliWarmOrange.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(onClick = onToggleReminder)
                            .padding(horizontal = 11.dp)
                            .testTag("match_alert_toggle_${item.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isReminded) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                            contentDescription = if (isReminded) "Cancel reminder for ${item.matchTitle}" else "Set reminder for ${item.matchTitle}",
                            tint = if (isReminded) NeliPink else NeliWarmOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isReminded) "Alarm Set" else "Remind Me",
                            color = if (isReminded) NeliPink else NeliTextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HexagonalVsMedallion() {
    Box(
        modifier = Modifier.size(54.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension * 0.46f
            val hexPath = Path().apply {
                for (i in 0 until 6) {
                    val angleRad = Math.toRadians((60.0 * i) - 30.0)
                    val x = cx + (r * cos(angleRad)).toFloat()
                    val y = cy + (r * sin(angleRad)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(
                path = hexPath,
                brush = Brush.verticalGradient(
                    listOf(NeliBlackBlueElevated, NeliBlackBlueDeep)
                )
            )
            drawPath(
                path = hexPath,
                brush = Brush.linearGradient(
                    listOf(NeliGold, NeliWarmOrange, NeliPink)
                ),
                style = Stroke(
                    width = 2.4.dp.toPx(),
                    join = StrokeJoin.Round
                )
            )
        }
        Text(
            text = "VS",
            color = NeliGold,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp
        )
    }
}

@Composable
private fun TeamCrestBadgeColumn(
    teamName: String,
    logoUrl: String,
    ringStart: Color,
    ringEnd: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLightMode = NeliThemeManager.isLightMode
    val initials = remember(teamName) {
        teamName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "FC" }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isLightMode) Color.White else NeliBlackBlueDeep.copy(alpha = 0.88f)
                )
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(listOf(ringStart, ringEnd)),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(7.dp),
            contentAlignment = Alignment.Center
        ) {
            if (logoUrl.isNotBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(logoUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "$teamName logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = initials,
                                color = NeliTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                )
            } else {
                Text(
                    text = initials,
                    color = NeliTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        Text(
            text = teamName,
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 15.sp,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact Split-Stage Live & Upcoming Match Card for the Trending tab `Live` row:
 * - Upper dual-tone split stadium backdrop (NeliPlay Crimson-Pink left vs Obsidian-Navy right)
 * - Crisp live ticking `Upcoming • HH:MM:SS` countdown or `● LIVE NOW` pill top-left
 * - 48dp touch-target alarm bell toggle top-right
 * - Centered `[38dp Logo A]  VS  [38dp Logo B]` matchup stage
 * - Clean dark bottom caption strip `Team A  VS  Team B`
 */
@Composable
fun NeliCompactHomeMatchCard(
    item: LiveMatchScheduleItem,
    nowMs: Long,
    isReminded: Boolean,
    onOpenChannel: () -> Unit,
    onToggleReminder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val isLiveNow = NeliMatchAlertsManager.isMatchLiveNow(item, nowMs)
    val countdownText = NeliMatchAlertsManager.formatLiveCountdownHms(item, nowMs)
    val shape = RoundedCornerShape(13.dp)

    val leftStageColor = if (isLightMode) Color(0xFF4A102B) else Color(0xFF3E0B22)
    val rightStageColor = if (isLightMode) Color(0xFF102452) else Color(0xFF0A1B42)
    val captionBarBg = if (isLightMode) Color(0xFFFFF4EF) else NeliBlackBlueElevated

    Column(
        modifier = modifier
            .shadow(
                elevation = if (isLightMode) 4.dp else 9.dp,
                shape = shape,
                ambientColor = NeliPink.copy(alpha = 0.25f),
                spotColor = NeliWarmOrange.copy(alpha = 0.30f)
            )
            .clip(shape)
            .background(captionBarBg)
            .border(
                width = if (isLiveNow || isReminded) 1.25.dp else 0.85.dp,
                brush = if (isLiveNow || isReminded) {
                    NeliPinkOrangeBrush
                } else {
                    Brush.horizontalGradient(
                        listOf(
                            NeliPink.copy(alpha = 0.42f),
                            NeliBlackBlueBorder,
                            NeliWarmOrange.copy(alpha = 0.42f)
                        )
                    )
                },
                shape = shape
            )
            .tvGeminiFocusable(shape = shape, onClick = onOpenChannel)
            .clickable(onClick = onOpenChannel)
            .testTag("compact_home_match_card_${item.id}")
    ) {
        // Upper Split-Color Stadium Backdrop (84.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Left crimson-pink wing
                val leftPath = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w * 0.56f, 0f)
                    lineTo(w * 0.44f, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = leftPath,
                    brush = Brush.verticalGradient(
                        listOf(leftStageColor, Color(0xFF1A0718))
                    )
                )
                // Right obsidian-navy wing
                val rightPath = Path().apply {
                    moveTo(w * 0.56f, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h)
                    lineTo(w * 0.44f, h)
                    close()
                }
                drawPath(
                    path = rightPath,
                    brush = Brush.verticalGradient(
                        listOf(rightStageColor, NeliBlackBlueDeep)
                    )
                )
                // Soft team crest ambient spotlights
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(NeliPink.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(w * 0.26f, h * 0.60f),
                        radius = w * 0.30f
                    ),
                    radius = w * 0.30f,
                    center = Offset(w * 0.26f, h * 0.60f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(NeliWarmOrange.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(w * 0.74f, h * 0.60f),
                        radius = w * 0.30f
                    ),
                    radius = w * 0.30f,
                    center = Offset(w * 0.74f, h * 0.60f)
                )
            }

            // Top-Left Live / Ticking Countdown Status Badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 8.dp, top = 7.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (isLiveNow) NeliPink else Color(0x99060916)
                    )
                    .padding(horizontal = 7.dp, vertical = 2.5.dp)
            ) {
                val liveBadgeLabel = when {
                    isLiveNow && item.liveClock.isNotBlank() -> "● LIVE · ${item.liveClock}"
                    isLiveNow -> "● LIVE NOW"
                    else -> "Upcoming · $countdownText"
                }
                Text(
                    text = liveBadgeLabel,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = if (isLiveNow) FontWeight.Black else FontWeight.SemiBold,
                    letterSpacing = 0.2.sp,
                    maxLines = 1
                )
            }

            // Top-Right 48dp Touch-Target Alarm Bell Toggle
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable(onClick = onToggleReminder)
                    .testTag("home_match_alarm_btn_${item.id}"),
                contentAlignment = Alignment.TopEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp, end = 6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(
                            if (isReminded) NeliPink else Color(0x88070B19)
                        )
                        .border(
                            width = 0.8.dp,
                            color = if (isReminded) NeliGold else Color.White.copy(alpha = 0.28f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isReminded) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = if (isReminded) "Cancel alarm for ${item.matchTitle}" else "Set alarm for ${item.matchTitle}",
                        tint = if (isReminded) Color.White else NeliGold,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            // Center Team A Logo   SCORE or VS   Team B Logo
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CleanMatchTeamCrest(
                    teamName = item.teamA,
                    logoUrl = item.teamALogo,
                    sizeDp = 38,
                    accent = NeliPink
                )
                val centerScoreText = if (item.scoreA != null && item.scoreB != null) {
                    "${item.scoreA} - ${item.scoreB}"
                } else {
                    "VS"
                }
                Text(
                    text = centerScoreText,
                    color = Color.White,
                    fontSize = if (item.scoreA != null) 18.sp else 17.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp
                )
                CleanMatchTeamCrest(
                    teamName = item.teamB,
                    logoUrl = item.teamBLogo,
                    sizeDp = 38,
                    accent = NeliWarmOrange
                )
            }
        }

        // Bottom Clean Caption Strip: `Team A  VS  Team B`
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(captionBarBg)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = "${item.teamA}  VS  ${item.teamB}",
                color = NeliTextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CleanMatchTeamCrest(
    teamName: String,
    logoUrl: String,
    sizeDp: Int = 34,
    accent: Color = NeliPink
) {
    val context = LocalContext.current
    val initials = remember(teamName) {
        teamName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "FC" }
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color(0xCC0A1124))
            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (logoUrl.startsWith("http", ignoreCase = true)) {
            SubcomposeAsyncImage(
                model = remember(logoUrl, sizeDp) {
                    ImageRequest.Builder(context)
                        .data(logoUrl)
                        .crossfade(false)
                        .size(96, 96)
                        .build()
                },
                contentDescription = teamName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp),
                error = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            color = Color.White,
                            fontSize = (sizeDp * 0.28f).sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            )
        } else {
            Text(
                text = initials,
                color = Color.White,
                fontSize = (sizeDp * 0.28f).sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

/**
 * Compact `Live` Horizontal Rail for the Homepage Trending tab (matches Image 2 structure in NeliPlay colors).
 * Features a 1-second live ticking `HH:MM:SS` countdown and continuous 20s GitHub auto-sync.
 */
@Composable
fun NeliUpcomingMatchesHomeBannerRow(
    channels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    onOpenLiveTvFallback: () -> Unit,
    onSeeAllMatchesTab: () -> Unit,
    onOpenStandaloneMatch: (LiveMatchScheduleItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        NeliMatchAlertsManager.startContinuousAutoSync(context)
    }

    var clockNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        var tickCount = 0
        while (true) {
            delay(1_000L)
            tickCount += 1
            clockNowMs = System.currentTimeMillis()
            if (tickCount % 15 == 0) {
                NeliMatchAlertsManager.refreshVisibleMatchesNow(context, clockNowMs)
            }
        }
    }

    val activeMatches by NeliMatchAlertsManager.activeMatches.collectAsState()
    val remindedIds by NeliMatchAlertsManager.remindedMatchIds.collectAsState()
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()

    val minuteBucket = clockNowMs / 15_000L
    val visibleMatches = remember(activeMatches, channels, regionInfo.countryCode, minuteBucket) {
        val active = NeliMatchAlertsManager.filterActiveMatches(activeMatches, clockNowMs)
        NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = active,
            channels = channels,
            userCountryCode = regionInfo.countryCode,
            nowMs = clockNowMs
        )
    }
    if (visibleMatches.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_upcoming_matches_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(17.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(NeliLogoVerticalBarBrush)
                )
                Text(
                    text = "Live",
                    color = NeliTextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSeeAllMatchesTab)
                    .padding(horizontal = 6.dp)
                    .testTag("trending_live_all_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "All",
                    color = NeliTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "See all live and upcoming matches",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(visibleMatches, key = { _, m -> "home_match_${m.id}" }) { _, match ->
                NeliCompactHomeMatchCard(
                    item = match,
                    nowMs = clockNowMs,
                    isReminded = match.id in remindedIds,
                    onOpenChannel = {
                        val isLive = NeliMatchAlertsManager.isMatchLiveNow(match, clockNowMs)
                        val isEnded = NeliMatchAlertsManager.isMatchFinished(match, clockNowMs)
                        if (match.usesStandaloneMatchPlayer || isEnded || !isLive) {
                            onOpenStandaloneMatch(match)
                        } else {
                            val target = NeliMatchAlertsManager.resolvePlayableChannelForMatch(channels, match)
                            if (target != null) onSelectChannel(target) else onOpenStandaloneMatch(match)
                        }
                    },
                    onToggleReminder = {
                        NeliMatchAlertsManager.toggleMatchReminder(context, match)
                    },
                    modifier = Modifier.width(216.dp)
                )
            }
        }
    }
}

private enum class MatchesSubTab(val label: String) {
    ALL("All"),
    LIVE("Live"),
    UPCOMING("Upcoming"),
    ENDED("Ended"),
    STANDINGS("Standings")
}

/**
 * Dedicated Compact Special Match Notification Bar Panel inside the LIVE / Matches tab.
 */
@Composable
private fun NeliMatchNotificationBarPanel(
    liveNowCount: Int,
    upcomingCount: Int,
    armedAlarmCount: Int,
    topLiveMatch: LiveMatchScheduleItem?,
    onWatchTopLive: () -> Unit,
    onPinNotificationBar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (isLightMode) Color(0xFFFFEFE8)
                else NeliBlackBlueElevated
            )
            .border(
                width = 1.dp,
                brush = if (liveNowCount > 0) NeliPinkOrangeBrush else Brush.horizontalGradient(
                    listOf(NeliBlackBlueBorder, NeliWarmOrange.copy(alpha = 0.55f))
                ),
                shape = shape
            )
            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
            .testTag("match_special_notification_bar_panel"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(NeliPinkOrangeBrush),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (armedAlarmCount > 0 || liveNowCount > 0) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                contentDescription = "Match Notification Bar",
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = if (topLiveMatch != null) {
                    "LIVE NOW • ${topLiveMatch.matchTitle}"
                } else {
                    "Match Notification Bar"
                },
                color = NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append("$liveNowCount Live • $upcomingCount Upcoming")
                    if (armedAlarmCount > 0) append(" • $armedAlarmCount Alarm(s)")
                },
                color = NeliTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (topLiveMatch != null) NeliPink else NeliWarmOrange.copy(alpha = 0.18f)
                )
                .border(
                    width = 1.dp,
                    color = if (topLiveMatch != null) NeliPink else NeliWarmOrange.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(onClick = if (topLiveMatch != null) onWatchTopLive else onPinNotificationBar)
                .padding(horizontal = 12.dp)
                .testTag("match_notif_panel_action_btn"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (topLiveMatch != null) "Watch" else "Show Bar",
                color = if (topLiveMatch != null) Color.White else NeliWarmOrange,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Redesigned Image-1-inspired LIVE Tab Match Card in exact NeliPlay Obsidian, Sunset Pink & Warm Orange style:
 * - Row 1: Kickoff time (left) | League title (center) | 48dp Star/Alarm reminder toggle (right)
 * - Row 2: `Team A [34dp Crest]  VS / ● LIVE  [34dp Crest] Team B`
 * - Row 3: Centered `● LIVE NOW • Channel` / `Upcoming • Channel` / `Ended` action pill
 * - Row 4: Interactive Fan Support Vote Split Bar (`👍 51%` NeliPink | `516 Fans supported` | `49% 👍` NeliWarmOrange)
 */
@Composable
private fun NeliLiveTabMatchCard(
    item: LiveMatchScheduleItem,
    nowMs: Long,
    isReminded: Boolean,
    supportStats: NeliMatchAlertsManager.MatchFanSupportStats,
    onOpenChannel: () -> Unit,
    onToggleReminder: () -> Unit,
    onVoteTeamA: () -> Unit,
    onVoteTeamB: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val isEnded = NeliMatchAlertsManager.isMatchFinished(item, nowMs)
    val isLiveNow = !isEnded && NeliMatchAlertsManager.isMatchLiveNow(item, nowMs)
    val shape = RoundedCornerShape(14.dp)

    val cardBg = if (isLightMode) Color(0xFFFFFFFF) else NeliBlackBlueElevated
    val formattedSupporters = remember(supportStats.totalSupporters) {
        java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(supportStats.totalSupporters)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isLightMode) 4.dp else 8.dp,
                shape = shape,
                ambientColor = NeliPink.copy(alpha = 0.22f),
                spotColor = NeliWarmOrange.copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(cardBg)
            .border(
                width = if (isLiveNow) 1.3.dp else 0.9.dp,
                brush = if (isLiveNow) {
                    NeliPinkOrangeBrush
                } else {
                    Brush.horizontalGradient(
                        listOf(NeliBlackBlueBorder, NeliPink.copy(alpha = 0.28f), NeliBlackBlueBorder)
                    )
                },
                shape = shape
            )
            .then(
                if (!isEnded) {
                    Modifier
                        .tvGeminiFocusable(shape = shape, onClick = onOpenChannel)
                        .clickable(onClick = onOpenChannel)
                } else {
                    Modifier
                }
            )
            .testTag("live_tab_match_card_${item.id}")
    ) {
        // Row 1: Time | League Name | 48dp Star/Reminder Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = item.time,
                color = if (isLiveNow) NeliPink else NeliTextSecondary,
                fontSize = 12.5.sp,
                fontWeight = if (isLiveNow) FontWeight.Black else FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = item.leagueLabel,
                color = NeliTextSecondary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(enabled = !isEnded, onClick = onToggleReminder)
                    .testTag("match_alert_toggle_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isReminded) Icons.Default.Star else Icons.Default.StarOutline,
                    contentDescription = if (isReminded) "Cancel reminder for ${item.matchTitle}" else "Set reminder for ${item.matchTitle}",
                    tint = when {
                        isEnded -> NeliTextSecondary.copy(alpha = 0.35f)
                        isReminded -> NeliGold
                        else -> NeliTextSecondary
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Row 2: Horizontal Matchup `Team A [Logo]   VS   [Logo] Team B`
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = item.teamA,
                color = NeliTextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                maxLines = 2,
                lineHeight = 16.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 9.dp)
            )
            CleanMatchTeamCrest(
                teamName = item.teamA,
                logoUrl = item.teamALogo,
                sizeDp = 34,
                accent = NeliPink
            )
            Box(
                modifier = Modifier.width(74.dp),
                contentAlignment = Alignment.Center
            ) {
                val hasScore = item.scoreA != null && item.scoreB != null
                when {
                    isLiveNow && hasScore -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${item.scoreA} - ${item.scoreB}",
                                color = NeliTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                            Text(
                                text = "● ${item.liveClock.ifBlank { "LIVE" }}",
                                color = NeliPink,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                    }
                    isLiveNow -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NeliPink.copy(alpha = 0.18f))
                                .border(1.dp, NeliPink, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "● ${item.liveClock.ifBlank { "LIVE" }}",
                                color = NeliPink,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                        }
                    }
                    isEnded && hasScore -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${item.scoreA} - ${item.scoreB}",
                                color = NeliTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                            Text(
                                text = item.liveClock.ifBlank { "FT" },
                                color = NeliTextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = "VS",
                            color = NeliTextPrimary,
                            fontSize = 17.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }
            CleanMatchTeamCrest(
                teamName = item.teamB,
                logoUrl = item.teamBLogo,
                sizeDp = 34,
                accent = NeliWarmOrange
            )
            Text(
                text = item.teamB,
                color = NeliTextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Start,
                maxLines = 2,
                lineHeight = 16.sp,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 9.dp)
            )
        }

        // Row 3: Centered Status + Line-Up / Channel Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        when {
                            isLiveNow -> NeliPink
                            isEnded -> if (isLightMode) Color(0xFFE2E8F0) else Color(0xFF1E293B)
                            else -> if (isLightMode) Color(0xFFFFEFE8) else NeliBlackBlueDeep
                        }
                    )
                    .border(
                        width = 0.8.dp,
                        color = when {
                            isLiveNow -> NeliPink
                            isEnded -> Color(0xFF475569).copy(alpha = 0.45f)
                            else -> NeliBlackBlueBorder
                        },
                        shape = RoundedCornerShape(7.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (!isEnded) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Open ${item.matchTitle}",
                        tint = if (isLiveNow) Color.White else NeliWarmOrange,
                        modifier = Modifier.size(14.dp)
                    )
                }
                val sourceLabel = item.channelName.ifBlank { "Stats & Line-Up" }
                Text(
                    text = when {
                        isLiveNow -> "Live • $sourceLabel"
                        isEnded -> "FT • Final Score & Line-Up"
                        else -> "Upcoming • $sourceLabel"
                    },
                    color = when {
                        isLiveNow -> Color.White
                        isEnded -> NeliTextSecondary
                        else -> NeliTextPrimary
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Row 4: Interactive Fan Support Bar (Image 1 signature in NeliPlay Pink vs Warm Orange!)
        val votedA = supportStats.userVoteSide == "A"
        val votedB = supportStats.userVoteSide == "B"
        val leftFraction = (supportStats.teamAPercent / 100f).coerceIn(0.10f, 0.90f)

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left Team A Vote Button (>= 48dp touch target)
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onVoteTeamA)
                        .testTag("match_vote_team_a_${item.id}"),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(topEnd = 10.dp))
                            .background(
                                if (votedA) NeliPink else NeliPink.copy(alpha = 0.86f)
                            )
                            .border(
                                width = if (votedA) 1.2.dp else 0.dp,
                                color = if (votedA) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(topEnd = 10.dp)
                            )
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (votedA) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "Support ${item.teamA}",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${supportStats.teamAPercent}%",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // Center Supporter Count
                Text(
                    text = "$formattedSupporters Fans supported",
                    color = NeliTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 7.dp, start = 6.dp, end = 6.dp)
                )

                // Right Team B Vote Button (>= 48dp touch target)
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onVoteTeamB)
                        .testTag("match_vote_team_b_${item.id}"),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(topStart = 10.dp))
                            .background(
                                if (votedB) NeliWarmOrange else NeliWarmOrange.copy(alpha = 0.86f)
                            )
                            .border(
                                width = if (votedB) 1.2.dp else 0.dp,
                                color = if (votedB) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(topStart = 10.dp)
                            )
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "${supportStats.teamBPercent}%",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Icon(
                            imageVector = if (votedB) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp,
                            contentDescription = "Support ${item.teamB}",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // Dual-Color Split Progress Track along bottom edge
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.5.dp)
            ) {
                val splitX = size.width * leftFraction
                val gapPx = 3.dp.toPx()
                val leftBar = Path().apply {
                    moveTo(0f, 0f)
                    lineTo((splitX + 2f).coerceAtMost(size.width), 0f)
                    lineTo((splitX - 2f).coerceAtLeast(0f), size.height)
                    lineTo(0f, size.height)
                    close()
                }
                val rightBar = Path().apply {
                    moveTo((splitX + gapPx + 2f).coerceAtMost(size.width), 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo((splitX + gapPx - 2f).coerceAtLeast(0f), size.height)
                    close()
                }
                drawPath(path = leftBar, color = NeliPink)
                drawPath(path = rightBar, color = NeliWarmOrange)
            }
        }
    }
}

/**
 * Redesigned Full-Page LIVE / Matches Tab (matches Image 1 structure in exact NeliPlay colors):
 * - Top compact pill filter row (`All`, `Live`, `Upcoming`, `Ended` + dynamic league chips)
 * - Compact Special Match Notification Bar Panel
 * - `Matches` section header + live `Auto-Sync` status badge
 * - Chronological Date Group Headers (`Today • Dec 30, 2026`, `Dec 31, 2026`, etc.)
 * - Image-1-style horizontal VS match cards with interactive Fan Support Vote Bar & 1-tap Star alarm!
 */
@Composable
fun NeliMatchesTabPageSection(
    channels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    onOpenLiveTvFallback: () -> Unit,
    onOpenStandaloneMatch: (LiveMatchScheduleItem) -> Unit = {},
    onOpenTeamProfile: (com.example.data.TeamProfileRequest) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLightMode = NeliThemeManager.isLightMode
    LaunchedEffect(Unit) {
        NeliMatchAlertsManager.startContinuousAutoSync(context)
        com.example.data.NeliFreeSportsLiveEngine.startAutoRefresh()
    }

    val freeLiveScores by com.example.data.NeliFreeSportsLiveEngine.liveScores.collectAsState()

    var clockNowMs by remember {
        mutableLongStateOf(com.example.data.NeliFreeSportsLiveEngine.getEffectiveNowMs())
    }
    LaunchedEffect(freeLiveScores.size) {
        clockNowMs = com.example.data.NeliFreeSportsLiveEngine.getEffectiveNowMs()
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            clockNowMs = com.example.data.NeliFreeSportsLiveEngine.getEffectiveNowMs()
            NeliMatchAlertsManager.refreshVisibleMatchesNow(context, clockNowMs)
        }
    }

    val allParsedMatches by NeliMatchAlertsManager.allParsedMatches.collectAsState()
    val activeMatches by NeliMatchAlertsManager.activeMatches.collectAsState()
    val endedMatchesState by NeliMatchAlertsManager.endedMatches.collectAsState()
    val isSyncing by NeliMatchAlertsManager.isSyncing.collectAsState()
    val lastSyncError by NeliMatchAlertsManager.lastSyncError.collectAsState()
    val remindedIds by NeliMatchAlertsManager.remindedMatchIds.collectAsState()
    val userVotes by NeliMatchAlertsManager.userMatchVotes.collectAsState()
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()

    // Guarantee instant population: merge freeLiveScores directly so Matches cards NEVER sit empty
    // waiting on a secondary sync when the free live-score ticker already has real ESPN fixtures.
    val mergedParsedMatches = remember(allParsedMatches, freeLiveScores) {
        val fromFree = freeLiveScores.map { it.toScheduleItem() }
        (allParsedMatches + fromFree).distinctBy { it.id }
    }

    val visibleActiveMatches = remember(activeMatches, mergedParsedMatches, channels, regionInfo.countryCode, clockNowMs) {
        val baseActive = activeMatches.ifEmpty { mergedParsedMatches }
        val active = NeliMatchAlertsManager.filterActiveMatches(baseActive, clockNowMs)
        NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = active,
            channels = channels,
            userCountryCode = regionInfo.countryCode,
            nowMs = clockNowMs
        )
    }
    val liveNowMatches = remember(visibleActiveMatches, clockNowMs) {
        visibleActiveMatches.filter { NeliMatchAlertsManager.isMatchLiveNow(it, clockNowMs) }
    }
    val upcomingMatches = remember(visibleActiveMatches, clockNowMs) {
        visibleActiveMatches.filterNot { NeliMatchAlertsManager.isMatchLiveNow(it, clockNowMs) }
    }
    val endedMatches = remember(endedMatchesState, mergedParsedMatches, channels, regionInfo.countryCode, clockNowMs) {
        val rawEnded = endedMatchesState.ifEmpty {
            NeliMatchAlertsManager.filterRecentEndedMatches(mergedParsedMatches, clockNowMs)
        }
        NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = rawEnded,
            channels = channels,
            userCountryCode = regionInfo.countryCode,
            nowMs = clockNowMs
        )
    }

    val allCombinedMatches = remember(liveNowMatches, upcomingMatches, endedMatches) {
        (liveNowMatches + upcomingMatches + endedMatches).distinctBy { it.id }
    }

    val availableLeagues = remember(allCombinedMatches) {
        allCombinedMatches
            .map { it.leagueLabel.trim() }
            .filter { it.isNotBlank() && !it.equals("LIVE MATCH", ignoreCase = true) }
            .distinct()
            .take(6)
    }

    var selectedSubTab by remember { mutableStateOf(MatchesSubTab.ALL) }
    var selectedLeagueFilter by remember { mutableStateOf<String?>(null) }

    val baseBySubTab = when (selectedSubTab) {
        MatchesSubTab.ALL -> allCombinedMatches
        MatchesSubTab.LIVE -> liveNowMatches
        MatchesSubTab.UPCOMING -> upcomingMatches
        MatchesSubTab.ENDED -> endedMatches
        MatchesSubTab.STANDINGS -> emptyList()
    }
    val displayedMatches = remember(baseBySubTab, selectedLeagueFilter) {
        val league = selectedLeagueFilter
        if (league.isNullOrBlank()) baseBySubTab
        else baseBySubTab.filter { it.leagueLabel.equals(league, ignoreCase = true) }
    }

    val groupedByDate = remember(displayedMatches, clockNowMs) {
        val map = LinkedHashMap<String, MutableList<LiveMatchScheduleItem>>()
        displayedMatches.forEach { m ->
            val key = NeliMatchAlertsManager.formatDateGroupHeader(m, clockNowMs)
            map.getOrPut(key) { mutableListOf() }.add(m)
        }
        map.entries.toList()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag("home_matches_tab_page"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 0. 100% Free Forever Automatic Live Scores Auto-Scrolling Ticker (EPL, UCL, La Liga, Serie A, CAF CL + Pitch Line-Ups!)
        if (freeLiveScores.isNotEmpty()) {
            NeliFreeLiveScoresAutoScrollTicker(
                scores = freeLiveScores,
                onSelectScoreMatch = { scoreMatch ->
                    onOpenStandaloneMatch(scoreMatch.toScheduleItem())
                }
            )
        }

        // 1. Top Horizontal Pill Filter Strip (Image 1 style — `All`, `Live`, `Upcoming`, `Ended` + Leagues)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("matches_subtab_bar")
        ) {
            val statusPills = listOf(
                Triple(MatchesSubTab.ALL, "All", allCombinedMatches.size),
                Triple(MatchesSubTab.LIVE, "Live (${liveNowMatches.size})", liveNowMatches.size),
                Triple(MatchesSubTab.UPCOMING, "Upcoming (${upcomingMatches.size})", upcomingMatches.size),
                Triple(MatchesSubTab.ENDED, "Ended (${endedMatches.size})", endedMatches.size),
                Triple(MatchesSubTab.STANDINGS, "Standings", 1)
            )
            itemsIndexed(statusPills, key = { _, p -> "sub_${p.first.name}" }) { _, (tab, label, count) ->
                val isSelected = selectedSubTab == tab && selectedLeagueFilter == null
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable {
                            selectedSubTab = tab
                            selectedLeagueFilter = null
                        }
                        .testTag("matches_subtab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when {
                                    isSelected && tab == MatchesSubTab.LIVE -> NeliPink
                                    isSelected -> if (isLightMode) NeliBlackBlueDeep else Color.White
                                    else -> if (isLightMode) Color(0xFFF1E8E4) else NeliBlackBlueElevated
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = when {
                                    isSelected && tab == MatchesSubTab.LIVE -> NeliPink
                                    isSelected -> NeliWarmOrange.copy(alpha = 0.7f)
                                    else -> NeliBlackBlueBorder
                                },
                                shape = RoundedCornerShape(999.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (tab == MatchesSubTab.LIVE && count > 0) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) Color.White else NeliPink)
                            )
                        }
                        Text(
                            text = label,
                            color = when {
                                isSelected && tab == MatchesSubTab.LIVE -> Color.White
                                isSelected -> if (isLightMode) Color.White else Color(0xFF0A0F21)
                                else -> NeliTextSecondary
                            },
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            if (availableLeagues.size > 1) {
                itemsIndexed(availableLeagues, key = { _, lg -> "lg_$lg" }) { _, league ->
                    val isSelected = selectedLeagueFilter.equals(league, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable {
                                selectedLeagueFilter = if (isSelected) null else league
                                selectedSubTab = MatchesSubTab.ALL
                            }
                            .testTag("matches_league_pill_$league"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isSelected) {
                                        if (isLightMode) NeliBlackBlueDeep else Color.White
                                    } else {
                                        if (isLightMode) Color(0xFFF1E8E4) else NeliBlackBlueElevated
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) NeliWarmOrange else NeliBlackBlueBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = league,
                                color = if (isSelected) {
                                    if (isLightMode) Color.White else Color(0xFF0A0F21)
                                } else {
                                    NeliTextSecondary
                                },
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 2. Compact Special Match Notification Bar Panel
        Box(modifier = Modifier.padding(horizontal = 14.dp)) {
            NeliMatchNotificationBarPanel(
                liveNowCount = liveNowMatches.size,
                upcomingCount = upcomingMatches.size,
                armedAlarmCount = remindedIds.size,
                topLiveMatch = liveNowMatches.firstOrNull(),
                onWatchTopLive = {
                    val top = liveNowMatches.firstOrNull() ?: return@NeliMatchNotificationBarPanel
                    if (top.usesStandaloneMatchPlayer) {
                        onOpenStandaloneMatch(top)
                    } else {
                        val target = NeliMatchAlertsManager.resolvePlayableChannelForMatch(channels, top)
                        if (target != null) onSelectChannel(target) else onOpenStandaloneMatch(top)
                    }
                },
                onPinNotificationBar = {
                    com.example.notifications.NeliNotificationScheduler.showOrUpdateLiveMatchNotificationBar(
                        context = context,
                        activeMatches = visibleActiveMatches,
                        nowMs = clockNowMs
                    )
                }
            )
        }

        // 3. `Matches` Header Row + Subtle Auto-Sync Indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(NeliLogoVerticalBarBrush)
                )
                Text(
                    text = "Matches",
                    color = NeliTextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.3).sp
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isLightMode) Color(0xFFF3ECE8) else NeliBlackBlueElevated)
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        color = NeliWarmOrange,
                        strokeWidth = 1.6.dp,
                        modifier = Modifier.size(11.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                }
                Text(
                    text = if (isSyncing) "Syncing" else "Live Scores • Auto",
                    color = NeliTextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 4. League Standings Table OR Date-Grouped Match Cards
        if (selectedSubTab == MatchesSubTab.STANDINGS) {
            Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                com.example.ui.screens.NeliLeagueStandingsSection(
                    initialLeagueSlug = "eng.1",
                    showLeagueSelector = true,
                    onOpenTeamProfile = onOpenTeamProfile
                )
            }
        } else if (displayedMatches.isEmpty()) {
            val currentEatLabel = remember(clockNowMs) {
                NeliMatchAlertsManager.formatCurrentEatDateTime(clockNowMs)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(NeliSurface)
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 18.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SportsSoccer,
                    contentDescription = "No matches",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = when {
                        isSyncing && allParsedMatches.isEmpty() -> "Loading Live Matches & Scores..."
                        !lastSyncError.isNullOrBlank() && allParsedMatches.isEmpty() -> "Syncing live football fixtures..."
                        selectedSubTab == MatchesSubTab.LIVE -> "No Live Matches Playing Right Now"
                        selectedSubTab == MatchesSubTab.UPCOMING -> "No Upcoming Matches Scheduled"
                        selectedSubTab == MatchesSubTab.ENDED -> "No Recently Ended Matches"
                        else -> "Loading Matches..."
                    },
                    color = NeliTextPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Auto-syncs every 20s ($currentEatLabel)",
                    color = NeliTextSecondary,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                groupedByDate.forEach { (dateHeader, dayMatches) ->
                    Text(
                        text = dateHeader,
                        color = NeliTextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp, start = 2.dp)
                    )
                    dayMatches.forEach { match ->
                        val stats = remember(match.id, userVotes) {
                            NeliMatchAlertsManager.getFanSupportStats(match, userVotes)
                        }
                        NeliLiveTabMatchCard(
                            item = match,
                            nowMs = clockNowMs,
                            isReminded = match.id in remindedIds,
                            supportStats = stats,
                            onOpenChannel = {
                                val isLive = NeliMatchAlertsManager.isMatchLiveNow(match, clockNowMs)
                                val isEnded = NeliMatchAlertsManager.isMatchFinished(match, clockNowMs)
                                if (match.usesStandaloneMatchPlayer) {
                                    // Direct streaming link or standalone match -> always opens Standalone Match Center
                                    // (plays video when LIVE, shows team logos + "MATCH ENDED" when ended, or countdown when upcoming)
                                    onOpenStandaloneMatch(match)
                                } else if (isLive && !isEnded) {
                                    val target = NeliMatchAlertsManager.resolvePlayableChannelForMatch(channels, match)
                                    if (target != null) onSelectChannel(target) else onOpenStandaloneMatch(match)
                                } else {
                                    // Upcoming or Ended channel-linked match -> opens Standalone Match Info/Line-Up card safely (no video play when ended)
                                    onOpenStandaloneMatch(match)
                                }
                            },
                            onToggleReminder = {
                                NeliMatchAlertsManager.toggleMatchReminder(context, match)
                            },
                            onVoteTeamA = {
                                NeliMatchAlertsManager.voteForMatchTeam(context, match.id, isTeamA = true)
                            },
                            onVoteTeamB = {
                                NeliMatchAlertsManager.voteForMatchTeam(context, match.id, isTeamA = false)
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * 100% Free Forever Auto-Scrolling Live Scores Ticker powered by ESPN's public open JSON API.
 * Smoothly auto-scrolls through today's live & upcoming matches across top global & African leagues;
 * tapping any score card opens the Standalone Match Player with real Starting XI pitch Line-Ups & Stats.
 */
@Composable
fun NeliFreeLiveScoresAutoScrollTicker(
    scores: List<com.example.data.FreeLiveScoreMatch>,
    onSelectScoreMatch: (com.example.data.FreeLiveScoreMatch) -> Unit,
    modifier: Modifier = Modifier
) {
    if (scores.isEmpty()) return
    val tickerState = androidx.compose.foundation.lazy.rememberLazyListState()
    val tickerItems = remember(scores) { scores.take(20) }

    // Smooth auto-scroll carousel that advances gently every 3.2 seconds and wraps around cleanly
    LaunchedEffect(tickerItems.size) {
        if (tickerItems.size <= 1) return@LaunchedEffect
        var nextIndex = 1
        while (true) {
            delay(3_200L)
            if (!tickerState.isScrollInProgress) {
                runCatching {
                    tickerState.animateScrollToItem(nextIndex % tickerItems.size)
                }
                nextIndex = (nextIndex + 1) % tickerItems.size
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("free_live_scores_autoscroll_ticker"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF10B981))
                )
                Text(
                    text = "Live Scores & Line-Ups",
                    color = NeliTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Text(
                text = "Tap any match for Line-Up",
                color = NeliTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        LazyRow(
            state = tickerState,
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(tickerItems, key = { _, s -> "espn_ticker_${s.leagueSlug}_${s.eventId}" }) { _, match ->
                Column(
                    modifier = Modifier
                        .width(196.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(com.example.ui.theme.NeliCardGradientBrush)
                        .border(
                            width = 1.dp,
                            color = if (match.isLive) NeliPink.copy(alpha = 0.72f) else com.example.ui.theme.NeliBorder,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectScoreMatch(match) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = match.leagueName,
                            color = NeliWarmOrange,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (match.isLive) "● ${match.statusClock}" else match.statusClock,
                            color = when {
                                match.isLive -> NeliPink
                                match.isEnded -> com.example.ui.theme.NeliTextMuted
                                else -> NeliGold
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (match.homeLogo.isNotBlank()) {
                                coil.compose.AsyncImage(
                                    model = match.homeLogo,
                                    contentDescription = "${match.homeTeam} crest",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = match.homeShortName,
                                color = NeliTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = match.homeScore?.toString() ?: "-",
                            color = NeliTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (match.awayLogo.isNotBlank()) {
                                coil.compose.AsyncImage(
                                    model = match.awayLogo,
                                    contentDescription = "${match.awayTeam} crest",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = match.awayShortName,
                                color = NeliTextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = match.awayScore?.toString() ?: "-",
                            color = NeliTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }
    }
}


