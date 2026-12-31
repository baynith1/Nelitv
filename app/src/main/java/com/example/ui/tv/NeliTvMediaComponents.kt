package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import androidx.compose.ui.BiasAlignment
import com.example.data.ContinueWatchingEntry
import com.example.data.MediaContentRepository
import com.example.data.NeliWatchProgressManager
import com.example.data.TmdbRepository
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.screens.NeliCinemaArtworkImage
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliWarmOrange
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Ensures every Android TV movie/series card (including Trending by Country & Continue Watching)
 * displays a genuine 16:9 widescreen cinema backdrop rather than a vertical poster.
 * Automatically resolves missing/poster-duplicated backdrops from TMDB in the background (throttled & cached).
 */
object TvBackdropArtworkResolver {
    private val resolvedCache = ConcurrentHashMap<String, String>()
    private val attemptedIds = ConcurrentHashMap.newKeySet<String>()
    private val tmdbSemaphore = Semaphore(1)

    fun hasDistinctBackdrop(media: MediaContent): Boolean {
        val rawBackdrop = media.backdropUrl.trim()
        val rawPoster = media.posterUrl.trim()
        if (rawBackdrop.isBlank()) return false
        if (rawPoster.isNotBlank() && rawBackdrop.equals(rawPoster, ignoreCase = true)) return false
        return true
    }

    fun getImmediateBackdropUrl(media: MediaContent): String {
        resolvedCache[media.id]?.let { cached ->
            if (cached.isNotBlank()) return cached
        }
        if (hasDistinctBackdrop(media)) {
            val resolved = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true)
            if (resolved.isNotBlank()) return resolved
        }
        return ""
    }

    suspend fun resolveBackdropAsync(media: MediaContent): String {
        getImmediateBackdropUrl(media).takeIf { it.isNotBlank() }?.let { return it }
        if (media.isAdultContent || media.isVerticalShortDrama || media.isShortDrama) return ""
        if (!attemptedIds.add(media.id)) {
            return resolvedCache[media.id].orEmpty()
        }
        return withContext(Dispatchers.IO) {
            tmdbSemaphore.withPermit {
                val enriched = runCatching { TmdbRepository.enrichMediaWithTmdb(media) }.getOrNull()
                val fetchedBackdrop = enriched?.backdropUrl?.trim().orEmpty()
                val fetchedPoster = enriched?.posterUrl?.trim().orEmpty()
                val isGenuineBackdrop = fetchedBackdrop.isNotBlank() &&
                    !fetchedBackdrop.equals(media.posterUrl.trim(), ignoreCase = true) &&
                    !fetchedBackdrop.equals(fetchedPoster, ignoreCase = true)
                if (isGenuineBackdrop) {
                    resolvedCache[media.id] = fetchedBackdrop
                    fetchedBackdrop
                } else {
                    ""
                }
            }
        }
    }
}

private val TvCardShape14 = RoundedCornerShape(14.dp)
private val TvCardShape8 = RoundedCornerShape(8.dp)
private val TvCardShape6 = RoundedCornerShape(6.dp)
private val TvCardBottomVignetteBrush = Brush.verticalGradient(
    listOf(Color.Transparent, Color(0xCC040712))
)
private val TvRank2Brush = Brush.linearGradient(listOf(NeliWarmOrange, Color(0xFFD97706)))
private val TvRank3Brush = Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8)))
private val TvRankDefaultBrush = Brush.linearGradient(listOf(Color(0xE60B1328), Color(0xE6152242)))

@Composable
fun rememberTvBackdropUrl(
    media: MediaContent,
    allowNetworkEnrich: Boolean = true
): Pair<String, Boolean> {
    val immediateBackdrop = remember(media.id, media.backdropUrl, media.posterUrl) {
        TvBackdropArtworkResolver.getImmediateBackdropUrl(media)
    }
    var resolvedBackdrop by remember(media.id, immediateBackdrop) {
        mutableStateOf(immediateBackdrop)
    }

    LaunchedEffect(media.id, immediateBackdrop, allowNetworkEnrich) {
        if (allowNetworkEnrich && resolvedBackdrop.isBlank()) {
            // Only enrich missing backdrops when focused/featured after D-pad settles so scrolling stays 60fps
            kotlinx.coroutines.delay(450L)
            val fetched = TvBackdropArtworkResolver.resolveBackdropAsync(media)
            if (fetched.isNotBlank()) {
                resolvedBackdrop = fetched
            }
        }
    }

    val fallbackUrl = remember(media.id, media.backdropUrl, media.posterUrl) {
        MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true)
    }
    val hasTrueBackdrop = resolvedBackdrop.isNotBlank()
    return (resolvedBackdrop.ifBlank { fallbackUrl }) to hasTrueBackdrop
}

/**
 * Large cinematic YouTube-TV style 16:9 backdrop media card with crisp D-pad focus highlight,
 * smooth GPU draw-phase scale, optional Trending Rank badge (#1..#10), and zero-jank scrolling.
 */
@Composable
fun TvLandscapeMediaCard(
    media: MediaContent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 264.dp,
    onFocused: (() -> Unit)? = null,
    showSwahiliBadge: Boolean = false,
    rankBadge: Int? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.055f else 1.0f,
        animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
        label = "tv_media_card_scale"
    )

    val subtitleLine = remember(media.id, media.releaseYear, media.genre, media.availableLanguages) {
        buildList {
            if (media.releaseYear.isNotBlank()) add(media.releaseYear)
            if (media.genre.isNotBlank()) add(media.genre)
            val lang = media.availableLanguages.firstOrNull {
                it.isNotBlank() && !it.equals("Unknown Language", ignoreCase = true)
            }
            if (!lang.isNullOrBlank()) add(lang)
        }.joinToString(" • ")
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (isFocused) 14f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                val focusedNow = state.isFocused || state.hasFocus
                if (focusedNow && !isFocused) {
                    onFocused?.invoke()
                }
                isFocused = focusedNow
            }
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onClick)
            .testTag("tv_media_card_${media.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(TvCardShape14)
                .background(NeliBlackBlueElevated)
                .then(
                    if (isFocused) {
                        Modifier.border(2.5.dp, Color.White, TvCardShape14)
                    } else {
                        Modifier.border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.65f), TvCardShape14)
                    }
                )
        ) {
            val (resolvedBackdropUrl, hasTrueBackdrop) = rememberTvBackdropUrl(
                media = media,
                allowNetworkEnrich = isFocused
            )
            val secondaryFallback = remember(media.id, media.posterUrl) {
                MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
            }
            NeliCinemaArtworkImage(
                mediaId = media.id,
                primaryUrl = resolvedBackdropUrl,
                secondaryUrl = secondaryFallback,
                isBackdrop = true,
                alignment = if (hasTrueBackdrop) Alignment.Center else BiasAlignment(0f, -0.35f),
                widthPx = 360,
                heightPx = 202,
                contentDescription = media.cleanDisplayTitle,
                modifier = Modifier.fillMaxSize()
            )

            // Bottom subtle vignette for clean badge legibility
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .align(Alignment.BottomCenter)
                    .background(TvCardBottomVignetteBrush)
            )

            // Top-left Trending Rank (#1..#10) OR metadata pill (SERIES / 18+ / SWAHILI)
            if (rankBadge != null && rankBadge > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(TvCardShape8)
                        .background(
                            when (rankBadge) {
                                1 -> NeliPinkOrangeBrush
                                2 -> TvRank2Brush
                                3 -> TvRank3Brush
                                else -> TvRankDefaultBrush
                            }
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), TvCardShape8)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "#$rankBadge",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.4.sp
                    )
                }
            } else {
                val badgeLabel = when {
                    media.isAdultContent -> "MIDNIGHT 18+"
                    showSwahiliBadge && media.hasSwahiliBadge -> "SWAHILI"
                    media.isSeries -> "SERIES"
                    else -> null
                }
                if (badgeLabel != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(TvCardShape6)
                            .background(
                                if (media.isAdultContent) Color(0xDD991B1B)
                                else if (badgeLabel == "SWAHILI") NeliPink.copy(alpha = 0.92f)
                                else Color(0xCC0B1328)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = badgeLabel,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }

            // Bottom-right rating or duration pill
            val cornerMeta = media.duration.takeIf { it.isNotBlank() && it != "0m" }
                ?: media.rating.takeIf { it.isNotBlank() && it != "0.0" }?.let { "★ $it" }
            if (!cornerMeta.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(TvCardShape6)
                        .background(Color(0xD6050814))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = cornerMeta,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(9.dp))

        Text(
            text = media.cleanDisplayTitle,
            color = if (isFocused) Color.White else Color(0xFFE5ECFA),
            fontSize = 15.sp,
            fontWeight = if (isFocused) FontWeight.ExtraBold else FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (subtitleLine.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitleLine,
                color = if (isFocused) NeliWarmOrange else Color(0xFF94A3C4),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Continue Watching 16:9 TV card showing playback progress bar, movie/episode subtitle, and resume info.
 */
@Composable
fun TvContinueWatchingCard(
    entry: ContinueWatchingEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 274.dp,
    resolvedMedia: MediaContent? = null,
    onFocused: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale = if (isFocused) 1.055f else 1.0f
    val cardShape = RoundedCornerShape(14.dp)
    val progressFraction = (entry.progressPercent / 100f).coerceIn(0.03f, 0.99f)
    val resolvedPair = if (resolvedMedia != null) rememberTvBackdropUrl(resolvedMedia) else (entry.posterUrl to false)
    val backdropUrl = resolvedPair.first.ifBlank { entry.posterUrl }
    val hasTrueBackdrop = resolvedPair.second

    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (isFocused) 14f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                val focusedNow = state.isFocused || state.hasFocus
                if (focusedNow && !isFocused) onFocused?.invoke()
                isFocused = focusedNow
            }
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onClick)
            .testTag("tv_continue_card_${entry.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(NeliBlackBlueElevated)
                .then(
                    if (isFocused) Modifier.border(2.5.dp, Color.White, cardShape)
                    else Modifier.border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.7f), cardShape)
                )
        ) {
            NeliCinemaArtworkImage(
                mediaId = entry.seriesId.ifBlank { entry.id },
                primaryUrl = backdropUrl,
                secondaryUrl = entry.posterUrl,
                isBackdrop = true,
                alignment = if (hasTrueBackdrop) Alignment.Center else BiasAlignment(0f, -0.35f),
                widthPx = 360,
                heightPx = 202,
                contentDescription = entry.title,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x55040712), Color(0xE0040712))
                        )
                    )
            )

            // Centered play badge on focus
            if (isFocused) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(NeliPinkOrangeBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // Resume timestamp pill
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xD8050814))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${NeliWatchProgressManager.formatTimeMs(entry.lastPositionMs)} • ${entry.progressPercent}%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Crisp Pink-Orange progress track along bottom edge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color(0x55FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .fillMaxHeight()
                        .background(NeliPinkOrangeBrush)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = entry.title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val epSub = entry.subtitle.ifBlank { entry.lastLineLabel }
        if (epSub.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = epSub,
                color = if (isFocused) NeliWarmOrange else Color(0xFF9AA8C7),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Vertical 9:16 Shorts card for Android TV Shorts shelf & Shorts destination page.
 */
@Composable
fun TvShortPosterCard(
    media: MediaContent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale = if (isFocused) 1.06f else 1.0f
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .width(166.dp)
            .zIndex(if (isFocused) 14f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                val focusedNow = state.isFocused || state.hasFocus
                if (focusedNow && !isFocused) onFocused?.invoke()
                isFocused = focusedNow
            }
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onClick)
            .testTag("tv_short_card_${media.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(9f / 14.5f)
                .clip(shape)
                .background(NeliBlackBlueElevated)
                .then(
                    if (isFocused) Modifier.border(2.5.dp, Color.White, shape)
                    else Modifier.border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.65f), shape)
                )
        ) {
            val shortPrimary = remember(media.id, media.posterUrl, media.backdropUrl) {
                MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
            }
            val shortSecondary = remember(media.id, media.backdropUrl) {
                MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true)
            }
            NeliCinemaArtworkImage(
                mediaId = media.id,
                primaryUrl = shortPrimary,
                secondaryUrl = shortSecondary,
                isBackdrop = false,
                widthPx = 300,
                heightPx = 450,
                contentDescription = media.cleanDisplayTitle,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD040712))))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(NeliPinkOrangeBrush)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "SHORTS",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = media.cleanDisplayTitle,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val TvLiveFocusBorderBrush = Brush.linearGradient(
    colors = listOf(
        Color(0xFF00E5FF),
        Color(0xFFFFFFFF),
        Color(0xFFFF2E7E)
    )
)

private val TvLiveFocusGlowBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x4D00E5FF),
        Color(0x1FFF2E7E),
        Color.Transparent
    )
)

/**
 * YouTube-TV inspired 16:9 Live TV channel card with channel number, red LIVE badge, logo/artwork & program info.
 * Includes GPU-only staggered entrance animation and smooth spring luminous focus glow.
 */
@Composable
fun TvLiveChannelCard(
    channel: LiveChannel,
    channelNumber: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 264.dp,
    entranceIndex: Int = 0,
    onFocused: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)

    val entranceProgress = remember(channel.id) { Animatable(0f) }
    LaunchedEffect(channel.id) {
        val staggerMs = (entranceIndex.coerceIn(0, 8)) * 28L
        if (staggerMs > 0L) delay(staggerMs)
        entranceProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        )
    }

    val focusScale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f),
        label = "tv_live_focus_scale"
    )
    val focusGlow by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "tv_live_focus_glow"
    )

    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (isFocused) 14f else 0f)
            .graphicsLayer {
                val p = entranceProgress.value
                alpha = p
                translationY = (1f - p) * 16f
                val combinedScale = (0.965f + 0.035f * p) * focusScale
                scaleX = combinedScale
                scaleY = combinedScale
            }
            .onFocusChanged { state ->
                val focusedNow = state.isFocused || state.hasFocus
                if (focusedNow && !isFocused) onFocused?.invoke()
                isFocused = focusedNow
            }
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(onClick = onClick)
            .testTag("tv_live_card_${channel.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF0E1730), Color(0xFF172342))
                    )
                )
                .border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.7f), shape),
            contentAlignment = Alignment.Center
        ) {
            // Smooth GPU-composited luminous focus aura & neon gradient rim
            if (focusGlow > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = focusGlow }
                        .background(TvLiveFocusGlowBrush)
                        .border(2.5.dp, TvLiveFocusBorderBrush, shape)
                )
            }
            val primaryTvLogoUrl = remember(channel.id, channel.thumbnailUrl) {
                com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
            }
            val fallbackTvLogoUrl = remember(channel.id, channel.name) {
                com.example.data.ChannelRepository.resolveFallbackChannelLogoUrl(channel)
            }
            var activeTvLogoUrl by remember(channel.id, primaryTvLogoUrl) {
                mutableStateOf(primaryTvLogoUrl.ifBlank { fallbackTvLogoUrl })
            }
            if (activeTvLogoUrl.isNotBlank()) {
                val logoRetryEpoch by com.example.data.NeliPosterRecoveryBus.posterRetryEpoch.collectAsState()
                var logoLoaded by remember(channel.id, activeTvLogoUrl) { mutableStateOf(false) }
                var logoErrored by remember(channel.id, activeTvLogoUrl) { mutableStateOf(false) }
                var logoRetryNonce by remember(channel.id, activeTvLogoUrl) { mutableIntStateOf(0) }
                LaunchedEffect(logoRetryEpoch) {
                    if (logoRetryEpoch > 0L && !logoLoaded) {
                        logoErrored = false
                        logoRetryNonce += 1
                    }
                }
                if (!logoErrored) {
                    AsyncImage(
                        model = remember(channel.id, activeTvLogoUrl, logoRetryNonce) {
                            ImageRequest.Builder(context)
                                .data(activeTvLogoUrl)
                                .addHeader(
                                    "User-Agent",
                                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                                )
                                .size(240, 135)
                                .crossfade(false)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(if (logoRetryNonce > 0) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
                                .setParameter("neli_logo_retry", logoRetryNonce, memoryCacheKey = null)
                                .build()
                        },
                        onSuccess = {
                            logoLoaded = true
                            logoErrored = false
                        },
                        onError = {
                            logoLoaded = false
                            if (fallbackTvLogoUrl.isNotBlank() &&
                                !activeTvLogoUrl.equals(fallbackTvLogoUrl, ignoreCase = true)
                            ) {
                                activeTvLogoUrl = fallbackTvLogoUrl
                            } else {
                                logoErrored = true
                            }
                        },
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(22.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = channel.name,
                        tint = Color(0xFF9BB0DA),
                        modifier = Modifier.size(44.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = channel.name,
                    tint = Color(0xFF9BB0DA),
                    modifier = Modifier.size(44.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD8040712))))
            )

            // Red LIVE pill bottom-left (YouTube TV style)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(NeliLiveRed)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
                Text(
                    text = "LIVE",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp
                )
            }

            // Channel number badge top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC060A17))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "CH $channelNumber",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = channel.name,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val programLine = channel.currentProgram.ifBlank {
            channel.categories.firstOrNull().orEmpty().ifBlank { "Live Broadcast" }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = programLine,
            color = if (isFocused) NeliWarmOrange else Color(0xFF96A5C7),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * YouTube-TV style full-screen More Info + Series Season & Episode Browser overlay.
 * Uses real movie/series/episode metadata from MediaContentRepository & NeliWatchProgressManager.
 */
@Composable
fun TvMediaMoreInfoOverlay(
    media: MediaContent,
    onPlayMedia: (MediaContent) -> Unit,
    onPlaySeriesEpisode: (MediaContent, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val episodeProgressMap by NeliWatchProgressManager.episodeProgressMap.collectAsState()
    val allEpisodes = remember(media.id) {
        MediaContentRepository.getEpisodesForSeries(media.id)
            .filter { ep -> ep.streamUrl.isNotBlank() || ep.playbackSources.any { it.streamUrl.isNotBlank() } }
            .sortedWith(compareBy<com.example.model.EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
    }
    val seasons = remember(allEpisodes) {
        allEpisodes.map { it.seasonNumber.coerceAtLeast(1) }.distinct().sorted()
    }
    var selectedSeason by remember(media.id, seasons) {
        mutableIntStateOf(seasons.firstOrNull() ?: 1)
    }
    val seasonEpisodes = remember(allEpisodes, selectedSeason) {
        allEpisodes.filter { it.seasonNumber.coerceAtLeast(1) == selectedSeason }
    }
    val playFocusRequester = remember { FocusRequester() }

    LaunchedEffect(media.id) {
        runCatching { playFocusRequester.requestFocus() }
    }

    BackHandler(enabled = true) {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NeliBlackBlueDeep)
            .testTag("tv_more_info_overlay")
    ) {
        // Cinematic backdrop behind details (resolved to real widescreen TMDB backdrop)
        val (overlayBackdropUrl, overlayHasBackdrop) = rememberTvBackdropUrl(media)
        NeliCinemaArtworkImage(
            mediaId = media.id,
            primaryUrl = overlayBackdropUrl,
            secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false),
            isBackdrop = true,
            alignment = if (overlayHasBackdrop) Alignment.Center else BiasAlignment(0f, -0.35f),
            widthPx = 1280,
            heightPx = 720,
            contentDescription = "",
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            NeliBlackBlueDeep.copy(alpha = 0.97f),
                            NeliBlackBlueDeep.copy(alpha = 0.88f),
                            NeliBlackBlueDeep.copy(alpha = 0.72f)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 44.dp, vertical = 34.dp),
            horizontalArrangement = Arrangement.spacedBy(38.dp)
        ) {
            // Left Column: Title, Metadata, Synopsis, Play + Season selector
            Column(
                modifier = Modifier
                    .weight(if (allEpisodes.isNotEmpty()) 0.42f else 0.7f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Back Pill
                Row(
                    modifier = Modifier
                        .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.06f, onClick = onDismiss)
                        .clip(RoundedCornerShape(50))
                        .background(NeliBlackBlueElevated.copy(alpha = 0.86f))
                        .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(50))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                        .testTag("tv_more_info_back"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Back",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = media.cleanDisplayTitle,
                    color = Color.White,
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaPieces = remember(media, seasons) {
                    buildList {
                        if (seasons.isNotEmpty()) {
                            add("${seasons.size} ${if (seasons.size == 1) "season" else "seasons"}")
                        }
                        if (media.genre.isNotBlank()) add(media.genre)
                        if (media.releaseYear.isNotBlank()) add(media.releaseYear)
                        if (media.duration.isNotBlank() && media.duration != "0m") add(media.duration)
                        val langs = media.availableLanguages
                            .filter { it.isNotBlank() && !it.equals("Unknown Language", true) }
                            .take(2)
                        if (langs.isNotEmpty()) add(langs.joinToString(" / "))
                    }.joinToString("  •  ")
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (media.rating.isNotBlank() && media.rating != "0.0") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(NeliWarmOrange.copy(alpha = 0.22f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = NeliWarmOrange,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = media.rating,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = metaPieces,
                        color = Color(0xFFC2CEE8),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (media.synopsis.isNotBlank()) {
                    Text(
                        text = media.synopsis,
                        color = Color(0xFFDCE4F7),
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        maxLines = if (allEpisodes.isNotEmpty()) 4 else 7,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Primary Play Button
                Row(
                    modifier = Modifier
                        .focusRequester(playFocusRequester)
                        .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.06f, onClick = { onPlayMedia(media) })
                        .clip(RoundedCornerShape(50))
                        .background(NeliPinkOrangeBrush)
                        .clickable { onPlayMedia(media) }
                        .padding(horizontal = 28.dp, vertical = 13.dp)
                        .testTag("tv_more_info_play"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (allEpisodes.isNotEmpty()) "Play Episode 1" else "Play Now",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                // YouTube-TV style Season Selector Column
                if (seasons.size > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(seasons) { _, seasonNum ->
                            val isSelectedSeason = seasonNum == selectedSeason
                            var seasonFocused by remember { mutableStateOf(false) }
                            val seasonShape = RoundedCornerShape(12.dp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { seasonFocused = it.isFocused || it.hasFocus }
                                    .focusable()
                                    .onKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyUp &&
                                            (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                        ) {
                                            selectedSeason = seasonNum
                                            true
                                        } else false
                                    }
                                    .clip(seasonShape)
                                    .background(
                                        when {
                                            seasonFocused -> Color.White
                                            isSelectedSeason -> NeliBlackBlueElevated
                                            else -> Color.Transparent
                                        }
                                    )
                                    .then(
                                        if (isSelectedSeason && !seasonFocused) {
                                            Modifier.border(1.5.dp, NeliPinkOrangeBrush, seasonShape)
                                        } else Modifier
                                    )
                                    .clickable { selectedSeason = seasonNum }
                                    .padding(horizontal = 18.dp, vertical = 13.dp)
                                    .testTag("tv_more_info_season_$seasonNum")
                            ) {
                                Text(
                                    text = "Season $seasonNum",
                                    color = if (seasonFocused) NeliBlackBlueDeep else Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = if (seasonFocused || isSelectedSeason) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Right Column: Episode List (when Series has episodes)
            if (allEpisodes.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(seasonEpisodes, key = { idx, ep -> ep.id.ifBlank { "ep_${ep.seasonNumber}_${ep.episodeNumber}_$idx" } }) { _, ep ->
                        val globalIndex = allEpisodes.indexOfFirst { it.id == ep.id && it.episodeNumber == ep.episodeNumber && it.seasonNumber == ep.seasonNumber }
                            .coerceAtLeast(0)
                        val epKey = ep.id.ifBlank { "${media.id}_s${ep.seasonNumber}_e${ep.episodeNumber}" }
                        val epProgress = episodeProgressMap[epKey]
                        var epFocused by remember { mutableStateOf(false) }
                        val epShape = RoundedCornerShape(14.dp)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { epFocused = it.isFocused || it.hasFocus }
                                .focusable()
                                .onKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyUp &&
                                        (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                    ) {
                                        onPlaySeriesEpisode(media, globalIndex)
                                        true
                                    } else false
                                }
                                .clip(epShape)
                                .background(
                                    if (epFocused) NeliBlackBlueElevated.copy(alpha = 0.96f)
                                    else NeliBlackBlueSurface.copy(alpha = 0.65f)
                                )
                                .border(
                                    width = if (epFocused) 2.dp else 1.dp,
                                    color = if (epFocused) Color.White else NeliBlackBlueBorder.copy(alpha = 0.55f),
                                    shape = epShape
                                )
                                .clickable { onPlaySeriesEpisode(media, globalIndex) }
                                .padding(12.dp)
                                .testTag("tv_more_info_ep_${ep.seasonNumber}_${ep.episodeNumber}"),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(196.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeliBlackBlueElevated)
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(ep.stillPath.ifBlank { media.backdropUrl.ifBlank { media.posterUrl } })
                                        .crossfade(true)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .build(),
                                    contentDescription = ep.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (ep.runtime > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xDD040712))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "${ep.runtime}m",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (epProgress != null && epProgress.progressPercent > 0) {
                                    LinearProgressIndicator(
                                        progress = { (epProgress.progressPercent / 100f).coerceIn(0.05f, 1f) },
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(4.dp),
                                        color = NeliPink,
                                        trackColor = Color(0x55FFFFFF)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "S${ep.seasonNumber} E${ep.episodeNumber}",
                                        color = NeliWarmOrange,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    if (epProgress?.completed == true) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Watched",
                                            tint = Color(0xFF4ADE80),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Watched",
                                            color = Color(0xFF4ADE80),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    text = ep.name.ifBlank { "Episode ${ep.episodeNumber}" },
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ep.overview.isNotBlank()) {
                                    Text(
                                        text = ep.overview,
                                        color = Color(0xFFA9B7D6),
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
