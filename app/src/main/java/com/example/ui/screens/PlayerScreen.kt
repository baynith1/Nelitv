package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.tv.tvPlayerControlFocus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.tv.tvButtonGrow
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.MediaContentRepository
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.LivePlayerController
import com.example.player.NetworkQualityMode
import com.example.player.PlayerUiState
import com.example.ui.components.BrightnessVolumeGestureOverlay
import com.example.ui.components.DoubleTapSeekFeedback
import com.example.ui.components.DoubleTapSeekOverlay
import com.example.ui.components.DoubleTapZone
import com.example.ui.components.GestureControlFeedback
import com.example.ui.components.GestureControlType
import com.example.ui.components.HoldTwoXSpeedOverlay
import com.example.ui.components.LiveIndicatorBadge
import com.example.ui.components.OrientationLockStatusBadge
import com.example.ui.components.PlayerGestureHelper
import com.example.ui.components.PlayerGestureQuickBar
import com.example.ui.components.PlayerGestureTouchSurface
import com.example.ui.components.PlayerOrientationMode
import com.example.ui.components.PlayerScreenLockOverlay
import com.example.ui.components.PlayerSettingsDrawer
import com.example.ui.components.resolveOrientationModeIcon
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliCardPurple
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Full-Screen Landscape ExoPlayer Screen:
 *
 * - Automatically locks screen orientation to FULL LANDSCAPE (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE`)
 *   and hides system bars for cinema playback.
 * - Live TV (`channel.isLiveBroadcast == true`) has NO play/pause button and NO timeline/seekbar;
 *   it plays continuously in real time until the user exits the watch page.
 * - Movies, Adult & Series (`channel.isLiveBroadcast == false`) display Play/Pause, 10s Rewind/Forward
 *   seek buttons, and an interactive timeline Slider powered by ExoPlayer.
 * - Swahili-Narrated Movies (`channel.shouldAutoSkipSwahiliMovieIntro == true`) automatically skip
 *   the first 5m 30s (`05:30`) of DJ intro ads on initial start.
 * - Series includes on-screen Next & Previous Episode buttons, Auto-Next Episode when an episode finishes,
 *   and an In-Player VOD Episode Switcher Drawer so the user can change episodes without leaving the player.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    channel: LiveChannel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sharedController: LivePlayerController? = null,
    initialSeekPositionMs: Long? = null,
    onConsumeInitialSeek: () -> Unit = {},
    onEnterPipMode: (() -> Unit)? = null,
    onOpenPremium: () -> Unit = {},
    isSavedToWatchLater: Boolean = false,
    downloadedIds: Set<String> = emptySet(),
    downloads: List<com.example.data.local.DownloadedItemEntity> = emptyList(),
    onToggleWatchLater: (MediaContent?) -> Unit = {},
    onDownloadMedia: (MediaContent?) -> Unit = {},
    onDownloadEpisode: (EpisodeItem) -> Unit = {},
    onDownloadWholeSeries: (MediaContent?, List<EpisodeItem>) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    val ownsController = sharedController == null
    val playerController = remember(sharedController, channel.id) {
        sharedController ?: LivePlayerController(context, channel)
    }

    val activeChannel by playerController.currentChannel.collectAsState()
    val uiState by playerController.uiState.collectAsState()
    val playbackInfo by playerController.playbackInfo.collectAsState()

    val isOfflineSavedPlayback = remember(activeChannel.id, activeChannel.streamUrl) {
        activeChannel.id.startsWith("dl_") || activeChannel.streamUrl.startsWith("file:", ignoreCase = true)
    }
    LaunchedEffect(activeChannel.id, activeChannel.streamUrl, activeChannel.name) {
        com.example.data.NeliRealtimeAnalyticsManager.updateCurrentDeviceWatching(context, activeChannel)
        com.example.ads.NeliAdManager.updateAgeRestrictedForKidsContent(
            activeChannel.categories.any { it.contains("kid", ignoreCase = true) }
        )
    }

    // Apply deep link `?t=` resume seek position cleanly as soon as VOD playback becomes Ready
    LaunchedEffect(initialSeekPositionMs, uiState, activeChannel.id) {
        val targetMs = initialSeekPositionMs
        if (targetMs != null && targetMs > 0L && !activeChannel.isLiveBroadcast && uiState is PlayerUiState.Ready) {
            playerController.seekTo(targetMs)
            onConsumeInitialSeek()
        }
    }

    DisposableEffect(playerController, ownsController) {
        onDispose {
            com.example.data.NeliRealtimeAnalyticsManager.updateCurrentDeviceWatching(context, null)
            if (ownsController) {
                playerController.release()
            }
        }
    }

    // Resolve Series VOD episode list for In-Player Episode Switcher, Next/Prev buttons, and Auto-Next
    // Includes offline downloaded series folders so playing any downloaded episode supports Next/Prev & Auto-Next!
    val episodesCatalog by MediaContentRepository.episodesCatalog.collectAsState()
    val offlineDownloadedSeriesEpisodes = remember(activeChannel.id, activeChannel.name, activeChannel.episodeId, downloads, isOfflineSavedPlayback) {
        if (downloads.isEmpty()) return@remember emptyList<EpisodeItem>()
        val rawDlId = activeChannel.episodeId.ifBlank {
            activeChannel.id.removePrefix("dl_").removePrefix("ep_")
        }
        val completedDownloads = downloads.filter { it.downloadStatus == "COMPLETED" }
        val activeDownloadEntity = completedDownloads.firstOrNull {
            it.id == rawDlId || "dl_${it.id}" == activeChannel.id
        } ?: completedDownloads.firstOrNull {
            isOfflineSavedPlayback && it.title.equals(activeChannel.name, ignoreCase = true)
        }
        val activeParsed = activeDownloadEntity?.let { parseSeriesEpisodeDownload(it) }
        val activeFolderKey = activeParsed?.seriesTitle
            ?.lowercase()
            ?.replace(Regex("[^a-z0-9]+"), "_")
            ?.trim('_')
            ?.ifBlank { activeParsed.seriesTitle.lowercase() }
            ?: return@remember emptyList<EpisodeItem>()

        val sameFolderEpisodes = completedDownloads
            .mapNotNull { parseSeriesEpisodeDownload(it) }
            .filter { parsed ->
                val key = parsed.seriesTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                    .ifBlank { parsed.seriesTitle.lowercase() }
                key == activeFolderKey
            }
            .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }, { it.item.title }))

        if (sameFolderEpisodes.size <= 1) return@remember emptyList<EpisodeItem>()

        sameFolderEpisodes.map { parsed ->
            val resolvedUri = com.example.data.OfflineDownloadManager.resolvePlayableUriForDownloadedEntity(
                context = context,
                entity = parsed.item
            )
            EpisodeItem(
                id = parsed.item.id,
                seriesId = "dl_series_$activeFolderKey",
                seasonNumber = parsed.seasonNumber,
                episodeNumber = parsed.episodeNumber,
                name = parsed.episodeTitle,
                overview = "${parsed.seriesTitle} • ${parsed.episodeCode} • Offline",
                stillPath = parsed.item.posterUrl.ifBlank { parsed.item.backdropUrl },
                streamUrl = resolvedUri,
                playbackType = if (resolvedUri.endsWith(".m3u8", ignoreCase = true)) "m3u8" else "mp4"
            )
        }
    }

    val seriesEpisodes = remember(activeChannel.id, activeChannel.seriesId, episodesCatalog, offlineDownloadedSeriesEpisodes, isOfflineSavedPlayback) {
        if (isOfflineSavedPlayback && offlineDownloadedSeriesEpisodes.isNotEmpty()) {
            offlineDownloadedSeriesEpisodes
        } else {
            val candidateBaseId = activeChannel.id
                .removePrefix("ep_")
                .removePrefix("vod_")
                .removePrefix("dl_")
            val explicitSeriesId = activeChannel.seriesId.ifBlank {
                val cleanEpId = activeChannel.episodeId.ifBlank { candidateBaseId }
                episodesCatalog.find { it.id == cleanEpId }?.seriesId
                    ?: candidateBaseId.takeIf { id -> episodesCatalog.any { it.seriesId == id } }
                    ?: ""
            }
            val onlineList = if (explicitSeriesId.isNotBlank()) {
                MediaContentRepository.getEpisodesForSeries(explicitSeriesId)
            } else {
                emptyList()
            }
            onlineList.ifEmpty { offlineDownloadedSeriesEpisodes }
        }
    }

    val currentEpisodeIndex = remember(activeChannel.id, activeChannel.episodeId, activeChannel.streamUrl, seriesEpisodes) {
        if (seriesEpisodes.isEmpty()) -1 else {
            val cleanEpId = activeChannel.episodeId.ifBlank {
                activeChannel.id.removePrefix("ep_").removePrefix("dl_")
            }
            val byId = seriesEpisodes.indexOfFirst { it.id == cleanEpId }
            if (byId >= 0) {
                byId
            } else {
                val activeUrl = activeChannel.streamUrl.trim()
                val byUrl = if (activeUrl.isNotBlank()) {
                    seriesEpisodes.indexOfFirst { ep ->
                        ep.streamUrl.trim() == activeUrl ||
                            ep.playbackUrl.trim() == activeUrl ||
                            ep.playbackSources.any { it.streamUrl.trim() == activeUrl }
                    }
                } else -1
                if (byUrl >= 0) byUrl else 0
            }
        }
    }

    val isSeriesVod = !activeChannel.isLiveBroadcast && seriesEpisodes.isNotEmpty()
    val currentEpisodeItem = if (isSeriesVod && currentEpisodeIndex in seriesEpisodes.indices) {
        seriesEpisodes[currentEpisodeIndex]
    } else null
    val previousEpisode = if (isSeriesVod && currentEpisodeIndex > 0) {
        seriesEpisodes[currentEpisodeIndex - 1]
    } else null
    val nextEpisode = if (isSeriesVod && currentEpisodeIndex >= 0 && currentEpisodeIndex < seriesEpisodes.lastIndex) {
        seriesEpisodes[currentEpisodeIndex + 1]
    } else null

    val seriesTitlePrefix = remember(activeChannel.name, activeChannel.seriesId) {
        MediaContentRepository.getMediaById(activeChannel.seriesId)?.title
            ?: activeChannel.name.substringBefore(" •").trim()
    }

    var upNextDismissedForChannel by remember(activeChannel.id) { mutableStateOf(false) }
    val watchPrefs by com.example.data.NeliWatchProgressManager.preferences.collectAsState()
    val isAutoNextEnabled = watchPrefs.tvAutoNextEpisodeEnabled

    // Wire Auto-Next Episode on natural VOD completion (respects user Auto-Next toggle and manual Cancel)
    LaunchedEffect(
        isSeriesVod,
        currentEpisodeItem,
        nextEpisode,
        seriesTitlePrefix,
        activeChannel.id,
        activeChannel.seriesId,
        activeChannel.thumbnailUrl,
        upNextDismissedForChannel,
        isAutoNextEnabled
    ) {
        playerController.onEpisodeEndedAutoNext = {
            if (isSeriesVod && currentEpisodeItem != null && !activeChannel.isAdultContent) {
                val dur = playerController.playbackInfo.value.duration.coerceAtLeast(1_000L)
                com.example.data.NeliWatchProgressManager.recordEpisodeProgress(
                    context = context,
                    episodeId = currentEpisodeItem.id,
                    seriesId = activeChannel.seriesId,
                    seasonNumber = currentEpisodeItem.seasonNumber,
                    episodeNumber = currentEpisodeItem.episodeNumber,
                    positionMs = dur,
                    durationMs = dur,
                    isMidnightContent = activeChannel.isAdultContent
                )
                if (nextEpisode != null) {
                    val nextLabel = "S${nextEpisode.seasonNumber} E${nextEpisode.episodeNumber}"
                    com.example.data.NeliWatchProgressManager.promoteNextEpisodeInContinueWatching(
                        context = context,
                        finishedEpisodeId = currentEpisodeItem.id,
                        seriesId = activeChannel.seriesId,
                        seriesTitle = seriesTitlePrefix,
                        nextEpisodeId = nextEpisode.id,
                        nextEpisodeLabel = nextLabel,
                        posterUrl = nextEpisode.posterUrl.ifBlank { activeChannel.thumbnailUrl },
                        genre = activeChannel.categories.firstOrNull().orEmpty().ifBlank { "Series" },
                        nextStreamUrl = nextEpisode.streamUrl,
                        isMidnightContent = activeChannel.isAdultContent
                    )
                }
            }
            if (isSeriesVod && nextEpisode != null && isAutoNextEnabled && !upNextDismissedForChannel) {
                nextEpisode.toPlayableChannel(seriesTitlePrefix)
            } else null
        }
        playerController.onVodPlaybackCompletedNaturally = { proceedAfterCompletion ->
            proceedAfterCompletion()
        }
    }

    val activeSeriesMedia = remember(activeChannel.seriesId, activeChannel.id, episodesCatalog) {
        val lookupId = activeChannel.seriesId.ifBlank {
            activeChannel.id.removePrefix("ep_").removePrefix("vod_").removePrefix("dl_")
        }
        MediaContentRepository.getMediaById(lookupId)
    }

    val isShortDramaChannel = remember(
        activeChannel.isLiveBroadcast,
        activeChannel.categories,
        activeSeriesMedia?.isVerticalShortDrama,
        activeSeriesMedia?.isShortDrama
    ) {
        !activeChannel.isLiveBroadcast && (
            activeSeriesMedia?.isVerticalShortDrama == true ||
                activeSeriesMedia?.isShortDrama == true ||
                activeChannel.categories.any { cat ->
                    cat.contains("short drama", ignoreCase = true) ||
                        cat.contains("shorttv", ignoreCase = true) ||
                        cat.contains("ai drama", ignoreCase = true) ||
                        cat.contains("9:16", ignoreCase = true) ||
                        cat.contains("短剧")
                }
            )
    }

    // Dedicated Embedded Player for ALL Live TV embeds (Azam TV, Super Sport HD, EPL League TV, Baynith server)
    // and VOD/Short Drama embeds — NEVER bypasses embedded Live TV channels into direct ExoPlayer.
    if (activeChannel.isEmbedded) {
        EmbeddedChannelWebViewPlayer(
            channel = activeChannel,
            onBack = onBack,
            onEnterPipMode = onEnterPipMode ?: {},
            forcePortrait9By16 = isShortDramaChannel
        )
        return
    }

    // Automatically pull ALL episodes for 9:16 Short Dramas and multi-episode Series if only 0-1 episode is loaded
    LaunchedEffect(activeSeriesMedia?.id, seriesEpisodes.size) {
        val target = activeSeriesMedia
        if (target != null && (target.isSeries || target.isVerticalShortDrama) && seriesEpisodes.size <= 1) {
            try {
                MediaContentRepository.hydrateHongniuDetailIfNeeded(target)
            } catch (_: Exception) {
            }
        }
    }

    var lockedVerticalShortSession by remember(channel.id) { mutableStateOf(false) }
    val detectedVerticalNow = remember(
        activeChannel.isLiveBroadcast,
        activeChannel.categories,
        activeSeriesMedia?.isVerticalShortDrama,
        activeSeriesMedia?.isShortDrama,
        playbackInfo.isPortraitVideo
    ) {
        !activeChannel.isLiveBroadcast && (
            activeSeriesMedia?.isVerticalShortDrama == true ||
                activeSeriesMedia?.isShortDrama == true ||
                activeChannel.categories.any { cat ->
                    cat.contains("short drama", ignoreCase = true) ||
                        cat.contains("shorttv", ignoreCase = true) ||
                        cat.contains("ai drama", ignoreCase = true) ||
                        cat.contains("9:16", ignoreCase = true) ||
                        cat.contains("短剧")
                } ||
                playbackInfo.isPortraitVideo
            )
    }
    if (detectedVerticalNow && !lockedVerticalShortSession) {
        lockedVerticalShortSession = true
    }
    // Once a Shorts 9:16 vertical session begins, keep it strictly locked in 9:16 vertical mode
    // across all swiped episodes and continuation shorts so it NEVER flips into the 16:9 player!
    val isVerticalDramaMode = !activeChannel.isLiveBroadcast && (lockedVerticalShortSession || detectedVerticalNow)

    var areControlsVisible by remember { mutableStateOf(true) }
    var episodeSwitchCue by remember { mutableStateOf<String?>(null) }
    var episodeSwitchCueToken by remember { mutableLongStateOf(0L) }
    LaunchedEffect(episodeSwitchCueToken) {
        if (episodeSwitchCue != null) {
            delay(1_150L)
            episodeSwitchCue = null
        }
    }
    var isEpisodeDrawerOpen by remember { mutableStateOf(false) }
    var isSettingsDrawerOpen by remember { mutableStateOf(false) }
    var showVodQualityCard by remember { mutableStateOf(false) }
    var showVodSoundCard by remember { mutableStateOf(false) }
    var isAzamLanguageMenuOpen by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    val connectedCastDevice by com.example.player.NeliCastManager.connectedDevice.collectAsState()
    val isCastConnected = connectedCastDevice != null
    val subState by com.example.data.NeliSubscriptionManager.subscriptionState.collectAsState()
    val lockAllForFree by com.example.data.NeliAdminManager.areAllChannelsLocked.collectAsState()
    val lockAllAzamForFree by com.example.data.NeliAdminManager.areAllAzamChannelsLocked.collectAsState()
    val lockedChannelIds by com.example.data.NeliAdminManager.lockedChannelIds.collectAsState()
    val isTvDevice = com.example.ui.tv.NeliTvDetector.isTelevision(context)
    // Default to RESIZE_MODE_FILL so Live TV & Fullscreen Cinema fill the whole 16:9 screen cleanly
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FILL) }
    // All standard Movies, Series & Live TV force fullscreen Landscape (9:16 vertical dramas use VerticalDramaPlayerOverlay)
    var orientationMode by remember(channel.id, activeChannel.isLiveBroadcast, isTvDevice) {
        mutableStateOf(PlayerOrientationMode.LOCKED_LANDSCAPE)
    }
    val isPortraitYoutubeMode = false
    var showOrientationStatusBadge by remember { mutableStateOf(false) }
    var orientationBadgeTriggerToken by remember { mutableLongStateOf(0L) }
    val activeExoPlayer = remember(playerController) { playerController.initializePlayer() }

    // Continue Watching: auto-resume saved position for Movies/Episodes & record playback progress every 5s
    // Strict privacy: NEVER auto-resume or record Continue Watching for Midnight / 18+ content.
    val watchProgressMediaId = remember(activeChannel.id, activeChannel.episodeId, activeChannel.seriesId) {
        activeChannel.episodeId.ifBlank { activeChannel.id.removePrefix("dl_").removePrefix("ep_") }
    }
    val isMidnightPlayback = remember(
        activeChannel.id,
        activeChannel.seriesId,
        activeChannel.isAdultContent,
        activeChannel.categories,
        watchProgressMediaId
    ) {
        activeChannel.isAdultContent ||
            activeChannel.categories.any { com.example.data.MediaContentRepository.isAdultKeywordOrQuery(it) } ||
            com.example.data.NeliWatchProgressManager.isMidnightEntry(
                id = watchProgressMediaId,
                seriesId = activeChannel.seriesId,
                genre = activeChannel.categories.firstOrNull().orEmpty(),
                isAdultFlag = activeChannel.isAdultContent
            )
    }
    var hasAppliedSavedResume by remember(watchProgressMediaId) { mutableStateOf(false) }
    LaunchedEffect(watchProgressMediaId, activeChannel.isLiveBroadcast, isMidnightPlayback, playbackInfo.duration) {
        if (!activeChannel.isLiveBroadcast && !isMidnightPlayback && !hasAppliedSavedResume && playbackInfo.duration > 30_000L) {
            hasAppliedSavedResume = true
            val savedResumeMs = com.example.data.NeliWatchProgressManager.getResumePositionMs(context, watchProgressMediaId)
            if (savedResumeMs > 5_000L && savedResumeMs < playbackInfo.duration - 15_000L) {
                playerController.seekTo(savedResumeMs)
            }
        }
    }
    val persistCurrentVodWatchProgress: () -> Unit = {
        if (!activeChannel.isLiveBroadcast && !isMidnightPlayback) {
            val info = playerController.playbackInfo.value
            if (info.duration > 15_000L && info.currentPosition > 5_000L) {
                com.example.data.NeliWatchProgressManager.recordPlaybackProgress(
                    context = context,
                    id = watchProgressMediaId,
                    title = activeChannel.name,
                    subtitle = activeChannel.description,
                    posterUrl = activeChannel.thumbnailUrl,
                    genre = activeChannel.categories.firstOrNull().orEmpty(),
                    isLiveBroadcast = false,
                    positionMs = info.currentPosition,
                    durationMs = info.duration,
                    streamUrl = activeChannel.streamUrl,
                    seriesId = activeChannel.seriesId,
                    isSeries = isSeriesVod || activeChannel.seriesId.isNotBlank(),
                    isMidnightContent = isMidnightPlayback
                )
                if (isSeriesVod && currentEpisodeItem != null) {
                    com.example.data.NeliWatchProgressManager.recordEpisodeProgress(
                        context = context,
                        episodeId = currentEpisodeItem.id,
                        seriesId = activeChannel.seriesId,
                        seasonNumber = currentEpisodeItem.seasonNumber,
                        episodeNumber = currentEpisodeItem.episodeNumber,
                        positionMs = info.currentPosition,
                        durationMs = info.duration,
                        isMidnightContent = isMidnightPlayback
                    )
                }
            }
        }
    }
    LaunchedEffect(watchProgressMediaId, activeChannel.isLiveBroadcast, isMidnightPlayback, activeChannel.name) {
        if (!activeChannel.isLiveBroadcast && !isMidnightPlayback) {
            while (true) {
                delay(5_000L)
                persistCurrentVodWatchProgress()
            }
        }
    }
    // Immediate save when user pauses or leaves the player so exact resume position is never lost
    LaunchedEffect(playbackInfo.isPlaying, watchProgressMediaId) {
        if (!playbackInfo.isPlaying) {
            persistCurrentVodWatchProgress()
        }
    }
    DisposableEffect(watchProgressMediaId, activeChannel.isLiveBroadcast, isMidnightPlayback) {
        onDispose {
            persistCurrentVodWatchProgress()
        }
    }

    // Real-time subscription expiry and admin lock enforcement while watching a Live TV channel:
    // As soon as Admin locks this channel or Azam channels, or subscription expires, Free Users are immediately blocked.
    LaunchedEffect(
        activeChannel.id,
        activeChannel.isLiveBroadcast,
        subState.isVerified,
        subState.expiresAtMs,
        lockAllForFree,
        lockAllAzamForFree,
        lockedChannelIds
    ) {
        if (activeChannel.isLiveBroadcast) {
            while (true) {
                val now = System.currentTimeMillis()
                if (subState.isVerified && !subState.isFreeForeverAccount && subState.expiresAtMs in 1..now) {
                    com.example.data.NeliSubscriptionManager.expireSubscriptionIfNeeded(context, now)
                }
                delay(2000L)
            }
        }
    }

    val isTabletDevice = remember(context) {
        context.resources.configuration.smallestScreenWidthDp >= 600
    }

    LaunchedEffect(channel.id, isVerticalDramaMode, activeChannel.isLiveBroadcast, isTvDevice, isTabletDevice) {
        val targetMode = when {
            isVerticalDramaMode && isTabletDevice && !isTvDevice -> PlayerOrientationMode.AUTO_ROTATE
            isVerticalDramaMode && !isTvDevice -> PlayerOrientationMode.PORTRAIT
            else -> PlayerOrientationMode.LOCKED_LANDSCAPE
        }
        orientationMode = targetMode
        PlayerGestureHelper.saveAndApplyOrientationMode(context, activity, targetMode)
    }

    val updateOrientationMode: (PlayerOrientationMode) -> Unit = { requestedMode ->
        val resolvedMode = when {
            isVerticalDramaMode && isTabletDevice && !isTvDevice -> PlayerOrientationMode.AUTO_ROTATE
            isVerticalDramaMode && !isTvDevice -> PlayerOrientationMode.PORTRAIT
            requestedMode == PlayerOrientationMode.PORTRAIT -> PlayerOrientationMode.LOCKED_LANDSCAPE
            else -> requestedMode
        }
        orientationMode = resolvedMode
        PlayerGestureHelper.saveAndApplyOrientationMode(context, activity, resolvedMode)
        showOrientationStatusBadge = true
        orientationBadgeTriggerToken = System.nanoTime()
    }

    LaunchedEffect(orientationBadgeTriggerToken, showOrientationStatusBadge) {
        if (showOrientationStatusBadge) {
            delay(1800L)
            showOrientationStatusBadge = false
        }
    }

    // Smooth timeline scrubbing state for Movies, Adult & Series
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    // Custom Mobile Gesture States: Double-Tap 10s Seek + Vertical Swipe Brightness & Volume
    var brightnessLevel by remember {
        mutableFloatStateOf(PlayerGestureHelper.readInitialScreenBrightness(activity, context))
    }
    var volumeLevel by remember {
        mutableFloatStateOf(PlayerGestureHelper.readInitialAudioVolume(context, playbackInfo.volume))
    }
    var doubleTapSeekFeedback by remember { mutableStateOf<DoubleTapSeekFeedback?>(null) }
    var gestureControlFeedback by remember { mutableStateOf<GestureControlFeedback?>(null) }

    LaunchedEffect(playbackInfo.isMuted) {
        if (gestureControlFeedback?.isDragging != true) {
            if (playbackInfo.isMuted) {
                volumeLevel = 0f
            } else {
                volumeLevel = PlayerGestureHelper.readCurrentAudioVolume(context, volumeLevel)
            }
        }
    }

    LaunchedEffect(doubleTapSeekFeedback?.triggerToken) {
        if (doubleTapSeekFeedback != null) {
            delay(880L)
            doubleTapSeekFeedback = null
        }
    }

    LaunchedEffect(gestureControlFeedback?.triggerToken, gestureControlFeedback?.isDragging) {
        val current = gestureControlFeedback
        if (current != null && !current.isDragging) {
            delay(1150L)
            gestureControlFeedback = null
        }
    }

    val triggerDoubleTapSeek: (DoubleTapZone, Float, Float) -> Unit = { zone, normX, normY ->
        if (activeChannel.isLiveBroadcast) {
            playerController.syncToLiveEdge()
            doubleTapSeekFeedback = DoubleTapSeekFeedback(
                zone = DoubleTapZone.CENTER_TOGGLE,
                cumulativeSeconds = 0,
                tapNormalizedX = normX,
                tapNormalizedY = normY,
                isLiveSyncPulse = true
            )
        } else {
            when (zone) {
                DoubleTapZone.LEFT_REWIND -> {
                    val existing = doubleTapSeekFeedback
                    val nextCumulative = PlayerGestureHelper.computeCumulativeSeekSeconds(
                        existingZone = existing?.zone,
                        existingSeconds = existing?.cumulativeSeconds ?: 0,
                        newZone = DoubleTapZone.LEFT_REWIND
                    )
                    val nextTapCount = if (existing?.zone == DoubleTapZone.LEFT_REWIND) {
                        existing.tapCount + 1
                    } else 1
                    val targetMs = (playbackInfo.currentPosition - PlayerGestureHelper.DEFAULT_SEEK_STEP_MS)
                        .coerceAtLeast(0L)
                    playerController.seekRelative(-PlayerGestureHelper.DEFAULT_SEEK_STEP_MS)
                    doubleTapSeekFeedback = DoubleTapSeekFeedback(
                        zone = DoubleTapZone.LEFT_REWIND,
                        cumulativeSeconds = nextCumulative,
                        tapCount = nextTapCount,
                        tapNormalizedX = normX,
                        tapNormalizedY = normY,
                        targetPositionLabel = formatDurationMs(targetMs)
                    )
                }

                DoubleTapZone.RIGHT_FORWARD -> {
                    val existing = doubleTapSeekFeedback
                    val nextCumulative = PlayerGestureHelper.computeCumulativeSeekSeconds(
                        existingZone = existing?.zone,
                        existingSeconds = existing?.cumulativeSeconds ?: 0,
                        newZone = DoubleTapZone.RIGHT_FORWARD
                    )
                    val nextTapCount = if (existing?.zone == DoubleTapZone.RIGHT_FORWARD) {
                        existing.tapCount + 1
                    } else 1
                    val knownDur = playbackInfo.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    val rawTargetMs = playbackInfo.currentPosition + PlayerGestureHelper.DEFAULT_SEEK_STEP_MS
                    val targetMs = if (knownDur != null) rawTargetMs.coerceIn(0L, knownDur) else rawTargetMs
                    playerController.seekRelative(PlayerGestureHelper.DEFAULT_SEEK_STEP_MS)
                    doubleTapSeekFeedback = DoubleTapSeekFeedback(
                        zone = DoubleTapZone.RIGHT_FORWARD,
                        cumulativeSeconds = nextCumulative,
                        tapCount = nextTapCount,
                        tapNormalizedX = normX,
                        tapNormalizedY = normY,
                        targetPositionLabel = formatDurationMs(targetMs)
                    )
                }

                DoubleTapZone.CENTER_TOGGLE -> {
                    val willBePlaying = !playbackInfo.isPlaying
                    playerController.togglePlayPause()
                    doubleTapSeekFeedback = DoubleTapSeekFeedback(
                        zone = DoubleTapZone.CENTER_TOGGLE,
                        cumulativeSeconds = 0,
                        tapNormalizedX = normX,
                        tapNormalizedY = normY,
                        isPlayingAfterToggle = willBePlaying
                    )
                }
            }
        }
    }

    val applyBrightnessGestureLevel: (Float, Boolean) -> Unit = { newLevel, isDragging ->
        val clamped = newLevel.coerceIn(0f, 1f)
        brightnessLevel = clamped
        PlayerGestureHelper.applyWindowBrightness(activity, clamped)
        gestureControlFeedback = GestureControlFeedback(
            type = GestureControlType.BRIGHTNESS,
            level = clamped,
            isDragging = isDragging
        )
    }

    val applyVolumeGestureLevel: (Float, Boolean) -> Unit = { newLevel, isDragging ->
        val clamped = newLevel.coerceIn(0f, 1f)
        volumeLevel = clamped
        PlayerGestureHelper.applyDeviceMusicVolume(context, clamped)
        // Keep ExoPlayer software gain at 1.0f unless explicitly muted (<= 1%) so hardware
        // volume buttons and switching movies always stay 100% consistent with device volume.
        playerController.setVolume(if (clamped <= 0.01f) 0f else 1f)
        gestureControlFeedback = GestureControlFeedback(
            type = GestureControlType.VOLUME,
            level = clamped,
            isDragging = isDragging
        )
    }

    // Cinema Screen Lock, Hold-for-2x Speed, and Playback Speed controls
    val playbackSpeedOptions = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
    var isScreenLocked by remember(activeChannel.id) { mutableStateOf(false) }
    var showUnlockHintWhileLocked by remember(activeChannel.id) { mutableStateOf(false) }
    var selectedPlaybackSpeed by remember(activeChannel.id) { mutableFloatStateOf(1.0f) }
    var isHoldingTwoXSpeed by remember(activeChannel.id) { mutableStateOf(false) }
    var speedChangeToastLabel by remember(activeChannel.id) { mutableStateOf<String?>(null) }
    var lastUnmutedVolume by remember { mutableFloatStateOf(0.8f) }

    val formatSpeedLabel: (Float) -> String = { speed ->
        when (speed) {
            0.5f -> "0.5×"
            0.75f -> "0.75×"
            1.0f -> "1×"
            1.25f -> "1.25×"
            1.5f -> "1.5×"
            2.0f -> "2×"
            else -> String.format(Locale.US, "%.2g×", speed)
        }
    }

    val cyclePlaybackSpeed: (Int) -> Unit = { step ->
        if (!activeChannel.isLiveBroadcast) {
            val currentIdx = playbackSpeedOptions.indexOfFirst { kotlin.math.abs(it - selectedPlaybackSpeed) < 0.05f }
                .takeIf { it >= 0 } ?: 2
            val nextIdx = (currentIdx + step + playbackSpeedOptions.size) % playbackSpeedOptions.size
            val nextSpeed = playbackSpeedOptions[nextIdx]
            selectedPlaybackSpeed = nextSpeed
            speedChangeToastLabel = "Speed ${formatSpeedLabel(nextSpeed)}"
        }
    }

    LaunchedEffect(activeChannel.id, activeChannel.isLiveBroadcast, selectedPlaybackSpeed, isHoldingTwoXSpeed, activeExoPlayer) {
        val effectiveSpeed = when {
            activeChannel.isLiveBroadcast -> 1.0f
            isHoldingTwoXSpeed -> 2.0f
            else -> selectedPlaybackSpeed
        }
        runCatching { activeExoPlayer.setPlaybackSpeed(effectiveSpeed) }
    }

    LaunchedEffect(showUnlockHintWhileLocked, isScreenLocked) {
        if (isScreenLocked && showUnlockHintWhileLocked) {
            delay(3_200L)
            showUnlockHintWhileLocked = false
        }
    }

    LaunchedEffect(speedChangeToastLabel) {
        if (speedChangeToastLabel != null) {
            delay(1_400L)
            speedChangeToastLabel = null
        }
    }

    // Show temporary badge ONLY when 5m 30s Swahili Movie intro skip is active for the current server
    var showSwahiliSkipBadge by remember(
        activeChannel.id,
        activeChannel.streamUrl,
        activeChannel.shouldAutoSkipSwahiliMovieIntro
    ) {
        mutableStateOf(activeChannel.shouldAutoSkipSwahiliMovieIntro)
    }
    LaunchedEffect(
        activeChannel.id,
        activeChannel.streamUrl,
        activeChannel.shouldAutoSkipSwahiliMovieIntro,
        showSwahiliSkipBadge
    ) {
        if (showSwahiliSkipBadge && activeChannel.shouldAutoSkipSwahiliMovieIntro) {
            delay(5500)
            showSwahiliSkipBadge = false
        }
    }

    // Auto-dismiss Azam TV language switch notification badge after 2 seconds
    LaunchedEffect(playbackInfo.languageSwitchNotice) {
        if (!playbackInfo.languageSwitchNotice.isNullOrBlank()) {
            delay(2000L)
            playerController.clearLanguageSwitchNotice()
        }
    }

    LaunchedEffect(orientationMode, isTvDevice, isVerticalDramaMode, activeChannel.isLiveBroadcast) {
        if (!isTvDevice) {
            val targetOrientation = when {
                activeChannel.isLiveBroadcast -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                isVerticalDramaMode || orientationMode == PlayerOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else -> orientationMode.activityOrientationConstant
            }
            if (activity != null && activity.requestedOrientation != targetOrientation) {
                view.post {
                    try {
                        if (activity.requestedOrientation != targetOrientation) {
                            activity.requestedOrientation = targetOrientation
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    DisposableEffect(playerController, isTvDevice) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Span whole landscape screen edge-to-edge including camera cutout margins for true full-screen cinema
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window?.let { win ->
                val attrs = win.attributes
                if (attrs.layoutInDisplayCutoutMode !=
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                ) {
                    attrs.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    win.attributes = attrs
                }
            }
        }
        if (!isTvDevice && !isVerticalDramaMode && activity != null &&
            activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE &&
            activity.requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        ) {
            try {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } catch (_: Exception) {
            }
        }

        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        view.post {
            try {
                insetsController?.hide(WindowInsetsCompat.Type.systemBars())
            } catch (_: Exception) {
            }
        }

        onDispose {
            // Save final Continue Watching checkpoint before leaving PlayerScreen (strictly skipped for Midnight)
            if (!activeChannel.isLiveBroadcast && !isMidnightPlayback) {
                val info = playerController.playbackInfo.value
                if (info.duration > 15_000L && info.currentPosition > 5_000L) {
                    com.example.data.NeliWatchProgressManager.recordPlaybackProgress(
                        context = context,
                        id = watchProgressMediaId,
                        title = activeChannel.name,
                        subtitle = activeChannel.description,
                        posterUrl = activeChannel.thumbnailUrl,
                        genre = activeChannel.categories.firstOrNull().orEmpty(),
                        isLiveBroadcast = false,
                        positionMs = info.currentPosition,
                        durationMs = info.duration,
                        streamUrl = activeChannel.streamUrl,
                        seriesId = activeChannel.seriesId,
                        isSeries = isSeriesVod || activeChannel.seriesId.isNotBlank(),
                        isMidnightContent = isMidnightPlayback
                    )
                }
            }
            if (ownsController) {
                playerController.release()
            }
            window?.let { win ->
                val attrs = win.attributes
                if (attrs.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    attrs.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    win.attributes = attrs
                }
            }
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
            val desiredExitOrientation = when {
                isTvDevice -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                isTablet -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            try {
                if (activity != null && activity.requestedOrientation != desiredExitOrientation) {
                    activity.requestedOrientation = desiredExitOrientation
                }
            } catch (_: Exception) {
            }
            window?.decorView?.post {
                try {
                    window.decorView.scrollTo(0, 0)
                    window.decorView.translationY = 0f
                    insetsController?.apply {
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    var attachedPlayerView by remember { mutableStateOf<PlayerView?>(null) }
    val isAdCurrentlyDisplaying by com.example.ads.NeliAdManager.isAdCurrentlyDisplaying.collectAsState()

    // Release hardware MediaCodec while a full-screen AdMob video ad is displayed and cleanly re-attach after dismissal
    LaunchedEffect(isAdCurrentlyDisplaying, playerController) {
        if (isAdCurrentlyDisplaying) {
            playerController.pauseForAdBreak()
        } else if (playerController.isAdPausedForBreak()) {
            attachedPlayerView?.let { pv ->
                pv.player = null
                pv.player = activeExoPlayer
            }
            if (activeChannel.isLiveBroadcast) {
                playerController.reconnectLiveEdgeBehind()
            } else {
                playerController.resumeVodFromPreRoll()
            }
        }
    }

    DisposableEffect(lifecycleOwner, playerController, orientationMode) {
        var wasPausedByLifecycle = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    // Live TV has NO Picture-in-Picture: immediately pause & suspend when user leaves the app
                    if (activeChannel.isLiveBroadcast) {
                        wasPausedByLifecycle = true
                        playerController.setBackgroundLoadingState(
                            isBackgroundLoading = true,
                            isPictureInPicture = false
                        )
                        playerController.suspendPlaybackAndReleaseCodec()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    // Live TV never stays in PiP; VOD only stays active if OS PiP is active
                    if (!activeChannel.isLiveBroadcast && activity?.isInPictureInPictureMode == true) {
                        playerController.setBackgroundLoadingState(
                            isBackgroundLoading = false,
                            isPictureInPicture = true
                        )
                    } else {
                        wasPausedByLifecycle = true
                        playerController.setBackgroundLoadingState(
                            isBackgroundLoading = true,
                            isPictureInPicture = false
                        )
                        playerController.suspendPlaybackAndReleaseCodec()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    val inPip = !activeChannel.isLiveBroadcast && activity?.isInPictureInPictureMode == true
                    playerController.setBackgroundLoadingState(
                        isBackgroundLoading = false,
                        isPictureInPicture = inPip
                    )
                    if (!inPip && !isTvDevice) {
                        val targetOrientation = if (isVerticalDramaMode) {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        } else {
                            orientationMode.activityOrientationConstant
                        }
                        if (activity != null && activity.requestedOrientation != targetOrientation) {
                            activity.requestedOrientation = targetOrientation
                        }
                    }
                    if (wasPausedByLifecycle) {
                        wasPausedByLifecycle = false
                        // Re-attach video surface cleanly before resuming after MediaCodec suspension
                        attachedPlayerView?.let { pv ->
                            pv.player = null
                            pv.player = activeExoPlayer
                        }
                        if (!com.example.ads.NeliAdManager.isAdCurrentlyDisplaying.value) {
                            playerController.resumePlaybackAfterCodecSuspend()
                        }
                    }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    if (ownsController) {
                        playerController.release()
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val handleExit: () -> Unit = {
        when {
            isScreenLocked -> {
                showUnlockHintWhileLocked = true
            }
            showVodQualityCard -> showVodQualityCard = false
            showVodSoundCard -> showVodSoundCard = false
            isSettingsDrawerOpen -> isSettingsDrawerOpen = false
            isEpisodeDrawerOpen -> isEpisodeDrawerOpen = false
            else -> {
                // Detach fullscreen PlayerView surface cleanly, then pop screen immediately on frame 0
                attachedPlayerView?.let { pv ->
                    pv.player = null
                }
                onBack()
                // Request portrait orientation right away without blocking UI state transition
                try {
                    val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
                    val desiredExitOrientation = when {
                        isTvDevice -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        isTablet -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    if (activity != null && activity.requestedOrientation != desiredExitOrientation) {
                        activity.requestedOrientation = desiredExitOrientation
                    }
                } catch (_: Exception) {
                }
                if (ownsController) {
                    val decor = activity?.window?.decorView
                    if (decor != null) {
                        decor.post {
                            try {
                                playerController.release()
                            } catch (_: Exception) {
                            }
                        }
                    } else {
                        playerController.release()
                    }
                }
            }
        }
    }

    BackHandler(onBack = handleExit)

    if (isVerticalDramaMode) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VerticalDramaPlayerOverlay(
                seriesMedia = activeSeriesMedia,
                seriesTitle = seriesTitlePrefix.ifBlank { activeChannel.name },
                allEpisodes = seriesEpisodes,
                activeChannel = activeChannel,
                playerController = playerController,
                uiState = uiState,
                playbackInfo = playbackInfo,
                isTvDevice = isTvDevice,
                isSavedToWatchLater = isSavedToWatchLater,
                downloadedIds = downloadedIds,
                onToggleWatchLater = { onToggleWatchLater(activeSeriesMedia) },
                onDownloadWholeSeries = {
                    val episodesToSave = if (seriesEpisodes.isNotEmpty()) {
                        seriesEpisodes
                    } else {
                        listOf(
                            EpisodeItem(
                                id = activeChannel.id,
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
                    onDownloadWholeSeries(activeSeriesMedia, episodesToSave)
                },
                onDownloadSelectedEpisodes = { selectedEpisodes ->
                    when {
                        selectedEpisodes.size == 1 -> onDownloadEpisode(selectedEpisodes.first())
                        selectedEpisodes.size > 1 -> onDownloadWholeSeries(activeSeriesMedia, selectedEpisodes)
                    }
                },
                onOpenEpisodesDrawer = { isEpisodeDrawerOpen = true },
                onEnterPipMode = { onEnterPipMode?.invoke() },
                onBack = handleExit,
                modifier = Modifier.fillMaxSize()
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = isSeriesVod && isEpisodeDrawerOpen,
                enter = fadeIn(androidx.compose.animation.core.tween(80)),
                exit = fadeOut(androidx.compose.animation.core.tween(70)),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                InPlayerEpisodesDrawer(
                    seriesTitle = seriesTitlePrefix,
                    episodes = seriesEpisodes,
                    currentEpisodeId = currentEpisodeItem?.id.orEmpty(),
                    onSelectEpisode = { selectedEp ->
                        playerController.switchChannel(selectedEp.toPlayableChannel(seriesTitlePrefix))
                        isEpisodeDrawerOpen = false
                    },
                    onClose = { isEpisodeDrawerOpen = false }
                )
            }
        }
        return
    }

    LaunchedEffect(
        areControlsVisible,
        playbackInfo.isPlaying,
        uiState,
        isScrubbing,
        isEpisodeDrawerOpen,
        isSettingsDrawerOpen,
        showVodQualityCard,
        showVodSoundCard
    ) {
        if (areControlsVisible &&
            !isScrubbing &&
            !isEpisodeDrawerOpen &&
            !isSettingsDrawerOpen &&
            !showVodQualityCard &&
            !showVodSoundCard &&
            playbackInfo.isPlaying &&
            uiState is PlayerUiState.Ready
        ) {
            delay(4000)
            areControlsVisible = false
        }
    }

    val allLiveChannels by com.example.data.ChannelRepository.liveChannelsFlow.collectAsState()
    val allMediaCatalog by MediaContentRepository.mediaCatalog.collectAsState()
    var selectedPortraitCategory by remember(activeChannel.category) {
        mutableStateOf("All")
    }

    val tvPlayerRootFocusRequester = remember { FocusRequester() }
    val tvRetryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isTvDevice, activeChannel.id, uiState is PlayerUiState.Error) {
        try {
            if (isTvDevice && uiState is PlayerUiState.Error) {
                tvRetryFocusRequester.requestFocus()
            } else {
                tvPlayerRootFocusRequester.requestFocus()
            }
        } catch (_: Exception) {
        }
    }

    val switchLiveChannelByOffset: (Int) -> Unit = { offset ->
        if (activeChannel.isLiveBroadcast && allLiveChannels.size > 1) {
            val idx = allLiveChannels.indexOfFirst { it.id == activeChannel.id }
            val nextIdx = if (idx >= 0) {
                (idx + offset + allLiveChannels.size) % allLiveChannels.size
            } else {
                0
            }
            val nextCh = allLiveChannels[nextIdx]
            if (nextCh.id != activeChannel.id) {
                playerController.switchChannel(nextCh)
                areControlsVisible = true
            }
        }
    }

    var isFullscreenDirectOverlayActive by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isPortraitYoutubeMode) NeliBackground else Color.Black)
            .then(if (isPortraitYoutubeMode) Modifier.statusBarsPadding() else Modifier)
            .focusRequester(tvPlayerRootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                // Desktop / PC / External Keyboard shortcuts for Phone, Tablet, Chromebook & PC Emulators
                if (!isTvDevice) {
                    if (keyEvent.type != KeyEventType.KeyUp) {
                        return@onPreviewKeyEvent false
                    }
                    return@onPreviewKeyEvent when (keyEvent.key) {
                        Key.Escape -> {
                            if (isScreenLocked) {
                                isScreenLocked = false
                                showUnlockHintWhileLocked = false
                                areControlsVisible = true
                            } else {
                                handleExit()
                            }
                            true
                        }
                        Key.Spacebar, Key.K, Key.MediaPlayPause -> {
                            if (!activeChannel.isLiveBroadcast) {
                                triggerDoubleTapSeek(DoubleTapZone.CENTER_TOGGLE, 0.5f, 0.5f)
                                areControlsVisible = true
                                true
                            } else false
                        }
                        Key.DirectionLeft, Key.J, Key.MediaRewind -> {
                            if (!activeChannel.isLiveBroadcast) {
                                triggerDoubleTapSeek(DoubleTapZone.LEFT_REWIND, 0.25f, 0.5f)
                                true
                            } else false
                        }
                        Key.DirectionRight, Key.L, Key.MediaFastForward -> {
                            if (!activeChannel.isLiveBroadcast) {
                                triggerDoubleTapSeek(DoubleTapZone.RIGHT_FORWARD, 0.75f, 0.5f)
                                true
                            } else false
                        }
                        Key.DirectionUp -> {
                            val nextVol = (volumeLevel + 0.1f).coerceIn(0f, 1f)
                            if (nextVol > 0.02f) lastUnmutedVolume = nextVol
                            applyVolumeGestureLevel(nextVol, false)
                            true
                        }
                        Key.DirectionDown -> {
                            val nextVol = (volumeLevel - 0.1f).coerceIn(0f, 1f)
                            if (nextVol > 0.02f) lastUnmutedVolume = nextVol
                            applyVolumeGestureLevel(nextVol, false)
                            true
                        }
                        Key.M -> {
                            val nextVol = if (volumeLevel > 0.02f) {
                                lastUnmutedVolume = volumeLevel
                                0f
                            } else {
                                lastUnmutedVolume.coerceIn(0.35f, 1f)
                            }
                            applyVolumeGestureLevel(nextVol, false)
                            true
                        }
                        Key.LeftBracket -> {
                            if (!activeChannel.isLiveBroadcast) {
                                cyclePlaybackSpeed(-1)
                                true
                            } else false
                        }
                        Key.RightBracket -> {
                            if (!activeChannel.isLiveBroadcast) {
                                cyclePlaybackSpeed(1)
                                true
                            } else false
                        }
                        Key.F -> {
                            resizeMode = when (resizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            }
                            true
                        }
                        else -> false
                    }
                }
                // While the 5-second TV sponsor overlay is showing, make it 100% unclickable/non-interactive:
                // only Back/Escape exits the player; OK/Enter/Play/Seek/D-pad do nothing until auto-skip completes.
                if (isFullscreenDirectOverlayActive) {
                    if (keyEvent.type == KeyEventType.KeyUp && (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)) {
                        handleExit()
                    }
                    return@onPreviewKeyEvent true
                }
                if (keyEvent.type == KeyEventType.KeyDown) {
                    val typedDigit = when (keyEvent.key) {
                        Key.Zero, Key.NumPad0 -> 0
                        Key.One, Key.NumPad1 -> 1
                        Key.Two, Key.NumPad2 -> 2
                        Key.Three, Key.NumPad3 -> 3
                        Key.Four, Key.NumPad4 -> 4
                        Key.Five, Key.NumPad5 -> 5
                        Key.Six, Key.NumPad6 -> 6
                        Key.Seven, Key.NumPad7 -> 7
                        Key.Eight, Key.NumPad8 -> 8
                        Key.Nine, Key.NumPad9 -> 9
                        else -> null
                    }
                    if (typedDigit != null) {
                        com.example.ui.tv.NeliTvRemoteNumberController.onDigitPressed(typedDigit)
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (keyEvent.type != KeyEventType.KeyUp) {
                    return@onPreviewKeyEvent false
                }
                if (com.example.ui.tv.NeliTvRemoteNumberController.state.value.isActive) {
                    when (keyEvent.key) {
                        Key.Back, Key.Escape -> {
                            com.example.ui.tv.NeliTvRemoteNumberController.cancelIfActive()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (com.example.ui.tv.NeliTvRemoteNumberController.commitNowIfActive()) {
                                return@onPreviewKeyEvent true
                            }
                        }
                        else -> Unit
                    }
                }
                when (keyEvent.key) {
                    Key.Back, Key.Escape -> {
                        handleExit()
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> {
                        when {
                            uiState is PlayerUiState.Error -> {
                                playerController.retry()
                                true
                            }
                            !activeChannel.isLiveBroadcast -> {
                                playerController.togglePlayPause()
                                areControlsVisible = true
                                true
                            }
                            else -> {
                                areControlsVisible = !areControlsVisible
                                true
                            }
                        }
                    }
                    Key.DirectionLeft, Key.MediaRewind -> {
                        if (!activeChannel.isLiveBroadcast) {
                            playerController.seekRelative(-10_000L)
                            areControlsVisible = true
                            true
                        } else if (!areControlsVisible) {
                            switchLiveChannelByOffset(-1)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight, Key.MediaFastForward -> {
                        if (!activeChannel.isLiveBroadcast) {
                            playerController.seekRelative(10_000L)
                            areControlsVisible = true
                            true
                        } else if (!areControlsVisible) {
                            switchLiveChannelByOffset(1)
                            true
                        } else {
                            false
                        }
                    }
                    Key.ChannelUp, Key.PageUp -> {
                        if (activeChannel.isLiveBroadcast) {
                            switchLiveChannelByOffset(1)
                            true
                        } else false
                    }
                    Key.ChannelDown, Key.PageDown -> {
                        if (activeChannel.isLiveBroadcast) {
                            switchLiveChannelByOffset(-1)
                            true
                        } else false
                    }
                    Key.DirectionUp -> {
                        if (!areControlsVisible && activeChannel.isLiveBroadcast) {
                            switchLiveChannelByOffset(1)
                            true
                        } else {
                            areControlsVisible = true
                            false
                        }
                    }
                    Key.DirectionDown -> {
                        if (!areControlsVisible && activeChannel.isLiveBroadcast) {
                            switchLiveChannelByOffset(-1)
                            true
                        } else {
                            areControlsVisible = true
                            false
                        }
                    }
                    else -> false
                }
            }
            .testTag("player_screen")
    ) {
        // Video Player Container:
        // - Full-Screen Landscape by default when opening any channel or movie
        // - Responsive 16:9 YouTube-style top player when the user clicks Portrait mode
        Box(
            modifier = if (isPortraitYoutubeMode) {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
                    .testTag("player_youtube_video_box")
            } else {
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            }
        ) {
            val effectiveResizeMode = if (isPortraitYoutubeMode && resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL) {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            } else {
                resizeMode
            }
            AndroidView(
                factory = { ctx ->
                    val layoutResId = if (isTvDevice) {
                        com.example.R.layout.neli_surface_player_view
                    } else {
                        com.example.R.layout.neli_texture_player_view
                    }
                    val playerView = try {
                        android.view.LayoutInflater.from(ctx)
                            .inflate(layoutResId, null, false) as PlayerView
                    } catch (_: Throwable) {
                        PlayerView(ctx)
                    }
                    playerView.apply {
                        useController = false
                        keepScreenOn = true
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(false)
                        this.resizeMode = effectiveResizeMode
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        this.player = activeExoPlayer
                    }.also { pv ->
                        attachedPlayerView = pv
                    }
                },
                update = { playerView ->
                    if (attachedPlayerView !== playerView) {
                        attachedPlayerView = playerView
                    }
                    if (playerView.player != activeExoPlayer) {
                        playerView.player = activeExoPlayer
                    }
                    if (playerView.resizeMode != effectiveResizeMode) {
                        playerView.resizeMode = effectiveResizeMode
                    }
                },
                onRelease = { playerView ->
                    if (attachedPlayerView === playerView) {
                        attachedPlayerView = null
                    }
                    playerView.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // Always-On Live Stream Freeze / Stall Auto-Fix Watchdog (NEVER auto-resumes user-paused Movies, Series, or Adult!)
            LaunchedEffect(activeChannel.id) {
                if (activeChannel.isLiveBroadcast &&
                    !activeExoPlayer.isPlaying &&
                    !playerController.isAdPausedForBreak() &&
                    !com.example.ads.NeliAdManager.isAdCurrentlyDisplaying.value
                ) {
                    activeExoPlayer.playWhenReady = true
                    activeExoPlayer.play()
                }
                var watchdogIteration = 0
                while (true) {
                    delay(900L)
                    watchdogIteration++
                    val adBlockingPlayback = playerController.isAdPausedForBreak() ||
                        com.example.ads.NeliAdManager.isAdCurrentlyDisplaying.value
                    // Only auto-resume Live TV streams if they dropped into IDLE or lost playWhenReady unexpectedly.
                    // Movies, Series & Adult VOD MUST stay paused whenever the user pauses them!
                    if (activeChannel.isLiveBroadcast &&
                        !adBlockingPlayback &&
                        watchdogIteration % 4 == 0 &&
                        !activeExoPlayer.isPlaying &&
                        (!activeExoPlayer.playWhenReady || activeExoPlayer.playbackState == Player.STATE_IDLE)
                    ) {
                        if (!activeExoPlayer.playWhenReady) {
                            activeExoPlayer.playWhenReady = true
                        }
                        if (activeExoPlayer.playbackState == Player.STATE_IDLE) {
                            activeExoPlayer.prepare()
                        }
                        activeExoPlayer.play()
                    }

                    if (!adBlockingPlayback && activeChannel.isLiveBroadcast) {
                        playerController.checkAndAutoFixLiveStreamStall()
                    }
                    com.example.data.NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
                    val isNowLocked = com.example.data.NeliAdminManager.isChannelLockedForUser(
                        channelId = activeChannel.id,
                        channelObj = activeChannel,
                        currentUser = null,
                        context = context
                    )
                    if (isNowLocked) {
                        playerController.pause()
                        handleExit()
                        break
                    }
                }
            }

            // Sync active channel to connected Google Cast / Smart TV device
            LaunchedEffect(
                activeChannel.id,
                playbackInfo.activeAudioLanguage,
                connectedCastDevice?.id
            ) {
                if (connectedCastDevice != null) {
                    com.example.player.NeliCastManager.updateCastingChannel(
                        channel = activeChannel,
                        context = context
                    )
                }
            }

            if (showCastDialog) {
                NeliCastModalSheet(
                    availableChannels = com.example.data.ChannelRepository.getPrioritizedAllChannels(),
                    currentChannel = activeChannel,
                    currentUser = null,
                    onDismiss = { showCastDialog = false },
                    onSelectChannelToWatchAndCast = { selectedCh ->
                        if (connectedCastDevice != null) {
                            com.example.player.NeliCastManager.startCastingMedia(
                                channel = selectedCh,
                                currentUser = null,
                                context = context
                            )
                            activeExoPlayer.pause()
                        } else {
                            playerController.switchChannel(selectedCh)
                        }
                    }
                )
            }

            // Interactive Gesture Surface:
            // - Single Tap: Toggle overlay controls
            // - Double Tap Left / Right: Custom 10s backward / forward seek with cumulative multi-tap counter
            // - Double Tap Center: Toggle Play/Pause (or sync live edge)
            // - Vertical Drag Left / Right: Brightness (left) and Volume (right) HUD control
            PlayerGestureTouchSurface(
                isLiveBroadcast = activeChannel.isLiveBroadcast,
                activeSeekFeedback = doubleTapSeekFeedback,
                isScreenLocked = isScreenLocked,
                onLockedScreenTap = {
                    showUnlockHintWhileLocked = !showUnlockHintWhileLocked
                },
                onLongPressSpeedStart = {
                    if (!activeChannel.isLiveBroadcast && !isScreenLocked) {
                        isHoldingTwoXSpeed = true
                        areControlsVisible = false
                    }
                },
                onLongPressSpeedEnd = {
                    isHoldingTwoXSpeed = false
                },
                onSingleTapToggleControls = {
                    when {
                        isSettingsDrawerOpen -> isSettingsDrawerOpen = false
                        isEpisodeDrawerOpen -> isEpisodeDrawerOpen = false
                        else -> areControlsVisible = !areControlsVisible
                    }
                },
                onDoubleTapSeek = { zone, normX, normY ->
                    when {
                        isSettingsDrawerOpen -> isSettingsDrawerOpen = false
                        isEpisodeDrawerOpen -> isEpisodeDrawerOpen = false
                        else -> triggerDoubleTapSeek(zone, normX, normY)
                    }
                },
                onVerticalGestureStart = { gestureType ->
                    val startLvl = if (gestureType == GestureControlType.BRIGHTNESS) {
                        val liveBrightness = PlayerGestureHelper.readInitialScreenBrightness(activity, context)
                        brightnessLevel = liveBrightness
                        liveBrightness
                    } else {
                        val liveVol = PlayerGestureHelper.readCurrentAudioVolume(context, volumeLevel)
                        volumeLevel = liveVol
                        liveVol
                    }
                    gestureControlFeedback = GestureControlFeedback(
                        type = gestureType,
                        level = startLvl,
                        isDragging = true
                    )
                },
                onVerticalGestureDelta = { gestureType, dragDeltaPx, containerHeightPx ->
                    if (gestureType == GestureControlType.BRIGHTNESS) {
                        val updated = PlayerGestureHelper.computeUpdatedGestureLevel(
                            currentLevel = brightnessLevel,
                            verticalDragDeltaPx = dragDeltaPx,
                            containerHeightPx = containerHeightPx
                        )
                        applyBrightnessGestureLevel(updated, true)
                    } else {
                        val updated = PlayerGestureHelper.computeUpdatedGestureLevel(
                            currentLevel = volumeLevel,
                            verticalDragDeltaPx = dragDeltaPx,
                            containerHeightPx = containerHeightPx
                        )
                        applyVolumeGestureLevel(updated, true)
                    }
                },
                onVerticalGestureEnd = {
                    gestureControlFeedback = gestureControlFeedback?.copy(
                        isDragging = false,
                        triggerToken = System.nanoTime()
                    )
                }
            )

            // Swahili Narrated Movie 5:30 Auto-Skip Notification Pill
            androidx.compose.animation.AnimatedVisibility(
                visible = showSwahiliSkipBadge && activeChannel.shouldAutoSkipSwahiliMovieIntro,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 56.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xEE10B981))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("swahili_movie_autoskip_badge"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Auto-Skipped to 05:30 • Swahili Intro Skipped",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Compact "Tap for sound" chip if playback starts or becomes muted
            androidx.compose.animation.AnimatedVisibility(
                visible = !isScreenLocked &&
                    uiState is PlayerUiState.Ready &&
                    (playbackInfo.isMuted || playbackInfo.volume <= 0.01f),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 16.dp, top = 56.dp)
            ) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC120624))
                        .border(1.dp, NeliMagenta.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                        .clickable {
                            if (playbackInfo.isMuted) {
                                playerController.toggleMute()
                            } else {
                                playerController.setVolume(1.0f)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("tap_for_sound_chip"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Tap for sound",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Tap for sound",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Clean minimal Episode Next / Previous transition cue
            androidx.compose.animation.AnimatedVisibility(
                visible = episodeSwitchCue != null,
                enter = fadeIn(tween(130)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
            ) {
                episodeSwitchCue?.let { cueText ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xCC0A1022))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("episode_switch_cue_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            tint = com.example.ui.theme.NeliWarmOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = cueText,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Overlay Controls (Hidden cleanly while Screen Lock is active)
            androidx.compose.animation.AnimatedVisibility(
                visible = !isScreenLocked && (areControlsVisible || uiState !is PlayerUiState.Ready),
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(180))
            ) {
                val isVodPlayback = !activeChannel.isLiveBroadcast
                val controlPillBg = Color(0x7A0A1022)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x52000000))
                ) {
                    // Top Bar: Back + Title on Left, Small Responsive Scrollable Action Pills on Right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        if (isVodPlayback) Color(0xCC000000) else Color(0xE614052B),
                                        Color.Transparent
                                    )
                                )
                            )
                            .then(
                                if (isPortraitYoutubeMode) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout)
                            )
                            .padding(
                                horizontal = if (isPortraitYoutubeMode) 10.dp else 14.dp,
                                vertical = if (isPortraitYoutubeMode) 8.dp else 10.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            IconButton(
                                onClick = handleExit,
                                modifier = Modifier
                                    .testTag("player_back_button")
                                    .tvPlayerControlFocus(shape = CircleShape, onClick = handleExit)
                                    .size(if (isPortraitYoutubeMode) 34.dp else 38.dp)
                                    .clip(CircleShape)
                                    .background(controlPillBg)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Column(modifier = Modifier.widthIn(max = if (isPortraitYoutubeMode) 160.dp else 260.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = activeChannel.name,
                                        color = Color.White,
                                        fontSize = if (isPortraitYoutubeMode) 13.sp else 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isSeriesVod) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(NeliMagenta)
                                                .padding(horizontal = 5.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "VOD",
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (isSeriesVod) {
                                        "SERIES VOD • ${playbackInfo.connectionLabel.uppercase()}"
                                    } else if (isOfflineSavedPlayback) {
                                        "OFFLINE • ${activeChannel.category}"
                                    } else {
                                        "${activeChannel.category} • ${playbackInfo.connectionLabel.uppercase()}"
                                    },
                                    color = NeliGenreCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            // In-Player VOD Episode Switcher Button (for Series)
                            if (isSeriesVod) {
                                Box(
                                    modifier = Modifier
                                        .testTag("player_episodes_drawer_button")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(NeliMagenta)
                                        .clickable {
                                            isEpisodeDrawerOpen = !isEpisodeDrawerOpen
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.VideoLibrary,
                                            contentDescription = "Episodes VOD",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (currentEpisodeItem != null) {
                                                "S${currentEpisodeItem.seasonNumber}:E${currentEpisodeItem.episodeNumber}"
                                            } else {
                                                "Episodes (${seriesEpisodes.size})"
                                            },
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            // Small Responsive Auto Quality Control Pill (Live TV top bar; VOD uses bottom Audio & Quality pill)
                            if (!isVodPlayback) {
                                Box(
                                    modifier = Modifier
                                        .testTag("quality_mode_button")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xAA2B1055))
                                        .border(
                                            1.dp,
                                            if (playbackInfo.isDynamicallyDownscaled) NeliGenreCyan else NeliMagenta.copy(alpha = 0.6f),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { playerController.cycleNetworkQualityMode() }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.NetworkCell,
                                            contentDescription = "Auto Quality Control",
                                            tint = NeliGenreCyan,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        val qualitySummary = if (playbackInfo.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
                                            if (playbackInfo.adaptiveQualityTier == com.example.player.AdaptiveQualityTier.LOW_BANDO_240P) {
                                                "Low Data"
                                            } else {
                                                "Auto ${playbackInfo.adaptiveQualityTier.badgeLabel}"
                                            }
                                        } else {
                                            playbackInfo.networkMode.label
                                        }
                                        Text(
                                            text = qualitySummary,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }


                            // Azam TV Language Switcher Button: Instant 1-Tap Toggle between Kiswahili and English
                            if (activeChannel.isAzamTvChannel) {
                                val isEng = playbackInfo.activeAudioLanguage == "en"
                                val activeLangLabel = if (isEng) "ENG" else "KISW"
                                Box(
                                    modifier = Modifier
                                        .testTag("player_azam_language_button")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isEng) NeliMagenta else Color(0xCC122238)
                                        )
                                        .border(
                                            1.dp,
                                            if (isEng) NeliMagenta else NeliGenreCyan,
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            // Instant 1-tap language toggle directly without popup modal
                                            val nextLang = if (isEng) "sw" else "en"
                                            playerController.selectAudioTrackLanguage(nextLang)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Language,
                                            contentDescription = "Badilisha Lugha",
                                            tint = if (isEng) Color.White else NeliGenreCyan,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = activeLangLabel,
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            // VOD Playback Speed Cycle Pill (0.5x..2x; Hold screen anywhere for temporary 2x)
                            if (isVodPlayback) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("player_playback_speed_button")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selectedPlaybackSpeed != 1.0f) NeliMagenta.copy(alpha = 0.85f) else Color(0x991A0D2E))
                                        .border(
                                            1.dp,
                                            if (selectedPlaybackSpeed != 1.0f) NeliMagenta else Color(0x55FFFFFF),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable { cyclePlaybackSpeed(1) }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Speed,
                                            contentDescription = "Playback Speed",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = formatSpeedLabel(selectedPlaybackSpeed),
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }

                            // Screen Lock Pill (Blocks accidental touches & swipes; tap screen to reveal Unlock)
                            if (!isTvDevice) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("player_screen_lock_button")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x991A0D2E))
                                        .border(1.dp, NeliGenreCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                        .clickable {
                                            isScreenLocked = true
                                            showUnlockHintWhileLocked = true
                                            areControlsVisible = false
                                            isSettingsDrawerOpen = false
                                            isEpisodeDrawerOpen = false
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Lock screen controls",
                                            tint = NeliGenreCyan,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Lock",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            // Share HTTPS Web Link Pill (opens Android Share Sheet with https://neliplay.ai.studio/watch/... or /live/...)
                            if (!isTvDevice) {
                                Box(
                                    modifier = Modifier
                                        .testTag("player_share_button")
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x991A0D2E))
                                        .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(14.dp))
                                        .clickable {
                                            val mediaForShare = activeSeriesMedia
                                            if (!activeChannel.isLiveBroadcast && mediaForShare != null) {
                                                val resumeSec = (playbackInfo.currentPosition / 1_000L).takeIf { it > 5L }
                                                com.example.data.NeliDeepLinkManager.shareMediaContent(
                                                    context = context,
                                                    media = mediaForShare,
                                                    episodeNumber = currentEpisodeItem?.episodeNumber,
                                                    seasonNumber = currentEpisodeItem?.seasonNumber,
                                                    resumeSeconds = resumeSec
                                                )
                                            } else {
                                                com.example.data.NeliDeepLinkManager.shareLiveChannel(
                                                    context = context,
                                                    channel = activeChannel
                                                )
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = "Share NeliPlay link",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Share",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Center Area — YouTube-style: full loading card ONLY on channel start;
                    // mid-stream quality adjustments & short network hiccups buffer silently in the background!
                    var hasStartedPlayingForChannel by remember(activeChannel.id) { mutableStateOf(false) }
                    LaunchedEffect(activeChannel.id, uiState) {
                        if (uiState is PlayerUiState.Ready) {
                            hasStartedPlayingForChannel = true
                        }
                    }
                    val isTvPlayerDevice = remember(context) {
                        com.example.ui.tv.NeliTvDetector.isTelevision(context)
                    }
                    var showSubtleStallIndicator by remember(activeChannel.id) { mutableStateOf(false) }
                    LaunchedEffect(activeChannel.id, uiState, hasStartedPlayingForChannel) {
                        if (hasStartedPlayingForChannel && uiState is PlayerUiState.Buffering) {
                            showSubtleStallIndicator = false
                            // Wait silently in background (2.8s on TV, 2.2s on mobile) before showing any indicator
                            kotlinx.coroutines.delay(if (isTvPlayerDevice) 2_800L else 2_200L)
                            showSubtleStallIndicator = true
                        } else {
                            showSubtleStallIndicator = false
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (val state = uiState) {
                            is PlayerUiState.Loading, is PlayerUiState.Buffering -> {
                                val isInitialChannelStart = !hasStartedPlayingForChannel || state is PlayerUiState.Loading
                                if (isInitialChannelStart) {
                                    var loadPercent by remember(activeChannel.id, state is PlayerUiState.Loading) {
                                        mutableIntStateOf(if (state is PlayerUiState.Loading) 12 else 48)
                                    }
                                    LaunchedEffect(activeChannel.id, state) {
                                        while (loadPercent < 96) {
                                            kotlinx.coroutines.delay(if (loadPercent < 65) 140L else 320L)
                                            loadPercent = (loadPercent + if (loadPercent < 60) 7 else 3).coerceAtMost(96)
                                        }
                                    }
                                    val previewLogoUrl = remember(activeChannel.id, activeChannel.thumbnailUrl) {
                                        com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(activeChannel)
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Color(0xCC120624))
                                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                            .padding(horizontal = 18.dp, vertical = 14.dp)
                                            .widthIn(min = 190.dp, max = 280.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isPortraitYoutubeMode) 40.dp else 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF1F1235)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (previewLogoUrl.isNotBlank()) {
                                                    SubcomposeAsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(previewLogoUrl)
                                                            .crossfade(true)
                                                            .build(),
                                                        contentDescription = activeChannel.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                CircularProgressIndicator(
                                                    color = NeliMagenta,
                                                    strokeWidth = 2.5.dp,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = activeChannel.name,
                                                    color = Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val epgLine = buildString {
                                                    if (activeChannel.currentProgram.isNotBlank()) {
                                                        append(activeChannel.currentProgram)
                                                        if (activeChannel.nextProgram.isNotBlank()) {
                                                            append(" • Inayofuata: ")
                                                            append(activeChannel.nextProgram)
                                                        }
                                                    }
                                                }
                                                val subtitle = epgLine.ifBlank {
                                                    "Inafungua chaneli..."
                                                }
                                                Text(
                                                    text = subtitle,
                                                    color = Color(0xFFD0C4E8),
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "$loadPercent%",
                                                color = NeliMagenta,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { loadPercent / 100f },
                                            color = NeliMagenta,
                                            trackColor = Color.White.copy(alpha = 0.18f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                } else if (playbackInfo.isReconnecting || showSubtleStallIndicator) {
                                    // Small "Reconnecting…" overlay during silent recovery, or slow-connection buffering pill
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(Color(0xCC120624))
                                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                            .testTag(
                                                if (playbackInfo.isReconnecting) "reconnecting_overlay_pill"
                                                else "slow_connection_buffering_pill"
                                            )
                                    ) {
                                        CircularProgressIndicator(
                                            color = NeliMagenta,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (playbackInfo.isReconnecting) {
                                                "Reconnecting…"
                                            } else {
                                                "Buffering — your connection is slow"
                                            },
                                            color = Color.White.copy(alpha = 0.95f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            is PlayerUiState.Error -> {
                                if (isOfflineSavedPlayback) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (activeChannel.thumbnailUrl.isNotBlank()) {
                                            SubcomposeAsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(activeChannel.thumbnailUrl)
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = activeChannel.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(Color(0xDD14052B))
                                                .border(1.dp, Color(0xFF10B981), RoundedCornerShape(16.dp))
                                                .padding(14.dp)
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = Color(0xFF10B981),
                                                    modifier = Modifier.size(32.dp)
                                                )
                                                Text(
                                                    text = "${activeChannel.name} • Offline Mode",
                                                    color = Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                                Text(
                                                    text = "Playing from phone internal storage",
                                                    color = NeliGenreCyan,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(NeliCardPurple)
                                            .border(1.dp, NeliMagenta.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ErrorOutline,
                                                contentDescription = "Error",
                                                tint = NeliMagenta,
                                                modifier = Modifier.size(32.dp)
                                            )
                                            Text(
                                                text = if (state.userFriendlyMessage.isNotBlank()) {
                                                    state.userFriendlyMessage
                                                } else {
                                                    "Kuna shida ya mtandao kwa sasa jaribu tena baadae"
                                                },
                                                color = Color.White,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Button(
                                                    onClick = { playerController.retry() },
                                                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .focusRequester(tvRetryFocusRequester)
                                                        .tvButtonGrow(
                                                            shape = RoundedCornerShape(10.dp),
                                                            onClick = { playerController.retry() }
                                                        )
                                                        .testTag("retry_stream_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Refresh,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "Jaribu Tena",
                                                        color = Color.White,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }

                                                OutlinedButton(
                                                    onClick = handleExit,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.tvButtonGrow(
                                                        shape = RoundedCornerShape(10.dp),
                                                        onClick = handleExit
                                                    )
                                                ) {
                                                    Text(
                                                        text = "Rudi",
                                                        color = Color.White,
                                                        fontSize = 12.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            is PlayerUiState.Ready -> {
                                if (areControlsVisible && !activeChannel.isLiveBroadcast) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(if (isPortraitYoutubeMode) 18.dp else 30.dp)
                                    ) {
                                        if (isSeriesVod && previousEpisode != null) {
                                            val playPrevAction = {
                                                episodeSwitchCue = "Previous • S${previousEpisode.seasonNumber} E${previousEpisode.episodeNumber}"
                                                episodeSwitchCueToken = System.nanoTime()
                                                playerController.switchChannel(previousEpisode.toPlayableChannel(seriesTitlePrefix))
                                            }
                                            IconButton(
                                                onClick = playPrevAction,
                                                modifier = Modifier
                                                    .testTag("previous_episode_button")
                                                    .tvPlayerControlFocus(shape = CircleShape, onClick = playPrevAction)
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0x73000000))
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.SkipPrevious,
                                                    contentDescription = "Previous Episode",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }

                                        val rewindAction = {
                                            triggerDoubleTapSeek(DoubleTapZone.LEFT_REWIND, 0.22f, 0.5f)
                                        }
                                        IconButton(
                                            onClick = rewindAction,
                                            modifier = Modifier
                                                .testTag("seek_rewind_button")
                                                .tvPlayerControlFocus(shape = CircleShape, onClick = rewindAction)
                                                .size(if (isPortraitYoutubeMode) 48.dp else 52.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x73000000))
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Replay10,
                                                contentDescription = "Rewind 10 seconds",
                                                tint = Color.White,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }

                                        val togglePlayAction = { playerController.togglePlayPause() }
                                        IconButton(
                                            onClick = togglePlayAction,
                                            modifier = Modifier
                                                .testTag("play_pause_button")
                                                .then(
                                                    if (isTvDevice) {
                                                        Modifier.tvPlayerControlFocus(shape = CircleShape, focusScale = 1.14f, onClick = togglePlayAction)
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .size(if (isPortraitYoutubeMode) 58.dp else 64.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x8A000000))
                                        ) {
                                            Icon(
                                                imageVector = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (playbackInfo.isPlaying) "Pause" else "Play",
                                                tint = Color.White,
                                                modifier = Modifier.size(if (isPortraitYoutubeMode) 32.dp else 36.dp)
                                            )
                                        }

                                        val forwardAction = {
                                            triggerDoubleTapSeek(DoubleTapZone.RIGHT_FORWARD, 0.78f, 0.5f)
                                        }
                                        IconButton(
                                            onClick = forwardAction,
                                            modifier = Modifier
                                                .testTag("seek_forward_button")
                                                .tvPlayerControlFocus(shape = CircleShape, onClick = forwardAction)
                                                .size(if (isPortraitYoutubeMode) 48.dp else 52.dp)
                                                .clip(CircleShape)
                                                .background(Color(0x73000000))
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Forward10,
                                                contentDescription = "Forward 10 seconds",
                                                tint = Color.White,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }

                                        if (isSeriesVod && nextEpisode != null) {
                                            val playNextAction = {
                                                episodeSwitchCue = "Next • S${nextEpisode.seasonNumber} E${nextEpisode.episodeNumber}"
                                                episodeSwitchCueToken = System.nanoTime()
                                                playerController.switchChannel(nextEpisode.toPlayableChannel(seriesTitlePrefix))
                                            }
                                            IconButton(
                                                onClick = playNextAction,
                                                modifier = Modifier
                                                    .testTag("next_episode_button")
                                                    .tvPlayerControlFocus(shape = CircleShape, onClick = playNextAction)
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0x73000000))
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.SkipNext,
                                                    contentDescription = "Next Episode",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }
                            }
                        }
                    }

                    // Bottom Bar (Compact & Responsive across all devices, Live button removed)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        if (isVodPlayback) Color(0xD9000000) else Color(0xEE14052B)
                                    )
                                )
                            )
                            .then(
                                if (isPortraitYoutubeMode) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout)
                            )
                            .padding(
                                horizontal = if (isPortraitYoutubeMode) 10.dp else 14.dp,
                                vertical = if (isPortraitYoutubeMode) 6.dp else 10.dp
                            )
                    ) {
                        if (!isPortraitYoutubeMode && activeChannel.isLiveBroadcast) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                PlayerGestureQuickBar(
                                    brightnessLevel = brightnessLevel,
                                    volumeLevel = volumeLevel,
                                    isLiveBroadcast = activeChannel.isLiveBroadcast,
                                    onStepBrightness = { nextBrightness ->
                                        applyBrightnessGestureLevel(nextBrightness, false)
                                    },
                                    onStepVolume = { nextVolume ->
                                        applyVolumeGestureLevel(nextVolume, false)
                                    },
                                    onQuickSeekRelative = { seekZone ->
                                        val normX = if (seekZone == DoubleTapZone.LEFT_REWIND) 0.22f else 0.78f
                                        triggerDoubleTapSeek(seekZone, normX, 0.5f)
                                    }
                                )
                            }
                        }

                        if (!activeChannel.isLiveBroadcast) {
                            val hasKnownDuration = playbackInfo.duration != C.TIME_UNSET && playbackInfo.duration > 0L
                            val durationMs = if (hasKnownDuration) {
                                playbackInfo.duration
                            } else {
                                maxOf(playbackInfo.currentPosition + 600_000L, 3_600_000L)
                            }
                            val liveProgress = (playbackInfo.currentPosition.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            val bufferedProgress = (playbackInfo.bufferedPosition.toFloat() / durationMs.toFloat()).coerceIn(liveProgress, 1f)
                            val displayFraction = if (isScrubbing) scrubFraction else liveProgress
                            val displayPositionMs = if (isScrubbing) {
                                (scrubFraction * durationMs).toLong()
                            } else {
                                playbackInfo.currentPosition
                            }
                            val trackHeight by animateDpAsState(
                                targetValue = if (isScrubbing) 5.dp else 3.5.dp,
                                animationSpec = tween(120),
                                label = "vod_track_height"
                            )
                            val thumbSize by animateDpAsState(
                                targetValue = if (isScrubbing) 16.dp else 12.dp,
                                animationSpec = tween(120),
                                label = "vod_thumb_size"
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("vod_timeline_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = formatDurationMs(displayPositionMs),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                @kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
                                Slider(
                                    value = displayFraction,
                                    onValueChange = { fraction ->
                                        val clamped = fraction.coerceIn(0f, 1f)
                                        isScrubbing = true
                                        scrubFraction = clamped
                                        playerController.seekTo((clamped * durationMs).toLong())
                                    },
                                    onValueChangeFinished = {
                                        playerController.seekTo((scrubFraction * durationMs).toLong())
                                        isScrubbing = false
                                    },
                                    enabled = true,
                                    colors = SliderDefaults.colors(
                                        thumbColor = com.example.ui.theme.NeliPink,
                                        activeTrackColor = com.example.ui.theme.NeliPink,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                                    ),
                                    thumb = {
                                        Box(
                                            modifier = Modifier
                                                .size(thumbSize)
                                                .clip(CircleShape)
                                                .background(com.example.ui.theme.NeliPink)
                                                .border(1.5.dp, Color.White, CircleShape)
                                        )
                                    },
                                    track = { sliderState ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(trackHeight)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.24f))
                                        ) {
                                            // Buffered progress layer (YouTube-style clean white translucent buffer bar)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(bufferedProgress)
                                                    .fillMaxHeight()
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.54f))
                                            )
                                            // Played progress layer (NeliPlay Sunset Pink -> Warm Orange)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(sliderState.value.coerceIn(0f, 1f))
                                                    .fillMaxHeight()
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            listOf(
                                                                com.example.ui.theme.NeliPink,
                                                                com.example.ui.theme.NeliWarmOrange
                                                            )
                                                        )
                                                    )
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(26.dp)
                                        .testTag("vod_timeline_slider")
                                )
                                Text(
                                    text = formatDurationMs(durationMs),
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (activeChannel.isLiveBroadcast) {
                                // Compact channel info subtitle on left (Live button removed as requested)
                                Text(
                                    text = "${activeChannel.name} • ${playbackInfo.activeVideoResolutionLabel}",
                                    color = NeliGenreCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            } else {
                                // Compact, responsive VOD bottom actions below timeline (Prev, Next, Episodes, Quality, Sound)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .horizontalScroll(rememberScrollState())
                                        .padding(vertical = 2.dp)
                                ) {
                                    if (isSeriesVod && previousEpisode != null) {
                                        val prevEpAction = {
                                            episodeSwitchCue = "Previous • S${previousEpisode.seasonNumber} E${previousEpisode.episodeNumber}"
                                            episodeSwitchCueToken = System.nanoTime()
                                            playerController.switchChannel(previousEpisode.toPlayableChannel(seriesTitlePrefix))
                                        }
                                        Row(
                                            modifier = Modifier
                                                .testTag("vod_bottom_previous_episode_button")
                                                .tvPlayerControlFocus(
                                                    shape = RoundedCornerShape(14.dp),
                                                    focusScale = 1.10f,
                                                    onClick = prevEpAction
                                                )
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(controlPillBg)
                                                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
                                                .clickable(onClick = prevEpAction)
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipPrevious,
                                                contentDescription = "Previous Episode",
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Prev",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    if (isSeriesVod && nextEpisode != null) {
                                        val nextEpAction = {
                                            episodeSwitchCue = "Next • S${nextEpisode.seasonNumber} E${nextEpisode.episodeNumber}"
                                            episodeSwitchCueToken = System.nanoTime()
                                            playerController.switchChannel(nextEpisode.toPlayableChannel(seriesTitlePrefix))
                                        }
                                        Row(
                                            modifier = Modifier
                                                .testTag("vod_bottom_next_episode_button")
                                                .tvPlayerControlFocus(
                                                    shape = RoundedCornerShape(14.dp),
                                                    focusScale = 1.10f,
                                                    onClick = nextEpAction
                                                )
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(controlPillBg)
                                                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
                                                .clickable(onClick = nextEpAction)
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipNext,
                                                contentDescription = "Next Episode",
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Next",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    if (isSeriesVod) {
                                        val openEpisodesAction = { isEpisodeDrawerOpen = true }
                                        Row(
                                            modifier = Modifier
                                                .testTag("vod_bottom_episodes_button")
                                                .tvPlayerControlFocus(
                                                    shape = RoundedCornerShape(14.dp),
                                                    focusScale = 1.10f,
                                                    onClick = openEpisodesAction
                                                )
                                                .height(28.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(controlPillBg)
                                                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
                                                .clickable(onClick = openEpisodesAction)
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.VideoLibrary,
                                                contentDescription = "Episodes",
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "Episodes",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    // Compact Quality button (raise/adjust video resolution)
                                    val toggleQualityAction = {
                                        showVodSoundCard = false
                                        isSettingsDrawerOpen = false
                                        showVodQualityCard = !showVodQualityCard
                                    }
                                    Row(
                                        modifier = Modifier
                                            .testTag("vod_quality_button")
                                            .tvPlayerControlFocus(
                                                shape = RoundedCornerShape(14.dp),
                                                focusScale = 1.10f,
                                                onClick = toggleQualityAction
                                            )
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (showVodQualityCard) NeliMagenta.copy(alpha = 0.85f) else controlPillBg)
                                            .border(
                                                1.dp,
                                                if (showVodQualityCard) Color.White else Color(0x44FFFFFF),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable(onClick = toggleQualityAction)
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.HighQuality,
                                            contentDescription = "Quality",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = playbackInfo.activeVideoResolutionLabel.ifBlank { "Quality" },
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    // Compact Sound button (volume & mute control)
                                    val toggleSoundAction = {
                                        showVodQualityCard = false
                                        isSettingsDrawerOpen = false
                                        showVodSoundCard = !showVodSoundCard
                                    }
                                    Row(
                                        modifier = Modifier
                                            .testTag("vod_sound_button")
                                            .tvPlayerControlFocus(
                                                shape = RoundedCornerShape(14.dp),
                                                focusScale = 1.10f,
                                                onClick = toggleSoundAction
                                            )
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (showVodSoundCard || playbackInfo.isMuted) NeliMagenta.copy(alpha = 0.85f) else controlPillBg)
                                            .border(
                                                1.dp,
                                                if (showVodSoundCard) Color.White else Color(0x44FFFFFF),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable(onClick = toggleSoundAction)
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (playbackInfo.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Sound",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (playbackInfo.isMuted) "Muted" else "Sound",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            // Right: Compact & Responsive Mute and Fit/Zoom Toggle
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(start = 6.dp)
                            ) {
                                val toggleMuteAction = { playerController.toggleMute() }
                                IconButton(
                                    onClick = toggleMuteAction,
                                    modifier = Modifier
                                        .testTag("volume_mute_button")
                                        .tvPlayerControlFocus(shape = CircleShape, focusScale = 1.12f, onClick = toggleMuteAction)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(controlPillBg)
                                ) {
                                    Icon(
                                        imageVector = if (playbackInfo.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = if (playbackInfo.isMuted) "Unmute" else "Mute",
                                        tint = if (playbackInfo.isMuted) NeliMagenta else Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                // Compact Aspect Ratio Fit / Full / Zoom Toggle for Movies, Series, Live TV & Smart TV
                                val cycleResizeAction = {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                    }
                                }
                                Box(
                                        modifier = Modifier
                                            .testTag("fullscreen_toggle_button")
                                            .tvPlayerControlFocus(
                                                shape = RoundedCornerShape(14.dp),
                                                focusScale = 1.10f,
                                                onClick = cycleResizeAction
                                            )
                                            .height(28.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(controlPillBg)
                                            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(14.dp))
                                            .clickable(onClick = cycleResizeAction)
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AspectRatio,
                                                contentDescription = "Screen Fit Mode",
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = when (resizeMode) {
                                                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Full"
                                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                                                    else -> "Fit"
                                                },
                                                color = Color.White,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom Double-Tap 10s Seek Ripple & Arc Overlay
            DoubleTapSeekOverlay(
                feedback = doubleTapSeekFeedback
            )

            // Custom Vertical Swipe Brightness & Volume HUD Overlay
            BrightnessVolumeGestureOverlay(
                feedback = gestureControlFeedback
            )

            // Hold-for-2x Speed Floating Top-Center Pill
            HoldTwoXSpeedOverlay(
                visible = isHoldingTwoXSpeed && !activeChannel.isLiveBroadcast,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
            )

            // Brief Speed Change Feedback Pill (when tapping speed pill or pressing [ / ])
            androidx.compose.animation.AnimatedVisibility(
                visible = speedChangeToastLabel != null && !isHoldingTwoXSpeed,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xEB120426))
                        .border(1.2.dp, NeliGenreCyan.copy(alpha = 0.8f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("player_speed_toast_pill")
                ) {
                    Text(
                        text = speedChangeToastLabel.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // Screen Lock Unlock Pill Overlay
            PlayerScreenLockOverlay(
                isLocked = isScreenLocked,
                showUnlockButton = showUnlockHintWhileLocked,
                onUnlock = {
                    isScreenLocked = false
                    showUnlockHintWhileLocked = false
                    areControlsVisible = true
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
            )

            // Floating Orientation Lock Status Pill
            OrientationLockStatusBadge(
                visible = showOrientationStatusBadge && gestureControlFeedback == null && !isHoldingTwoXSpeed,
                orientationMode = orientationMode,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp)
            )

            // Azam TV Language Switcher Floating Toast Badge (Auto-dismissing)
            if (activeChannel.isAzamTvChannel && !playbackInfo.languageSwitchNotice.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 54.dp, end = 14.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xDD101626))
                        .border(1.dp, NeliGenreCyan.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("player_language_switch_notice")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Language,
                            contentDescription = null,
                            tint = NeliGenreCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = playbackInfo.languageSwitchNotice!!,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // In-Player Video Settings Drawer
            androidx.compose.animation.AnimatedVisibility(
                visible = isSettingsDrawerOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                val resizeModeLabel = when (resizeMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "16:9 Full Screen"
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                    else -> "Fit"
                }
                PlayerSettingsDrawer(
                    orientationMode = orientationMode,
                    onSelectOrientationMode = { selectedMode ->
                        updateOrientationMode(selectedMode)
                    },
                    onToggleForceLandscapeLock = { forceLocked ->
                        val nextMode = PlayerGestureHelper.setForceLandscapeLocked(forceLocked)
                        updateOrientationMode(nextMode)
                    },
                    resizeModeLabel = resizeModeLabel,
                    onCycleResizeMode = {
                        resizeMode = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        }
                    },
                    networkQualityMode = playbackInfo.networkMode,
                    onSelectNetworkQualityMode = { mode ->
                        playerController.applyNetworkQualityMode(mode)
                    },
                    adaptiveQualityBadge = playbackInfo.activeVideoResolutionLabel,
                    adaptiveQualityDescription = playbackInfo.adaptiveQualityTier.description,
                    estimatedBandwidthKbps = playbackInfo.estimatedBandwidthKbps,
                    bufferedDurationMs = playbackInfo.bufferedDurationMs,
                    isDynamicallyDownscaled = playbackInfo.isDynamicallyDownscaled,
                    batteryOptimizationMode = playbackInfo.batteryOptimizationMode,
                    onSelectBatteryOptimizationMode = { mode ->
                        playerController.setBatteryOptimizationMode(mode)
                    },
                    batteryPowerProfile = playbackInfo.batteryPowerProfile,
                    batteryLevelPct = playbackInfo.batteryLevelPct,
                    isBatteryCharging = playbackInfo.isBatteryCharging,
                    isOsPowerSaveMode = playbackInfo.isOsPowerSaveMode,
                    isCpuSavingActive = playbackInfo.isCpuSavingActive,
                    activeMaxFrameRate = playbackInfo.activeMaxFrameRate,
                    brightnessLevel = brightnessLevel,
                    onBrightnessChange = { newBrightness ->
                        applyBrightnessGestureLevel(newBrightness, false)
                    },
                    volumeLevel = volumeLevel,
                    onVolumeChange = { newVolume ->
                        applyVolumeGestureLevel(newVolume, false)
                    },
                    onClose = { isSettingsDrawerOpen = false }
                )
            }

            // Dedicated In-Player Quality Selector Overlay
            androidx.compose.animation.AnimatedVisibility(
                visible = showVodQualityCard,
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
                        showVodQualityCard = false
                    },
                    onDismiss = { showVodQualityCard = false }
                )
            }

            // Dedicated In-Player Sound / Volume Overlay
            androidx.compose.animation.AnimatedVisibility(
                visible = showVodSoundCard,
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
                    onVolumeChange = { level -> applyVolumeGestureLevel(level, false) },
                    onDismiss = { showVodSoundCard = false }
                )
            }

            // In-Player VOD Episode & Season Selector Overlay Drawer (for Series)
            androidx.compose.animation.AnimatedVisibility(
                visible = isSeriesVod && isEpisodeDrawerOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                InPlayerEpisodesDrawer(
                    seriesTitle = seriesTitlePrefix,
                    episodes = seriesEpisodes,
                    currentEpisodeId = currentEpisodeItem?.id.orEmpty(),
                    onSelectEpisode = { selectedEp ->
                        persistCurrentVodWatchProgress()
                        episodeSwitchCue = "S${selectedEp.seasonNumber} • E${selectedEp.episodeNumber}"
                        episodeSwitchCueToken = System.currentTimeMillis()
                        playerController.switchChannel(selectedEp.toPlayableChannel(seriesTitlePrefix))
                        isEpisodeDrawerOpen = false
                    },
                    onClose = { isEpisodeDrawerOpen = false }
                )
            }

            // In-player watching ads are disabled so playback stays completely uninterrupted
            LaunchedEffect(Unit) {
                isFullscreenDirectOverlayActive = false
            }

            // Smart Auto-Play Next Episode Countdown Overlay (Fullscreen Mobile/Tablet)
            val showFullscreenUpNext = isSeriesVod &&
                nextEpisode != null &&
                !upNextDismissedForChannel &&
                uiState !is PlayerUiState.Error &&
                playbackInfo.duration > 30_000L &&
                playbackInfo.currentPosition >= (playbackInfo.duration - 12_000L)
            val countdownTotalSec = 8
            var fullscreenUpNextSec by remember(activeChannel.id) { mutableIntStateOf(countdownTotalSec) }
            val launchNextEpisodeAction: () -> Unit = {
                nextEpisode?.let { ep ->
                    if (currentEpisodeItem != null && !isMidnightPlayback) {
                        val dur = playbackInfo.duration.coerceAtLeast(1_000L)
                        com.example.data.NeliWatchProgressManager.recordEpisodeProgress(
                            context = context,
                            episodeId = currentEpisodeItem.id,
                            seriesId = activeChannel.seriesId,
                            seasonNumber = currentEpisodeItem.seasonNumber,
                            episodeNumber = currentEpisodeItem.episodeNumber,
                            positionMs = dur,
                            durationMs = dur,
                            isMidnightContent = isMidnightPlayback
                        )
                        com.example.data.NeliWatchProgressManager.promoteNextEpisodeInContinueWatching(
                            context = context,
                            finishedEpisodeId = currentEpisodeItem.id,
                            seriesId = activeChannel.seriesId,
                            seriesTitle = seriesTitlePrefix,
                            nextEpisodeId = ep.id,
                            nextEpisodeLabel = "S${ep.seasonNumber} E${ep.episodeNumber}",
                            posterUrl = ep.posterUrl.ifBlank { activeChannel.thumbnailUrl },
                            genre = activeChannel.categories.firstOrNull().orEmpty().ifBlank { "Series" },
                            nextStreamUrl = ep.streamUrl,
                            isMidnightContent = isMidnightPlayback
                        )
                    }
                    playerController.switchChannel(ep.toPlayableChannel(seriesTitlePrefix))
                }
            }
            LaunchedEffect(showFullscreenUpNext, activeChannel.id, isAutoNextEnabled) {
                if (!showFullscreenUpNext || !isAutoNextEnabled) {
                    fullscreenUpNextSec = countdownTotalSec
                    return@LaunchedEffect
                }
                for (sec in countdownTotalSec downTo 1) {
                    fullscreenUpNextSec = sec
                    delay(1_000L)
                }
                launchNextEpisodeAction()
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = showFullscreenUpNext && nextEpisode != null,
                enter = fadeIn(tween(180)) + slideInVertically(tween(210)) { it / 4 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 5 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 74.dp)
            ) {
                val upcomingEp = nextEpisode ?: return@AnimatedVisibility
                val epLabel = buildString {
                    append("S${upcomingEp.seasonNumber} E${upcomingEp.episodeNumber}")
                    val cleanName = upcomingEp.name.trim()
                    if (cleanName.isNotBlank() && !cleanName.contains("Episode", ignoreCase = true)) {
                        append(" • ")
                        append(cleanName)
                    }
                }
                val targetCountdownProgress = if (isAutoNextEnabled) {
                    ((countdownTotalSec - fullscreenUpNextSec).toFloat() / countdownTotalSec.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val animatedCountdownProgress by animateFloatAsState(
                    targetValue = targetCountdownProgress.coerceAtLeast(0.06f),
                    animationSpec = tween(durationMillis = 850),
                    label = "up_next_countdown_bar"
                )
                Column(
                    modifier = Modifier
                        .widthIn(min = 256.dp, max = 320.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    com.example.ui.theme.NeliBlackBlueElevated.copy(alpha = 0.96f),
                                    com.example.ui.theme.NeliBlackBlueDeep.copy(alpha = 0.98f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("fullscreen_up_next_card"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isAutoNextEnabled) "UP NEXT IN ${fullscreenUpNextSec}s" else "NEXT EPISODE READY",
                            color = NeliWarmOrange,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.9.sp
                        )
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    com.example.data.NeliWatchProgressManager.setAutoNextEpisodeEnabled(
                                        context = context,
                                        enabled = !isAutoNextEnabled
                                    )
                                }
                                .padding(horizontal = 8.dp)
                                .testTag("fullscreen_up_next_autonext_toggle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (isAutoNextEnabled) com.example.ui.theme.NeliPink.copy(alpha = 0.22f)
                                        else Color.White.copy(alpha = 0.10f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isAutoNextEnabled) com.example.ui.theme.NeliPink.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isAutoNextEnabled) "Auto-Next ON" else "Auto-Next OFF",
                                    color = if (isAutoNextEnabled) Color.White else Color.White.copy(alpha = 0.72f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Text(
                        text = epLabel,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isAutoNextEnabled) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedCountdownProgress)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.horizontalGradient(listOf(com.example.ui.theme.NeliPink, NeliWarmOrange))
                                    )
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                episodeSwitchCue = "Next • S${upcomingEp.seasonNumber} E${upcomingEp.episodeNumber}"
                                episodeSwitchCueToken = System.nanoTime()
                                launchNextEpisodeAction()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.NeliPink),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("fullscreen_up_next_play_button")
                        ) {
                            Text("Play Next", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp)
                        }
                        OutlinedButton(
                            onClick = { upNextDismissedForChannel = true },
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("fullscreen_up_next_cancel_button")
                        ) {
                            Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        // YouTube-Style Portrait Watch Page Below the 16:9 Player (Movies & Series on Mobile; Live TV stays Landscape)
        if (isPortraitYoutubeMode) {
            val availableSeasons = remember(seriesEpisodes) {
                seriesEpisodes.map { it.seasonNumber }.distinct().sorted()
            }
            var selectedSeasonTab by remember(activeChannel.seriesId, availableSeasons) {
                mutableIntStateOf(currentEpisodeItem?.seasonNumber ?: availableSeasons.firstOrNull() ?: 1)
            }
            val episodesInSelectedSeason = remember(seriesEpisodes, selectedSeasonTab) {
                seriesEpisodes.filter { it.seasonNumber == selectedSeasonTab }
                    .sortedBy { it.episodeNumber }
            }
            var isSynopsisExpanded by remember(activeChannel.id) { mutableStateOf(false) }
            val currentMediaDownloaded = remember(downloadedIds, activeSeriesMedia?.id, activeChannel.id, currentEpisodeItem?.id) {
                val targetId = currentEpisodeItem?.id ?: activeSeriesMedia?.id ?: activeChannel.id
                targetId in downloadedIds
            }
            val relatedItems = remember(allMediaCatalog, activeChannel.id, activeSeriesMedia?.id) {
                val excludeId = activeSeriesMedia?.id ?: activeChannel.id
                allMediaCatalog.filter { media ->
                    media.id != excludeId &&
                        !media.isSportsCategory &&
                        !media.isAdultContent
                }.take(24)
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(NeliBackground)
                    .testTag("player_youtube_portrait_layout"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Clean YouTube-Style Title, Logo-Accented Metadata & Relevant Action Bar (NO Like / Dislike / Share!)
                item(key = "yt_watch_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(NeliSurface)
                            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(NeliLogoGradientBrush)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = activeSeriesMedia?.title?.takeIf { it.isNotBlank() } ?: activeChannel.name,
                                    color = NeliTextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val metaPieces = buildList {
                                    if (currentEpisodeItem != null) {
                                        add("S${currentEpisodeItem.seasonNumber} • EP ${currentEpisodeItem.episodeNumber}")
                                    }
                                    activeSeriesMedia?.releaseYear?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    activeSeriesMedia?.genre?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    add(playbackInfo.activeVideoResolutionLabel)
                                }
                                Text(
                                    text = metaPieces.joinToString(" • "),
                                    color = NeliNeonCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Collapsible Synopsis
                        val synopsisText = activeSeriesMedia?.synopsis?.takeIf { it.isNotBlank() }
                            ?: activeChannel.description.takeIf { it.isNotBlank() }
                            ?: ""
                        if (synopsisText.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NeliSurfaceVariant)
                                    .clickable { isSynopsisExpanded = !isSynopsisExpanded }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = synopsisText,
                                    color = NeliTextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    maxLines = if (isSynopsisExpanded) 12 else 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (isSynopsisExpanded) "Show less" else "More details",
                                        color = NeliMagenta,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = if (isSynopsisExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = NeliMagenta,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        // YouTube-Style Horizontal Action Pills (ONLY Watch Later, Download, Quality, Sound, Fullscreen — NO Like or Share!)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 1. Watch Later / Saved
                            Row(
                                modifier = Modifier
                                    .testTag("portrait_watch_later_button")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (isSavedToWatchLater) NeliMagenta.copy(alpha = 0.22f) else NeliSurfaceVariant)
                                    .border(
                                        width = 1.dp,
                                        brush = if (isSavedToWatchLater) NeliLogoGradientBrush else Brush.horizontalGradient(listOf(NeliBorder, NeliBorder)),
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                    .clickable { onToggleWatchLater(activeSeriesMedia) }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSavedToWatchLater) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = "Watch Later",
                                    tint = if (isSavedToWatchLater) NeliMagenta else NeliTextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isSavedToWatchLater) "Saved" else "Watch Later",
                                    color = NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // 2. Download (Movie or Current Episode)
                            Row(
                                modifier = Modifier
                                    .testTag("portrait_download_button")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (currentMediaDownloaded) Color(0x2222C55E) else NeliSurfaceVariant)
                                    .border(
                                        1.dp,
                                        if (currentMediaDownloaded) Color(0xFF22C55E) else NeliBorder,
                                        RoundedCornerShape(20.dp)
                                    )
                                    .clickable {
                                        if (currentEpisodeItem != null) {
                                            onDownloadEpisode(currentEpisodeItem)
                                        } else {
                                            onDownloadMedia(activeSeriesMedia)
                                        }
                                    }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (currentMediaDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                                    contentDescription = "Download",
                                    tint = if (currentMediaDownloaded) Color(0xFF22C55E) else NeliNeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (currentMediaDownloaded) "Downloaded" else "Download",
                                    color = NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // 2b. Share HTTPS Web Link
                            Row(
                                modifier = Modifier
                                    .testTag("portrait_share_button")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(NeliSurfaceVariant)
                                    .border(1.dp, NeliBorder, RoundedCornerShape(20.dp))
                                    .clickable {
                                        val mediaForShare = activeSeriesMedia
                                        if (!activeChannel.isLiveBroadcast && mediaForShare != null) {
                                            val resumeSec = (playbackInfo.currentPosition / 1_000L).takeIf { it > 5L }
                                            com.example.data.NeliDeepLinkManager.shareMediaContent(
                                                context = context,
                                                media = mediaForShare,
                                                episodeNumber = currentEpisodeItem?.episodeNumber,
                                                seasonNumber = currentEpisodeItem?.seasonNumber,
                                                resumeSeconds = resumeSec
                                            )
                                        } else {
                                            com.example.data.NeliDeepLinkManager.shareLiveChannel(
                                                context = context,
                                                channel = activeChannel
                                            )
                                        }
                                    }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share NeliPlay link",
                                    tint = NeliNeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Share",
                                    color = NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // 3. Dedicated Quality Button
                            Row(
                                modifier = Modifier
                                    .testTag("portrait_quality_button")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (showVodQualityCard) NeliMagenta.copy(alpha = 0.24f) else NeliSurfaceVariant)
                                    .border(
                                        1.dp,
                                        if (showVodQualityCard) NeliMagenta else NeliBorder,
                                        RoundedCornerShape(20.dp)
                                    )
                                    .clickable {
                                        showVodSoundCard = false
                                        showVodQualityCard = !showVodQualityCard
                                    }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HighQuality,
                                    contentDescription = "Quality",
                                    tint = NeliGold,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Quality • ${playbackInfo.activeVideoResolutionLabel}",
                                    color = NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // 4. Dedicated Sound Button
                            Row(
                                modifier = Modifier
                                    .testTag("portrait_sound_button")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (showVodSoundCard || playbackInfo.isMuted) NeliMagenta.copy(alpha = 0.24f) else NeliSurfaceVariant)
                                    .border(
                                        1.dp,
                                        if (showVodSoundCard || playbackInfo.isMuted) NeliMagenta else NeliBorder,
                                        RoundedCornerShape(20.dp)
                                    )
                                    .clickable {
                                        showVodQualityCard = false
                                        showVodSoundCard = !showVodSoundCard
                                    }
                                    .padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (playbackInfo.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Sound",
                                    tint = NeliWarmOrange,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (playbackInfo.isMuted) "Muted" else "Sound",
                                    color = NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // 5. Fullscreen Rotate Button
                            Row(
                                modifier = Modifier
                                    .testTag("portrait_return_landscape_button")
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(NeliLogoButtonBrush)
                                    .clickable {
                                        updateOrientationMode(PlayerOrientationMode.LOCKED_LANDSCAPE)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = "Fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Fullscreen",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                // 2. MovieBox-Style Season Selector + Episode List (For Series — switches seasons smoothly WITHOUT interrupting playback!)
                if (isSeriesVod && seriesEpisodes.isNotEmpty()) {
                    item(key = "moviebox_seasons_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(NeliSurface)
                                .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height(18.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(NeliLogoGradientBrush)
                                    )
                                    Text(
                                        text = "Seasons & Episodes",
                                        color = NeliTextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(NeliSurfaceVariant)
                                        .border(1.dp, NeliMagenta.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                        .clickable {
                                            onDownloadWholeSeries(activeSeriesMedia, episodesInSelectedSeason)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("portrait_download_season_btn"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Download Season",
                                        tint = NeliNeonCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Download S$selectedSeasonTab",
                                        color = NeliTextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Season Picker Tabs (MovieBox style — tapping NEVER interrupts the playing video!)
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("moviebox_season_tabs_row")
                            ) {
                                items(availableSeasons, key = { "season_tab_$it" }) { seasonNum ->
                                    val isActiveSeason = seasonNum == selectedSeasonTab
                                    val epCount = seriesEpisodes.count { it.seasonNumber == seasonNum }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (isActiveSeason) NeliMagenta.copy(alpha = 0.22f)
                                                else NeliSurfaceVariant
                                            )
                                            .border(
                                                width = if (isActiveSeason) 1.4.dp else 1.dp,
                                                brush = if (isActiveSeason) NeliLogoGradientBrush else Brush.horizontalGradient(listOf(NeliBorder, NeliBorder)),
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .clickable { selectedSeasonTab = seasonNum }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                            .testTag("season_tab_btn_$seasonNum")
                                    ) {
                                        Text(
                                            text = "Season $seasonNum ($epCount)",
                                            color = if (isActiveSeason) Color.White else NeliTextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = if (isActiveSeason) FontWeight.ExtraBold else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            // Quick Episode Number Chips Row (MovieBox fast jump grid)
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .zIndex(1f)
                                    .testTag("moviebox_episode_number_strip")
                            ) {
                                items(episodesInSelectedSeason, key = { "ep_pill_${it.id}" }) { ep ->
                                    val isCurrentEp = ep.id == currentEpisodeItem?.id
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(width = 50.dp, height = 38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isCurrentEp) NeliMagenta else NeliSurfaceVariant
                                            )
                                            .border(
                                                1.dp,
                                                if (isCurrentEp) Color.White else NeliBorder,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .clickable {
                                                persistCurrentVodWatchProgress()
                                                episodeSwitchCue = "S${ep.seasonNumber} • E${ep.episodeNumber}"
                                                episodeSwitchCueToken = System.currentTimeMillis()
                                                playerController.switchChannel(ep.toPlayableChannel(seriesTitlePrefix))
                                            }
                                            .testTag("episode_quick_pill_${ep.episodeNumber}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${ep.episodeNumber}",
                                            color = if (isCurrentEp) Color.White else NeliTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Detailed Episode Cards for the Selected Season
                    items(episodesInSelectedSeason, key = { "yt_ep_${it.id}" }) { ep ->
                        val isCurrentEp = ep.id == currentEpisodeItem?.id
                        val isEpDownloaded = ep.id in downloadedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isCurrentEp) NeliCardPurple else NeliSurface)
                                .border(
                                    width = if (isCurrentEp) 1.3.dp else 1.dp,
                                    brush = if (isCurrentEp) NeliLogoGradientBrush else Brush.horizontalGradient(listOf(NeliBorder, NeliBorder)),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    persistCurrentVodWatchProgress()
                                    episodeSwitchCue = "S${ep.seasonNumber} • E${ep.episodeNumber}"
                                    episodeSwitchCueToken = System.currentTimeMillis()
                                    playerController.switchChannel(ep.toPlayableChannel(seriesTitlePrefix))
                                }
                                .padding(10.dp)
                                .testTag("portrait_episode_card_${ep.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(104.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(NeliSurfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                val thumb = ep.stillPath.ifBlank { activeSeriesMedia?.posterUrl.orEmpty() }
                                if (thumb.isNotBlank()) {
                                    SubcomposeAsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(thumb)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = ep.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(if (isCurrentEp) NeliMagenta else Color(0x99000000)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "EP ${ep.episodeNumber} • ${ep.name.ifBlank { "Episode ${ep.episodeNumber}" }}",
                                    color = NeliTextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isCurrentEp) "Now Playing • ${ep.durationLabel}" else ep.durationLabel,
                                    color = if (isCurrentEp) NeliNeonCyan else NeliTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isCurrentEp) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            IconButton(
                                onClick = { onDownloadEpisode(ep) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isEpDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                                    contentDescription = "Download Episode",
                                    tint = if (isEpDownloaded) Color(0xFF22C55E) else NeliTextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                // 3. YouTube-Style Up Next / More Movies & Series Feed
                if (relatedItems.isNotEmpty()) {
                    item(key = "yt_up_next_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(NeliLogoGradientBrush)
                            )
                            Text(
                                text = "Up Next on Neliplay",
                                color = NeliTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                    items(relatedItems, key = { "yt_rel_${it.id}" }) { media ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(NeliSurface)
                                .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                                .clickable {
                                    playerController.switchChannel(media.toPlayableChannel())
                                }
                                .padding(10.dp)
                                .testTag("portrait_yt_movie_item_${media.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(
                                        MediaContentRepository.resolveGuaranteedMediaImageUrl(
                                            media.backdropUrl.ifBlank { media.posterUrl },
                                            media.posterUrl,
                                            media.streamUrl
                                        )
                                    )
                                    .crossfade(true)
                                    .build(),
                                contentDescription = media.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(116.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeliSurfaceVariant)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = media.title,
                                    color = NeliTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        media.genre.takeIf { it.isNotBlank() },
                                        media.releaseYear.takeIf { it.isNotBlank() },
                                        media.duration.takeIf { it.isNotBlank() } ?: "HD"
                                    ).joinToString(" • "),
                                    color = NeliNeonCyan,
                                    fontSize = 11.sp,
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
}

@Composable
private fun InPlayerEpisodesDrawer(
    seriesTitle: String,
    episodes: List<EpisodeItem>,
    currentEpisodeId: String,
    onSelectEpisode: (EpisodeItem) -> Unit,
    onClose: () -> Unit
) {
    val seasons = remember(episodes) {
        episodes.map { it.seasonNumber }.distinct().sorted()
    }
    val initialSeason = remember(episodes, currentEpisodeId) {
        episodes.find { it.id == currentEpisodeId }?.seasonNumber ?: seasons.firstOrNull() ?: 1
    }
    var selectedSeason by remember(initialSeason) { mutableIntStateOf(initialSeason) }

    val seasonEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.seasonNumber == selectedSeason }.ifEmpty { episodes }
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(360.dp)
            .background(Color(0xF2120426))
            .border(1.dp, NeliMagenta.copy(alpha = 0.5f), RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* consume clicks inside drawer */ }
            .padding(16.dp)
            .testTag("in_player_episodes_drawer")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = seriesTitle,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Switch episode directly inside player • Auto-Next Active",
                        color = NeliGenreCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(NeliCardPurple)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Episodes Drawer",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (seasons.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(seasons) { sNum ->
                        val isSelected = sNum == selectedSeason
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) NeliMagenta else NeliSurface)
                                .border(
                                    1.dp,
                                    if (isSelected) NeliMagenta else Color(0x44A855F7),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedSeason = sNum }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Season $sNum",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(seasonEpisodes, key = { it.id }) { ep ->
                    val isPlayingNow = ep.id == currentEpisodeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isPlayingNow) NeliCardPurple else NeliSurface)
                            .border(
                                width = 1.dp,
                                color = if (isPlayingNow) NeliMagenta else Color(0x33A855F7),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectEpisode(ep) }
                            .padding(10.dp)
                            .testTag("in_player_episode_item_${ep.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(88.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(NeliSurfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (ep.stillPath.isNotBlank()) {
                                SubcomposeAsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(ep.stillPath)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = ep.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (isPlayingNow) NeliMagenta else Color(0xAA14052B)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "S${ep.seasonNumber}:E${ep.episodeNumber}",
                                    color = if (isPlayingNow) NeliMagenta else NeliGenreCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                if (isPlayingNow) {
                                    Text(
                                        text = "• PLAYING",
                                        color = Color(0xFF10B981),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            Text(
                                text = ep.name,
                                color = NeliTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ep.durationLabel,
                                color = NeliTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * Crash-safe Dedicated Embedded Player for Baynith Sport 1 & 2 and NeliPlay White-Label YouTube Embeds.
 *
 * - For YouTube-backed Studio movies (`isYoutubeEmbedded == true`):
 *   * Loads `https://baynith-tv.base44.app/embed-neli/<VIDEO_ID>` in a strict 16:9 container on pure `#000000`
 *     with zero YouTube branding/watermarks and zero NeliPlay logo overlays over the picture.
 *   * Keeps video title & channel attribution cleanly above the player (never overlapping the video frame).
 *   * Disables Picture-in-Picture completely and auto-pauses/stops playback whenever the user leaves or
 *     backgrounds the app (`ON_PAUSE` / `ON_STOP`).
 * - Handles [WebViewClient.onRenderProcessGone] returning true so Chromium renderer crashes (code -1)
 *   never terminate the host application, supports HTML5 fullscreen custom views, and cleans up safely.
 */
@Composable
fun EmbeddedChannelWebViewPlayer(
    channel: LiveChannel,
    onBack: () -> Unit,
    onEnterPipMode: () -> Unit = {},
    forcePortrait9By16: Boolean = false
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTvDevice = remember(context) { com.example.ui.tv.NeliTvDetector.isTelevision(context) }
    val isNetworkConnected by com.example.data.NeliPosterRecoveryBus.isNetworkValidated.collectAsState()
    val activity = remember(context) {
        var currentContext: android.content.Context? = context
        while (currentContext is android.content.ContextWrapper) {
            if (currentContext is Activity) return@remember currentContext
            currentContext = currentContext.baseContext
        }
        null
    }

    var webViewRef by remember { mutableStateOf<android.webkit.WebView?>(null) }
    var isRendererCrashed by remember(channel.id) { mutableStateOf(false) }
    var hasLoadError by remember(channel.id) { mutableStateOf(false) }
    var isPageLoading by remember(channel.id) { mutableStateOf(true) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var autoRetryCount by remember(channel.id) { mutableIntStateOf(0) }
    var wasOffline by remember(channel.id) { mutableStateOf(false) }
    var customFullscreenView by remember { mutableStateOf<android.view.View?>(null) }
    var customViewCallback by remember { mutableStateOf<android.webkit.WebChromeClient.CustomViewCallback?>(null) }
    var ytMetadata by remember(channel.id) { mutableStateOf<com.example.data.YouTubeVideoMetadata?>(null) }
    var isVideoUnavailable by remember(channel.id) { mutableStateOf(false) }
    var showAttributionBanner by remember(channel.id) { mutableStateOf(true) }
    var isFillScreenZoom by remember(channel.id) { mutableStateOf(false) }

    val rawCandidateUrl = remember(channel.id, channel.embedUrl, channel.streamUrl) {
        channel.embedUrl.ifBlank { channel.streamUrl }.trim()
    }
    val isBaynithLiveEmbed = remember(channel.id, rawCandidateUrl, channel.isLiveBroadcast) {
        com.example.player.NeliEmbedPlayerHelper.isBaynithLiveEmbedUrl(rawCandidateUrl) ||
            (channel.isLiveBroadcast && channel.isEmbedded)
    }
    val isYoutubeEmbed = !isBaynithLiveEmbed && !channel.isLiveBroadcast && (
        channel.isYoutubeEmbedded ||
            com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(rawCandidateUrl)
        )

    val baynithRequestHeaders = remember {
        mapOf(
            "Referer" to "${com.example.player.NeliEmbedPlayerHelper.NELI_EMBED_ORIGIN}/",
            "Accept-Language" to "en-US,en;q=0.9,sw;q=0.8"
        )
    }

    val resolvedTargetUrl = remember(channel.id, channel.embedUrl, channel.streamUrl, channel.embeddedHtml, isYoutubeEmbed) {
        val raw = channel.embedUrl.ifBlank { channel.streamUrl }.trim().ifBlank {
            Regex("""src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(channel.embeddedHtml)
                ?.groupValues?.getOrNull(1)
                .orEmpty()
                .trim()
        }
        if (isYoutubeEmbed) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(streamUrl = raw)
        } else {
            raw
        }
    }

    // Automatic network recovery: when internet drops and comes back, seamlessly reconnect the live stream in-place (zero orientation flicker)
    LaunchedEffect(isNetworkConnected, channel.id) {
        if (!isNetworkConnected) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            hasLoadError = false
            isRendererCrashed = false
            autoRetryCount = 0
            val wv = webViewRef
            if (wv != null && isBaynithLiveEmbed && resolvedTargetUrl.startsWith("http", ignoreCase = true)) {
                try {
                    isPageLoading = true
                    wv.evaluateJavascript("(function(){try{if(window.__neliReloadLive){window.__neliReloadLive();}}catch(e){}})();", null)
                } catch (_: Throwable) {
                    reloadToken++
                }
            } else {
                isPageLoading = true
                reloadToken++
            }
        }
    }

    // Automatic retry backoff (up to 4 attempts) for transient network glitches on Live TV embeds
    LaunchedEffect(hasLoadError, isRendererCrashed, isNetworkConnected, autoRetryCount) {
        if ((hasLoadError || isRendererCrashed) && isNetworkConnected && !isVideoUnavailable && autoRetryCount < 4) {
            val backoffMs = ((autoRetryCount + 1) * 2_000L).coerceAtMost(8_000L)
            delay(backoffMs)
            autoRetryCount++
            hasLoadError = false
            isRendererCrashed = false
            isPageLoading = true
            reloadToken++
        }
    }

    // Fetch YouTube Data API v3 metadata (title, channel attribution, duration, embeddable/deleted check)
    LaunchedEffect(channel.id, channel.streamUrl, channel.embedUrl, isYoutubeEmbed, reloadToken) {
        if (!isYoutubeEmbed) return@LaunchedEffect
        val raw = channel.embedUrl.ifBlank { channel.streamUrl }.trim()
        val videoId = com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId(raw)
        if (videoId.isBlank() || videoId.startsWith("BTV-", ignoreCase = true)) return@LaunchedEffect
        val meta = com.example.data.NeliYouTubeApiClient.fetchVideoDetails(videoId)
        if (meta != null) {
            ytMetadata = meta
            isVideoUnavailable = !meta.isAvailable || !meta.isEmbeddable
        }
    }

    // Auto-hide the minimal top attribution chip after 4 seconds so ZERO overlay sits over the player/timeline
    LaunchedEffect(channel.id, showAttributionBanner) {
        if (showAttributionBanner) {
            delay(4_000L)
            showAttributionBanner = false
        }
    }

    val restoreBrowseOrientationNow: () -> Unit = {
        activity?.let { act ->
            if (!act.isFinishing && !act.isDestroyed) {
                try {
                    act.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val isTabletNow = act.resources.configuration.smallestScreenWidthDp >= 600
                    val desiredBrowseOrientation = when {
                        isTvDevice -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        isTabletNow -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    if (act.requestedOrientation != desiredBrowseOrientation) {
                        act.requestedOrientation = desiredBrowseOrientation
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    var isWebViewDisposed by remember(channel.id, reloadToken) { mutableStateOf(false) }

    val silenceAndStopWebView: (android.webkit.WebView?, Boolean) -> Unit = { wv, fullReset ->
        if (wv != null && !isWebViewDisposed) {
            try {
                wv.evaluateJavascript(
                    "(function(){try{if(window.__neliPauseVideo){window.__neliPauseVideo();}document.querySelectorAll('video,audio').forEach(function(m){try{m.muted=true;m.pause();if(${if (fullReset) "true" else "false"}){m.removeAttribute('src');m.srcObject=null;m.load();}}catch(e){}});var f=document.getElementById('baynith-player-frame')||document.querySelector('iframe');if(f&&f.contentWindow){f.contentWindow.postMessage('{\"event\":\"command\",\"func\":\"pauseVideo\",\"args\":[]}','*');}}catch(e){}})();",
                    null
                )
            } catch (_: Throwable) {
            }
            try {
                if (fullReset) {
                    wv.stopLoading()
                }
                wv.onPause()
            } catch (_: Throwable) {
            }
        }
    }

    val handleExitFullscreenOrBack: () -> Unit = {
        val activeCallback = customViewCallback
        if (customFullscreenView != null && activeCallback != null) {
            try {
                activeCallback.onCustomViewHidden()
            } catch (_: Throwable) {
            }
            customFullscreenView = null
            customViewCallback = null
        } else {
            // Pop screen immediately on frame 0 so Back from WebView/YouTube/Embedded Live TV never stalls
            val wvToStop = webViewRef
            onBack()
            restoreBrowseOrientationNow()
            val decor = activity?.window?.decorView
            if (decor != null && wvToStop != null) {
                decor.post { silenceAndStopWebView(wvToStop, true) }
            } else {
                silenceAndStopWebView(wvToStop, true)
            }
        }
    }

    BackHandler(onBack = handleExitFullscreenOrBack)

    // Live TV has NO Picture-in-Picture: automatically stop playback when user leaves the app and cleanly reload on return.
    // Never calls process-wide pauseTimers() so Chromium renderers never freeze or crash.
    DisposableEffect(lifecycleOwner, channel.id, isYoutubeEmbed, channel.isLiveBroadcast, resolvedTargetUrl) {
        var stoppedLiveOnBackground = false
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            if (isWebViewDisposed) return@LifecycleEventObserver
            val inSystemPipNow = !channel.isLiveBroadcast &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N &&
                activity?.isInPictureInPictureMode == true
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                    if (channel.isLiveBroadcast) {
                        stoppedLiveOnBackground = true
                        silenceAndStopWebView(wv, true)
                    } else if (!inSystemPipNow) {
                        silenceAndStopWebView(wv, false)
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    if (channel.isLiveBroadcast) {
                        stoppedLiveOnBackground = true
                        silenceAndStopWebView(wv, true)
                    } else if (!inSystemPipNow) {
                        silenceAndStopWebView(wv, false)
                    }
                }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    try {
                        wv.onResume()
                        if (channel.isLiveBroadcast && stoppedLiveOnBackground) {
                            stoppedLiveOnBackground = false
                            if (isBaynithLiveEmbed && resolvedTargetUrl.startsWith("http", ignoreCase = true)) {
                                isPageLoading = true
                                val liveIframeHtml = com.example.player.NeliEmbedPlayerHelper.buildFastLiveTvEmbedHtml(
                                    embedUrl = resolvedTargetUrl,
                                    title = channel.name
                                )
                                wv.stopLoading()
                                wv.loadDataWithBaseURL(
                                    "${com.example.player.NeliEmbedPlayerHelper.NELI_EMBED_ORIGIN}/",
                                    liveIframeHtml,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            } else if (resolvedTargetUrl.startsWith("http", ignoreCase = true)) {
                                isPageLoading = true
                                wv.stopLoading()
                                wv.loadUrl(resolvedTargetUrl, baynithRequestHeaders)
                            } else {
                                reloadToken++
                            }
                        } else if (isYoutubeEmbed) {
                            wv.evaluateJavascript(
                                "(function(){try{if(window.__neliResumeVideo){window.__neliResumeVideo();}}catch(e){}})();",
                                null
                            )
                        } else if (isBaynithLiveEmbed) {
                            wv.evaluateJavascript(
                                "(function(){try{document.querySelectorAll('video').forEach(function(v){v.muted=false;var p=v.play();if(p&&p.catch){p.catch(function(){});}});if(window.__neliFitFullPage){window.__neliFitFullPage();}}catch(e){}})();",
                                null
                            )
                        }
                    } catch (_: Throwable) {
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Timeout safety so loading spinner never blocks the picture while the remote embed player renders
    LaunchedEffect(channel.id, reloadToken, isPageLoading) {
        if (isPageLoading) {
            delay(3_000L)
            isPageLoading = false
        }
    }

    // Orientation & Immersive lock: NEVER keyed on reloadToken so tapping Refresh NEVER flickers to portrait!
    // Always restores portrait on phones synchronously on exit (never a stale landscape snapshot).
    DisposableEffect(forcePortrait9By16, channel.isLiveBroadcast, isTvDevice) {
        val targetOrientation = if (forcePortrait9By16 && !channel.isLiveBroadcast && !isTvDevice) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        try {
            activity?.let { act ->
                if (!act.isFinishing && !act.isDestroyed) {
                    act.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        val winAttrs = act.window.attributes
                        if (winAttrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                            winAttrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                            act.window.attributes = winAttrs
                        }
                    }
                    if (!isTvDevice && act.requestedOrientation != targetOrientation) {
                        act.requestedOrientation = targetOrientation
                    }
                    val win = act.window
                    val insetsController = androidx.core.view.WindowCompat.getInsetsController(win, win.decorView)
                    insetsController.systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
            }
        } catch (_: Throwable) {
        }
        onDispose {
            restoreBrowseOrientationNow()
        }
    }

    // Separate WebView cleanup effect so reloading/changing channel cleanly destroys WebView without touching orientation
    DisposableEffect(channel.id, reloadToken) {
        onDispose {
            try {
                customViewCallback?.onCustomViewHidden()
            } catch (_: Throwable) {
            }
            customFullscreenView = null
            customViewCallback = null
            try {
                webViewRef?.let { wv ->
                    if (!isWebViewDisposed) {
                        isWebViewDisposed = true
                        wv.webChromeClient = null
                        wv.webViewClient = android.webkit.WebViewClient()
                        wv.stopLoading()
                        wv.onPause()
                        wv.loadUrl("about:blank")
                        wv.clearHistory()
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.removeAllViews()
                        wv.destroy()
                    }
                }
                webViewRef = null
            } catch (_: Throwable) {
            }
        }
    }

    if (customFullscreenView != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("embedded_player_html5_fullscreen")
        ) {
            AndroidView(
                factory = { customFullscreenView!! },
                modifier = Modifier.fillMaxSize()
            )
            IconButton(
                onClick = handleExitFullscreenOrBack,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(14.dp)
                    .align(Alignment.TopStart)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .testTag("embedded_player_fullscreen_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Rudi nyuma",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        return
    }

    // Unified Full-Screen Responsive Embedded Player (Phone, Tablet & TV; Strict 9:16 Portrait only for Short Drama)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("embedded_player_container")
    ) {
        val wantsLandscapeStage = isTvDevice || channel.isLiveBroadcast || !forcePortrait9By16
        val hasValidStageBounds = maxWidth > 0.dp && maxHeight > 0.dp
        val isTargetOrientationReached = hasValidStageBounds && when {
            isTvDevice -> true
            wantsLandscapeStage -> maxWidth >= maxHeight
            else -> maxHeight >= maxWidth
        }

        // CRITICAL: Never instantiate Chromium WebView while the Activity is still mid-rotation from Portrait -> Landscape!
        // Creating WebView during Portrait causes Chromium's VisualViewport / hardware <video> surface to lock at
        // pre-rotation portrait/zoomed dimensions in the top-left corner. Wait until Landscape bounds settle (~150ms) first.
        var canMountWebView by remember(channel.id, forcePortrait9By16) {
            mutableStateOf(isTvDevice || isTargetOrientationReached)
        }
        LaunchedEffect(channel.id, forcePortrait9By16, isTargetOrientationReached) {
            if (!canMountWebView) {
                if (isTargetOrientationReached) {
                    // Brief 1-frame settle so immersive bar hiding & display cutout insets finish before WebView init
                    delay(90L)
                    canMountWebView = true
                } else {
                    // Safety fallback for square split-screen / foldables / OS-locked multi-window
                    delay(650L)
                    canMountWebView = true
                }
            }
        }

        val webViewStageModifier = if (forcePortrait9By16 && !channel.isLiveBroadcast) {
            Modifier
                .fillMaxHeight()
                .aspectRatio(9f / 16f)
                .align(Alignment.Center)
        } else {
            Modifier.fillMaxSize()
        }
        if (!isRendererCrashed && !hasLoadError && !isVideoUnavailable) {
            if (canMountWebView) {
                val activeFitMode = if (isFillScreenZoom) "cover" else "contain"
                val stageWidthDp = maxWidth
                val stageHeightDp = maxHeight
                key(channel.id, reloadToken) {
                    AndroidView(
                        factory = { ctx ->
                            createConfiguredEmbedWebView(
                                ctx = ctx,
                                channel = channel,
                                resolvedTargetUrl = resolvedTargetUrl,
                                isYoutubeEmbed = isYoutubeEmbed,
                                isBaynithLiveEmbed = isBaynithLiveEmbed,
                                initialFitMode = activeFitMode,
                                onWebViewReady = { webViewRef = it },
                                onPageStarted = { isPageLoading = true },
                                onPageFinished = {
                                    isPageLoading = false
                                    autoRetryCount = 0
                                },
                                onLoadError = {
                                    isPageLoading = false
                                    hasLoadError = true
                                },
                                onRendererCrashed = {
                                    isWebViewDisposed = true
                                    webViewRef = null
                                    isPageLoading = false
                                    isRendererCrashed = true
                                },
                                onShowCustomFullscreen = { view, cb ->
                                    customFullscreenView = view
                                    customViewCallback = cb
                                },
                                onHideCustomFullscreen = {
                                    customFullscreenView = null
                                    customViewCallback = null
                                }
                            )
                        },
                        update = { wv ->
                            // Only relayout when container bounds actually change (never on unrelated Compose state updates!)
                            val lp = wv.layoutParams
                            if (lp == null || lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                                wv.layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                            val sizeKey = "${stageWidthDp.value.toInt()}x${stageHeightDp.value.toInt()}"
                            if (stageWidthDp > 0.dp && stageHeightDp > 0.dp && wv.tag != sizeKey) {
                                wv.tag = sizeKey
                                wv.requestLayout()
                            }
                        },
                        modifier = webViewStageModifier
                    )
                }
            }
            if (!canMountWebView || isPageLoading) {
                CircularProgressIndicator(
                    color = NeliMagenta,
                    modifier = Modifier
                        .size(38.dp)
                        .align(Alignment.Center)
                )
            }
        } else {
            EmbeddedPlayerRecoveryCard(
                title = when {
                    isVideoUnavailable -> "Video haipatikani (Imefutwa au hairuhusu embed)"
                    !isNetworkConnected -> "Mtandao umekatika — itajiunga yenyewe ukirudi"
                    hasLoadError -> "Inaunganisha tena chaneli..."
                    else -> "Player imeanza upya (Renderer Reset)"
                },
                onRetry = {
                    hasLoadError = false
                    isRendererCrashed = false
                    isVideoUnavailable = false
                    autoRetryCount = 0
                    isPageLoading = true
                    reloadToken++
                }
            )
        }

        if (!isNetworkConnected) {
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(top = 14.dp)
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC181020))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFFF59E0B),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Mtandao umekatika — inasubiri kurudi...",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Minimal corner Back button + auto-hiding channel badge (zero permanent overlay clutter)
        val displayTitle = ytMetadata?.title?.takeIf { it.isNotBlank() } ?: channel.name
        val displayChannelAttribution = ytMetadata?.channelTitle?.takeIf { it.isNotBlank() }
            ?: channel.channelAttribution
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .padding(14.dp)
                .align(Alignment.TopStart),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = handleExitFullscreenOrBack,
                modifier = Modifier
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .testTag("embedded_player_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Rudi nyuma",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (isBaynithLiveEmbed) {
                IconButton(
                    onClick = {
                        hasLoadError = false
                        autoRetryCount = 0
                        isPageLoading = true
                        val wv = webViewRef
                        if (wv != null && !isRendererCrashed && resolvedTargetUrl.startsWith("http", ignoreCase = true)) {
                            try {
                                val liveIframeHtml = com.example.player.NeliEmbedPlayerHelper.buildFastLiveTvEmbedHtml(
                                    embedUrl = resolvedTargetUrl,
                                    title = channel.name
                                )
                                wv.stopLoading()
                                wv.loadDataWithBaseURL(
                                    "${com.example.player.NeliEmbedPlayerHelper.NELI_EMBED_ORIGIN}/",
                                    liveIframeHtml,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            } catch (_: Throwable) {
                                isRendererCrashed = false
                                reloadToken++
                            }
                        } else {
                            isRendererCrashed = false
                            reloadToken++
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .testTag("embedded_player_reload_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Pakia upya",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        val nextFill = !isFillScreenZoom
                        isFillScreenZoom = nextFill
                        val fitMode = if (nextFill) "cover" else "contain"
                        try {
                            webViewRef?.evaluateJavascript(
                                "(function(){try{if(window.__neliSetLiveFill){window.__neliSetLiveFill(${if (nextFill) "true" else "false"});}window.__neliFitMode='$fitMode';if(window.__neliFitFullPage){window.__neliFitFullPage('$fitMode');}}catch(e){}})();",
                                null
                            )
                        } catch (_: Throwable) {
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .testTag("embedded_player_aspect_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isFillScreenZoom) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isFillScreenZoom) "Ukubwa wa 16:9" else "Jaza skrini nzima",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (showAttributionBanner && (displayTitle.isNotBlank() || displayChannelAttribution.isNotBlank())) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = displayTitle,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (displayChannelAttribution.isNotBlank()) {
                        Text(
                            text = displayChannelAttribution,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (isBaynithLiveEmbed) {
                        Text(
                            text = "LIVE HD",
                            color = Color(0xFFFF4D6D),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

internal const val EMULATOR_WIDEVINE_EME_GUARD_JS =
    "(function(){try{if(navigator&&navigator.requestMediaKeySystemAccess&&!navigator.__neliWvGuard){navigator.__neliWvGuard=true;var orig=navigator.requestMediaKeySystemAccess.bind(navigator);navigator.requestMediaKeySystemAccess=function(ks,cfg){var k=(ks||'').toLowerCase();if(k.indexOf('widevine')>=0||k.indexOf('playready')>=0||k.indexOf('fairplay')>=0||k.indexOf('apple.fps')>=0){return Promise.reject(new DOMException('Unsupported keySystem','NotSupportedError'));}return orig(ks,cfg);};}}catch(e){}})();"

private val embedHtmlInterceptClient: okhttp3.OkHttpClient by lazy {
    okhttp3.OkHttpClient.Builder()
        .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}

internal fun interceptHtmlWithEmulatorWidevineGuard(
    request: android.webkit.WebResourceRequest?,
    userAgent: String
): android.webkit.WebResourceResponse? {
    if (request == null) return null
    if (!request.method.equals("GET", ignoreCase = true)) return null
    val uri = request.url ?: return null
    val urlStr = uri.toString()
    val lowerUrl = urlStr.lowercase(java.util.Locale.US)
    // Strictly scope HTML interception ONLY to Baynith/YouTube embed player documents so third-party
    // sub-frames, ads, and analytics scripts never stall Chromium's IO thread or crash the renderer.
    val isTrustedEmbedDoc = lowerUrl.contains("baynith-tv.base44.app/embed") ||
        lowerUrl.contains("youtube-nocookie.com/embed/") ||
        lowerUrl.contains("youtube.com/embed/")
    if (!isTrustedEmbedDoc) return null
    if (lowerUrl.endsWith(".js") || lowerUrl.endsWith(".css") || lowerUrl.endsWith(".m3u8") ||
        lowerUrl.endsWith(".mpd") || lowerUrl.endsWith(".ts") || lowerUrl.endsWith(".m4s") ||
        lowerUrl.endsWith(".mp4") || lowerUrl.endsWith(".png") || lowerUrl.endsWith(".jpg") ||
        lowerUrl.endsWith(".webp") || lowerUrl.endsWith(".svg") || lowerUrl.endsWith(".json") ||
        lowerUrl.endsWith(".woff2")
    ) {
        return null
    }
    return try {
        val reqBuilder = okhttp3.Request.Builder().url(urlStr)
        request.requestHeaders?.forEach { (k, v) ->
            if (!k.equals("Accept-Encoding", ignoreCase = true) && !k.equals("Host", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        if (userAgent.isNotBlank()) {
            reqBuilder.header("User-Agent", userAgent)
        }
        val cookie = try {
            android.webkit.CookieManager.getInstance().getCookie(urlStr).orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (cookie.isNotBlank()) {
            reqBuilder.header("Cookie", cookie)
        }
        embedHtmlInterceptClient.newCall(reqBuilder.build()).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty()
            if (resp.code != 200 || !contentType.contains("text/html", ignoreCase = true)) {
                return null
            }
            val contentLen = resp.body?.contentLength() ?: -1L
            if (contentLen > 512L * 1024L) return null
            val rawHtml = resp.body?.string() ?: return null
            if (rawHtml.length > 512 * 1024) return null
            val guardTag = "<script>$EMULATOR_WIDEVINE_EME_GUARD_JS</script>"
            val patchedHtml = when {
                rawHtml.contains("<head>", ignoreCase = true) -> {
                    val idx = rawHtml.indexOf("<head>", ignoreCase = true) + 6
                    rawHtml.substring(0, idx) + guardTag + rawHtml.substring(idx)
                }
                rawHtml.contains("<head ", ignoreCase = true) -> {
                    val start = rawHtml.indexOf("<head ", ignoreCase = true)
                    val end = rawHtml.indexOf('>', start)
                    if (end > start) {
                        rawHtml.substring(0, end + 1) + guardTag + rawHtml.substring(end + 1)
                    } else {
                        guardTag + rawHtml
                    }
                }
                else -> guardTag + rawHtml
            }
            val headersMap = linkedMapOf<String, String>()
            for (name in resp.headers.names()) {
                val lower = name.lowercase(java.util.Locale.US)
                if (lower == "content-length" || lower == "content-encoding" || lower == "transfer-encoding" ||
                    lower == "content-security-policy" || lower == "content-security-policy-report-only"
                ) {
                    continue
                }
                resp.header(name)?.let { headersMap[name] = it }
            }
            android.webkit.WebResourceResponse(
                "text/html",
                "UTF-8",
                resp.code,
                resp.message.ifBlank { "OK" },
                headersMap,
                patchedHtml.toByteArray(Charsets.UTF_8).inputStream()
            )
        }
    } catch (_: Throwable) {
        null
    }
}

private fun buildFullPageEmbedFitJs(fitMode: String): String {
    val safeMode = if (fitMode == "cover") "cover" else "contain"
    return """
        (function(){
          try{
            window.__neliFitMode = window.__neliFitMode || '$safeMode';
            var head = document.head || document.getElementsByTagName('head')[0];
            if(head){
              var mv = document.querySelector('meta[name="viewport"]');
              if(!mv){ mv = document.createElement('meta'); mv.name = 'viewport'; head.appendChild(mv); }
              mv.content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover';
              if(!document.getElementById('neli-fullpage-css')){
                var st = document.createElement('style');
                st.id = 'neli-fullpage-css';
                st.textContent = 'html,body,#root,#app{margin:0!important;padding:0!important;width:100%!important;height:100%!important;min-width:100%!important;min-height:100%!important;max-width:none!important;max-height:none!important;overflow:hidden!important;background:#000!important;}video{position:fixed!important;inset:0!important;top:0!important;left:0!important;right:0!important;bottom:0!important;width:100%!important;height:100%!important;min-width:100%!important;min-height:100%!important;max-width:none!important;max-height:none!important;margin:0!important;padding:0!important;border-radius:0!important;transform:none!important;background:#000!important;object-fit:contain!important;z-index:1!important;}body.neli-fill video{object-fit:cover!important;}iframe{position:fixed!important;inset:0!important;top:0!important;left:0!important;right:0!important;bottom:0!important;width:100%!important;height:100%!important;min-width:100%!important;min-height:100%!important;max-width:none!important;max-height:none!important;margin:0!important;padding:0!important;border:0!important;border-radius:0!important;transform:none!important;background:#000!important;}[class*="control"],[class*="shaka-controls"],[class*="vjs-control-bar"]{z-index:5!important;}';
                head.appendChild(st);
              }
            }
            function unlockAncestors(el){
              try{
                var p = el ? el.parentElement : null;
                var depth = 0;
                while(p && p !== document.documentElement && depth < 14){
                  p.style.setProperty('width', '100%', 'important');
                  p.style.setProperty('height', '100%', 'important');
                  p.style.setProperty('max-width', 'none', 'important');
                  p.style.setProperty('max-height', 'none', 'important');
                  p.style.setProperty('margin', '0', 'important');
                  p.style.setProperty('padding', '0', 'important');
                  p.style.setProperty('transform', 'none', 'important');
                  p.style.setProperty('filter', 'none', 'important');
                  p.style.setProperty('contain', 'none', 'important');
                  p.style.setProperty('border-radius', '0', 'important');
                  p = p.parentElement;
                  depth++;
                }
              }catch(e){}
            }
            window.__neliFitFullPage = function(mode){
              try{
                if(mode){ window.__neliFitMode = mode; }
                var m = window.__neliFitMode || '$safeMode';
                if(document.body){
                  if(m === 'cover'){ document.body.classList.add('neli-fill'); }
                  else { document.body.classList.remove('neli-fill'); }
                }
                window.scrollTo(0, 0);
                document.querySelectorAll('video').forEach(function(v){
                  unlockAncestors(v);
                  v.setAttribute('playsinline','');
                  v.setAttribute('webkit-playsinline','');
                  v.style.setProperty('position', 'fixed', 'important');
                  v.style.setProperty('top', '0', 'important');
                  v.style.setProperty('left', '0', 'important');
                  v.style.setProperty('right', '0', 'important');
                  v.style.setProperty('bottom', '0', 'important');
                  v.style.setProperty('width', '100%', 'important');
                  v.style.setProperty('height', '100%', 'important');
                  v.style.setProperty('transform', 'none', 'important');
                  v.style.setProperty('object-fit', m === 'cover' ? 'cover' : 'contain', 'important');
                  if(v.paused){
                    var pr = v.play();
                    if(pr && pr.catch){ pr.catch(function(){ v.muted = true; v.play(); }); }
                  }
                });
                document.querySelectorAll('iframe').forEach(function(f){
                  unlockAncestors(f);
                  f.style.setProperty('position', 'fixed', 'important');
                  f.style.setProperty('top', '0', 'important');
                  f.style.setProperty('left', '0', 'important');
                  f.style.setProperty('right', '0', 'important');
                  f.style.setProperty('bottom', '0', 'important');
                  f.style.setProperty('width', '100%', 'important');
                  f.style.setProperty('height', '100%', 'important');
                  f.style.setProperty('max-width', 'none', 'important');
                  f.style.setProperty('max-height', 'none', 'important');
                  f.style.setProperty('transform', 'none', 'important');
                });
              }catch(e){}
            };
            if(!window.__neliLiveHooked){
              window.__neliLiveHooked = true;
              var fitOnMedia = function(){ window.__neliFitFullPage(); };
              document.addEventListener('loadedmetadata', fitOnMedia, true);
              document.addEventListener('playing', fitOnMedia, true);
              window.addEventListener('resize', fitOnMedia);
              window.addEventListener('orientationchange', function(){ setTimeout(fitOnMedia, 120); });
              window.addEventListener('online', function(){ setTimeout(function(){ try{ location.reload(); }catch(e){} }, 500); });
            }
            window.__neliFitFullPage();
            setTimeout(function(){ window.__neliFitFullPage(); }, 450);
            setTimeout(function(){ window.__neliFitFullPage(); }, 1600);
          }catch(e){}
        })();
    """.trimIndent()
}

private fun createConfiguredEmbedWebView(
    ctx: android.content.Context,
    channel: LiveChannel,
    resolvedTargetUrl: String,
    isYoutubeEmbed: Boolean,
    isBaynithLiveEmbed: Boolean,
    initialFitMode: String = "contain",
    onWebViewReady: (android.webkit.WebView) -> Unit,
    onPageStarted: () -> Unit,
    onPageFinished: () -> Unit,
    onLoadError: () -> Unit,
    onRendererCrashed: () -> Unit,
    onShowCustomFullscreen: (android.view.View, android.webkit.WebChromeClient.CustomViewCallback) -> Unit,
    onHideCustomFullscreen: () -> Unit
): android.webkit.WebView {
    val suppressBrokenWidevineHal = com.example.player.SafeMedia3RenderersFactory.hasBrokenDrmHal()
    return android.webkit.WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setInitialScale(0)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            // Honor `<meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover">`
            // across Phone, Tablet & TV (identical to Super Sport HD & EPL League Tv)
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
            textZoom = 100
            builtInZoomControls = false
            displayZoomControls = false
            allowContentAccess = true
            allowFileAccess = true
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            // Use the device's real Chromium WebView UA with only "; wv)" stripped so MSE/EME/HLS players behave identically to Chrome Mobile
            val nativeUa = try {
                android.webkit.WebSettings.getDefaultUserAgent(ctx)
            } catch (_: Throwable) {
                ""
            }
            userAgentString = if (nativeUa.isNotBlank()) {
                nativeUa
                    .replace("; wv)", ")")
                    .replace("Version/4.0 ", "")
            } else {
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            }
        }
        val capturedUserAgent = settings.userAgentString.orEmpty()
        // Enable full touch/focus interaction so timeline scrubbing, speed, quality, subtitles & fullscreen controls work seamlessly
        isFocusable = true
        isFocusableInTouchMode = true
        val isTvWebView = com.example.ui.tv.NeliTvDetector.isTelevision(ctx)
        if (isTvWebView) {
            setOnKeyListener { view, keyCode, event ->
                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                    val digit = com.example.ui.tv.NeliTvRemoteNumberController.keyCodeToDigit(keyCode)
                    if (digit != null) {
                        com.example.ui.tv.NeliTvRemoteNumberController.onDigitPressed(digit)
                        return@setOnKeyListener true
                    }
                    if (com.example.ui.tv.NeliTvRemoteNumberController.state.value.isActive) {
                        when (keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                            android.view.KeyEvent.KEYCODE_ENTER,
                            android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (com.example.ui.tv.NeliTvRemoteNumberController.commitNowIfActive()) {
                                    return@setOnKeyListener true
                                }
                            }
                            android.view.KeyEvent.KEYCODE_BACK,
                            android.view.KeyEvent.KEYCODE_ESCAPE -> {
                                if (com.example.ui.tv.NeliTvRemoteNumberController.cancelIfActive()) {
                                    return@setOnKeyListener true
                                }
                            }
                        }
                    }
                    when (keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                        android.view.KeyEvent.KEYCODE_ENTER,
                        android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            (view as? android.webkit.WebView)?.evaluateJavascript(
                                "(function(){try{if(typeof window.__neliTvTogglePlay==='function'&&window.__neliTvTogglePlay()){return;}var vids=document.querySelectorAll('video');if(vids.length>0){vids.forEach(function(v){if(v.paused){v.muted=false;var p=v.play();if(p&&p.catch){p.catch(function(){v.muted=true;v.play();});}}else{v.pause();}});}else{var f=document.getElementById('baynith-live-frame')||document.getElementById('baynith-player-frame')||document.querySelector('iframe');if(f&&f.contentWindow){f.contentWindow.postMessage('{\"event\":\"command\",\"func\":\"playVideo\",\"args\":[]}','*');}}}catch(e){}})();",
                                null
                            )
                            return@setOnKeyListener true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                        android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            (view as? android.webkit.WebView)?.evaluateJavascript(
                                "(function(){try{if(typeof window.__neliTvSeek==='function'&&window.__neliTvSeek(-10)){return;}document.querySelectorAll('video').forEach(function(v){v.currentTime=Math.max(0,(v.currentTime||0)-10);});}catch(e){}})();",
                                null
                            )
                            return@setOnKeyListener true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                        android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            (view as? android.webkit.WebView)?.evaluateJavascript(
                                "(function(){try{if(typeof window.__neliTvSeek==='function'&&window.__neliTvSeek(10)){return;}document.querySelectorAll('video').forEach(function(v){var d=isFinite(v.duration)?v.duration:(v.currentTime+600);v.currentTime=Math.min(d,(v.currentTime||0)+10);});}catch(e){}})();",
                                null
                            )
                            return@setOnKeyListener true
                        }
                    }
                }
                false
            }
        }
        try {
            android.webkit.CookieManager.getInstance().setAcceptCookie(true)
            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        } catch (_: Throwable) {
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            // Keep renderer IMPORTANT without waiving during brief rotation/overlay transitions so Android lmkd
            // never SIGKILLs (code -1) the active live player renderer process.
            setRendererPriorityPolicy(android.webkit.WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }
        webViewClient = object : android.webkit.WebViewClient() {
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                android.util.Log.w("NeliTvPlayer", "WebView renderer process gone (didCrash=${detail?.didCrash()}). Recovering safely.")
                onRendererCrashed()
                try {
                    view?.let { wv ->
                        wv.webChromeClient = null
                        wv.webViewClient = android.webkit.WebViewClient()
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.post {
                            try {
                                wv.removeAllViews()
                                wv.destroy()
                            } catch (_: Throwable) {
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
                return true
            }

            override fun shouldInterceptRequest(
                view: android.webkit.WebView?,
                request: android.webkit.WebResourceRequest?
            ): android.webkit.WebResourceResponse? {
                if (suppressBrokenWidevineHal) {
                    if (channel.isLiveBroadcast) {
                        val fullScreenManifest = com.example.player.EmulatorManifestFullScreenHelper.interceptManifestIfNeeded(
                            request = request,
                            userAgent = capturedUserAgent
                        )
                        if (fullScreenManifest != null) return fullScreenManifest
                    }
                    val patched = interceptHtmlWithEmulatorWidevineGuard(
                        request = request,
                        userAgent = capturedUserAgent
                    )
                    if (patched != null) return patched
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(
                view: android.webkit.WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                super.onPageStarted(view, url, favicon)
                if (view != null && suppressBrokenWidevineHal) {
                    try {
                        view.evaluateJavascript(EMULATOR_WIDEVINE_EME_GUARD_JS, null)
                    } catch (_: Throwable) {
                    }
                }
                onPageStarted()
            }

            override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                super.onPageFinished(view, url)
                onPageFinished()
                if (view != null) {
                    try {
                        view.onResume()
                        if (suppressBrokenWidevineHal) {
                            view.evaluateJavascript(EMULATOR_WIDEVINE_EME_GUARD_JS, null)
                        }
                        if (com.example.ui.tv.NeliTvDetector.isTelevision(ctx)) {
                            view.requestFocus()
                        }
                        if (isYoutubeEmbed || !channel.isLiveBroadcast) {
                            view.evaluateJavascript(
                                "(function(){try{if(window.__neliAutoplayOnce){window.__neliAutoplayOnce();}}catch(e){}})();",
                                null
                            )
                        } else if (!isBaynithLiveEmbed) {
                            view.evaluateJavascript(buildFullPageEmbedFitJs(initialFitMode), null)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }

            override fun onReceivedError(
                view: android.webkit.WebView?,
                request: android.webkit.WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    onLoadError()
                }
            }

            override fun shouldOverrideUrlLoading(
                view: android.webkit.WebView?,
                request: android.webkit.WebResourceRequest?
            ): Boolean {
                val targetUri = request?.url?.toString().orEmpty()
                if (isYoutubeEmbed && request?.isForMainFrame == true && (
                        targetUri.contains("youtube.com/watch", ignoreCase = true) ||
                        targetUri.contains("youtu.be/", ignoreCase = true) ||
                        targetUri.startsWith("intent://", ignoreCase = true) ||
                        targetUri.startsWith("vnd.youtube:", ignoreCase = true)
                    )
                ) {
                    // Never allow top-level escape to external YouTube app/site
                    return true
                }
                return false
            }
        }
        webChromeClient = object : android.webkit.WebChromeClient() {
            override fun getDefaultVideoPoster(): android.graphics.Bitmap? {
                return try {
                    android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).apply {
                        eraseColor(android.graphics.Color.BLACK)
                    }
                } catch (_: Throwable) {
                    null
                }
            }

            override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                if (request == null) return
                post {
                    try {
                        if (suppressBrokenWidevineHal) {
                            val allowed = request.resources.filter {
                                it != android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                            }.toTypedArray()
                            if (allowed.isNotEmpty()) {
                                request.grant(allowed)
                            } else {
                                request.deny()
                            }
                        } else {
                            request.grant(request.resources)
                        }
                    } catch (_: Throwable) {
                        try {
                            super.onPermissionRequest(request)
                        } catch (_: Throwable) {
                        }
                    }
                }
            }

            override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) {
                    onShowCustomFullscreen(view, callback)
                } else {
                    super.onShowCustomView(view, callback)
                }
            }

            override fun onHideCustomView() {
                onHideCustomFullscreen()
                super.onHideCustomView()
            }
        }
        setBackgroundColor(android.graphics.Color.BLACK)
        // Use default hardware-accelerated window layer (LAYER_TYPE_NONE) so Portrait->Landscape rotation
        // never clips or freezes the WebView surface at pre-rotation portrait dimensions.
        setLayerType(android.view.View.LAYER_TYPE_NONE, null)
        addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val newW = right - left
            val newH = bottom - top
            val oldW = oldRight - oldLeft
            val oldH = oldBottom - oldTop
            if ((newW != oldW || newH != oldH) && newW > 0 && newH > 0) {
                (v as? android.webkit.WebView)?.post {
                    try {
                        v.scrollTo(0, 0)
                        v.evaluateJavascript(
                            "(function(){try{window.scrollTo(0,0);window.dispatchEvent(new Event('resize'));if(window.__neliFitFullPage){window.__neliFitFullPage();}}catch(e){}})();",
                            null
                        )
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        onWebViewReady(this)

        if (isBaynithLiveEmbed && resolvedTargetUrl.startsWith("http", ignoreCase = true)) {
            // Host ALL Baynith Live TV channels (Azam TV, Super Sport HD, EPL League TV, and all server channels)
            // using the unified full-screen 16:9 <iframe> embed template with official HTTPS origin base URL.
            val liveIframeHtml = com.example.player.NeliEmbedPlayerHelper.buildFastLiveTvEmbedHtml(
                embedUrl = resolvedTargetUrl,
                title = channel.name
            )
            loadDataWithBaseURL(
                "${com.example.player.NeliEmbedPlayerHelper.NELI_EMBED_ORIGIN}/",
                liveIframeHtml,
                "text/html",
                "UTF-8",
                null
            )
        } else if (isYoutubeEmbed) {
            // Frame inside a full-screen 100% viewport HTML wrapper with HTTPS baseUrl so origin/referer & allow="autoplay" work identically to live websites
            val fullScreenHtml = com.example.player.NeliEmbedPlayerHelper.buildFullScreenNeliEmbedHtml(
                videoIdOrUrl = resolvedTargetUrl.ifBlank { channel.streamUrl }
            )
            loadDataWithBaseURL(
                "${com.example.player.NeliEmbedPlayerHelper.NELI_EMBED_ORIGIN}/",
                fullScreenHtml,
                "text/html",
                "UTF-8",
                null
            )
        } else if (resolvedTargetUrl.startsWith("http://", ignoreCase = true) ||
            resolvedTargetUrl.startsWith("https://", ignoreCase = true)
        ) {
            loadUrl(resolvedTargetUrl)
        } else {
            val rawHtml = channel.embeddedHtml.trim()
            val htmlContent = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">
                    <style>
                        html, body {
                            margin: 0;
                            padding: 0;
                            width: 100%;
                            height: 100%;
                            background-color: #000000;
                            overflow: hidden;
                        }
                        iframe {
                            width: 100%;
                            height: 100%;
                            border: 0;
                            display: block;
                        }
                    </style>
                </head>
                <body>
                    $rawHtml
                </body>
                </html>
            """.trimIndent()
            loadDataWithBaseURL("${com.example.player.NeliEmbedPlayerHelper.NELI_EMBED_ORIGIN}/", htmlContent, "text/html", "UTF-8", null)
        }
    }
}

@Composable
private fun EmbeddedPlayerRecoveryCard(
    title: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = null,
            tint = NeliMagenta,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Jaribu Tena", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}


