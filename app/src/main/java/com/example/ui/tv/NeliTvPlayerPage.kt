package com.example.ui.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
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
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.NeliWatchProgressManager
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * PAGE 3 — Redesigned YouTube-TV style Android TV Video Player Page:
 * - ZERO ads, ZERO browsing header over playback, ZERO fake controls.
 * - Preserves Media3 ExoPlayer + SafeMedia3RenderersFactory + forward/back RAM cache + multi-server failover.
 * - Controls auto-hide after 5 seconds (5,000ms) with safe focus restoration.
 * - Exact remote control behavior:
 *   • OK: Show controls / toggle Play-Pause on Shorts / open Live TV info & channels / confirm seek / activate control.
 *   • LEFT/RIGHT: 5s step seek + continuous long-press seek + seek preview card + OK confirm (never switches Shorts).
 *   • UP/DOWN: Shorts prev/next inline; Live TV prev/next channel inline; Movies/Series show/navigate controls.
 *   • BACK: Close panel -> cancel seek -> hide controls -> exit player cleanly.
 * - Series Episode Side Panel, Next Episode Countdown + Auto Next toggle, Shorts 9:16 responsive frame,
 *   Live TV overlay channel list, real Media3 Audio/Subtitle/Quality/Speed/Aspect Settings, and auto-reconnect.
 */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NeliTvPlayerPage(
    target: TvPlayableTarget,
    isOfflineMode: Boolean = false,
    networkRestoredTick: Long = 0L,
    onSelectEpisodeIndex: (Int) -> Unit = {},
    onNavigateShortDelta: (Int) -> Unit = {},
    onSelectChannelIndex: (Int) -> Unit = {},
    onNavigateChannelDelta: (Int) -> Unit = {},
    onSelectLanguageSource: (Int) -> Unit = {},
    externalPlaybackCommand: com.example.voice.NeliVoiceNavigationEvent.PlaybackControl? = null,
    externalPlaybackCommandTick: Int = 0,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val preferences by NeliWatchProgressManager.preferences.collectAsState()
    val episodeProgressMap by NeliWatchProgressManager.episodeProgressMap.collectAsState()

    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val timelineFocusRequester = remember { FocusRequester() }
    val episodesBtnFocusRequester = remember { FocusRequester() }
    val settingsBtnFocusRequester = remember { FocusRequester() }
    val channelsBtnFocusRequester = remember { FocusRequester() }
    var isTimelineFocused by remember { mutableStateOf(false) }

    val currentEpisodeEntry = target.seriesEpisodes.getOrNull(target.currentEpisodeIndex)
    val progressKeyId = remember(target.id, currentEpisodeEntry?.id) {
        if (target.isSeries && currentEpisodeEntry != null) currentEpisodeEntry.id else target.id
    }

    // Stream URL failover ordering + Base44 live auto-renewing ticket state
    var liveRecoveredUrls by remember(target.id, target.streamUrl) { mutableStateOf<List<String>>(emptyList()) }
    var liveRecoveryAttempted by remember(target.id, target.streamUrl) { mutableStateOf(false) }
    var activeRenewedUrl by remember(target.id, target.streamUrl) { mutableStateOf(target.streamUrl) }
    var activeClearKeys by remember(target.id, target.streamUrl) { mutableStateOf(target.clearKeys) }
    var activeStreamFormat by remember(target.id, target.streamUrl) { mutableStateOf(target.streamFormat) }
    var activeWidevineLicenseUrl by remember(target.id, target.streamUrl) { mutableStateOf(target.widevineLicenseUrl) }
    var base44RecoveryAttempt by remember(target.id, target.streamUrl) { mutableIntStateOf(0) }
    var hasRenderedFirstFrame by remember(target.id, target.streamUrl) { mutableStateOf(false) }
    var tvTicketRefreshTrigger by remember(target.id, target.streamUrl) { mutableIntStateOf(0) }
    // Background renew_after ticket stored silently in RAM (never interrupts healthy playback!)
    var pendingRenewedTicket by remember(target.id, target.streamUrl) {
        mutableStateOf<com.example.data.BaynithLiveChannelsClient.Base44PlaybackTicket?>(null)
    }
    var forceFreshOnNextRecovery by remember(target.id, target.streamUrl) { mutableStateOf(false) }
    var usedChannelsJsonBackup by remember(target.id, target.streamUrl) { mutableStateOf(false) }

    val orderedUrls = remember(activeRenewedUrl, target.fallbackUrls, liveRecoveredUrls) {
        val baseList = buildList {
            add(activeRenewedUrl)
            addAll(target.fallbackUrls)
            com.example.data.HongniuApiService.buildHttpDowngradeUrl(activeRenewedUrl)?.let { add(it) }
            addAll(liveRecoveredUrls)
        }
        baseList
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    var activeUrlIndex by remember(target.id, activeRenewedUrl) { mutableIntStateOf(0) }
    var retryTick by remember(target.id, activeRenewedUrl) { mutableIntStateOf(0) }
    var hasStreamError by remember(target.id, activeUrlIndex, retryTick) {
        mutableStateOf(target.initialErrorMessage.isNotBlank() && activeRenewedUrl.isBlank())
    }
    var isReconnecting by remember(target.id, activeUrlIndex, retryTick) { mutableStateOf(false) }

    val isMidnightTarget = remember(target.id, target.isAdult, target.subtitle) {
        target.isAdult || NeliWatchProgressManager.isMidnightEntry(
            id = target.id,
            seriesId = target.id,
            genre = target.subtitle,
            isAdultFlag = target.isAdult
        )
    }

    // Resume position (preserving individual episode progress OR movie progress, and exact position across network reconnects!)
    // Strict privacy: Midnight / 18+ content never resumes from or writes to Continue Watching.
    var pendingResumePositionMs by remember(target.id, target.streamUrl, progressKeyId, isMidnightTarget) {
        val savedPos = when {
            target.isLive || isMidnightTarget -> 0L
            target.isSeries && currentEpisodeEntry != null -> {
                val epPos = NeliWatchProgressManager.getEpisodeResumePositionMs(context, currentEpisodeEntry.id)
                if (epPos > 5_000L) epPos else 0L
            }
            else -> {
                val moviePos = NeliWatchProgressManager.getResumePositionMs(context, target.id)
                if (moviePos > 5_000L) moviePos else 0L
            }
        }
        mutableLongStateOf(savedPos)
    }

    val activeStreamUrl = orderedUrls.getOrElse(activeUrlIndex) { target.streamUrl }

    // UI Overlay & Panel State
    var showControls by remember(target.id, target.streamUrl) { mutableStateOf(true) }
    var activePanel by remember(target.id) { mutableStateOf(TvPlayerActivePanel.NONE) }
    var lastClosedPanel by remember { mutableStateOf(TvPlayerActivePanel.NONE) }
    var isSeekingMode by remember(target.id, target.streamUrl) { mutableStateOf(false) }
    var seekPreviewMs by remember(target.id, target.streamUrl) { mutableLongStateOf(0L) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Playback State
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember(target.id, activeStreamUrl, retryTick) {
        mutableStateOf(!(target.initialErrorMessage.isNotBlank() && activeRenewedUrl.isBlank()))
    }
    var currentPosMs by remember(target.id, target.streamUrl) { mutableLongStateOf(0L) }
    var durationMs by remember(target.id, target.streamUrl) { mutableLongStateOf(0L) }
    var bufferedPosMs by remember(target.id, target.streamUrl) { mutableLongStateOf(0L) }
    var statusBanner by remember(target.id, activeStreamUrl, retryTick) {
        mutableStateOf(if (target.initialErrorMessage.isNotBlank() && activeRenewedUrl.isBlank()) target.initialErrorMessage else "")
    }

    // Next Episode State
    var showNextEpisodeOverlay by remember(target.id, target.currentEpisodeIndex) { mutableStateOf(false) }
    var nextEpisodeDismissed by remember(target.id, target.currentEpisodeIndex) { mutableStateOf(false) }
    var nextEpisodeCountdown by remember(target.id, target.currentEpisodeIndex) { mutableIntStateOf(10) }

    // Settings State (real Media3 tracks + playback speed + aspect mode)
    var subtitlesEnabled by remember { mutableStateOf(true) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var aspectMode by remember { mutableStateOf(TvPlayerAspectMode.FIT) }
    var audioTrackChoices by remember(target.id, activeStreamUrl) { mutableStateOf<List<TvTrackChoice>>(emptyList()) }
    var selectedAudioTrackId by remember(target.id, activeStreamUrl) { mutableStateOf("auto") }
    var subtitleTrackChoices by remember(target.id, activeStreamUrl) { mutableStateOf<List<TvTrackChoice>>(emptyList()) }
    var selectedSubtitleTrackId by remember(target.id, activeStreamUrl) { mutableStateOf("auto") }
    var qualityChoices by remember(target.id, activeStreamUrl) {
        mutableStateOf(listOf(TvTrackChoice("auto", "Auto")))
    }
    var selectedQualityId by remember(target.id, activeStreamUrl) { mutableStateOf("auto") }

    // Fast-start low-rendition cap (maxHeight = 480 for first 10s on Live TV), then lift so ABR climbs to HD
    var fastStartLowCapActive by remember(target.id, activeStreamUrl, retryTick) {
        mutableStateOf(target.isLive)
    }
    LaunchedEffect(target.id, activeStreamUrl, retryTick, target.isLive) {
        if (target.isLive) {
            fastStartLowCapActive = true
            delay(10_000L)
            fastStartLowCapActive = false
        } else {
            fastStartLowCapActive = false
        }
    }

    val trackSelector = remember(target.id, activeStreamUrl, retryTick) {
        DefaultTrackSelector(context).apply {
            val paramsBuilder = buildUponParameters()
                .setPreferredAudioLanguages("en", "eng", "sw", "swa")
                .setPreferredTextLanguages("en", "sw")
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
            if (target.isLive) {
                paramsBuilder.setMaxVideoSize(Int.MAX_VALUE, 480)
            }
            setParameters(paramsBuilder)
        }
    }

    // Apply live subtitle / audio / quality / fast-start cap changes without reloading stream
    LaunchedEffect(
        trackSelector,
        subtitlesEnabled,
        selectedAudioTrackId,
        selectedSubtitleTrackId,
        selectedQualityId,
        fastStartLowCapActive
    ) {
        runCatching {
            val builder = trackSelector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)

            val chosenAudio = audioTrackChoices.firstOrNull { it.id == selectedAudioTrackId }
            if (chosenAudio?.languageCode != null) {
                builder.setPreferredAudioLanguage(chosenAudio.languageCode)
            }

            val chosenSub = subtitleTrackChoices.firstOrNull { it.id == selectedSubtitleTrackId }
            if (chosenSub?.languageCode != null) {
                builder.setPreferredTextLanguage(chosenSub.languageCode)
            }

            val chosenQual = qualityChoices.firstOrNull { it.id == selectedQualityId }
            if (chosenQual != null && chosenQual.heightPx > 0) {
                builder.setMaxVideoSize(Int.MAX_VALUE, chosenQual.heightPx)
            } else if (target.isLive && fastStartLowCapActive) {
                builder.setMaxVideoSize(Int.MAX_VALUE, 480)
            } else {
                builder.clearVideoSizeConstraints()
            }
            trackSelector.setParameters(builder)
        }
    }

    // Ultra-fast Android TV Media3 ExoPlayer: pooled HTTP/2 + ClearKey DASH + chunkless HLS + fast first-frame start
    val exoPlayer = remember(target.id, activeStreamUrl, activeClearKeys, retryTick) {
        val renderersFactory = com.example.player.SafeMedia3RenderersFactory(context)
        val pooledUpstreamFactory = com.example.player.NeliLocalStreamEngine.createPooledHttpDataSourceFactory(
            streamUrl = activeStreamUrl,
            isLive = target.isLive
        )
        val isDashStream = activeStreamFormat.equals("dash", ignoreCase = true) ||
            activeStreamUrl.contains(".mpd", ignoreCase = true) ||
            activeStreamUrl.contains("/dash/", ignoreCase = true) ||
            activeStreamUrl.contains("/api/v1/manifest", ignoreCase = true)
        val allowHwWidevine = activeWidevineLicenseUrl.isNotBlank() &&
            activeClearKeys.isEmpty() &&
            !com.example.player.SafeMedia3RenderersFactory.hasBrokenDrmHal()
        val needsClearKeyWrapper = !allowHwWidevine && (isDashStream || activeClearKeys.isNotEmpty())
        val effectiveUpstream = if (needsClearKeyWrapper) {
            val encodedQuery = runCatching { android.net.Uri.parse(activeStreamUrl).encodedQuery }.getOrNull()
            val decryptor = if (activeClearKeys.isNotEmpty()) {
                com.example.player.Mp4CencDecryptor(activeClearKeys)
            } else null
            com.example.player.ClearKeyDecryptingDataSource.Factory(
                upstreamFactory = pooledUpstreamFactory,
                encodedManifestQuery = encodedQuery,
                decryptor = decryptor
            )
        } else {
            pooledUpstreamFactory
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, effectiveUpstream)
        val errorPolicy = androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(2)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(errorPolicy)

        val loadControl = if (target.isLive) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(4_000, 12_000, 350, 1_200)
                .setBackBuffer(3_000, false)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    if (target.isShortTv) 6_000 else 15_000,
                    if (target.isShortTv) 45_000 else 150_000,
                    if (target.isShortTv) 150 else 250,
                    if (target.isShortTv) 450 else 900
                )
                .setBackBuffer(
                    if (target.isShortTv) 35_000 else 180_000,
                    true
                )
                .setTargetBufferBytes(64 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }

        val isHlsStream = !isDashStream && (
            activeStreamFormat.equals("hls", ignoreCase = true) ||
                activeStreamUrl.contains(".m3u8", ignoreCase = true) ||
                activeStreamUrl.contains("m3u8", ignoreCase = true)
            )

        val bwMeter = if (target.isLive) {
            androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(context)
                .setInitialBitrateEstimate(500_000L)
                .setResetOnNetworkTypeChange(true)
                .build()
        } else {
            null
        }

        val builder = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
        if (bwMeter != null) {
            builder.setBandwidthMeter(bwMeter)
        }
        builder.build().apply {
            val isUnresolvedEndpoint = activeStreamUrl.isBlank() ||
                activeStreamUrl.contains("/api/v1/live/play", ignoreCase = true) ||
                activeStreamUrl.contains("/api/channels/", ignoreCase = true)
            if (!isUnresolvedEndpoint) {
                val mediaItemBuilder = MediaItem.Builder().setUri(activeStreamUrl)
                if (target.isLive) {
                    mediaItemBuilder.setLiveConfiguration(
                        MediaItem.LiveConfiguration.Builder()
                            .setTargetOffsetMs(3_000L)
                            .setMinOffsetMs(1_500L)
                            .setMaxOffsetMs(12_000L)
                            .build()
                    )
                }
                if (isDashStream) {
                    mediaItemBuilder.setMimeType(androidx.media3.common.MimeTypes.APPLICATION_MPD)
                    if (allowHwWidevine) {
                        val licHeaders = buildMap {
                            if (target.widevineAuthToken.isNotBlank()) {
                                put("Authorization", "Bearer ${target.widevineAuthToken}")
                                put("nv-authorizations", target.widevineAuthToken)
                            }
                        }
                        mediaItemBuilder.setDrmConfiguration(
                            MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                                .setLicenseUri(activeWidevineLicenseUrl)
                                .setLicenseRequestHeaders(licHeaders)
                                .setForceDefaultLicenseUri(true)
                                .build()
                        )
                    }
                    val dashSource = androidx.media3.exoplayer.dash.DashMediaSource.Factory(dataSourceFactory)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItemBuilder.build())
                    setMediaSource(dashSource)
                } else if (isHlsStream) {
                    val hlsSource = androidx.media3.exoplayer.hls.HlsMediaSource.Factory(dataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItemBuilder.build())
                    setMediaSource(hlsSource)
                } else {
                    setMediaItem(mediaItemBuilder.build())
                }
                if (!target.isLive) {
                    playbackParameters = PlaybackParameters(playbackSpeed)
                }
                volume = 1.0f
                playWhenReady = true
                prepare()
            }
        }
    }

    // Background silent Base44 renew_after refresh in RAM ONLY — NEVER interrupts healthy active playback!
    DisposableEffect(target.id, target.base44ChannelId) {
        val chRef = target.liveChannelRef
        if (target.isLive && target.base44ChannelId.isNotBlank() && chRef != null) {
            com.example.data.BaynithLiveChannelsClient.startActiveChannelAutoRenewal(chRef) { freshTicket ->
                pendingRenewedTicket = freshTicket
            }
        }
        onDispose {
            if (target.base44ChannelId.isNotBlank()) {
                com.example.data.BaynithLiveChannelsClient.stopActiveChannelAutoRenewal(target.base44ChannelId)
            }
        }
    }

    // Base44 silent recovery ONLY when playback breaks (error / >6s stall) or user presses Retry (&fresh=1)
    LaunchedEffect(tvTicketRefreshTrigger, target.id, target.base44ChannelId) {
        if (tvTicketRefreshTrigger <= 0 || !target.isLive || target.base44ChannelId.isBlank()) return@LaunchedEffect
        val chRef = target.liveChannelRef ?: return@LaunchedEffect

        // 1. Instant 0ms swap to background-renewed RAM ticket if available and not forcing &fresh=1
        val staged = pendingRenewedTicket
        if (!forceFreshOnNextRecovery && staged != null && staged.isStillValid() && staged.streamUrl != activeRenewedUrl) {
            pendingRenewedTicket = null
            forceFreshOnNextRecovery = true
            hasStreamError = false
            isReconnecting = true
            isBuffering = true
            statusBanner = "Reconnecting…"
            activeRenewedUrl = staged.streamUrl
            activeClearKeys = staged.clearKeys
            activeStreamFormat = staged.streamFormat
            activeWidevineLicenseUrl = staged.licenseUrl.orEmpty()
            activeUrlIndex = 0
            retryTick += 1
            return@LaunchedEffect
        }

        // After 2 failed Baynith TV attempts, fail over immediately to bundled channels.json backup!
        if (base44RecoveryAttempt >= 2 && !usedChannelsJsonBackup) {
            val backup = com.example.data.BaynithLiveChannelsClient.getChannelsJsonBackupTicket(chRef)
            if (backup != null && backup.streamUrl.isNotBlank()) {
                usedChannelsJsonBackup = true
                hasStreamError = false
                isReconnecting = true
                isBuffering = true
                statusBanner = "Switching to backup server…"
                activeRenewedUrl = backup.streamUrl
                activeClearKeys = backup.clearKeys
                activeStreamFormat = backup.streamFormat
                activeWidevineLicenseUrl = ""
                activeUrlIndex = 0
                retryTick += 1
                return@LaunchedEffect
            }
        }

        val backoffs = longArrayOf(0L, 1_200L, 3_000L, 5_000L)
        if (base44RecoveryAttempt >= backoffs.size) {
            if (!usedChannelsJsonBackup) {
                val backup = com.example.data.BaynithLiveChannelsClient.getChannelsJsonBackupTicket(chRef)
                if (backup != null && backup.streamUrl.isNotBlank()) {
                    usedChannelsJsonBackup = true
                    hasStreamError = false
                    isReconnecting = true
                    isBuffering = true
                    statusBanner = "Switching to backup server…"
                    activeRenewedUrl = backup.streamUrl
                    activeClearKeys = backup.clearKeys
                    activeStreamFormat = backup.streamFormat
                    activeWidevineLicenseUrl = ""
                    activeUrlIndex = 0
                    retryTick += 1
                    return@LaunchedEffect
                }
            }
            hasStreamError = true
            isBuffering = false
            isReconnecting = false
            statusBanner = "Stream unavailable • Press Retry"
            return@LaunchedEffect
        }
        val useFreshParam = forceFreshOnNextRecovery || base44RecoveryAttempt >= 1
        val waitMs = if (forceFreshOnNextRecovery && base44RecoveryAttempt == 0) 0L else backoffs[base44RecoveryAttempt]
        base44RecoveryAttempt += 1
        hasStreamError = false
        isReconnecting = true
        isBuffering = true
        statusBanner = "Reconnecting…"
        if (waitMs > 0L) delay(waitMs)

        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                com.example.data.BaynithLiveChannelsClient.resolvePlaybackTicketDetailed(
                    channel = chRef,
                    forceRefresh = true,
                    freshTicket = useFreshParam
                )
            }.getOrNull()
        }
        val fresh = result?.ticket
        if (fresh != null && fresh.isStillValid()) {
            pendingRenewedTicket = null
            forceFreshOnNextRecovery = true
            activeRenewedUrl = fresh.streamUrl
            activeClearKeys = fresh.clearKeys
            activeStreamFormat = fresh.streamFormat
            activeWidevineLicenseUrl = fresh.licenseUrl.orEmpty()
            activeUrlIndex = 0
            retryTick += 1
        } else if (!usedChannelsJsonBackup) {
            val backup = com.example.data.BaynithLiveChannelsClient.getChannelsJsonBackupTicket(chRef)
            if (backup != null && backup.streamUrl.isNotBlank()) {
                usedChannelsJsonBackup = true
                hasStreamError = false
                isReconnecting = true
                isBuffering = true
                statusBanner = "Switching to backup server…"
                activeRenewedUrl = backup.streamUrl
                activeClearKeys = backup.clearKeys
                activeStreamFormat = backup.streamFormat
                activeWidevineLicenseUrl = ""
                activeUrlIndex = 0
                retryTick += 1
            } else if (base44RecoveryAttempt < backoffs.size) {
                forceFreshOnNextRecovery = true
                tvTicketRefreshTrigger += 1
            } else {
                hasStreamError = true
                isBuffering = false
                isReconnecting = false
                statusBanner = result?.errorMessage ?: "Stream unavailable • Press Retry"
            }
        } else if (base44RecoveryAttempt < backoffs.size) {
            forceFreshOnNextRecovery = true
            tvTicketRefreshTrigger += 1
        } else {
            hasStreamError = true
            isBuffering = false
            isReconnecting = false
            statusBanner = result?.errorMessage ?: "Stream unavailable • Press Retry"
        }
    }

    // Apply live playback speed updates
    LaunchedEffect(exoPlayer, playbackSpeed, target.isLive) {
        if (!target.isLive) {
            runCatching { exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed) }
        }
    }

    // Execute external Android TV voice / MediaSession playback commands cleanly on ExoPlayer
    LaunchedEffect(externalPlaybackCommandTick, exoPlayer) {
        val cmd = externalPlaybackCommand ?: return@LaunchedEffect
        if (externalPlaybackCommandTick <= 0) return@LaunchedEffect
        lastInteractionMs = System.currentTimeMillis()
        when (cmd.action) {
            com.example.voice.NeliVoiceAction.PAUSE_PLAYBACK -> {
                runCatching { exoPlayer.pause() }
                showControls = true
            }
            com.example.voice.NeliVoiceAction.RESUME_PLAYBACK -> {
                runCatching { exoPlayer.play() }
            }
            com.example.voice.NeliVoiceAction.SEEK_FORWARD -> {
                if (!target.isLive) {
                    val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
                    val targetPos = (cmd.seekPositionMs ?: (exoPlayer.currentPosition + cmd.seekDeltaMs))
                        .coerceIn(0L, dur)
                    runCatching { exoPlayer.seekTo(targetPos) }
                    showControls = true
                }
            }
            com.example.voice.NeliVoiceAction.SEEK_BACKWARD -> {
                if (!target.isLive) {
                    val targetPos = (cmd.seekPositionMs ?: (exoPlayer.currentPosition - cmd.seekDeltaMs))
                        .coerceAtLeast(0L)
                    runCatching { exoPlayer.seekTo(targetPos) }
                    showControls = true
                }
            }
            else -> Unit
        }
    }

    // Keep Android MediaSession & Media3 MediaLibraryService synced with active Android TV playback
    LaunchedEffect(target.id, target.title, target.subtitle, isPlaying, isBuffering, currentPosMs, durationMs) {
        com.example.player.NeliMediaSessionManager.updatePlaybackState(
            title = target.title,
            subtitle = target.subtitle.ifBlank { if (target.isLive) "NeliPlay Live TV" else "NeliPlay TV" },
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            positionMs = currentPosMs,
            durationMs = durationMs,
            artworkUrl = target.posterUrl,
            isLive = target.isLive
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            com.example.player.NeliMediaSessionManager.updateStoppedState()
        }
    }

    // Pre-first-frame black-screen watchdog (5s): recovers even if ExoPlayer entered STATE_READY
    // without rendering a video frame, testing Base44 &fresh=1 first then channels.json backup!
    LaunchedEffect(activeStreamUrl, retryTick, hasStreamError, hasRenderedFirstFrame, isOfflineMode) {
        if (!target.isLive || target.base44ChannelId.isBlank() || hasStreamError || hasRenderedFirstFrame || isOfflineMode) {
            return@LaunchedEffect
        }
        delay(5_000L)
        if (!hasRenderedFirstFrame && !hasStreamError && !isOfflineMode) {
            forceFreshOnNextRecovery = true
            isReconnecting = true
            statusBanner = "Reconnecting…"
            tvTicketRefreshTrigger += 1
        }
    }

    // Post-first-frame stall watchdog (>6s stall on Base44 live channel triggers silent renewal)
    LaunchedEffect(activeStreamUrl, retryTick, isBuffering, hasStreamError, hasRenderedFirstFrame, orderedUrls) {
        if (!isBuffering || hasStreamError || isOfflineMode) return@LaunchedEffect
        if (target.isLive && target.base44ChannelId.isNotBlank()) {
            if (!hasRenderedFirstFrame) return@LaunchedEffect
            delay(6_000L)
            if (isBuffering && !hasStreamError && !exoPlayer.isPlaying) {
                isReconnecting = true
                statusBanner = "Reconnecting…"
                tvTicketRefreshTrigger += 1
            }
        } else if (currentPosMs <= 500L) {
            delay(10_000L)
            if (isBuffering && !hasStreamError && exoPlayer.currentPosition <= 500L && !exoPlayer.isPlaying) {
                if (activeUrlIndex + 1 < orderedUrls.size) {
                    activeUrlIndex += 1
                    statusBanner = "Switching to faster server..."
                } else {
                    hasStreamError = true
                    isBuffering = false
                    statusBanner = "Stream server timed out. Checking backup mirrors..."
                }
            }
        }
    }

    // One-shot live Hongniu backup/XML/Locomotive/P2P parser recovery when cached URLs fail on Android TV
    LaunchedEffect(hasStreamError, target.id, target.streamUrl, liveRecoveryAttempted, isOfflineMode) {
        if (!hasStreamError || liveRecoveryAttempted || isOfflineMode || target.isLive) return@LaunchedEffect
        val isHongniuTarget = target.id.startsWith("hn_", ignoreCase = true) ||
            com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(target.streamUrl) ||
            com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(activeStreamUrl)
        if (!isHongniuTarget) return@LaunchedEffect

        liveRecoveryAttempted = true
        statusBanner = "Refreshing fresh stream from backup servers..."
        isBuffering = true

        val recovered = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val found = mutableListOf<String>()
            val vodId = target.id.removePrefix("hn_").trim()
            if (vodId.isNotBlank() && vodId.all { it.isDigit() }) {
                val (freshMedia, freshEps) = runCatching {
                    com.example.data.HongniuApiService.fetchDetailByProviderId(vodId, forceRefresh = true)
                }.getOrDefault(null to emptyList())

                if (target.isSeries && freshEps.isNotEmpty()) {
                    val matchedEp = freshEps.firstOrNull {
                        it.seasonNumber == target.seasonNumber && it.episodeNumber == target.episodeNumber
                    } ?: freshEps.getOrNull(target.currentEpisodeIndex)
                    matchedEp?.playbackSources
                        ?.filter { it.isDirectPlayable && it.streamUrl.isNotBlank() }
                        ?.forEach { src ->
                            found.add(src.streamUrl.trim())
                            com.example.data.HongniuApiService.buildHttpDowngradeUrl(src.streamUrl)?.let { found.add(it) }
                        }
                    matchedEp?.streamUrl?.takeIf { it.isNotBlank() }?.let { u ->
                        found.add(u.trim())
                        com.example.data.HongniuApiService.buildHttpDowngradeUrl(u)?.let { found.add(it) }
                    }
                } else if (freshMedia != null) {
                    freshMedia.playbackSources
                        .filter { it.isDirectPlayable && it.streamUrl.isNotBlank() }
                        .forEach { src ->
                            found.add(src.streamUrl.trim())
                            com.example.data.HongniuApiService.buildHttpDowngradeUrl(src.streamUrl)?.let { found.add(it) }
                        }
                    freshMedia.streamUrl.takeIf { it.isNotBlank() }?.let { u ->
                        found.add(u.trim())
                        com.example.data.HongniuApiService.buildHttpDowngradeUrl(u)?.let { found.add(it) }
                    }
                }
            }
            // Also probe Hongniu P2P accelerated parsers (hnjiexi.com / hongniujiexi.com) for a fresh direct .m3u8
            val extracted = runCatching {
                com.example.data.HongniuApiService.extractDirectM3u8FromStreamOrParser(target.streamUrl)
            }.getOrNull()
            if (!extracted.isNullOrBlank()) {
                found.add(extracted.trim())
                com.example.data.HongniuApiService.buildHttpDowngradeUrl(extracted)?.let { found.add(it) }
            }
            found.distinct().filter { candidate ->
                orderedUrls.none { existing -> existing.equals(candidate, ignoreCase = true) }
            }
        }

        if (recovered.isNotEmpty()) {
            val nextIdx = orderedUrls.size
            liveRecoveredUrls = liveRecoveredUrls + recovered
            hasStreamError = false
            statusBanner = "Connected to fresh backup server"
            activeUrlIndex = nextIdx
        } else {
            isBuffering = false
            statusBanner = "Stream temporarily unavailable • Press Retry"
        }
    }

    // Automatic reconnect on network recovery preserving exact playback position
    LaunchedEffect(networkRestoredTick) {
        if (networkRestoredTick > 0L && (hasStreamError || isReconnecting || isBuffering)) {
            if (!target.isLive && currentPosMs > 3_000L) {
                pendingResumePositionMs = currentPosMs
            }
            isReconnecting = true
            statusBanner = "Connection restored • Resuming..."
            delay(500L)
            retryTick += 1
        }
    }

    // Track offline state smoothly while playing
    LaunchedEffect(isOfflineMode) {
        if (isOfflineMode) {
            isReconnecting = true
            statusBanner = "Connection lost • Waiting to reconnect..."
        } else if (isReconnecting && !hasStreamError) {
            statusBanner = ""
            isReconnecting = false
        }
    }

    // Helper to persist both Continue Watching and per-episode progress cleanly (strictly disabled for Midnight)
    fun persistCurrentProgress(pos: Long, dur: Long) {
        if (target.isLive || isMidnightTarget || pos < 4_000L) return
        val ep = target.seriesEpisodes.getOrNull(target.currentEpisodeIndex)
        if (target.isSeries && ep != null) {
            NeliWatchProgressManager.recordEpisodeProgress(
                context = context,
                episodeId = ep.id,
                seriesId = target.id,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                positionMs = pos,
                durationMs = dur,
                isMidnightContent = false
            )
        }
        NeliWatchProgressManager.recordPlaybackProgress(
            context = context,
            id = target.id,
            title = target.title,
            subtitle = target.subtitle,
            posterUrl = target.posterUrl,
            genre = if (target.isShortTv) "Shorts" else if (target.isSeries) "Series" else "Movie",
            isLiveBroadcast = false,
            positionMs = pos,
            durationMs = dur,
            streamUrl = activeStreamUrl,
            seriesId = if (target.isSeries) target.id else "",
            isSeries = target.isSeries,
            isMidnightContent = false
        )
    }

    // Attach ExoPlayer listeners (tracks, resume seek, failover, playback end)
    DisposableEffect(exoPlayer, target.id, activeStreamUrl) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                if (playbackState == Player.STATE_READY) {
                    hasStreamError = false
                    isReconnecting = false
                    if (statusBanner.contains("Reconnect", ignoreCase = true) ||
                        statusBanner.contains("Connection", ignoreCase = true)
                    ) {
                        statusBanner = ""
                    }
                    val resumeAt = pendingResumePositionMs
                    if (!target.isLive && resumeAt > 5_000L && exoPlayer.currentPosition < 4_000L) {
                        val safeDur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
                        if (resumeAt < safeDur - 6_000L) {
                            exoPlayer.seekTo(resumeAt)
                        }
                        pendingResumePositionMs = 0L
                    } else if (target.shouldAutoSkipSwahiliIntro &&
                        exoPlayer.currentPosition < 10_000L &&
                        pendingResumePositionMs <= 0L
                    ) {
                        val safeDur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                        if (safeDur > 420_000L) {
                            exoPlayer.seekTo(330_000L)
                            statusBanner = "Swahili intro skipped"
                        }
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    if (!target.isLive) {
                        persistCurrentProgress(exoPlayer.duration.coerceAtLeast(currentPosMs), exoPlayer.duration.coerceAtLeast(durationMs))
                    }
                    if (target.isShortTv) {
                        onNavigateShortDelta(1)
                    } else if (target.isSeries && target.hasNextEpisode) {
                        showNextEpisodeOverlay = true
                        nextEpisodeDismissed = false
                    }
                }
            }

            override fun onRenderedFirstFrame() {
                hasRenderedFirstFrame = true
                base44RecoveryAttempt = 0
                forceFreshOnNextRecovery = false
                isReconnecting = false
                isBuffering = false
                if (statusBanner.contains("Buffering", ignoreCase = true) ||
                    statusBanner.contains("Reconnect", ignoreCase = true)
                ) {
                    statusBanner = ""
                }
            }

            override fun onIsPlayingChanged(playingNow: Boolean) {
                isPlaying = playingNow
            }

            override fun onTracksChanged(tracks: Tracks) {
                val audios = mutableListOf(TvTrackChoice("auto", "Auto"))
                val subs = mutableListOf(TvTrackChoice("auto", "Auto"))
                val heights = mutableSetOf<Int>()

                tracks.groups.forEachIndexed { groupIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                                val label = fmt.label?.takeIf { it.isNotBlank() }
                                    ?: lang?.let { Locale(it).displayLanguage.replaceFirstChar { c -> c.uppercase() } }
                                    ?: "Track ${groupIdx + 1}"
                                if (audios.none { it.label.equals(label, ignoreCase = true) }) {
                                    audios.add(TvTrackChoice("audio_${lang ?: groupIdx}_$i", label, languageCode = lang))
                                }
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                                val label = fmt.label?.takeIf { it.isNotBlank() }
                                    ?: lang?.let { Locale(it).displayLanguage.replaceFirstChar { c -> c.uppercase() } }
                                    ?: "Subtitle ${groupIdx + 1}"
                                if (subs.none { it.label.equals(label, ignoreCase = true) }) {
                                    subs.add(TvTrackChoice("sub_${lang ?: groupIdx}_$i", label, languageCode = lang))
                                }
                            }
                        }
                        C.TRACK_TYPE_VIDEO -> {
                            for (i in 0 until group.length) {
                                val h = group.getTrackFormat(i).height
                                if (h in 240..2160) heights.add(h)
                            }
                        }
                    }
                }
                audioTrackChoices = audios
                subtitleTrackChoices = subs
                qualityChoices = buildList {
                    add(TvTrackChoice("auto", "Auto"))
                    heights.sortedDescending().forEach { h ->
                        add(TvTrackChoice("q_${h}p", "${h}p", heightPx = h))
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (target.isLive && target.base44ChannelId.isNotBlank() && base44RecoveryAttempt < 4) {
                    // Silent Base44 manifest swap / &fresh=1 recovery — show small Reconnecting… overlay, never token-expired error
                    hasStreamError = false
                    isReconnecting = true
                    isBuffering = true
                    statusBanner = "Reconnecting…"
                    tvTicketRefreshTrigger += 1
                    return
                }
                if (activeUrlIndex + 1 < orderedUrls.size) {
                    statusBanner = "Switching backup stream..."
                    if (!target.isLive && currentPosMs > 3_000L) {
                        pendingResumePositionMs = currentPosMs
                    }
                    activeUrlIndex += 1
                } else {
                    hasStreamError = true
                    isBuffering = false
                    isReconnecting = isOfflineMode
                    statusBanner = if (isOfflineMode) {
                        "No internet • Reconnecting automatically..."
                    } else {
                        "Stream unavailable • Press Retry"
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val finalPos = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(currentPosMs)
            val finalDur = runCatching { exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: durationMs }.getOrDefault(durationMs)
            persistCurrentProgress(finalPos, finalDur)
            exoPlayer.removeListener(listener)
            runCatching { exoPlayer.release() }
        }
    }

    // Poll playback timeline & save progress every ~5 seconds + detect approaching end of episode
    LaunchedEffect(exoPlayer, target.id, target.currentEpisodeIndex) {
        var pollTick = 0
        while (true) {
            val pos = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(currentPosMs)
            val dur = runCatching { exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L }.getOrDefault(durationMs)
            val buf = runCatching { exoPlayer.bufferedPosition.coerceAtLeast(0L) }.getOrDefault(bufferedPosMs)
            currentPosMs = pos
            durationMs = dur
            bufferedPosMs = buf

            // Show Next Episode overlay when <= 15s remain in a Series episode
            if (target.isSeries && target.hasNextEpisode && !nextEpisodeDismissed && dur > 30_000L) {
                val remainingMs = dur - pos
                if (remainingMs in 1L..15_000L && !showNextEpisodeOverlay) {
                    showNextEpisodeOverlay = true
                    nextEpisodeCountdown = (remainingMs / 1000L).toInt().coerceIn(5, 15)
                }
            }

            pollTick += 1
            if (pollTick % 10 == 0 && !target.isLive && pos > 4_000L) {
                persistCurrentProgress(pos, dur)
            }
            delay(500L)
        }
    }

    // Auto-countdown for Next Episode overlay when Auto Next is enabled
    LaunchedEffect(showNextEpisodeOverlay, preferences.tvAutoNextEpisodeEnabled, target.currentEpisodeIndex) {
        if (showNextEpisodeOverlay && preferences.tvAutoNextEpisodeEnabled && target.hasNextEpisode) {
            var secs = nextEpisodeCountdown.coerceIn(5, 15)
            while (secs > 0 && showNextEpisodeOverlay && preferences.tvAutoNextEpisodeEnabled) {
                nextEpisodeCountdown = secs
                delay(1_000L)
                secs -= 1
            }
            if (showNextEpisodeOverlay && preferences.tvAutoNextEpisodeEnabled && target.hasNextEpisode) {
                showNextEpisodeOverlay = false
                onSelectEpisodeIndex(target.currentEpisodeIndex + 1)
            }
        }
    }

    // Strict 5-second auto-hide for controls (safe focus restoration to root!)
    LaunchedEffect(showControls, isPlaying, activePanel, isSeekingMode, showNextEpisodeOverlay, lastInteractionMs) {
        if (showControls &&
            isPlaying &&
            activePanel == TvPlayerActivePanel.NONE &&
            !isSeekingMode &&
            !showNextEpisodeOverlay
        ) {
            delay(5_000L)
            if (System.currentTimeMillis() - lastInteractionMs >= 4_900L &&
                activePanel == TvPlayerActivePanel.NONE &&
                !isSeekingMode &&
                !showNextEpisodeOverlay
            ) {
                showControls = false
            }
        }
    }

    // Safe focus management whenever controls/panels open or close (NEVER focus hidden controls!)
    LaunchedEffect(showControls, activePanel, showNextEpisodeOverlay) {
        if (activePanel == TvPlayerActivePanel.NONE && !showNextEpisodeOverlay) {
            if (!showControls) {
                runCatching { rootFocusRequester.requestFocus() }
            } else {
                val targetFocus = when (lastClosedPanel) {
                    TvPlayerActivePanel.EPISODES -> episodesBtnFocusRequester
                    TvPlayerActivePanel.SETTINGS -> settingsBtnFocusRequester
                    TvPlayerActivePanel.LIVE_CHANNELS -> channelsBtnFocusRequester
                    TvPlayerActivePanel.NONE -> playPauseFocusRequester
                }
                lastClosedPanel = TvPlayerActivePanel.NONE
                runCatching { targetFocus.requestFocus() }
                    .onFailure { runCatching { playPauseFocusRequester.requestFocus() } }
            }
        }
    }

    // Auto-clear brief status banners
    LaunchedEffect(statusBanner) {
        if (statusBanner.isNotBlank() && !hasStreamError && !isReconnecting) {
            delay(3_000L)
            statusBanner = ""
        }
    }

    fun registerInteraction() {
        lastInteractionMs = System.currentTimeMillis()
    }

    fun togglePlayPause() {
        registerInteraction()
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            isPlaying = false
        } else {
            exoPlayer.play()
            isPlaying = true
        }
    }

    fun closeActivePanel() {
        lastClosedPanel = activePanel
        activePanel = TvPlayerActivePanel.NONE
        showControls = true
        registerInteraction()
    }

    fun handlePlayerBack() {
        when {
            activePanel != TvPlayerActivePanel.NONE -> closeActivePanel()
            showNextEpisodeOverlay -> {
                showNextEpisodeOverlay = false
                nextEpisodeDismissed = true
                registerInteraction()
            }
            isSeekingMode -> {
                isSeekingMode = false
                registerInteraction()
            }
            showControls -> {
                showControls = false
            }
            else -> {
                onBack()
            }
        }
    }

    BackHandler(enabled = true) {
        handlePlayerBack()
    }

    fun stepSeekPreview(direction: Int, repeatCount: Int) {
        if (target.isLive || durationMs <= 0L) return
        registerInteraction()
        val stepMs = when {
            repeatCount >= 12 -> 15_000L
            repeatCount >= 5 -> 10_000L
            else -> 5_000L
        }
        val base = if (isSeekingMode) seekPreviewMs else currentPosMs
        seekPreviewMs = (base + (direction * stepMs)).coerceIn(0L, durationMs)
        isSeekingMode = true
        showControls = true
    }

    val previewArtwork = currentEpisodeEntry?.stillUrl?.ifBlank { target.posterUrl } ?: target.posterUrl
    val nextEpisode = if (target.hasNextEpisode) target.seriesEpisodes.getOrNull(target.currentEpisodeIndex + 1) else null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { composeKeyEvent ->
                val native = composeKeyEvent.nativeKeyEvent
                val keyCode = native.keyCode
                val isDown = composeKeyEvent.type == KeyEventType.KeyDown
                val isUp = composeKeyEvent.type == KeyEventType.KeyUp

                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                    if (isDown && native.repeatCount == 0) {
                        handlePlayerBack()
                    }
                    return@onPreviewKeyEvent true
                }

                // Always allow hardware media keys
                if (isDown) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            togglePlayPause()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            exoPlayer.play(); isPlaying = true; registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            exoPlayer.pause(); isPlaying = false; registerInteraction()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            stepSeekPreview(+1, native.repeatCount)
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            stepSeekPreview(-1, native.repeatCount)
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (target.isLive) {
                                onNavigateChannelDelta(1)
                                return@onPreviewKeyEvent true
                            }
                        }
                        KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (target.isLive) {
                                onNavigateChannelDelta(-1)
                                return@onPreviewKeyEvent true
                            }
                        }
                    }
                }

                // When a side panel or Next Episode prompt is open, let Compose D-pad navigate inside it
                if (activePanel != TvPlayerActivePanel.NONE || showNextEpisodeOverlay) {
                    registerInteraction()
                    return@onPreviewKeyEvent false
                }

                // When Seeking Preview Mode is active: LEFT/RIGHT scrub continuously, OK confirms & resumes!
                if (isSeekingMode) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (isDown) stepSeekPreview(-1, native.repeatCount)
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (isDown) stepSeekPreview(+1, native.repeatCount)
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (isUp) {
                                exoPlayer.seekTo(seekPreviewMs)
                                exoPlayer.play()
                                isPlaying = true
                                isSeekingMode = false
                                registerInteraction()
                            }
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (isDown) {
                                // Smoothly commit seek when stepping down from timeline back to controls
                                exoPlayer.seekTo(seekPreviewMs)
                                exoPlayer.play()
                                isPlaying = true
                                isSeekingMode = false
                                registerInteraction()
                            }
                            return@onPreviewKeyEvent false
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (isDown) {
                                isSeekingMode = false
                                registerInteraction()
                            }
                            return@onPreviewKeyEvent false
                        }
                    }
                }

                // When Controls are HIDDEN: exact TV Remote Control Matrix
                if (!showControls) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (isUp) {
                                registerInteraction()
                                when {
                                    target.isShortTv -> {
                                        togglePlayPause()
                                        showControls = true
                                    }
                                    target.isLive -> {
                                        showControls = true
                                        if (target.liveChannels.size > 1) {
                                            activePanel = TvPlayerActivePanel.LIVE_CHANNELS
                                        }
                                    }
                                    else -> {
                                        showControls = true
                                    }
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (isDown) {
                                if (target.isLive) {
                                    registerInteraction()
                                    showControls = true
                                } else {
                                    stepSeekPreview(-1, native.repeatCount)
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (isDown) {
                                if (target.isLive) {
                                    registerInteraction()
                                    showControls = true
                                } else {
                                    stepSeekPreview(+1, native.repeatCount)
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (isDown) {
                                registerInteraction()
                                when {
                                    target.isShortTv -> onNavigateShortDelta(-1)
                                    target.isLive -> onNavigateChannelDelta(-1)
                                    else -> showControls = true
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (isDown) {
                                registerInteraction()
                                when {
                                    target.isShortTv -> onNavigateShortDelta(+1)
                                    target.isLive -> onNavigateChannelDelta(+1)
                                    else -> showControls = true
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                    }
                } else {
                    // Controls are visible: refresh 5-second auto-hide timer on any navigation
                    if (isDown) registerInteraction()
                }
                false
            }
            .testTag("tv_player_page")
    ) {
        // 1. Video Rendering Surface (Shorts 9:16 Responsive TV Frame vs Fullscreen 16:9 Cinema)
        if (target.isShortTv) {
            TvShortsVideoCanvas(
                exoPlayer = exoPlayer,
                posterUrl = target.posterUrl,
                title = target.title,
                subtitle = target.subtitle,
                isPlaying = isPlaying,
                onNavigatePrev = { onNavigateShortDelta(-1) },
                onNavigateNext = { onNavigateShortDelta(+1) }
            )
        } else {
            val resizeMode = when (aspectMode) {
                TvPlayerAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                TvPlayerAspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                TvPlayerAspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        this.resizeMode = resizeMode
                        player = exoPlayer
                    }
                },
                update = { view ->
                    view.resizeMode = resizeMode
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("tv_player_surface")
            )
        }

        // 2. Centered Buffering / Reconnecting Loader
        if (isBuffering || isReconnecting) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(NeliBlackBlueDeep.copy(alpha = 0.84f))
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp)
                    .testTag("tv_player_loader"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    color = NeliPink,
                    trackColor = Color(0x33FFFFFF),
                    strokeWidth = 3.5.dp,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = if (isReconnecting) "Reconnecting…" else "Loading stream…",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 3. Stream Error Recovery Card
        if (hasStreamError) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(18.dp))
                    .background(NeliBlackBlueDeep.copy(alpha = 0.94f))
                    .border(1.5.dp, NeliPinkOrangeBrush, RoundedCornerShape(18.dp))
                    .padding(horizontal = 30.dp, vertical = 24.dp)
                    .testTag("tv_player_error_box"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = statusBanner.ifBlank { "Unable to play stream right now" },
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvPlayerActionPill(
                        icon = Icons.Default.Refresh,
                        label = "Retry",
                        isPrimary = true,
                        onClick = {
                            if (target.isLive && target.base44ChannelId.isNotBlank()) {
                                hasStreamError = false
                                isReconnecting = true
                                isBuffering = true
                                statusBanner = "Reconnecting…"
                                base44RecoveryAttempt = 0
                                pendingRenewedTicket = null
                                forceFreshOnNextRecovery = true
                                tvTicketRefreshTrigger += 1
                            } else {
                                hasStreamError = false
                                activeUrlIndex = 0
                                retryTick += 1
                            }
                        },
                        modifier = Modifier.testTag("tv_player_retry_btn")
                    )
                    TvPlayerActionPill(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = "Back",
                        onClick = onBack,
                        modifier = Modifier.testTag("tv_player_error_back_btn")
                    )
                }
            }
        }

        // 4. Minimal YouTube-TV Player Controls Overlay (auto-hides after 5s)
        AnimatedVisibility(
            visible = showControls && activePanel == TvPlayerActivePanel.NONE && !hasStreamError,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC040712),
                                Color.Transparent,
                                Color.Transparent,
                                Color(0xEE040712)
                            )
                        )
                    )
                    .padding(horizontal = 40.dp, vertical = 28.dp)
                    .testTag("tv_player_controls_overlay")
            ) {
                // Top Info Bar (Clean title + subtitle + LIVE badge — NO browsing header!)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (target.isLive) {
                                Row(
                                    modifier = Modifier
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
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                                if (target.liveChannels.isNotEmpty()) {
                                    Text(
                                        text = "CH ${target.currentChannelIndex + 1}",
                                        color = NeliWarmOrange,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            } else if (target.isShortTv) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(NeliPinkOrangeBrush)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "SHORTS",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                            Text(
                                text = target.title,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (target.subtitle.isNotBlank()) {
                            Text(
                                text = target.subtitle,
                                color = Color(0xFFC7D3EC),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (statusBanner.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(NeliBlackBlueElevated.copy(alpha = 0.9f))
                                .border(1.dp, NeliWarmOrange.copy(alpha = 0.7f), RoundedCornerShape(50))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = statusBanner,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Bottom Timeline + Action Bar (YouTube TV aesthetic)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val canFocusTimeline = !target.isLive && durationMs > 0L
                    val upToTimelineModifier = if (canFocusTimeline) {
                        Modifier.focusProperties { up = timelineFocusRequester }
                    } else Modifier

                    if (!target.isLive) {
                        TvSeekTimelineWithPreview(
                            currentPosMs = currentPosMs,
                            durationMs = durationMs,
                            bufferedPosMs = bufferedPosMs,
                            isSeekingMode = isSeekingMode,
                            seekPreviewMs = seekPreviewMs,
                            previewImageUrl = previewArtwork,
                            timelineFocusRequester = timelineFocusRequester,
                            downFocusRequester = playPauseFocusRequester,
                            onTimelineFocusChanged = { focused ->
                                isTimelineFocused = focused
                                if (focused) {
                                    registerInteraction()
                                    if (!isSeekingMode) {
                                        seekPreviewMs = currentPosMs
                                    }
                                }
                            },
                            onSeekStep = { dir, repeatCount ->
                                stepSeekPreview(dir, repeatCount)
                            },
                            onSeekConfirm = {
                                if (isSeekingMode) {
                                    exoPlayer.seekTo(seekPreviewMs)
                                    exoPlayer.play()
                                    isPlaying = true
                                    isSeekingMode = false
                                    registerInteraction()
                                } else {
                                    togglePlayPause()
                                }
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Controls: Back, Play/Pause, Prev/Next Episode or Restart
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvPlayerActionPill(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                label = "Back",
                                onClick = onBack,
                                modifier = upToTimelineModifier.testTag("tv_ctrl_back")
                            )

                            if (target.isSeries && (target.hasPreviousEpisode || target.seriesEpisodes.size > 1)) {
                                TvPlayerActionPill(
                                    icon = Icons.Default.SkipPrevious,
                                    label = "Prev Ep",
                                    onClick = {
                                        if (target.hasPreviousEpisode) {
                                            onSelectEpisodeIndex(target.currentEpisodeIndex - 1)
                                        } else {
                                            statusBanner = "Already on Episode 1"
                                        }
                                    },
                                    modifier = upToTimelineModifier.testTag("tv_ctrl_prev_ep")
                                )
                            }

                            TvPlayerActionPill(
                                icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                label = if (isPlaying) "Pause" else "Play",
                                isPrimary = true,
                                onClick = { togglePlayPause() },
                                modifier = upToTimelineModifier
                                    .focusRequester(playPauseFocusRequester)
                                    .testTag("tv_ctrl_play_pause")
                            )

                            if (target.isSeries && (target.hasNextEpisode || target.seriesEpisodes.size > 1)) {
                                TvPlayerActionPill(
                                    icon = Icons.Default.SkipNext,
                                    label = "Next Ep",
                                    onClick = {
                                        if (target.hasNextEpisode) {
                                            onSelectEpisodeIndex(target.currentEpisodeIndex + 1)
                                        } else {
                                            statusBanner = "Last available episode"
                                        }
                                    },
                                    modifier = upToTimelineModifier.testTag("tv_ctrl_next_ep")
                                )
                            }

                            if (!target.isLive) {
                                TvPlayerActionPill(
                                    icon = Icons.Default.Replay,
                                    label = "Restart",
                                    onClick = {
                                        registerInteraction()
                                        exoPlayer.seekTo(0L)
                                        exoPlayer.play()
                                        isPlaying = true
                                    },
                                    modifier = upToTimelineModifier.testTag("tv_ctrl_restart")
                                )
                            }
                        }

                        // Right Controls: Episodes / Channels / Subtitles / Settings
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (target.isSeries || target.seriesEpisodes.size > 1) {
                                val epBtnLabel = when {
                                    target.seriesEpisodes.size > 1 -> "Episodes (${target.seriesEpisodes.size})"
                                    target.isLoadingEpisodes -> "Episodes..."
                                    else -> "Episodes"
                                }
                                TvPlayerActionPill(
                                    icon = Icons.AutoMirrored.Filled.List,
                                    label = epBtnLabel,
                                    onClick = {
                                        registerInteraction()
                                        activePanel = TvPlayerActivePanel.EPISODES
                                    },
                                    modifier = upToTimelineModifier
                                        .focusRequester(episodesBtnFocusRequester)
                                        .testTag("tv_ctrl_episodes")
                                )
                            }

                            if (target.isLive && target.liveChannels.size > 1) {
                                TvPlayerActionPill(
                                    icon = Icons.Default.LiveTv,
                                    label = "Channels",
                                    onClick = {
                                        registerInteraction()
                                        activePanel = TvPlayerActivePanel.LIVE_CHANNELS
                                    },
                                    modifier = Modifier
                                        .focusRequester(channelsBtnFocusRequester)
                                        .testTag("tv_ctrl_channels")
                                )
                            }

                            if (!target.isLive) {
                                TvPlayerActionPill(
                                    icon = Icons.Default.ClosedCaption,
                                    label = if (subtitlesEnabled) "CC On" else "CC Off",
                                    isActiveHighlight = subtitlesEnabled,
                                    onClick = {
                                        registerInteraction()
                                        subtitlesEnabled = !subtitlesEnabled
                                    },
                                    modifier = upToTimelineModifier.testTag("tv_ctrl_cc")
                                )
                            }

                            TvPlayerActionPill(
                                icon = Icons.Default.Settings,
                                label = "Settings",
                                onClick = {
                                    registerInteraction()
                                    activePanel = TvPlayerActivePanel.SETTINGS
                                },
                                modifier = upToTimelineModifier
                                    .focusRequester(settingsBtnFocusRequester)
                                    .testTag("tv_ctrl_settings")
                            )
                        }
                    }
                }
            }
        }

        // 5. Series Episode Side Panel (slides smoothly from right over playing video)
        AnimatedVisibility(
            visible = activePanel == TvPlayerActivePanel.EPISODES && (target.seriesEpisodes.isNotEmpty() || target.isLoadingEpisodes || target.isSeries),
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            TvPlayerEpisodeSidePanel(
                seriesTitle = target.title,
                episodes = target.seriesEpisodes,
                currentEpisodeIndex = target.currentEpisodeIndex,
                seriesPosterFallback = target.posterUrl,
                episodeProgressMap = episodeProgressMap,
                isLoadingEpisodes = target.isLoadingEpisodes,
                onSelectEpisodeIndex = { newIdx ->
                    activePanel = TvPlayerActivePanel.NONE
                    showControls = false
                    onSelectEpisodeIndex(newIdx)
                },
                onClose = { closeActivePanel() }
            )
        }

        // 6. Live TV Overlay Channel List Panel
        AnimatedVisibility(
            visible = activePanel == TvPlayerActivePanel.LIVE_CHANNELS && target.liveChannels.isNotEmpty(),
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            TvPlayerLiveChannelListPanel(
                channels = target.liveChannels,
                currentChannelIndex = target.currentChannelIndex,
                onSelectChannelIndex = { newIdx ->
                    activePanel = TvPlayerActivePanel.NONE
                    showControls = false
                    onSelectChannelIndex(newIdx)
                },
                onClose = { closeActivePanel() }
            )
        }

        // 7. Player Settings Side Panel
        AnimatedVisibility(
            visible = activePanel == TvPlayerActivePanel.SETTINGS,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            TvPlayerSettingsPanel(
                isLive = target.isLive,
                isShortTv = target.isShortTv,
                audioChoices = audioTrackChoices,
                selectedAudioId = selectedAudioTrackId,
                onSelectAudio = { selectedAudioTrackId = it.id },
                languageSources = target.languageSources,
                activeSourceIndex = target.activeSourceIndex,
                onSelectLanguageSource = { newIdx ->
                    if (!target.isLive && currentPosMs > 3_000L) {
                        pendingResumePositionMs = currentPosMs
                    }
                    activePanel = TvPlayerActivePanel.NONE
                    onSelectLanguageSource(newIdx)
                },
                subtitlesEnabled = subtitlesEnabled,
                onToggleSubtitles = { subtitlesEnabled = it },
                subtitleChoices = subtitleTrackChoices,
                selectedSubtitleId = selectedSubtitleTrackId,
                onSelectSubtitle = { selectedSubtitleTrackId = it.id },
                qualityChoices = qualityChoices,
                selectedQualityId = selectedQualityId,
                onSelectQuality = { selectedQualityId = it.id },
                playbackSpeed = playbackSpeed,
                onSelectSpeed = { playbackSpeed = it },
                aspectMode = aspectMode,
                onSelectAspectMode = { aspectMode = it },
                onRestartPlayback = {
                    exoPlayer.seekTo(0L)
                    exoPlayer.play()
                    isPlaying = true
                },
                onClose = { closeActivePanel() }
            )
        }

        // 8. Next Episode Countdown Overlay (bottom-right)
        AnimatedVisibility(
            visible = showNextEpisodeOverlay && nextEpisode != null && activePanel == TvPlayerActivePanel.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 40.dp, bottom = 112.dp)
        ) {
            if (nextEpisode != null) {
                TvNextEpisodeOverlay(
                    nextEpisode = nextEpisode,
                    fallbackImageUrl = target.posterUrl,
                    countdownSec = nextEpisodeCountdown,
                    autoNextEnabled = preferences.tvAutoNextEpisodeEnabled,
                    onPlayNext = {
                        showNextEpisodeOverlay = false
                        onSelectEpisodeIndex(target.currentEpisodeIndex + 1)
                    },
                    onCancel = {
                        showNextEpisodeOverlay = false
                        nextEpisodeDismissed = true
                    },
                    onToggleAutoNext = { enabled ->
                        NeliWatchProgressManager.setTvAutoNextEpisodeEnabled(context, enabled)
                    }
                )
            }
        }
    }
}

/**
 * YouTube-TV inspired 9:16 Responsive Shorts Frame:
 * Keeps vertical 9:16 video centered & fitted cleanly to TV screen height with subtle ambient side pillars
 * (never stretches or crops vertical video!) and clean right-side info & navigation hints.
 */
@OptIn(UnstableApi::class)
@Composable
private fun TvShortsVideoCanvas(
    exoPlayer: ExoPlayer,
    posterUrl: String,
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    onNavigatePrev: () -> Unit,
    onNavigateNext: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NeliBlackBlueDeep)
            .testTag("tv_shorts_9_16_container")
    ) {
        // Lightweight dark cinema backdrop pillar (avoids GPU-heavy full-screen blur on Android TV)
        if (posterUrl.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(posterUrl)
                    .size(320, 180)
                    .crossfade(false)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NeliBlackBlueDeep.copy(alpha = 0.88f))
        )

        // Centered 9:16 Vertical Video Card fitted to TV height
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxHeight(0.92f)
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black)
                .border(2.dp, Color(0x55FFFFFF), RoundedCornerShape(22.dp))
                .testTag("tv_shorts_9_16_frame")
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Right-side clean Shorts title & UP/DOWN navigation guidance (matching YouTube TV Shorts layout)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(270.dp)
                .padding(end = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = NeliWarmOrange,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeliBlackBlueElevated.copy(alpha = 0.78f))
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = onNavigatePrev)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Previous Short",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "UP • Previous Short",
                    color = Color(0xFFD6DFF5),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeliBlackBlueElevated.copy(alpha = 0.78f))
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(10.dp))
                    .clickable(onClick = onNavigateNext)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Next Short",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "DOWN • Next Short",
                    color = Color(0xFFD6DFF5),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = if (isPlaying) "OK • Pause   •   ◀/▶ Seek 5s" else "OK • Play   •   ◀/▶ Seek 5s",
                color = Color(0xFF94A3C4),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun TvPlayerActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isActiveHighlight: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)

    Row(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvPlayerControlFocus(
                shape = shape,
                focusScale = 1.09f,
                borderWidth = 2.dp,
                onClick = onClick
            )
            .clip(shape)
            .then(
                when {
                    focused -> Modifier.background(Color.White)
                    isPrimary -> Modifier.background(NeliPinkOrangeBrush)
                    isActiveHighlight -> Modifier.background(NeliPink.copy(alpha = 0.85f))
                    else -> Modifier.background(Color(0xCC111B33))
                }
            )
            .then(
                if (!focused && !isPrimary) Modifier.border(1.dp, Color(0x44FFFFFF), shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (focused) NeliBlackBlueDeep else Color.White,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            color = if (focused) NeliBlackBlueDeep else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}
