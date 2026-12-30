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
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
    val isLiveNow = NeliMatchAlertsManager.isMatchLiveNow(item, nowMs)
    val dateLabel = NeliMatchAlertsManager.formatMatchDateLabel(item, nowMs)
    val statusLabel = NeliMatchAlertsManager.formatMatchStatusLabel(item, nowMs)
    val shape = RoundedCornerShape(18.dp)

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
                            if (isLiveNow) NeliPink.copy(alpha = 0.24f)
                            else NeliBlackBlueDeep.copy(alpha = if (isLightMode) 0.08f else 0.72f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isLiveNow) NeliPink else NeliBlackBlueBorder,
                            shape = RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (isLiveNow) "● LIVE NOW" else statusLabel,
                        color = if (isLiveNow) NeliPink else NeliTextSecondary,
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
                            text = if (isLiveNow) "Tap to watch live" else "Tap to open channel",
                            color = NeliTextSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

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
 * Upcoming & Live Matches Banner Rail for the Homepage Trending tab.
 * Syncs automatically from the user's GitHub raw `matches.json` and hides automatically
 * whenever no active/upcoming matches exist or once matches finish.
 */
@Composable
fun NeliUpcomingMatchesHomeBannerRow(
    channels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    onOpenLiveTvFallback: () -> Unit,
    onSeeAllMatchesTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        NeliMatchAlertsManager.initialize(context)
        NeliMatchAlertsManager.syncMatchesFromGitHubAsync(context, forceRefresh = false)
    }

    var clockNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            clockNowMs = System.currentTimeMillis()
            NeliMatchAlertsManager.refreshVisibleMatchesNow(context, clockNowMs)
        }
    }

    val activeMatches by NeliMatchAlertsManager.activeMatches.collectAsState()
    val remindedIds by NeliMatchAlertsManager.remindedMatchIds.collectAsState()
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()

    val visibleMatches = remember(activeMatches, channels, regionInfo.countryCode, clockNowMs) {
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
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(21.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(NeliLogoVerticalBarBrush)
                )
                Icon(
                    imageVector = Icons.Default.SportsSoccer,
                    contentDescription = "Upcoming Matches",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Upcoming Matches",
                    color = NeliTextPrimary,
                    fontSize = 18.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onSeeAllMatchesTab)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "All (${visibleMatches.size})",
                    color = NeliWarmOrange,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "See all matches",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(visibleMatches, key = { _, m -> "home_match_${m.id}" }) { _, match ->
                NeliStadiumMatchBannerCard(
                    item = match,
                    nowMs = clockNowMs,
                    isReminded = match.id in remindedIds,
                    onOpenChannel = {
                        val target = NeliMatchAlertsManager.resolvePlayableChannelForMatch(channels, match)
                        if (target != null) onSelectChannel(target) else onOpenLiveTvFallback()
                    },
                    onToggleReminder = {
                        NeliMatchAlertsManager.toggleMatchReminder(context, match)
                    },
                    modifier = Modifier.width(326.dp)
                )
            }
        }
    }
}

/**
 * Full-page Matches tab placed on the Homepage right after the Midnight tab.
 * Automatically syncs the user's GitHub raw `matches.json`, displays Live Now and Upcoming
 * Stadium VS Match Banners, allows manual refresh, and hides finished matches automatically.
 */
@Composable
fun NeliMatchesTabPageSection(
    channels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    onOpenLiveTvFallback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        NeliMatchAlertsManager.initialize(context)
        NeliMatchAlertsManager.syncMatchesFromGitHubAsync(context, forceRefresh = true)
    }

    var clockNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            clockNowMs = System.currentTimeMillis()
            NeliMatchAlertsManager.refreshVisibleMatchesNow(context, clockNowMs)
        }
    }

    val activeMatches by NeliMatchAlertsManager.activeMatches.collectAsState()
    val isSyncing by NeliMatchAlertsManager.isSyncing.collectAsState()
    val remindedIds by NeliMatchAlertsManager.remindedMatchIds.collectAsState()
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()

    val visibleMatches = remember(activeMatches, channels, regionInfo.countryCode, clockNowMs) {
        val active = NeliMatchAlertsManager.filterActiveMatches(activeMatches, clockNowMs)
        NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = active,
            channels = channels,
            userCountryCode = regionInfo.countryCode,
            nowMs = clockNowMs
        )
    }
    val liveNowMatches = remember(visibleMatches, clockNowMs) {
        visibleMatches.filter { NeliMatchAlertsManager.isMatchLiveNow(it, clockNowMs) }
    }
    val upcomingMatches = remember(visibleMatches, clockNowMs) {
        visibleMatches.filterNot { NeliMatchAlertsManager.isMatchLiveNow(it, clockNowMs) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("home_matches_tab_page"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = "Live & Upcoming Matches",
                    color = NeliTextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.3).sp
                )
                Text(
                    text = "Top picks for ${regionInfo.countryName} • 24h EAT • Tap any match to watch",
                    color = NeliTextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliWarmOrange.copy(alpha = 0.14f))
                    .border(1.dp, NeliWarmOrange.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .clickable {
                        NeliMatchAlertsManager.syncMatchesFromGitHubAsync(context, forceRefresh = true)
                    }
                    .padding(horizontal = 12.dp)
                    .testTag("matches_tab_sync_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        color = NeliWarmOrange,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Sync Matches",
                        tint = NeliWarmOrange,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = if (isSyncing) "Syncing" else "Refresh",
                    color = NeliTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (visibleMatches.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(NeliSurface)
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SportsSoccer,
                    contentDescription = "No upcoming matches",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = if (isSyncing) "Checking upcoming matches..." else "No Upcoming Matches Right Now",
                    color = NeliTextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "New fixtures added to your schedule appear here automatically and disappear once the match ends.",
                    color = NeliTextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            if (liveNowMatches.isNotEmpty()) {
                Text(
                    text = "LIVE NOW",
                    color = NeliPink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.1.sp
                )
                liveNowMatches.forEach { match ->
                    NeliStadiumMatchBannerCard(
                        item = match,
                        nowMs = clockNowMs,
                        isReminded = match.id in remindedIds,
                        onOpenChannel = {
                            val target = NeliMatchAlertsManager.resolvePlayableChannelForMatch(channels, match)
                            if (target != null) onSelectChannel(target) else onOpenLiveTvFallback()
                        },
                        onToggleReminder = {
                            NeliMatchAlertsManager.toggleMatchReminder(context, match)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (upcomingMatches.isNotEmpty()) {
                Text(
                    text = "UPCOMING SCHEDULE",
                    color = NeliWarmOrange,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.1.sp
                )
                upcomingMatches.forEach { match ->
                    NeliStadiumMatchBannerCard(
                        item = match,
                        nowMs = clockNowMs,
                        isReminded = match.id in remindedIds,
                        onOpenChannel = {
                            val target = NeliMatchAlertsManager.resolvePlayableChannelForMatch(channels, match)
                            if (target != null) onSelectChannel(target) else onOpenLiveTvFallback()
                        },
                        onToggleReminder = {
                            NeliMatchAlertsManager.toggleMatchReminder(context, match)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
