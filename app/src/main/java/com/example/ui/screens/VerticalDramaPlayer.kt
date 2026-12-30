package com.example.ui.screens

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ads.NeliUnityBannerAd
import androidx.compose.runtime.collectAsState
import com.example.data.MediaContentRepository
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.LivePlayerController
import com.example.player.NetworkQualityMode
import com.example.player.PlayerPlaybackInfo
import com.example.player.PlayerUiState
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

private val shortDramaPrefetchHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(6, 2, TimeUnit.MINUTES))
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}

private val prefetchedShortUrls = java.util.Collections.synchronizedSet(linkedSetOf<String>())

/**
 * Aggressively warms DNS, TLS socket pool, HLS manifest + first segment (or MP4 moov/first keyframe range)
 * for upcoming Short Drama episodes so swiping down starts video playback almost instantaneously.
 */
private fun warmShortDramaStreamAhead(rawUrl: String) {
    val url = rawUrl.trim()
    if (!url.startsWith("http", ignoreCase = true)) return
    if (!prefetchedShortUrls.add(url)) return
    if (prefetchedShortUrls.size > 48) {
        prefetchedShortUrls.clear()
        prefetchedShortUrls.add(url)
    }
    com.example.player.NeliLocalStreamEngine.prefetchStreamDnsAsync(url)
    runCatching {
        val isHls = url.contains(".m3u8", ignoreCase = true)
        val reqBuilder = Request.Builder().url(url)
        if (!isHls) {
            // Pull first 192KB (moov atom + initial keyframe) to warm CDN edge & HTTP/2 socket
            reqBuilder.header("Range", "bytes=0-196607")
        }
        shortDramaPrefetchHttpClient.newCall(reqBuilder.get().build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use
            if (isHls) {
                val manifestText = resp.body?.string().orEmpty()
                val firstEntry = manifestText
                    .lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                if (!firstEntry.isNullOrBlank()) {
                    val resolvedChild = runCatching {
                        java.net.URI(url).resolve(firstEntry).toString()
                    }.getOrNull()
                    if (!resolvedChild.isNullOrBlank() && resolvedChild.startsWith("http", ignoreCase = true)) {
                        val childReq = Request.Builder()
                            .url(resolvedChild)
                            .header("Range", "bytes=0-196607")
                            .get()
                            .build()
                        shortDramaPrefetchHttpClient.newCall(childReq).execute().use { childResp ->
                            childResp.body?.bytes()
                        }
                    }
                }
            } else {
                resp.body?.bytes()
            }
        }
    }
}

/**
 * Session-scoped Short TV ad quota tracker:
 * - 1st Short episode is always FREE.
 * - Watching 1 rewarded ad unlocks the current episode PLUS the next 4 new episodes (5 episodes total free).
 * - Returning to ANY previously watched/unlocked or earlier episode is ALWAYS FREE and never consumes credits.
 */
private object NeliShortTvAdQuotaTracker {
    private val lock = Any()
    private val unlockedEpisodeIds = linkedSetOf<String>()
    private var remainingFreeNewEpisodes: Int = 0
    private var hasUsedFirstFreeEpisode: Boolean = false

    fun markFirstEpisodeFreeIfNeeded(episodeId: String) {
        val clean = episodeId.trim()
        if (clean.isBlank()) return
        synchronized(lock) {
            if (!hasUsedFirstFreeEpisode) {
                hasUsedFirstFreeEpisode = true
                unlockedEpisodeIds.add(clean)
            }
        }
    }

    fun markUnlockedWithoutConsuming(episodeId: String) {
        val clean = episodeId.trim()
        if (clean.isBlank()) return
        synchronized(lock) {
            unlockedEpisodeIds.add(clean)
        }
    }

    /**
     * Checks if [episodeId] can play without showing an ad.
     * - Already watched/unlocked -> true (never consumes credits).
     * - Earlier/previous episode (`isPreviousOrEarlier == true`) -> unlocks & returns true (never consumes credits).
     * - New episode while `remainingFreeNewEpisodes > 0` -> consumes 1 credit, marks unlocked & returns true.
     * - Otherwise -> returns false (show 1 rewarded ad to unlock next 5 episodes).
     */
    fun tryConsumeOrVerifyUnlocked(episodeId: String, isPreviousOrEarlier: Boolean): Boolean {
        val clean = episodeId.trim()
        if (clean.isBlank()) return true
        synchronized(lock) {
            if (clean in unlockedEpisodeIds) return true
            if (isPreviousOrEarlier) {
                unlockedEpisodeIds.add(clean)
                return true
            }
            if (!hasUsedFirstFreeEpisode) {
                hasUsedFirstFreeEpisode = true
                unlockedEpisodeIds.add(clean)
                return true
            }
            if (remainingFreeNewEpisodes > 0) {
                remainingFreeNewEpisodes -= 1
                unlockedEpisodeIds.add(clean)
                return true
            }
            return false
        }
    }

    /**
     * Grants 5 total ad-free episodes: unlocks [currentEpisodeId] immediately (1 of 5)
     * plus 4 additional free credits for the next 4 new episodes.
     */
    fun grantFiveEpisodeUnlockBundle(currentEpisodeId: String) {
        val clean = currentEpisodeId.trim()
        synchronized(lock) {
            hasUsedFirstFreeEpisode = true
            if (clean.isNotBlank()) {
                unlockedEpisodeIds.add(clean)
            }
            remainingFreeNewEpisodes = 4
        }
    }
}

sealed interface VerticalDramaSlot {
    data class EpisodeSlot(
        val episode: EpisodeItem,
        val indexInSeason: Int,
        val totalInSeason: Int,
        val displaySeriesTitle: String = ""
    ) : VerticalDramaSlot

    data class NextSeasonTransitionSlot(
        val finishedSeason: Int,
        val nextSeason: Int,
        val seriesTitle: String,
        val firstNextEpisode: EpisodeItem
    ) : VerticalDramaSlot

    data class SeriesEndedSlot(
        val seriesTitle: String,
        val finalSeason: Int
    ) : VerticalDramaSlot
}

/**
 * Pure slot builder for 9:16 Vertical Drama / AI Series playback:
 * - Lists every episode in [activeSeason].
 * - If a next season exists, appends a [VerticalDramaSlot.NextSeasonTransitionSlot]
 *   ("Season N of <Title>" on top + "Scroll to start Season N+1" at bottom).
 * - If [activeSeason] is the last season, appends a terminal [VerticalDramaSlot.SeriesEndedSlot]
 *   ("Ended") and prevents any further scrolling/looping past the end.
 */
internal fun buildVerticalDramaSlots(
    seriesTitle: String,
    allEpisodes: List<EpisodeItem>,
    activeSeason: Int
): List<VerticalDramaSlot> {
    if (allEpisodes.isEmpty()) return emptyList()
    val sortedAll = allEpisodes.sortedWith(compareBy<EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
    val seasons = sortedAll.map { it.seasonNumber }.distinct().sorted()
    val resolvedSeason = if (activeSeason in seasons) activeSeason else seasons.first()
    val seasonEps = sortedAll.filter { it.seasonNumber == resolvedSeason }

    val result = mutableListOf<VerticalDramaSlot>()
    seasonEps.forEachIndexed { idx, ep ->
        result.add(VerticalDramaSlot.EpisodeSlot(ep, idx, seasonEps.size))
    }

    val nextSeason = seasons.firstOrNull { it > resolvedSeason }
    if (nextSeason != null) {
        val nextFirstEp = sortedAll.first { it.seasonNumber == nextSeason }
        result.add(
            VerticalDramaSlot.NextSeasonTransitionSlot(
                finishedSeason = resolvedSeason,
                nextSeason = nextSeason,
                seriesTitle = seriesTitle,
                firstNextEpisode = nextFirstEp
            )
        )
    } else {
        result.add(
            VerticalDramaSlot.SeriesEndedSlot(
                seriesTitle = seriesTitle,
                finalSeason = resolvedSeason
            )
        )
    }
    return result
}

/**
 * 9:16 Vertical Drama / AI Series Player:
 * - Mobile: Fullscreen TikTok / YouTube Shorts vertical swipe experience with Play/Pause, Save/Watch Later,
 *   Download Whole Series, Quality, Sound, Auto-Next, Timeline, and Season/Ended cards.
 * - Android TV (16:9 screen): Plays the 9:16 portrait video centered inside a sleek 16:9 cinema theater frame
 *   with D-Pad Up/Down remote episode scrolling and Center/OK Play/Pause.
 */
enum class VerticalPlayerLayoutMode {
    MOBILE_FULLSCREEN,
    TABLET_PORTRAIT_STAGE,
    TABLET_LANDSCAPE_THEATER,
    TV_THEATER
}

/**
 * Resolves the optimal 9:16 Short Drama layout mode based on real container constraints:
 * - Smart TV -> 16:9 TV remote theater
 * - Landscape Tablet / Foldable (`width >= 600dp && width >= height`) -> Centered 9:16 tablet theater with side panels
 * - Portrait Tablet / Foldable (`width >= 600dp && height > width`) -> Centered 9:16 stage on dark cinema canvas (never stretched)
 * - Mobile Phone (`width < 600dp`) -> Full-bleed TikTok / YouTube Shorts vertical experience
 */
fun resolveVerticalPlayerLayoutMode(
    isTvDevice: Boolean,
    widthDp: Int,
    heightDp: Int
): VerticalPlayerLayoutMode {
    if (isTvDevice) return VerticalPlayerLayoutMode.TV_THEATER
    return when {
        widthDp >= 600 && widthDp >= heightDp -> VerticalPlayerLayoutMode.TABLET_LANDSCAPE_THEATER
        widthDp >= 600 -> VerticalPlayerLayoutMode.TABLET_PORTRAIT_STAGE
        else -> VerticalPlayerLayoutMode.MOBILE_FULLSCREEN
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VerticalDramaPlayerOverlay(
    seriesMedia: MediaContent?,
    seriesTitle: String,
    allEpisodes: List<EpisodeItem>,
    activeChannel: LiveChannel,
    playerController: LivePlayerController,
    uiState: PlayerUiState,
    playbackInfo: PlayerPlaybackInfo,
    isTvDevice: Boolean,
    isSavedToWatchLater: Boolean,
    downloadedIds: Set<String> = emptySet(),
    onToggleWatchLater: () -> Unit,
    onDownloadWholeSeries: () -> Unit,
    onDownloadSelectedEpisodes: (List<EpisodeItem>) -> Unit = { _ -> onDownloadWholeSeries() },
    onOpenEpisodesDrawer: () -> Unit,
    onEnterPipMode: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val cleanEpId = remember(activeChannel.id, activeChannel.episodeId) {
        activeChannel.episodeId.ifBlank { activeChannel.id.removePrefix("ep_") }
    }
    val initialMatchedEp = remember(allEpisodes, cleanEpId) {
        allEpisodes.find { it.id == cleanEpId } ?: allEpisodes.firstOrNull()
    }

    var activeSeason by remember(seriesMedia?.id, initialMatchedEp?.seasonNumber) {
        mutableIntStateOf(initialMatchedEp?.seasonNumber ?: 1)
    }

    val fullCatalog by MediaContentRepository.mediaCatalog.collectAsState()

    // Collect other playable Short TV items from the catalog so scrolling down past a 1-episode
    // or final-episode short glides straight into the next Short TV content (zero blank "Ended" dead-end!).
    val nextShortTvContinuationSlots = remember(fullCatalog, seriesMedia?.id, activeChannel.streamUrl) {
        val currentId = seriesMedia?.id.orEmpty()
        val currentUrl = activeChannel.streamUrl
        val otherShorts = fullCatalog.filter { m ->
            m.published &&
                m.id != currentId &&
                m.streamUrl != currentUrl &&
                m.streamUrl.startsWith("http", ignoreCase = true) &&
                (m.isVerticalShortDrama ||
                    m.genre.contains("short", true) ||
                    m.categoryId.contains("short", true) ||
                    m.contentTypeTag.contains("short", true))
        }.distinctBy { it.id }.take(24)

        otherShorts.mapIndexed { idx, media ->
            val ep = EpisodeItem(
                id = "short_feed_${media.id}",
                seriesId = media.id,
                seasonNumber = 1,
                episodeNumber = 1,
                name = media.title,
                overview = media.synopsis,
                streamUrl = media.streamUrl,
                stillPath = media.posterUrl.ifBlank { media.backdropUrl }
            )
            VerticalDramaSlot.EpisodeSlot(
                episode = ep,
                indexInSeason = idx,
                totalInSeason = otherShorts.size,
                displaySeriesTitle = media.title
            )
        }
    }

    // Build continuous vertical slots: all episodes of current Short TV followed seamlessly by other Short TV items
    val slots = remember(seriesTitle, allEpisodes, activeSeason, nextShortTvContinuationSlots) {
        val baseSlots = if (allEpisodes.isNotEmpty()) {
            buildVerticalDramaSlots(seriesTitle, allEpisodes, activeSeason)
        } else {
            val synthetic = EpisodeItem(
                id = activeChannel.id,
                seriesId = activeChannel.seriesId.ifBlank { activeChannel.id },
                seasonNumber = 1,
                episodeNumber = 1,
                name = activeChannel.name,
                overview = activeChannel.description,
                streamUrl = activeChannel.streamUrl,
                stillPath = activeChannel.thumbnailUrl
            )
            listOf(
                VerticalDramaSlot.EpisodeSlot(synthetic, 0, 1, displaySeriesTitle = seriesTitle),
                VerticalDramaSlot.SeriesEndedSlot(seriesTitle, 1)
            )
        }
        val endsWithSeriesEnded = baseSlots.lastOrNull() is VerticalDramaSlot.SeriesEndedSlot
        if (endsWithSeriesEnded && nextShortTvContinuationSlots.isNotEmpty()) {
            // Replace the blank "Ended" dead-end page with continuous Short TV discovery feed
            baseSlots.dropLast(1) + nextShortTvContinuationSlots
        } else {
            baseSlots
        }
    }

    val initialPageIndex = remember(slots, cleanEpId) {
        slots.indexOfFirst { it is VerticalDramaSlot.EpisodeSlot && it.episode.id == cleanEpId }
            .takeIf { it >= 0 } ?: 0
    }

    val pagerState = rememberPagerState(
        initialPage = initialPageIndex,
        pageCount = { slots.size.coerceAtLeast(1) }
    )

    var autoNextEnabled by remember { mutableStateOf(true) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSoundSheet by remember { mutableStateOf(false) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var feedbackToast by remember { mutableStateOf<String?>(null) }
    var showPlayPausePulse by remember { mutableStateOf(false) }
    var showSideControls by remember { mutableStateOf(true) }
    var sideControlsTouchTick by remember { mutableIntStateOf(0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    // Auto-hide side controller after 5 seconds of uninterrupted playback until user taps screen
    LaunchedEffect(
        showSideControls,
        sideControlsTouchTick,
        pagerState.currentPage,
        playbackInfo.isPlaying,
        showQualitySheet,
        showSoundSheet,
        showDownloadSheet,
        isScrubbing
    ) {
        if (showSideControls &&
            playbackInfo.isPlaying &&
            !showQualitySheet &&
            !showSoundSheet &&
            !showDownloadSheet &&
            !isScrubbing
        ) {
            delay(5_000L)
            showSideControls = false
        }
    }

    // Briefly show side controls on page switch so user sees episode info, then auto-hide after 5s
    LaunchedEffect(pagerState.currentPage) {
        showSideControls = true
        sideControlsTouchTick++
    }

    // Short TV Ad Quota: 1st ep FREE -> watch 1 ad -> next 5 new episodes FREE -> previous/watched always FREE
    // (0 ads for Free-forever emails, Admin, VIP, and Android TV).
    var highestWatchedPageIndex by remember(seriesMedia?.id) { mutableIntStateOf(initialPageIndex) }
    LaunchedEffect(initialMatchedEp?.id, cleanEpId) {
        val firstId = initialMatchedEp?.id?.takeIf { it.isNotBlank() } ?: cleanEpId
        if (firstId.isNotBlank()) {
            NeliShortTvAdQuotaTracker.markFirstEpisodeFreeIfNeeded(firstId)
        }
    }
    var pendingAdGateEpisode by remember { mutableStateOf<EpisodeItem?>(null) }
    var isLaunchingShortRewardAd by remember { mutableStateOf(false) }

    LaunchedEffect(feedbackToast) {
        if (feedbackToast != null) {
            delay(2_400L)
            feedbackToast = null
        }
    }

    LaunchedEffect(showPlayPausePulse) {
        if (showPlayPausePulse) {
            delay(650L)
            showPlayPausePulse = false
        }
    }

    // Keep vertical pager synced if episode auto-advanced or Next was tapped while in 9:16 PiP mode
    LaunchedEffect(cleanEpId, slots) {
        val targetIndex = slots.indexOfFirst { it is VerticalDramaSlot.EpisodeSlot && it.episode.id == cleanEpId }
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage) {
            NeliShortTvAdQuotaTracker.markUnlockedWithoutConsuming(cleanEpId)
            pagerState.scrollToPage(targetIndex)
        }
    }

    // Sync active episode when user swipes vertically or navigates with TV D-Pad + Pre-Warm next 2 episodes (Pre-Update #7)
    LaunchedEffect(pagerState.currentPage, slots) {
        when (val slot = slots.getOrNull(pagerState.currentPage)) {
            is VerticalDramaSlot.EpisodeSlot -> {
                val targetId = slot.episode.id
                val isPreviousOrEarlier = pagerState.currentPage < highestWatchedPageIndex
                val adsRequiredForUser = !isTvDevice && com.example.ads.NeliAdManager.isAdsAllowed(context)
                val canPlayWithoutAd = if (!adsRequiredForUser) {
                    NeliShortTvAdQuotaTracker.markUnlockedWithoutConsuming(targetId)
                    true
                } else {
                    NeliShortTvAdQuotaTracker.tryConsumeOrVerifyUnlocked(
                        episodeId = targetId,
                        isPreviousOrEarlier = isPreviousOrEarlier
                    )
                }
                if (!canPlayWithoutAd) {
                    if (playbackInfo.isPlaying) {
                        playerController.togglePlayPause()
                    }
                    com.example.ads.NeliAdManager.preloadRewardedVideoAd(context.applicationContext)
                    pendingAdGateEpisode = slot.episode
                } else {
                    if (pagerState.currentPage > highestWatchedPageIndex) {
                        highestWatchedPageIndex = pagerState.currentPage
                    }
                    pendingAdGateEpisode = null
                    val slotTitle = slot.displaySeriesTitle.ifBlank { seriesTitle }
                    val isDifferentSlot = activeChannel.episodeId != targetId &&
                        activeChannel.id != "ep_$targetId" &&
                        activeChannel.id != targetId
                    val isDifferentStream = slot.episode.streamUrl.isNotBlank() &&
                        activeChannel.streamUrl != slot.episode.streamUrl
                    if (isDifferentSlot || isDifferentStream) {
                        val baseCh = slot.episode.toPlayableChannel(slotTitle)
                        val verticalCats = (baseCh.categories + listOf("Short Drama", "9:16")).distinct()
                        playerController.switchChannel(baseCh.copy(categories = verticalCats))
                    } else if (!playbackInfo.isPlaying) {
                        playerController.initializePlayer().playWhenReady = true
                    }
                }
                // Aggressively pre-warm DNS, TLS socket pool, HLS manifest & first segment (or MP4 moov range)
                // for the next 2 Short Drama episodes in parallel on IO threads for near-instant swipe playback
                val upcomingUrls = listOf(1, 2)
                    .mapNotNull { offset -> (slots.getOrNull(pagerState.currentPage + offset) as? VerticalDramaSlot.EpisodeSlot)?.episode?.streamUrl }
                    .filter { it.startsWith("http", ignoreCase = true) }
                if (upcomingUrls.isNotEmpty()) {
                    upcomingUrls.forEach { url ->
                        launch(Dispatchers.IO) {
                            warmShortDramaStreamAhead(url)
                        }
                    }
                }
            }
            is VerticalDramaSlot.NextSeasonTransitionSlot,
            is VerticalDramaSlot.SeriesEndedSlot -> {
                pendingAdGateEpisode = null
                // Pause video cleanly on season boundary / ended card
                if (playbackInfo.isPlaying) {
                    playerController.togglePlayPause()
                }
            }
            null -> Unit
        }
    }

    // Wire Auto-Next cleanly on natural episode end (NEVER loops past final Ended slot!)
    LaunchedEffect(autoNextEnabled, pagerState.currentPage, slots) {
        playerController.onEpisodeEndedAutoNext = null
        playerController.onVodPlaybackCompletedNaturally = {
            if (autoNextEnabled) {
                val nextIndex = pagerState.currentPage + 1
                if (nextIndex < slots.size) {
                    scope.launch { pagerState.animateScrollToPage(nextIndex) }
                }
            }
        }
    }

    val startNextSeason: (VerticalDramaSlot.NextSeasonTransitionSlot) -> Unit = { transition ->
        activeSeason = transition.nextSeason
        val baseCh = transition.firstNextEpisode.toPlayableChannel(seriesTitle)
        playerController.switchChannel(
            baseCh.copy(categories = (baseCh.categories + listOf("Short Drama", "9:16")).distinct())
        )
        scope.launch { pagerState.scrollToPage(0) }
        feedbackToast = "Starting Season ${transition.nextSeason} • Episode 1"
    }

    val replayCurrentSeason: () -> Unit = {
        val firstEp = slots.filterIsInstance<VerticalDramaSlot.EpisodeSlot>().firstOrNull()
        if (firstEp != null) {
            val baseCh = firstEp.episode.toPlayableChannel(seriesTitle)
            playerController.switchChannel(
                baseCh.copy(categories = (baseCh.categories + listOf("Short Drama", "9:16")).distinct())
            )
            scope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    val activeSlot = slots.getOrNull(pagerState.currentPage)
    val currentEpisodeSlot = activeSlot as? VerticalDramaSlot.EpisodeSlot
    val activeShortDisplayTitle = currentEpisodeSlot?.displaySeriesTitle?.ifBlank { seriesTitle } ?: seriesTitle

    val keyHandlerModifier = Modifier.onPreviewKeyEvent { keyEvent ->
        if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
        when (keyEvent.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                val cur = slots.getOrNull(pagerState.currentPage)
                if (cur is VerticalDramaSlot.NextSeasonTransitionSlot) {
                    startNextSeason(cur)
                    true
                } else if (pagerState.currentPage < slots.lastIndex) {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    true
                } else {
                    false
                }
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                if (pagerState.currentPage > 0) {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    true
                } else {
                    false
                }
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (activeSlot is VerticalDramaSlot.EpisodeSlot) {
                    playerController.togglePlayPause()
                    showPlayPausePulse = true
                    true
                } else if (activeSlot is VerticalDramaSlot.NextSeasonTransitionSlot) {
                    startNextSeason(activeSlot)
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(keyHandlerModifier)
            .testTag("vertical_drama_player_root")
    ) {
        val layoutMode = resolveVerticalPlayerLayoutMode(
            isTvDevice = isTvDevice,
            widthDp = maxWidth.value.toInt(),
            heightDp = maxHeight.value.toInt()
        )
        val useWidescreenTheater = layoutMode == VerticalPlayerLayoutMode.TV_THEATER ||
            layoutMode == VerticalPlayerLayoutMode.TABLET_LANDSCAPE_THEATER

        if (useWidescreenTheater) {
            val isTabletTheater = layoutMode == VerticalPlayerLayoutMode.TABLET_LANDSCAPE_THEATER
            // SMART TV & LANDSCAPE TABLET 16:9 THEATRE MODE: Plays crisp 9:16 video centered inside the widescreen canvas!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(if (isTabletTheater) "vertical_player_tablet_theater" else "vertical_player_tv_theater")
            ) {
                val backdropUrl = seriesMedia?.backdropUrl?.ifBlank { seriesMedia.posterUrl }
                    ?: activeChannel.thumbnailUrl
                if (backdropUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(backdropUrl).crossfade(true).build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.22f)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xEE05060A), Color(0x8805060A), Color(0xEE05060A))
                            )
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (isTabletTheater) 20.dp else 28.dp,
                            vertical = if (isTabletTheater) 16.dp else 18.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTabletTheater) 18.dp else 24.dp)
                ) {
                    // Left Info Panel (TV / Landscape Tablet)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .tvGeminiFocusable(shape = CircleShape, onClick = onBack)
                                        .testTag("vertical_player_back_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                                }
                                Text(
                                    text = if (isTabletTheater) "TABLET SHORTS THEATER" else "9:16 VERTICAL CINEMA",
                                    color = NeliMagenta,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                            }
                            Text(
                                text = activeShortDisplayTitle,
                                color = Color.White,
                                fontSize = if (isTabletTheater) 21.sp else 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (currentEpisodeSlot != null) {
                                Text(
                                    text = "Season ${currentEpisodeSlot.episode.seasonNumber} • Episode ${currentEpisodeSlot.episode.episodeNumber} of ${currentEpisodeSlot.totalInSeason}",
                                    color = NeliGenreCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            val synopsis = seriesMedia?.synopsis.orEmpty()
                            if (synopsis.isNotBlank()) {
                                Text(
                                    text = synopsis,
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Controls Guide (Remote on TV, Swipe/Tap on Tablet)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isTabletTheater) "Tablet Shorts Controls" else "TV Remote Controls",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isTabletTheater) {
                                    "Swipe Up / Down for Episodes  •  Tap Video to Play/Pause"
                                } else {
                                    "▲ / ▼ Scroll Episodes  •  OK Play/Pause"
                                },
                                color = Color(0xFF94A3B8),
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    // Center 9:16 Vertical Stage inside 16:9 TV Screen
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black)
                            .border(1.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    ) {
                        VerticalDramaPagerSurface(
                            slots = slots,
                            pagerState = pagerState,
                            playerController = playerController,
                            uiState = uiState,
                            playbackInfo = playbackInfo,
                            showPlayPausePulse = showPlayPausePulse,
                            onTapTogglePlay = {
                                playerController.togglePlayPause()
                                showPlayPausePulse = true
                            },
                            onStartNextSeason = startNextSeason,
                            onReplaySeason = replayCurrentSeason,
                            onBack = onBack
                        )

                        if (currentEpisodeSlot != null) {
                            VerticalTimelineBar(
                                playbackInfo = playbackInfo,
                                isScrubbing = isScrubbing,
                                scrubFraction = scrubFraction,
                                onScrubChange = { frac, dur ->
                                    isScrubbing = true
                                    scrubFraction = frac
                                    playerController.seekTo((frac * dur).toLong())
                                },
                                onScrubFinish = { dur ->
                                    playerController.seekTo((scrubFraction * dur).toLong())
                                    isScrubbing = false
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Right TV Remote Action Panel
                    Column(
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvVerticalActionRow(
                                icon = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                label = if (playbackInfo.isPlaying) "Pause" else "Play",
                                active = playbackInfo.isPlaying,
                                tag = "tv_vertical_play_pause",
                                onClick = {
                                    playerController.togglePlayPause()
                                    showPlayPausePulse = true
                                }
                            )
                            TvVerticalActionRow(
                                icon = if (isSavedToWatchLater) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                label = if (isSavedToWatchLater) "Saved to Watch Later" else "Save / Watch Later",
                                active = isSavedToWatchLater,
                                tag = "vertical_save_watch_later_btn",
                                onClick = {
                                    onToggleWatchLater()
                                    feedbackToast = if (isSavedToWatchLater) "Removed from Watch Later" else "Saved to Watch Later"
                                }
                            )
                            TvVerticalActionRow(
                                icon = Icons.Default.Download,
                                label = "Download Episodes",
                                active = showDownloadSheet,
                                tag = "vertical_download_series_btn",
                                onClick = {
                                    showQualitySheet = false
                                    showSoundSheet = false
                                    showDownloadSheet = true
                                }
                            )
                            TvVerticalActionRow(
                                icon = Icons.Default.Autorenew,
                                label = if (autoNextEnabled) "Auto-Next: ON" else "Auto-Next: OFF",
                                active = autoNextEnabled,
                                tag = "vertical_autonext_btn",
                                onClick = { autoNextEnabled = !autoNextEnabled }
                            )
                            TvVerticalActionRow(
                                icon = Icons.Default.HighQuality,
                                label = "Quality (${playbackInfo.activeVideoResolutionLabel})",
                                active = showQualitySheet,
                                tag = "vertical_quality_btn",
                                onClick = {
                                    showSoundSheet = false
                                    showQualitySheet = !showQualitySheet
                                }
                            )
                            TvVerticalActionRow(
                                icon = if (playbackInfo.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                                label = if (playbackInfo.isMuted) "Sound: Muted" else "Sound (${(playbackInfo.volume * 100).toInt()}%)",
                                active = showSoundSheet,
                                tag = "vertical_sound_btn",
                                onClick = {
                                    showQualitySheet = false
                                    showSoundSheet = !showSoundSheet
                                }
                            )
                            if (allEpisodes.size > 1) {
                                TvVerticalActionRow(
                                    icon = Icons.Default.VideoLibrary,
                                    label = "All Episodes (${allEpisodes.size})",
                                    active = false,
                                    tag = "vertical_episodes_btn",
                                    onClick = onOpenEpisodesDrawer
                                )
                            }
                            if (isTabletTheater) {
                                TvVerticalActionRow(
                                    icon = Icons.Default.Share,
                                    label = "Share Link",
                                    active = false,
                                    tag = "vertical_tablet_share_btn",
                                    onClick = {
                                        val ep = currentEpisodeSlot?.episode
                                        if (seriesMedia != null) {
                                            com.example.data.NeliDeepLinkManager.shareMediaContent(
                                                context = context,
                                                media = seriesMedia,
                                                episodeNumber = ep?.episodeNumber,
                                                seasonNumber = ep?.seasonNumber
                                            )
                                        } else {
                                            com.example.data.NeliDeepLinkManager.shareLiveChannel(
                                                context = context,
                                                channel = activeChannel
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // MOBILE FULLSCREEN OR PORTRAIT TABLET CENTERED 9:16 STAGE (+ Docked Bottom Banner per Ad Rule G, zero video overlap)
            val isPortraitTabletStage = layoutMode == VerticalPlayerLayoutMode.TABLET_PORTRAIT_STAGE
            val topCutout = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF05060A)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag(if (isPortraitTabletStage) "vertical_player_tablet_portrait_stage" else "vertical_player_mobile_stage"),
                    contentAlignment = Alignment.Center
                ) {
                if (isPortraitTabletStage) {
                    val backdropUrl = seriesMedia?.backdropUrl?.ifBlank { seriesMedia.posterUrl }
                        ?: activeChannel.thumbnailUrl
                    if (backdropUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(backdropUrl).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(0.18f)
                        )
                    }
                }

                Box(
                    modifier = if (isPortraitTabletStage) {
                        Modifier
                            .fillMaxHeight()
                            .padding(vertical = 14.dp)
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(22.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                            .background(Color.Black)
                    } else {
                        Modifier.fillMaxSize()
                    }
                ) {
                    VerticalDramaPagerSurface(
                        slots = slots,
                        pagerState = pagerState,
                        playerController = playerController,
                        uiState = uiState,
                        playbackInfo = playbackInfo,
                        showPlayPausePulse = showPlayPausePulse,
                        onTapTogglePlay = {
                            if (!showSideControls) {
                                // First tap reveals the auto-hidden side controls without interrupting video
                                showSideControls = true
                                sideControlsTouchTick++
                            } else {
                                playerController.togglePlayPause()
                                showPlayPausePulse = true
                                sideControlsTouchTick++
                            }
                        },
                        onStartNextSeason = startNextSeason,
                        onReplaySeason = replayCurrentSeason,
                        onBack = onBack
                    )

                // Top Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent)))
                        .padding(top = maxOf(topCutout, 14.dp), start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .testTag("vertical_player_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeShortDisplayTitle,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (currentEpisodeSlot != null) {
                                Text(
                                    text = "S${currentEpisodeSlot.episode.seasonNumber} • EP ${currentEpisodeSlot.episode.episodeNumber}/${currentEpisodeSlot.totalInSeason}",
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // 9:16 Vertical PiP Button (also enters automatically when leaving app)
                        if (!isTvDevice) {
                            IconButton(
                                onClick = onEnterPipMode,
                                modifier = Modifier.testTag("vertical_pip_btn")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x73000000))
                                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PictureInPictureAlt,
                                        contentDescription = "Picture in Picture",
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        // Auto-Next Pill
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (autoNextEnabled) NeliMagenta.copy(alpha = 0.85f) else Color(0x73000000))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                                .clickable {
                                    autoNextEnabled = !autoNextEnabled
                                    feedbackToast = if (autoNextEnabled) "Auto-Next enabled" else "Auto-Next paused"
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("vertical_autonext_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Autorenew, contentDescription = "Auto Next", tint = Color.White, modifier = Modifier.size(14.dp))
                            Text(
                                text = if (autoNextEnabled) "Auto" else "Manual",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Right-Side TikTok / Shorts Floating Action Rail (auto-hides after 5s until user taps)
                if (currentEpisodeSlot != null) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSideControls,
                        enter = fadeIn() + slideInHorizontally(initialOffsetX = { it / 2 }),
                        exit = fadeOut() + slideOutHorizontally(targetOffsetX = { it / 2 }),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 108.dp)
                            .testTag("vertical_side_controller_rail")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            ShortsRailAction(
                                icon = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                label = if (playbackInfo.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                tag = "vertical_play_pause_btn",
                                onClick = {
                                    sideControlsTouchTick++
                                    playerController.togglePlayPause()
                                    showPlayPausePulse = true
                                }
                            )
                            ShortsRailAction(
                                icon = if (isSavedToWatchLater) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                label = if (isSavedToWatchLater) "Saved" else "Save",
                                tint = if (isSavedToWatchLater) NeliMagenta else Color.White,
                                tag = "vertical_save_watch_later_btn",
                                onClick = {
                                    sideControlsTouchTick++
                                    onToggleWatchLater()
                                    feedbackToast = if (isSavedToWatchLater) "Removed from Watch Later" else "Saved to Watch Later"
                                }
                            )
                            ShortsRailAction(
                                icon = Icons.Default.Download,
                                label = "Download",
                                tint = if (showDownloadSheet) NeliMagenta else Color.White,
                                tag = "vertical_download_series_btn",
                                onClick = {
                                    sideControlsTouchTick++
                                    showQualitySheet = false
                                    showSoundSheet = false
                                    showDownloadSheet = true
                                }
                            )
                            if (allEpisodes.size > 1) {
                                ShortsRailAction(
                                    icon = Icons.Default.VideoLibrary,
                                    label = "Episodes",
                                    tint = Color.White,
                                    tag = "vertical_episodes_btn",
                                    onClick = {
                                        sideControlsTouchTick++
                                        onOpenEpisodesDrawer()
                                    }
                                )
                            }
                            ShortsRailAction(
                                icon = Icons.Default.HighQuality,
                                label = "Quality",
                                tint = if (showQualitySheet) NeliMagenta else Color.White,
                                tag = "vertical_quality_btn",
                                onClick = {
                                    sideControlsTouchTick++
                                    showSoundSheet = false
                                    showQualitySheet = !showQualitySheet
                                }
                            )
                            ShortsRailAction(
                                icon = if (playbackInfo.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                                label = "Sound",
                                tint = if (playbackInfo.isMuted || showSoundSheet) NeliMagenta else Color.White,
                                tag = "vertical_sound_btn",
                                onClick = {
                                    sideControlsTouchTick++
                                    showQualitySheet = false
                                    showSoundSheet = !showSoundSheet
                                }
                            )
                            ShortsRailAction(
                                icon = Icons.Default.Share,
                                label = "Share",
                                tint = Color.White,
                                tag = "vertical_share_btn",
                                onClick = {
                                    sideControlsTouchTick++
                                    val ep = currentEpisodeSlot.episode
                                    if (seriesMedia != null) {
                                        com.example.data.NeliDeepLinkManager.shareMediaContent(
                                            context = context,
                                            media = seriesMedia,
                                            episodeNumber = ep.episodeNumber,
                                            seasonNumber = ep.seasonNumber
                                        )
                                    } else {
                                        com.example.data.NeliDeepLinkManager.shareLiveChannel(
                                            context = context,
                                            channel = activeChannel
                                        )
                                    }
                                }
                            )
                        }
                    }

                    // Bottom Metadata & Interactive Timeline
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000))))
                            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = currentEpisodeSlot.episode.name.ifBlank { "Episode ${currentEpisodeSlot.episode.episodeNumber}" },
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 68.dp)
                        )
                        Text(
                            text = "Swipe up for next episode • ${playbackInfo.activeVideoResolutionLabel}",
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                        VerticalTimelineBar(
                            playbackInfo = playbackInfo,
                            isScrubbing = isScrubbing,
                            scrubFraction = scrubFraction,
                            onScrubChange = { frac, dur ->
                                isScrubbing = true
                                scrubFraction = frac
                                playerController.seekTo((frac * dur).toLong())
                            },
                            onScrubFinish = { dur ->
                                playerController.seekTo((scrubFraction * dur).toLong())
                                isScrubbing = false
                            }
                        )
                    }
                }
                }
                }

                // Docked Bottom Unity Banner Ad directly below the 9:16 video SurfaceView (0 ads on TV, zero video overlap)
                if (!isTvDevice) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF05060A))
                            .navigationBarsPadding()
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        NeliUnityBannerAd(
                            adTag = "shorts_player_bottom_docked",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Short TV Next-Episode Rewarded Ad Gate ("Watch an ad to continue watching")
        val gatedEpisode = pendingAdGateEpisode
        if (gatedEpisode != null && !isTvDevice && com.example.ads.NeliAdManager.isAdsAllowed(context)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD805060C))
                    .padding(24.dp)
                    .testTag("short_tv_next_episode_ad_gate"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 380.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF131522))
                        .border(1.dp, NeliMagenta.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(NeliMagenta.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = NeliMagenta,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = "Watch 1 Ad • Unlock 5 Free Episodes",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Watch one short ad to unlock Episode ${gatedEpisode.episodeNumber} and the next 4 episodes completely ad-free. Previous & watched episodes are always free.",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        enabled = !isLaunchingShortRewardAd,
                        onClick = {
                            isLaunchingShortRewardAd = true
                            val hostAct = com.example.data.AuthenticationRepository.findActivity(context)
                            com.example.ads.NeliAdManager.showContinueWatchingRewardedAd(
                                activity = hostAct,
                                onContinueGranted = {
                                    isLaunchingShortRewardAd = false
                                    NeliShortTvAdQuotaTracker.grantFiveEpisodeUnlockBundle(gatedEpisode.id)
                                    if (pagerState.currentPage > highestWatchedPageIndex) {
                                        highestWatchedPageIndex = pagerState.currentPage
                                    }
                                    pendingAdGateEpisode = null
                                    feedbackToast = "Unlocked! Next 5 episodes are ad-free."
                                    val baseCh = gatedEpisode.toPlayableChannel(seriesTitle)
                                    playerController.switchChannel(
                                        baseCh.copy(categories = (baseCh.categories + listOf("Short Drama", "9:16")).distinct())
                                    )
                                },
                                onAdSkipped = {
                                    isLaunchingShortRewardAd = false
                                    feedbackToast = "Finish the ad to unlock the next 5 episodes"
                                }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("short_tv_watch_ad_continue_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Watch Ad • Unlock 5 Free",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    TextButton(
                        onClick = {
                            pendingAdGateEpisode = null
                            if (pagerState.currentPage > 0) {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            } else {
                                onBack()
                            }
                        }
                    ) {
                        Text(
                            text = "Back",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Inline Quality Picker Popup (Dedicated Quality Control)
        AnimatedVisibility(
            visible = showQualitySheet,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
        ) {
            InlineVodQualityCard(
                currentMode = playbackInfo.networkMode,
                activeResolutionLabel = playbackInfo.activeVideoResolutionLabel,
                onSelectMode = { mode ->
                    playerController.applyNetworkQualityMode(mode)
                    showQualitySheet = false
                    feedbackToast = "Quality set to ${mode.label}"
                },
                onDismiss = { showQualitySheet = false }
            )
        }

        // Inline Sound / Volume Picker Popup (Dedicated Sound Control)
        AnimatedVisibility(
            visible = showSoundSheet,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
        ) {
            InlineVodSoundCard(
                isMuted = playbackInfo.isMuted,
                volume = playbackInfo.volume,
                onToggleMute = { playerController.toggleMute() },
                onVolumeChange = { level -> playerController.setVolume(level) },
                onDismiss = { showSoundSheet = false }
            )
        }

        // Bottom Popup Box for Short Drama Episode Downloads (Download All or Select Episodes)
        val downloadableEpisodes = remember(allEpisodes, activeChannel) {
            if (allEpisodes.isNotEmpty()) {
                allEpisodes.sortedWith(compareBy<EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
            } else {
                listOf(
                    EpisodeItem(
                        id = activeChannel.episodeId.ifBlank { activeChannel.id },
                        seriesId = activeChannel.seriesId.ifBlank { activeChannel.id },
                        seasonNumber = 1,
                        episodeNumber = 1,
                        name = activeChannel.name,
                        overview = activeChannel.description,
                        streamUrl = activeChannel.streamUrl,
                        stillPath = activeChannel.thumbnailUrl
                    )
                )
            }
        }
        AnimatedVisibility(
            visible = showDownloadSheet,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showDownloadSheet = false }
                    )
            )
        }
        AnimatedVisibility(
            visible = showDownloadSheet,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ShortDramaDownloadSheet(
                seriesTitle = seriesTitle,
                episodes = downloadableEpisodes,
                currentEpisodeId = currentEpisodeSlot?.episode?.id.orEmpty(),
                downloadedIds = downloadedIds,
                isTvDevice = isTvDevice,
                onDownloadAll = {
                    onDownloadSelectedEpisodes(downloadableEpisodes)
                    feedbackToast = "Downloading all ${downloadableEpisodes.size} episodes..."
                    showDownloadSheet = false
                },
                onDownloadSelected = { chosen ->
                    if (chosen.isNotEmpty()) {
                        onDownloadSelectedEpisodes(chosen)
                        feedbackToast = if (chosen.size == 1) {
                            "Downloading Episode ${chosen.first().episodeNumber}..."
                        } else {
                            "Downloading ${chosen.size} selected episodes..."
                        }
                        showDownloadSheet = false
                    }
                },
                onClose = { showDownloadSheet = false }
            )
        }

        // Toast Feedback Pill
        AnimatedVisibility(
            visible = feedbackToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 74.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE6141824))
                    .border(1.dp, NeliMagenta.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = feedbackToast.orEmpty(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VerticalDramaPagerSurface(
    slots: List<VerticalDramaSlot>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    playerController: LivePlayerController,
    uiState: PlayerUiState,
    playbackInfo: PlayerPlaybackInfo,
    showPlayPausePulse: Boolean,
    onTapTogglePlay: () -> Unit,
    onStartNextSeason: (VerticalDramaSlot.NextSeasonTransitionSlot) -> Unit,
    onReplaySeason: () -> Unit,
    onBack: () -> Unit
) {
    VerticalPager(
        state = pagerState,
        beyondViewportPageCount = 0,
        modifier = Modifier
            .fillMaxSize()
            .testTag("vertical_drama_pager")
    ) { pageIndex ->
        when (val slot = slots[pageIndex]) {
            is VerticalDramaSlot.EpisodeSlot -> {
                val isCurrentPage = pagerState.currentPage == pageIndex
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onTapTogglePlay
                        )
                ) {
                    if (isCurrentPage) {
                        val activeExo = remember(playerController) { playerController.initializePlayer() }
                        var boundPlayerView by remember(pageIndex) { mutableStateOf<PlayerView?>(null) }

                        // Re-bind TextureView cleanly after pager settles so swiping Next -> Previous
                        // NEVER produces a black screen with audio-only!
                        LaunchedEffect(isCurrentPage, pagerState.settledPage, boundPlayerView, uiState) {
                            val pv = boundPlayerView ?: return@LaunchedEffect
                            if (isCurrentPage) {
                                if (pv.player !== activeExo) {
                                    pv.player = activeExo
                                }
                                (pv.videoSurfaceView as? TextureView)?.let { textureView ->
                                    activeExo.setVideoTextureView(textureView)
                                }
                            }
                        }

                        AndroidView(
                            factory = { ctx ->
                                val pv = LayoutInflater.from(ctx).inflate(
                                    com.example.R.layout.neli_shorts_texture_player_view,
                                    null,
                                    false
                                ) as PlayerView
                                pv.useController = false
                                pv.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                pv.player = activeExo
                                boundPlayerView = pv
                                pv
                            },
                            update = { pv ->
                                boundPlayerView = pv
                                if (pv.player !== activeExo) {
                                    pv.player = activeExo
                                }
                                (pv.videoSurfaceView as? TextureView)?.let { textureView ->
                                    activeExo.setVideoTextureView(textureView)
                                }
                            },
                            onRelease = { pv ->
                                // Detach only if this view still points to activeExo; ExoPlayer's
                                // clearVideoTextureView checks identity so it never clears a newer page's TextureView.
                                if (pv.player === activeExo) {
                                    pv.player = null
                                }
                                if (boundPlayerView === pv) {
                                    boundPlayerView = null
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (slot.episode.stillPath.isNotBlank()) {
                        AsyncImage(
                            model = slot.episode.stillPath,
                            contentDescription = slot.episode.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (isCurrentPage && (uiState is PlayerUiState.Loading || uiState is PlayerUiState.Buffering)) {
                        CircularProgressIndicator(
                            color = NeliMagenta,
                            strokeWidth = 3.dp,
                            modifier = Modifier
                                .size(38.dp)
                                .align(Alignment.Center)
                        )
                    }

                    if (isCurrentPage && (!playbackInfo.isPlaying || showPlayPausePulse) && uiState is PlayerUiState.Ready) {
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .align(Alignment.Center)
                                .clip(CircleShape)
                                .background(Color(0x88000000))
                                .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playbackInfo.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
            }

            is VerticalDramaSlot.NextSeasonTransitionSlot -> {
                // Exact user design: Top shows "Season 1 of <Movie Name>", bottom shows "Scroll to start Season 2"
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF140C24), Color(0xFF090B12), Color(0xFF1D0A1C))
                            )
                        )
                        .clickable { onStartNextSeason(slot) }
                        .padding(horizontal = 24.dp, vertical = 68.dp)
                        .testTag("vertical_next_season_card")
                ) {
                    // TOP: Season N of <Movie Name>
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(NeliMagenta.copy(alpha = 0.22f))
                                .border(1.dp, NeliMagenta, RoundedCornerShape(16.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "SEASON COMPLETE",
                                color = NeliMagenta,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                        }
                        Text(
                            text = "Season ${slot.finishedSeason} of ${slot.seriesTitle}",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center
                        )
                    }

                    // CENTER CTA
                    Button(
                        onClick = { onStartNextSeason(slot) },
                        colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .tvGeminiFocusable(shape = RoundedCornerShape(24.dp), onClick = { onStartNextSeason(slot) })
                            .testTag("start_next_season_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Start Season ${slot.nextSeason}",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // BOTTOM: "Scroll to start Season 2"
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Scroll to start Season ${slot.nextSeason}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Scroll to start next season",
                            tint = NeliMagenta,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            is VerticalDramaSlot.SeriesEndedSlot -> {
                // Final episode reached: stops cleanly with "Ended" (no further scroll / no loop)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF0C0F19), Color(0xFF07080D))
                            )
                        )
                        .padding(28.dp)
                        .testTag("vertical_series_ended_card"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Ended",
                            tint = NeliMagenta,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Ended",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "You've finished all episodes of ${slot.seriesTitle} (Season ${slot.finalSeason}).",
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onReplaySeason,
                                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.tvGeminiFocusable(shape = RoundedCornerShape(14.dp), onClick = onReplaySeason)
                            ) {
                                Icon(Icons.Default.Replay, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Replay", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onBack,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.tvGeminiFocusable(shape = RoundedCornerShape(14.dp), onClick = onBack)
                            ) {
                                Text("Back", color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortsRailAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .clickable { onClick() }
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0x73000000))
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        }
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TvVerticalActionRow(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) NeliMagenta.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.07f))
            .border(
                1.dp,
                if (active) NeliMagenta else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(12.dp)
            )
            .tvGeminiFocusable(shape = RoundedCornerShape(12.dp), onClick = onClick)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = if (active) NeliMagenta else Color.White, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VerticalTimelineBar(
    playbackInfo: PlayerPlaybackInfo,
    isScrubbing: Boolean,
    scrubFraction: Float,
    onScrubChange: (Float, Long) -> Unit,
    onScrubFinish: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasDur = playbackInfo.duration != C.TIME_UNSET && playbackInfo.duration > 0L
    val durMs = if (hasDur) playbackInfo.duration else maxOf(playbackInfo.currentPosition + 60_000L, 120_000L)
    val liveFrac = (playbackInfo.currentPosition.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
    val dispFrac = if (isScrubbing) scrubFraction else liveFrac
    val dispPos = if (isScrubbing) (scrubFraction * durMs).toLong() else playbackInfo.currentPosition

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = formatShortTime(dispPos), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Slider(
            value = dispFrac,
            onValueChange = { onScrubChange(it.coerceIn(0f, 1f), durMs) },
            onValueChangeFinished = { onScrubFinish(durMs) },
            colors = SliderDefaults.colors(
                thumbColor = NeliMagenta,
                activeTrackColor = NeliMagenta,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
            ),
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .testTag("vertical_timeline_slider")
        )
        Text(text = formatShortTime(durMs), color = Color(0xFFCBD5E1), fontSize = 10.sp)
    }
}

@Composable
internal fun InlineVodQualityCard(
    currentMode: NetworkQualityMode,
    activeResolutionLabel: String,
    onSelectMode: (NetworkQualityMode) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(290.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF2121520))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .padding(16.dp)
            .testTag("inline_vod_quality_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Video Quality", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(activeResolutionLabel, color = NeliMagenta, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        val orderedModes = listOf(
            NetworkQualityMode.STRONG_NETWORK_HD,
            NetworkQualityMode.AUTO_ADAPTIVE,
            NetworkQualityMode.STANDARD_480P,
            NetworkQualityMode.WEAK_NETWORK_SAVER,
            NetworkQualityMode.ULTRA_LOW_BANDO_SAVER
        )
        orderedModes.forEach { mode ->
            val selected = mode == currentMode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) NeliMagenta.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                    .border(1.dp, if (selected) NeliMagenta else Color.Transparent, RoundedCornerShape(10.dp))
                    .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onSelectMode(mode) })
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(mode.label, color = Color.White, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                if (selected) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = NeliMagenta, modifier = Modifier.size(16.dp))
                }
            }
        }
        OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Close", color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun InlineVodSoundCard(
    isMuted: Boolean,
    volume: Float,
    onToggleMute: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(290.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF2121520))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
            .padding(16.dp)
            .testTag("inline_vod_sound_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sound & Volume", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                text = if (isMuted) "Muted" else "${(volume * 100).toInt()}%",
                color = NeliMagenta,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = if (isMuted) 0f else volume.coerceIn(0f, 1f),
            onValueChange = { onVolumeChange(it.coerceIn(0f, 1f)) },
            colors = SliderDefaults.colors(
                thumbColor = NeliMagenta,
                activeTrackColor = NeliMagenta,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onToggleMute,
                colors = ButtonDefaults.buttonColors(containerColor = if (isMuted) NeliMagenta else NeliSurface),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isMuted) "Unmute" else "Mute", color = Color.White, fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("Done", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun ShortDramaDownloadSheet(
    seriesTitle: String,
    episodes: List<EpisodeItem>,
    currentEpisodeId: String,
    downloadedIds: Set<String>,
    isTvDevice: Boolean,
    onDownloadAll: () -> Unit,
    onDownloadSelected: (List<EpisodeItem>) -> Unit,
    onClose: () -> Unit
) {
    val hasMultipleSeasons = remember(episodes) {
        episodes.map { it.seasonNumber }.distinct().size > 1
    }
    var selectedIds by remember(episodes, currentEpisodeId) {
        val initial = currentEpisodeId.takeIf { id -> episodes.any { it.id == id } }
            ?: episodes.firstOrNull()?.id
        mutableStateOf(if (initial != null) setOf(initial) else emptySet())
    }
    val allSelected = episodes.isNotEmpty() && selectedIds.size == episodes.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(Color(0xFA10131D))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("short_drama_download_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Drag handle pill
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(42.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.25f))
        )

        // Top Header: Series Title + X Close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = seriesTitle,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NeliMagenta.copy(alpha = 0.22f))
                            .border(1.dp, NeliMagenta.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Total Episodes: ${episodes.size}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "${selectedIds.size} selected",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .tvGeminiFocusable(shape = CircleShape, onClick = onClose)
                    .testTag("short_drama_download_close_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close download popup",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Select All / Clear helper row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tap episodes to select or download all",
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp
            )
            Text(
                text = if (allSelected) "Clear All" else "Select All",
                color = NeliGenreCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        selectedIds = if (allSelected) emptySet() else episodes.map { it.id }.toSet()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("short_drama_toggle_select_all_btn")
            )
        }

        // Scrollable Episode Selection Box Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isTvDevice) 7 else 5),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp, max = 230.dp)
                .testTag("short_drama_episode_download_grid")
        ) {
            items(episodes, key = { it.id }) { ep ->
                val isSelected = ep.id in selectedIds
                val isDownloaded = ep.id in downloadedIds || "ep_${ep.id}" in downloadedIds
                val label = if (hasMultipleSeasons) {
                    "S${ep.seasonNumber}·${ep.episodeNumber}"
                } else {
                    String.format(Locale.US, "%02d", ep.episodeNumber)
                }

                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isSelected -> NeliMagenta.copy(alpha = 0.28f)
                                isDownloaded -> Color(0xFF064E3B).copy(alpha = 0.45f)
                                else -> Color.White.copy(alpha = 0.08f)
                            }
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isSelected -> NeliMagenta
                                isDownloaded -> Color(0xFF10B981).copy(alpha = 0.65f)
                                else -> Color.White.copy(alpha = 0.14f)
                            },
                            shape = RoundedCornerShape(10.dp)
                        )
                        .tvGeminiFocusable(shape = RoundedCornerShape(10.dp)) {
                            selectedIds = if (isSelected) selectedIds - ep.id else selectedIds + ep.id
                        }
                        .clickable {
                            selectedIds = if (isSelected) selectedIds - ep.id else selectedIds + ep.id
                        }
                        .testTag("short_drama_ep_box_${ep.seasonNumber}_${ep.episodeNumber}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = if (hasMultipleSeasons) 11.sp else 13.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                    if (isSelected || isDownloaded) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) NeliMagenta else Color(0xFF10B981)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = if (isSelected) "Selected" else "Downloaded",
                                tint = Color.White,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Action Buttons: Download All + Download Selected
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDownloadAll,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color.White.copy(alpha = 0.06f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("short_drama_download_all_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "All (${episodes.size})",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (selectedIds.isNotEmpty()) {
                            NeliLogoButtonBrush
                        } else {
                            Brush.horizontalGradient(listOf(Color(0xFF334155), Color(0xFF1E293B)))
                        }
                    )
                    .clickable(enabled = selectedIds.isNotEmpty()) {
                        val chosen = episodes.filter { it.id in selectedIds }
                        onDownloadSelected(chosen)
                    }
                    .testTag("short_drama_download_selected_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = if (selectedIds.isEmpty()) "Select Episodes" else "Download (${selectedIds.size})",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun formatShortTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
