package com.example.ui.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.ads.NeliDirectAdsManager
import com.example.ads.NeliDirectPlayerOverlayAd
import com.example.ai.NeliVoiceActionType
import com.example.data.UserLocationManager
import com.example.player.LivePlayerController
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import kotlinx.coroutines.delay

/**
 * Dedicated Cinema Android TV Player Page (Media3 ExoPlayer):
 * - YouTube-grade forward cache (up to 3 minutes ahead) + 3-minute offline back-seek RAM cache
 *   so seeking forward rarely reloads and rewinding works instantly even without internet.
 * - Crisp centered loader whenever loading, buffering, or seeking forward/backward.
 * - 5-second one-shot Auto-Caption on start or restart from 00:00 (after any 5s TZ sponsor ad):
 *   e.g. "Hexed • Now Playing" or "Squid Game • Season 1 Episode 3".
 * - Series Next Episode / Previous Episode + full interactive Episode Selector strip on TV remote.
 * - Short TV ▲ / ▼ remote surfing with continuous seamless transition to the next Short TV content.
 * - Rock-solid Back / Exit handling: ALWAYS returns to TV Home/Search and NEVER kicks user out of app.
 * - 100% unclickable 5-second auto-skip TZ-only Classic Brand overlay (0 ads for VIP/Admin/Midnight).
 */
@OptIn(UnstableApi::class)
@Composable
fun NeliTvPlayerPage(
    target: TvPlayableTarget,
    voicePausedForListening: Boolean = false,
    externalVoiceAction: Pair<Int, NeliVoiceActionType>? = null,
    onSelectEpisodeIndex: (Int) -> Unit = {},
    onNavigateShortDelta: (Int) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playerFocusRequester = remember { FocusRequester() }
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val directSponsorAds by NeliDirectAdsManager.ads.collectAsState()

    val orderedUrls = remember(target.streamUrl, target.fallbackUrls) {
        (listOf(target.streamUrl) + target.fallbackUrls)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    var activeUrlIndex by remember(target.id, target.streamUrl) { mutableIntStateOf(0) }
    var retryTick by remember(target.id, target.streamUrl) { mutableIntStateOf(0) }
    var hasStreamError by remember(target.id, activeUrlIndex, retryTick) { mutableStateOf(false) }
    var subtitlesEnabled by remember { mutableStateOf(true) }
    var pendingResumePositionMs by remember(target.id, target.seasonNumber, target.episodeNumber) {
        val savedEntry = com.example.data.NeliWatchProgressManager.continueWatching.value.firstOrNull {
            it.id == target.id || (target.isSeries && it.seriesId == target.id)
        }
        val initialPos = if (!target.isLive &&
            savedEntry != null &&
            savedEntry.lastPositionMs > 10_000L &&
            savedEntry.progressPercent in 2..94
        ) {
            savedEntry.lastPositionMs
        } else {
            0L
        }
        mutableLongStateOf(initialPos)
    }
    val activeStreamUrl = orderedUrls.getOrElse(activeUrlIndex) { target.streamUrl }

    // 5-Second Auto-Skip TZ-only Classic Brand Overlay (strictly non-VIP/Admin, non-Midnight, unclickable on TV)
    val tzOverlayAd = remember(directSponsorAds, regionInfo.countryCode, target.isAdult, target.id) {
        if (target.isAdult || target.isShortTv) {
            null
        } else {
            NeliDirectAdsManager.getActiveAdsForPlacement(
                context = context,
                placement = NeliDirectAdsManager.PLACEMENT_PLAYER_OVERLAY,
                countryCode = regionInfo.countryCode,
                isMidnightContext = target.isAdult
            ).firstOrNull()
        }
    }
    val overlayDedupKey = remember(target.id, target.streamUrl) {
        "tv_${target.id}_${target.seasonNumber}_${target.episodeNumber}"
    }
    var overlayDismissed by remember(overlayDedupKey) {
        mutableStateOf(NeliDirectAdsManager.hasRecentlyShownPlayerOverlay(overlayDedupKey))
    }
    val showTvDirectAd = tzOverlayAd != null && !overlayDismissed

    var showOverlay by remember { mutableStateOf(true) }
    var showEpisodeSelector by remember(target.id) { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember(target.id, activeStreamUrl, retryTick) { mutableStateOf(true) }
    var seekLoaderLabel by remember { mutableStateOf<String?>(null) }
    var currentPosMs by remember(target.id) { mutableLongStateOf(0L) }
    var durationMs by remember(target.id) { mutableLongStateOf(0L) }
    var bufferedPosMs by remember(target.id) { mutableLongStateOf(0L) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var episodeEndedForUpNext by remember(target.id, target.currentEpisodeIndex) { mutableStateOf(false) }
    var upNextDismissed by remember(target.id, target.currentEpisodeIndex) { mutableStateOf(false) }
    var upNextCountdownSec by remember(target.id, target.currentEpisodeIndex) { mutableIntStateOf(6) }
    var statusNotice by remember(target.id, activeStreamUrl, retryTick) {
        mutableStateOf(
            if (target.shouldAutoSkipSwahiliIntro) "Swahili Intro Skipped • Starting at 05:30" else ""
        )
    }

    // 5-second one-shot "Now Playing" Auto-Caption (shown once at start/restart at 0 after ad completes)
    var hasShownNowPlayingCaption by remember(overlayDedupKey) { mutableStateOf(false) }
    var showNowPlayingCaption by remember(overlayDedupKey) { mutableStateOf(false) }
    val nowPlayingCaptionText = remember(target.title, target.isSeries, target.seasonNumber, target.episodeNumber) {
        if (target.isSeries && target.episodeNumber > 0) {
            val s = target.seasonNumber.coerceAtLeast(1)
            "${target.title}  •  Season $s Episode ${target.episodeNumber}"
        } else {
            "${target.title}  •  Now Playing"
        }
    }

    val trackSelector = remember(target.id, activeStreamUrl, retryTick) {
        androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredAudioLanguages("en", "eng", "sw", "swa")
                    .setPreferredTextLanguages("en", "sw")
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            )
        }
    }

    // Apply live CC On/Off changes immediately without restarting stream
    LaunchedEffect(trackSelector, subtitlesEnabled) {
        runCatching {
            trackSelector.setParameters(
                trackSelector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            )
        }
    }

    // Fast-Start + YouTube-style Forward Buffer Cache (3 mins ahead) + Back-Seek Offline RAM Cache (3 mins behind)
    val exoPlayer = remember(target.id, activeStreamUrl, retryTick) {
        val renderersFactory = com.example.player.SafeMedia3RenderersFactory(context)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_500)
            .setReadTimeoutMs(14_000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
        val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory))
            .setLoadErrorHandlingPolicy(androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(4))

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ if (target.isShortTv) 10_000 else 28_000,
                /* maxBufferMs = */ if (target.isShortTv) 60_000 else 180_000,
                /* bufferForPlaybackMs = */ if (target.isShortTv) 400 else 650,
                /* bufferForPlaybackAfterRebufferMs = */ if (target.isShortTv) 900 else 1_500
            )
            // Keep 3 full minutes of already-watched frames in RAM so back-seek works even without internet!
            .setBackBuffer(
                /* backBufferDurationMs = */ if (target.isShortTv) 45_000 else 180_000,
                /* retainBackBufferFromKeyframe = */ true
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(activeStreamUrl))
                playWhenReady = !showTvDirectAd
                prepare()
            }
    }

    // Request focus immediately so TV remote keys are captured cleanly
    LaunchedEffect(Unit) {
        runCatching { playerFocusRequester.requestFocus() }
    }

    // Pause during 5s TZ ad overlay & mark shown; trigger 5s Now Playing auto-caption once right after ad!
    LaunchedEffect(showTvDirectAd, overlayDedupKey) {
        if (showTvDirectAd) {
            NeliDirectAdsManager.markPlayerOverlayShown(overlayDedupKey)
            runCatching { exoPlayer.pause() }
            isPlaying = false
        } else {
            runCatching {
                if (!voicePausedForListening) {
                    exoPlayer.play()
                    isPlaying = true
                }
            }
            if (!hasShownNowPlayingCaption) {
                hasShownNowPlayingCaption = true
                showNowPlayingCaption = true
                delay(5_000L)
                showNowPlayingCaption = false
            }
        }
    }

    // Pause while "Hey Neli" listens, auto-resume cleanly when voice finishes or 3s timeout expires
    LaunchedEffect(voicePausedForListening) {
        if (showTvDirectAd) return@LaunchedEffect
        if (voicePausedForListening) {
            runCatching { exoPlayer.pause() }
            isPlaying = false
        } else {
            runCatching { exoPlayer.play() }
            isPlaying = true
        }
    }

    // Execute hands-free voice commands directly inside TV Player (silent instant response)
    LaunchedEffect(externalVoiceAction?.first) {
        val action = externalVoiceAction?.second ?: return@LaunchedEffect
        if (showTvDirectAd) return@LaunchedEffect
        lastInteractionMs = System.currentTimeMillis()
        showOverlay = true
        when (action) {
            NeliVoiceActionType.PAUSE -> {
                exoPlayer.pause()
                isPlaying = false
            }
            NeliVoiceActionType.RESUME -> {
                exoPlayer.play()
                isPlaying = true
            }
            NeliVoiceActionType.SEEK_FORWARD -> {
                if (!target.isLive) {
                    seekLoaderLabel = "Seeking +10s..."
                    val nextPos = (exoPlayer.currentPosition + 10_000L)
                        .coerceAtMost(exoPlayer.duration.coerceAtLeast(exoPlayer.currentPosition + 10_000L))
                    exoPlayer.seekTo(nextPos)
                }
            }
            NeliVoiceActionType.SEEK_BACKWARD -> {
                if (!target.isLive) {
                    seekLoaderLabel = "Rewinding -10s..."
                    exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                }
            }
            NeliVoiceActionType.NEXT_ITEM -> {
                if (target.isShortTv) {
                    onNavigateShortDelta(1)
                } else if (target.hasNextEpisode) {
                    onSelectEpisodeIndex(target.currentEpisodeIndex + 1)
                }
            }
            NeliVoiceActionType.PREVIOUS_ITEM -> {
                if (target.isShortTv) {
                    onNavigateShortDelta(-1)
                } else if (target.hasPreviousEpisode) {
                    onSelectEpisodeIndex(target.currentEpisodeIndex - 1)
                }
            }
            NeliVoiceActionType.GO_BACK -> onBack()
            else -> Unit
        }
    }

    // Poll playback timeline + persist TV Continue Watching progress every ~6 seconds
    LaunchedEffect(exoPlayer, target.id) {
        var tickCount = 0
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            tickCount += 1
            if (!target.isLive && !target.isAdult && currentPosMs > 5_000L && tickCount % 14 == 0) {
                com.example.data.NeliWatchProgressManager.recordPlaybackProgress(
                    context = context,
                    id = target.id,
                    title = target.title,
                    subtitle = target.subtitle,
                    posterUrl = target.posterUrl,
                    genre = if (target.isSeries) "Series" else if (target.isShortTv) "Short TV" else "Movie",
                    isLiveBroadcast = false,
                    positionMs = currentPosMs,
                    durationMs = durationMs,
                    streamUrl = activeStreamUrl,
                    seriesId = if (target.isSeries) target.id else "",
                    isSeries = target.isSeries
                )
            }
            delay(450L)
        }
    }

    // 7-Second Automatic Stall Failover Watchdog on Android TV (prevents infinite spinner on slow/dead servers)
    LaunchedEffect(exoPlayer, isBuffering, showTvDirectAd, activeUrlIndex, retryTick) {
        if (!isBuffering || showTvDirectAd || hasStreamError) return@LaunchedEffect
        val posBeforeWait = exoPlayer.currentPosition.coerceAtLeast(0L)
        delay(7_000L)
        val posAfterWait = exoPlayer.currentPosition.coerceAtLeast(0L)
        val stillStuck = isBuffering && !exoPlayer.isPlaying && (posAfterWait - posBeforeWait) < 800L
        if (stillStuck) {
            if (posAfterWait > 5_000L && !target.isLive) {
                pendingResumePositionMs = posAfterWait
            }
            if (activeUrlIndex + 1 < orderedUrls.size) {
                statusNotice = "Server slow — switching to Server ${activeUrlIndex + 2}/${orderedUrls.size}..."
                activeUrlIndex += 1
            } else if (retryTick == 0) {
                statusNotice = "Reconnecting stream..."
                retryTick += 1
            } else {
                isBuffering = false
                hasStreamError = true
                statusNotice = "Stream timed out. Press Retry or switch server."
                showOverlay = true
            }
        }
    }

    LaunchedEffect(seekLoaderLabel) {
        if (seekLoaderLabel != null) {
            delay(1_100L)
            if (!isBuffering) seekLoaderLabel = null
        }
    }

    DisposableEffect(exoPlayer, target.shouldAutoSkipSwahiliIntro, activeUrlIndex, orderedUrls, retryTick) {
        var appliedSwahiliSkip = false
        var appliedSavedResume = false
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                if (playbackState == Player.STATE_READY) {
                    hasStreamError = false
                    seekLoaderLabel = null
                    val resumeMs = pendingResumePositionMs
                    if (!appliedSavedResume && resumeMs > 5_000L && !target.isLive) {
                        appliedSavedResume = true
                        val dur = exoPlayer.duration
                        if (exoPlayer.isCurrentMediaItemSeekable && (dur == C.TIME_UNSET || resumeMs < dur - 8_000L)) {
                            exoPlayer.seekTo(resumeMs)
                            statusNotice = "Resumed at ${formatTvTime(resumeMs)}"
                        }
                        pendingResumePositionMs = 0L
                    } else if (target.shouldAutoSkipSwahiliIntro && !appliedSwahiliSkip && !target.isLive) {
                        appliedSwahiliSkip = true
                        val dur = exoPlayer.duration
                        val skipMs = LivePlayerController.SWAHILI_MOVIE_INTRO_SKIP_MS
                        if (exoPlayer.isCurrentMediaItemSeekable &&
                            (dur == C.TIME_UNSET || dur > skipMs + 10_000L) &&
                            exoPlayer.currentPosition < skipMs - 3_000L
                        ) {
                            exoPlayer.seekTo(skipMs)
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (target.isShortTv) {
                        onNavigateShortDelta(1)
                    } else if (target.hasNextEpisode && !upNextDismissed) {
                        episodeEndedForUpNext = true
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val posBeforeFail = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (posBeforeFail > 5_000L && !target.isLive) {
                    pendingResumePositionMs = posBeforeFail
                }
                if (activeUrlIndex + 1 < orderedUrls.size) {
                    statusNotice = "Switching to backup Server ${activeUrlIndex + 2}/${orderedUrls.size}..."
                    isBuffering = true
                    activeUrlIndex += 1
                } else {
                    isBuffering = false
                    hasStreamError = true
                    seekLoaderLabel = null
                    statusNotice = "Unable to play this stream right now. Select Retry or Switch Server."
                    showOverlay = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            runCatching {
                val finalPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val finalDur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                if (!target.isLive && !target.isAdult && finalPos > 5_000L) {
                    com.example.data.NeliWatchProgressManager.recordPlaybackProgress(
                        context = context,
                        id = target.id,
                        title = target.title,
                        subtitle = target.subtitle,
                        posterUrl = target.posterUrl,
                        genre = if (target.isSeries) "Series" else if (target.isShortTv) "Short TV" else "Movie",
                        isLiveBroadcast = false,
                        positionMs = finalPos,
                        durationMs = finalDur,
                        streamUrl = activeStreamUrl,
                        seriesId = if (target.isSeries) target.id else "",
                        isSeries = target.isSeries
                    )
                }
                exoPlayer.removeListener(listener)
                exoPlayer.release()
            }
        }
    }

    LaunchedEffect(lastInteractionMs, showOverlay, showEpisodeSelector) {
        if (showOverlay && !showEpisodeSelector) {
            delay(4_500L)
            showOverlay = false
        }
    }

    // Rock-solid BackHandler: closes episode drawer first, otherwise returns cleanly to TV Home/Search (NEVER exits app!)
    BackHandler(enabled = true) {
        if (showEpisodeSelector) {
            showEpisodeSelector = false
        } else {
            onBack()
        }
    }

    fun triggerSeek(deltaMs: Long) {
        if (target.isLive) return
        val maxDur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: (exoPlayer.currentPosition + 10_000L)
        val targetPos = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxDur)
        // Show loader when seeking forward past buffered cache, or brief feedback
        if (deltaMs > 0L && targetPos > exoPlayer.bufferedPosition) {
            isBuffering = true
            seekLoaderLabel = "Loading ahead..."
        } else {
            seekLoaderLabel = if (deltaMs > 0L) "+10s" else "-10s (Cached)"
        }
        // If user restarts to 00:00, allow the 5-second Now Playing caption once again
        if (targetPos <= 1_500L && currentPosMs > 15_000L) {
            hasShownNowPlayingCaption = false
        }
        exoPlayer.seekTo(targetPos)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode

                // Handle Back & TV Exit strictly on KeyUp (consuming KeyDown) so Android never leaks to Activity.finish()!
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B || code == 172) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        return@onPreviewKeyEvent true
                    }
                    if (keyEvent.type == KeyEventType.KeyUp) {
                        if (showEpisodeSelector) {
                            showEpisodeSelector = false
                        } else {
                            onBack()
                        }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent true
                }

                // While 5s Classic Brand TV ad overlay is active, swallow ALL other keys (100% unclickable!)
                if (showTvDirectAd) {
                    return@onPreviewKeyEvent true
                }

                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastInteractionMs = System.currentTimeMillis()
                showOverlay = true

                // Let focused episode/control buttons handle center/left/right when episode selector is open
                if (showEpisodeSelector) {
                    if (code == KeyEvent.KEYCODE_DPAD_UP) {
                        showEpisodeSelector = false
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }

                when (code) {
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (target.isShortTv) {
                            onNavigateShortDelta(1)
                            true
                        } else if (target.seriesEpisodes.size > 1) {
                            showEpisodeSelector = true
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (target.isShortTv) {
                            onNavigateShortDelta(-1)
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                            isPlaying = false
                        } else {
                            exoPlayer.play()
                            isPlaying = true
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        triggerSeek(10_000L)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        triggerSeek(-10_000L)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT,
                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (target.isShortTv) {
                            onNavigateShortDelta(1)
                            true
                        } else if (target.hasNextEpisode) {
                            onSelectEpisodeIndex(target.currentEpisodeIndex + 1)
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (target.isShortTv) {
                            onNavigateShortDelta(-1)
                            true
                        } else if (target.hasPreviousEpisode) {
                            onSelectEpisodeIndex(target.currentEpisodeIndex - 1)
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .testTag("tv_player_page")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        )

        // Centered Buffering / Forward-Seek Loader
        if (!showTvDirectAd && (isBuffering || (seekLoaderLabel != null && isBuffering))) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xBB070A12))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp)
                    .testTag("tv_player_loading_spinner"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    color = NeliMagenta,
                    strokeWidth = 3.5.dp,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = seekLoaderLabel ?: "Loading...",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (!showTvDirectAd && seekLoaderLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xAA070A12))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = seekLoaderLabel!!,
                    color = NeliGenreCyan,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // 5-Second One-Shot Auto-Caption: "Hexed • Now Playing" / "Squid Game • Season 1 Episode 3"
        AnimatedVisibility(
            visible = !showTvDirectAd && showNowPlayingCaption,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 42.dp, top = 36.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xDD090D18))
                    .border(
                        width = 1.4.dp,
                        brush = Brush.horizontalGradient(listOf(NeliMagenta, NeliGenreCyan)),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .testTag("tv_player_now_playing_caption"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(NeliMagenta)
                )
                Text(
                    text = nowPlayingCaptionText,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Interactive TV Transport & Series Episode Overlay
        AnimatedVisibility(
            visible = !showTvDirectAd && (showOverlay || showEpisodeSelector),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xAA000000),
                            0.35f to Color.Transparent,
                            0.65f to Color.Transparent,
                            1.0f to Color(0xE0000000)
                        )
                    )
                    .padding(horizontal = 42.dp, vertical = 32.dp)
            ) {
                // Top Title + Status Info (offset down slightly if Now Playing caption is visible)
                if (!showNowPlayingCaption) {
                    Column(
                        modifier = Modifier.align(Alignment.TopStart),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = if (target.isSeries && target.episodeNumber > 0) {
                                "${target.title}  •  S${target.seasonNumber.coerceAtLeast(1)} E${target.episodeNumber}"
                            } else {
                                target.title
                            },
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (target.subtitle.isNotBlank()) {
                            Text(
                                text = target.subtitle,
                                color = NeliGenreCyan,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (statusNotice.isNotBlank()) {
                            Text(
                                text = statusNotice,
                                color = Color(0xFFFDE047),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Bottom Timeline + Cached Buffer Bar + Transport & Episodes Strip
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // YouTube-style Playback + Forward Buffer Cache Progress Bar
                    if (!target.isLive && durationMs > 0L) {
                        val playedFrac = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        val bufferedFrac = (bufferedPosMs.toFloat() / durationMs.toFloat()).coerceIn(playedFrac, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White.copy(alpha = 0.22f))
                            ) {
                                // Cached-ahead track
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(bufferedFrac)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.White.copy(alpha = 0.45f))
                                )
                                // Current played track
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(playedFrac)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Brush.horizontalGradient(listOf(NeliMagenta, NeliGenreCyan)))
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatTvTime(currentPosMs),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formatTvTime(durationMs),
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Bottom Control Bar with Play/Pause, Seek, Next Episode, & Hints
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xB80E1220))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = NeliMagenta,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (isPlaying) "Playing • OK to Pause" else "Paused • OK to Resume",
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (hasStreamError) {
                                TvPlayerActionPill(
                                    label = "Retry",
                                    icon = Icons.Default.Refresh,
                                    highlighted = true,
                                    onClick = {
                                        hasStreamError = false
                                        isBuffering = true
                                        statusNotice = "Retrying stream..."
                                        retryTick += 1
                                    }
                                )
                            }
                            if (orderedUrls.size > 1) {
                                TvPlayerActionPill(
                                    label = "Server ${activeUrlIndex + 1}/${orderedUrls.size}",
                                    icon = Icons.Default.SwapHoriz,
                                    highlighted = hasStreamError,
                                    onClick = {
                                        if (currentPosMs > 5_000L && !target.isLive) {
                                            pendingResumePositionMs = currentPosMs
                                        }
                                        val nextIdx = (activeUrlIndex + 1) % orderedUrls.size
                                        hasStreamError = false
                                        isBuffering = true
                                        statusNotice = "Switching to Server ${nextIdx + 1}/${orderedUrls.size}..."
                                        activeUrlIndex = nextIdx
                                    }
                                )
                            }
                            if (!target.isLive) {
                                TvPlayerActionPill(
                                    label = if (subtitlesEnabled) "CC On" else "CC Off",
                                    icon = Icons.Default.Subtitles,
                                    highlighted = subtitlesEnabled,
                                    onClick = {
                                        subtitlesEnabled = !subtitlesEnabled
                                        statusNotice = if (subtitlesEnabled) "Subtitles Enabled" else "Subtitles Off"
                                    }
                                )
                            }
                            if (target.hasPreviousEpisode) {
                                TvPlayerActionPill(
                                    label = "Prev Ep",
                                    icon = Icons.Default.SkipPrevious,
                                    onClick = { onSelectEpisodeIndex(target.currentEpisodeIndex - 1) }
                                )
                            }
                            if (!target.isLive) {
                                TvPlayerActionPill(
                                    label = "-10s",
                                    icon = Icons.Default.Replay10,
                                    onClick = { triggerSeek(-10_000L) }
                                )
                                TvPlayerActionPill(
                                    label = "+10s",
                                    icon = Icons.Default.Forward10,
                                    onClick = { triggerSeek(10_000L) }
                                )
                            }
                            if (target.hasNextEpisode) {
                                TvPlayerActionPill(
                                    label = "Next Ep",
                                    icon = Icons.Default.SkipNext,
                                    highlighted = !hasStreamError,
                                    onClick = { onSelectEpisodeIndex(target.currentEpisodeIndex + 1) }
                                )
                            }
                            Text(
                                text = when {
                                    target.isShortTv -> "▲ Prev • ▼ Next"
                                    target.seriesEpisodes.size > 1 -> "▼ Episodes (${target.seriesEpisodes.size})"
                                    else -> "◀ -10s • +10s ▶"
                                },
                                color = Color(0xFFCBD5E1),
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Interactive Series Episode Selector Strip (press Down on TV remote to pick any episode!)
                    if (showEpisodeSelector && target.seriesEpisodes.size > 1) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xE60B0F1A))
                                .border(1.dp, NeliGenreCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                .padding(vertical = 12.dp)
                                .testTag("tv_player_episode_selector"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Select Episode (${target.title}) • Press ▲ to hide",
                                color = NeliGenreCyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(target.seriesEpisodes) { idx, ep ->
                                    val isActive = idx == target.currentEpisodeIndex
                                    Row(
                                        modifier = Modifier
                                            .tvButtonGrow(
                                                shape = RoundedCornerShape(12.dp),
                                                focusScale = 1.07f,
                                                onClick = {
                                                    showEpisodeSelector = false
                                                    onSelectEpisodeIndex(idx)
                                                }
                                            )
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isActive) NeliMagenta else Color(0xFF181E30))
                                            .border(
                                                width = 1.dp,
                                                color = if (isActive) Color.White else Color.White.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                showEpisodeSelector = false
                                                onSelectEpisodeIndex(idx)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .testTag("tv_ep_chip_${ep.seasonNumber}_${ep.episodeNumber}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "S${ep.seasonNumber} E${ep.episodeNumber}",
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        if (ep.title.isNotBlank() && !ep.title.contains("Episode", true)) {
                                            Text(
                                                text = ep.title,
                                                color = Color.White.copy(alpha = 0.8f),
                                                fontSize = 12.sp,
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
        }

        // Netflix-TV "Skip Intro" Pill during opening 3 minutes of a Series episode
        val showTvSkipIntro = target.isSeries &&
            !target.isShortTv &&
            !target.isLive &&
            !hasStreamError &&
            currentPosMs in 5_000L..165_000L &&
            (durationMs == 0L || durationMs > 300_000L)
        if (showTvSkipIntro) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = if (showOverlay) 126.dp else 36.dp)
                    .tvButtonGrow(
                        shape = RoundedCornerShape(12.dp),
                        focusScale = 1.08f,
                        onClick = {
                            triggerSeek(85_000L)
                            statusNotice = "Skipped Intro (+85s)"
                        }
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE614192B))
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                    .clickable {
                        triggerSeek(85_000L)
                        statusNotice = "Skipped Intro (+85s)"
                    }
                    .padding(horizontal = 18.dp, vertical = 11.dp)
                    .testTag("tv_skip_intro_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = "Skip Intro",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Skip Intro",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Netflix-TV Auto-Play Next Episode Countdown Card (triggers at final 12s or episode end)
        val nextTvEpisode = if (!target.isShortTv && target.hasNextEpisode) {
            target.seriesEpisodes.getOrNull(target.currentEpisodeIndex + 1)
        } else null
        val showTvUpNextCard = nextTvEpisode != null &&
            !upNextDismissed &&
            !hasStreamError &&
            (episodeEndedForUpNext || (durationMs > 30_000L && currentPosMs >= (durationMs - 12_000L)))

        LaunchedEffect(showTvUpNextCard, target.id, target.currentEpisodeIndex) {
            if (!showTvUpNextCard) {
                upNextCountdownSec = 6
                return@LaunchedEffect
            }
            for (sec in 6 downTo 1) {
                upNextCountdownSec = sec
                delay(1_000L)
            }
            onSelectEpisodeIndex(target.currentEpisodeIndex + 1)
        }

        if (showTvUpNextCard && nextTvEpisode != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = if (showOverlay) 126.dp else 36.dp)
                    .widthIn(min = 280.dp, max = 380.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF00B0F1D))
                    .border(1.5.dp, NeliGenreCyan.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .testTag("tv_up_next_card"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "UP NEXT IN ${upNextCountdownSec}s",
                    color = NeliGenreCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp
                )
                Text(
                    text = buildString {
                        append("Season ${nextTvEpisode.seasonNumber} • Episode ${nextTvEpisode.episodeNumber}")
                        val cleanTitle = nextTvEpisode.title.trim()
                        if (cleanTitle.isNotBlank() && !cleanTitle.contains("Episode", ignoreCase = true)) {
                            append(" — ")
                            append(cleanTitle)
                        }
                    },
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvPlayerActionPill(
                        label = "Play Next Now",
                        icon = Icons.Default.SkipNext,
                        highlighted = true,
                        onClick = { onSelectEpisodeIndex(target.currentEpisodeIndex + 1) }
                    )
                    TvPlayerActionPill(
                        label = "Cancel",
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        highlighted = false,
                        onClick = {
                            upNextDismissed = true
                            episodeEndedForUpNext = false
                        }
                    )
                }
            }
        }

        // 5-Second Auto-Skip Unclickable TZ-Only Classic Brand Overlay on Android TV
        if (tzOverlayAd != null) {
            NeliDirectPlayerOverlayAd(
                ad = tzOverlayAd,
                visible = showTvDirectAd,
                onDismiss = {
                    overlayDismissed = true
                    NeliDirectAdsManager.markPlayerOverlayShown(overlayDedupKey)
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun TvPlayerActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .tvButtonGrow(
                shape = RoundedCornerShape(10.dp),
                focusScale = 1.08f,
                onClick = onClick
            )
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) NeliMagenta else Color(0xFF1A2033))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun formatTvTime(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
