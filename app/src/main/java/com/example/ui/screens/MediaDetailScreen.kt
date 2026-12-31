package com.example.ui.screens

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ads.NeliAdManager
import com.example.ads.NeliUnityBannerAd
import com.example.data.MediaContentRepository
import com.example.data.NeliDeepLinkManager
import com.example.data.NeliWatchProgressManager
import com.example.data.TmdbRepository
import com.example.model.AudioTrackOption
import com.example.model.AvailabilityStatus
import com.example.model.CastMember
import com.example.model.DownloadQualityOption
import com.example.model.EpisodeItem
import com.example.model.FreshnessCategory
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.model.PlaybackSourceOption
import com.example.player.LivePlayerController
import com.example.player.PlayerUiState
import com.example.security.NeliBiometricAuthManager
import com.example.security.NeliMidnightSecurityManager
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliScreenSizeClass
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.theme.rememberNeliScreenProfile
import com.example.ui.tv.LocalTvConfiguration
import com.example.ui.tv.NeliTvDetector
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.delay

/**
 * MovieBox-Style Clean Portrait Video Player & Inline Movie/Series Details Screen
 * styled strictly in NeliPlay's Signature OLED Dark & Magenta/Cyan/Gold Palette:
 * - Clean, minimal 16:9 Portrait Inline Video Player right at the top (Play/Pause, sleek scrubber,
 *   timestamp, aspect toggle, Fullscreen Landscape button).
 * - Title + "Info >" modal (full English synopsis, TMDB cast avatars, director, genres).
 * - Compact metadata row + pill action strip (Add to list, Share HTTPS deep link, Download, View downloads).
 * - Resource section: Quality download list for Movies, or Season dropdown + horizontal Episode tiles for Series.
 * - "For you" 3-column recommended grid + floating pill Download CTA at bottom center.
 */
@OptIn(UnstableApi::class)
@Composable
fun MediaDetailScreen(
    media: MediaContent,
    episodes: List<EpisodeItem>,
    recommendedMedia: List<MediaContent> = emptyList(),
    isInWatchlist: Boolean,
    isDownloaded: Boolean,
    downloadedIds: Set<String> = emptySet(),
    downloads: List<com.example.data.local.DownloadedItemEntity> = emptyList(),
    downloadProgress: Map<String, Int> = emptyMap(),
    downloadBannerMessage: String? = null,
    sharedInlinePlayerController: LivePlayerController? = null,
    onAcquireInlinePlayer: ((LiveChannel) -> LivePlayerController)? = null,
    onExpandInlineToFullscreen: ((LiveChannel) -> Unit)? = null,
    onBack: () -> Unit,
    onPlayChannel: (LiveChannel) -> Unit,
    onToggleWatchlist: (MediaContent) -> Unit,
    onDownloadMedia: (MediaContent) -> Unit,
    onDownloadEpisode: (EpisodeItem) -> Unit,
    onDownloadMediaWithQuality: (MediaContent, DownloadQualityOption) -> Unit = { m, _ -> onDownloadMedia(m) },
    onDownloadEpisodeWithQuality: (EpisodeItem, DownloadQualityOption) -> Unit = { ep, _ -> onDownloadEpisode(ep) },
    onSelectRecommendedMedia: (MediaContent) -> Unit = {},
    onOpenGenre: (String) -> Unit = {},
    onOpenDownloadsTab: () -> Unit = {},
    onDismissDownloadBanner: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val detailContext = LocalContext.current
    val screenProfile = rememberNeliScreenProfile()
    val isTvDevice = LocalTvConfiguration.current.isTvDevice || NeliTvDetector.isTelevision(detailContext)
    val tvPrimaryPlayFocusRequester = remember { FocusRequester() }

    var showInfoDialog by remember(media.id) { mutableStateOf(false) }
    var showQualityDialogForMedia by remember { mutableStateOf(false) }
    var pendingEpisodeForQualityDialog by remember { mutableStateOf<EpisodeItem?>(null) }
    var selectedQualityOption by remember { mutableStateOf(DownloadQualityOption.HIGH_720P) }
    var showSeriesDownloadSelectionDialog by remember { mutableStateOf(false) }
    var showSeasonMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var showServerMenu by remember { mutableStateOf(false) }

    val instantLinkedInitialMedia = remember(media.id, media.streamUrl, media.tmdbId) {
        if (media.hasPlayableStream) {
            media
        } else {
            val matched = com.example.data.NeliTmdbCatalogLinker.findInstantPlayableMatch(media)
            if (matched != null) {
                MediaContentRepository.mergeDiscoveryIntoPlayable(matched, media)
            } else media
        }
    }
    val instantLinkedInitialEpisodes = remember(instantLinkedInitialMedia.id, episodes) {
        if (episodes.any { it.streamUrl.isNotBlank() }) {
            episodes
        } else if (instantLinkedInitialMedia.isSeries) {
            MediaContentRepository.getEpisodesForSeries(instantLinkedInitialMedia.id).ifEmpty { episodes }
        } else episodes
    }

    var tmdbEnrichedMedia by remember(media.id) { mutableStateOf(instantLinkedInitialMedia) }
    var tmdbEnrichedEpisodes by remember(media.id, episodes) { mutableStateOf(instantLinkedInitialEpisodes) }
    val startedNeedingBackgroundLookup = remember(media.id) {
        !instantLinkedInitialMedia.hasPlayableStream &&
            !(instantLinkedInitialMedia.isSeries && instantLinkedInitialEpisodes.any { it.streamUrl.isNotBlank() })
    }
    var isResolvingStream by remember(media.id) {
        mutableStateOf(startedNeedingBackgroundLookup)
    }
    val isSharedPlayerReturningSameMedia = remember(media.id, sharedInlinePlayerController) {
        val cur = sharedInlinePlayerController?.currentChannel?.value
        if (cur == null) {
            false
        } else {
            val cleanCurId = cur.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
            cur.seriesId == media.id ||
                cleanCurId == media.id ||
                (instantLinkedInitialMedia.streamUrl.isNotBlank() &&
                    (cur.streamUrl == instantLinkedInitialMedia.streamUrl ||
                        cur.backupStreamUrl == instantLinkedInitialMedia.streamUrl ||
                        cur.proxyStreamUrl == instantLinkedInitialMedia.streamUrl)) ||
                (instantLinkedInitialMedia.isSeries && instantLinkedInitialEpisodes.any { ep ->
                    val cleanEp = cur.episodeId.ifBlank { cleanCurId }
                    ep.id == cleanEp || (cur.streamUrl.isNotBlank() && ep.streamUrl == cur.streamUrl)
                })
        }
    }

    val isInitialOfflineOrDownloaded = remember(media.id, isDownloaded, downloadedIds, downloads) {
        isDownloaded ||
            downloadedIds.contains(media.id) ||
            downloads.any { dl ->
                dl.id == media.id &&
                    dl.downloadStatus.equals("COMPLETED", ignoreCase = true) &&
                    dl.localFilePath.isNotBlank()
            } ||
            NeliAdManager.isOfflineOrDownloadedSource(media.id, instantLinkedInitialMedia.streamUrl) ||
            !NeliAdManager.isDeviceOnline(detailContext)
    }

    val eligibleForSearchPromo = remember(
        media.id,
        instantLinkedInitialMedia.isVerticalShortDrama,
        instantLinkedInitialMedia.isShortDrama,
        startedNeedingBackgroundLookup,
        isInitialOfflineOrDownloaded,
        isSharedPlayerReturningSameMedia
    ) {
        com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
            isLiveBroadcast = false,
            isShortDrama = instantLinkedInitialMedia.isVerticalShortDrama || instantLinkedInitialMedia.isShortDrama,
            startedNeedingBackgroundStreamLookup = startedNeedingBackgroundLookup,
            isOfflineOrDownloaded = isInitialOfflineOrDownloaded,
            alreadyPlayingInSharedPlayer = isSharedPlayerReturningSameMedia,
            alreadyShownForContent = com.example.ui.components.NeliPreRollPromoSession.hasShownForContent(media.id)
        )
    }
    var isSearchPromoOverlayActive by remember(media.id) { mutableStateOf(eligibleForSearchPromo) }
    var searchPromoRemainingSec by remember(media.id) {
        mutableIntStateOf(com.example.ui.components.SEARCH_PREROLL_PROMO_DURATION_SEC)
    }
    var searchPromoProgress by remember(media.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(media.id, eligibleForSearchPromo) {
        if (!eligibleForSearchPromo) {
            isSearchPromoOverlayActive = false
            searchPromoProgress = 1f
            return@LaunchedEffect
        }
        // Mark immediately so switching episodes (Ep 1 -> Ep 2) or returning from Landscape NEVER replays the promo
        com.example.ui.components.NeliPreRollPromoSession.markShownForContent(media.id)
        isSearchPromoOverlayActive = true
        val totalMs = com.example.ui.components.SEARCH_PREROLL_PROMO_DURATION_SEC * 1_000L
        val tickMs = 100L
        val totalSteps = (totalMs / tickMs).toInt()
        for (step in 0..totalSteps) {
            val elapsedMs = step * tickMs
            val remainingMs = (totalMs - elapsedMs).coerceAtLeast(0L)
            searchPromoProgress = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            searchPromoRemainingSec = ((remainingMs + 999L) / 1_000L).toInt()
                .coerceIn(1, com.example.ui.components.SEARCH_PREROLL_PROMO_DURATION_SEC)
            if (step < totalSteps) {
                delay(tickMs)
            }
        }
        isSearchPromoOverlayActive = false
    }
    var retryResolveTrigger by remember(media.id) { mutableIntStateOf(0) }

    LaunchedEffect(media) {
        if (media.id == tmdbEnrichedMedia.id && media.hasPlayableStream && !tmdbEnrichedMedia.hasPlayableStream) {
            tmdbEnrichedMedia = media
            isResolvingStream = false
        }
    }

    LaunchedEffect(media.id, retryResolveTrigger) {
        try {
            val isManualRetry = retryResolveTrigger > 0
            if (isManualRetry) isResolvingStream = true
            val (hydratedMedia, hydratedEpisodes) = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                MediaContentRepository.hydrateHongniuDetailIfNeeded(tmdbEnrichedMedia, forceRefresh = isManualRetry)
            } ?: (tmdbEnrichedMedia to tmdbEnrichedEpisodes)
            if (hydratedMedia != tmdbEnrichedMedia) tmdbEnrichedMedia = hydratedMedia
            if (hydratedEpisodes.isNotEmpty() && hydratedEpisodes != episodes) {
                tmdbEnrichedEpisodes = hydratedEpisodes
            }
            isResolvingStream = false
            val workingMedia = hydratedMedia
            val workingEpisodes = hydratedEpisodes.ifEmpty { episodes }
            val enriched = TmdbRepository.enrichMediaContent(workingMedia, translateSynopsis = true)
            if (enriched != workingMedia) {
                tmdbEnrichedMedia = enriched
                MediaContentRepository.updateSingleEnrichedMedia(enriched)
            }
            if (enriched.isSeries && workingEpisodes.isNotEmpty()) {
                val enrichedEps = TmdbRepository.enrichSeriesEpisodes(enriched, workingEpisodes)
                if (enrichedEps != workingEpisodes) {
                    tmdbEnrichedEpisodes = enrichedEps
                    MediaContentRepository.updateSeriesEpisodes(enriched.id, enrichedEps)
                }
            }
        } finally {
            isResolvingStream = false
        }
    }

    @Suppress("NAME_SHADOWING")
    val media = tmdbEnrichedMedia
    @Suppress("NAME_SHADOWING")
    val episodes = tmdbEnrichedEpisodes

    var selectedAudioTrack by remember(media.id, media.audioTracks) {
        mutableStateOf<AudioTrackOption?>(media.audioTracks.firstOrNull())
    }

    val availableSeasons = remember(media.seasons, episodes) {
        if (media.seasons.isNotEmpty()) {
            media.seasons.map { it.seasonNumber }.distinct().sorted()
        } else {
            episodes.map { it.seasonNumber }.distinct().sorted()
        }
    }

    val initialSharedEpisode = remember(media.id, episodes, sharedInlinePlayerController) {
        val currentShared = sharedInlinePlayerController?.currentChannel?.value
        if (currentShared == null || !media.isSeries) {
            null
        } else {
            val cleanEpId = currentShared.episodeId.ifBlank {
                currentShared.id.removePrefix("ep_").removePrefix("dl_").removePrefix("vod_")
            }
            episodes.firstOrNull { ep ->
                ep.id == cleanEpId ||
                    ep.id == currentShared.episodeId ||
                    (currentShared.streamUrl.isNotBlank() && ep.streamUrl == currentShared.streamUrl) ||
                    (currentShared.backupStreamUrl.isNotBlank() && ep.streamUrl == currentShared.backupStreamUrl)
            }
        }
    }

    var selectedSeasonNumber by remember(media.id) {
        mutableIntStateOf(initialSharedEpisode?.seasonNumber ?: availableSeasons.firstOrNull() ?: 1)
    }

    val filteredEpisodes = remember(episodes, selectedSeasonNumber) {
        val bySeason = episodes.filter { it.seasonNumber == selectedSeasonNumber }.sortedBy { it.episodeNumber }
        bySeason.ifEmpty { episodes.sortedBy { it.episodeNumber } }
    }

    var activeEpisodeIndex by remember(media.id) {
        val matchedIndex = initialSharedEpisode?.let { target ->
            filteredEpisodes.indexOfFirst { it.id == target.id }
        } ?: -1
        mutableIntStateOf(if (matchedIndex >= 0) matchedIndex else 0)
    }

    // If returning from Landscape Fullscreen on e.g. Ep 2 and episodes hydrate asynchronously,
    // lock season & activeEpisodeIndex onto the already-playing episode ONCE so it never snaps back to Ep 1.
    var hasAlignedReturnedSharedEpisode by remember(media.id) { mutableStateOf(initialSharedEpisode != null) }
    LaunchedEffect(media.id, initialSharedEpisode?.id, filteredEpisodes.size) {
        val sharedEp = initialSharedEpisode ?: return@LaunchedEffect
        if (!hasAlignedReturnedSharedEpisode) {
            if (selectedSeasonNumber != sharedEp.seasonNumber) {
                selectedSeasonNumber = sharedEp.seasonNumber
            }
            val seasonList = episodes.filter { it.seasonNumber == sharedEp.seasonNumber }
                .sortedBy { it.episodeNumber }
                .ifEmpty { episodes.sortedBy { it.episodeNumber } }
            val idx = seasonList.indexOfFirst { it.id == sharedEp.id }
            if (idx >= 0) {
                activeEpisodeIndex = idx
                hasAlignedReturnedSharedEpisode = true
            }
        }
    }

    val currentVodEpisode = filteredEpisodes.getOrNull(
        activeEpisodeIndex.coerceIn(0, (filteredEpisodes.size - 1).coerceAtLeast(0))
    )

    val catalogLanguageVersions by androidx.compose.runtime.produceState(
        initialValue = media.playbackSources,
        key1 = media.id,
        key2 = media.playbackSources
    ) {
        val computed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val snapshot = MediaContentRepository.mediaCatalog.value
            MediaContentRepository.findAllLanguageVersionsInCatalog(media, snapshot)
                .ifEmpty { media.playbackSources }
        }
        value = computed
    }
    val activePlaybackSources = remember(
        media.id,
        media.playbackSources,
        media.streamUrl,
        catalogLanguageVersions,
        currentVodEpisode?.id,
        currentVodEpisode?.playbackSources
    ) {
        val epSources = if (media.isSeries) currentVodEpisode?.playbackSources.orEmpty() else emptyList()
        val rawSources = if (epSources.isNotEmpty()) {
            epSources.filter { it.isAuthorized }
        } else {
            catalogLanguageVersions.filter { it.isAuthorized }
        }
        val ranked = com.example.model.rankPlaybackSourcesPreferEnglish(rawSources)
        val isHongniuMedia = media.id.startsWith("hn_", ignoreCase = true) ||
            media.providerName.contains("hongniu", ignoreCase = true) ||
            ranked.any { com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(it.streamUrl) }
        val primaryDirectHongniuUrl = ranked.firstOrNull {
            it.isDirectPlayable && it.streamUrl.isNotBlank() &&
                com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(it.streamUrl)
        }?.streamUrl ?: media.streamUrl.takeIf {
            it.isNotBlank() && com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(it)
        }
        if (isHongniuMedia && !primaryDirectHongniuUrl.isNullOrBlank()) {
            val baseLang = ranked.firstOrNull()?.audioLanguage?.takeIf { it.isNotBlank() } ?: "Original"
            val p2pPrimaryUrl = com.example.data.HongniuApiService.buildAcceleratedParserUrl(primaryDirectHongniuUrl, useBackup = false)
            val p2pBackupUrl = com.example.data.HongniuApiService.buildAcceleratedParserUrl(primaryDirectHongniuUrl, useBackup = true)
            val extras = buildList {
                if (p2pPrimaryUrl.isNotBlank() && ranked.none { it.streamUrl.equals(p2pPrimaryUrl, ignoreCase = true) }) {
                    add(
                        PlaybackSourceOption(
                            sourceName = "hnjiexi",
                            label = "Server 2 (P2P Accelerated)",
                            streamUrl = p2pPrimaryUrl,
                            format = "embed",
                            isDirectPlayable = false,
                            parserUrl = p2pPrimaryUrl,
                            backupParserUrl = p2pBackupUrl,
                            isAuthorized = true,
                            providerName = "Hongniu",
                            audioLanguage = baseLang,
                            versionLabel = "P2P Accelerated (hnjiexi)"
                        )
                    )
                }
                if (p2pBackupUrl.isNotBlank() && ranked.none { it.streamUrl.equals(p2pBackupUrl, ignoreCase = true) }) {
                    add(
                        PlaybackSourceOption(
                            sourceName = "hongniujiexi",
                            label = "Server 3 (P2P Backup)",
                            streamUrl = p2pBackupUrl,
                            format = "embed",
                            isDirectPlayable = false,
                            parserUrl = p2pBackupUrl,
                            backupParserUrl = p2pPrimaryUrl,
                            isAuthorized = true,
                            providerName = "Hongniu",
                            audioLanguage = baseLang,
                            versionLabel = "P2P Backup (hongniujiexi)"
                        )
                    )
                }
            }
            ranked + extras
        } else {
            ranked
        }
    }
    var selectedPlaybackSource by remember(media.id, currentVodEpisode?.id, activePlaybackSources) {
        mutableStateOf<PlaybackSourceOption?>(
            activePlaybackSources.firstOrNull {
                it.isDirectPlayable && !it.availabilityStatus.equals("unavailable", ignoreCase = true)
            } ?: activePlaybackSources.firstOrNull {
                !it.availabilityStatus.equals("unavailable", ignoreCase = true)
            } ?: activePlaybackSources.firstOrNull()
        )
    }
    var failedSourceUrls by remember(media.id, currentVodEpisode?.id) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var versionFallbackNotice by remember(media.id, currentVodEpisode?.id) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(versionFallbackNotice) {
        if (versionFallbackNotice != null) {
            delay(3_500L)
            versionFallbackNotice = null
        }
    }

    val rawActivePlayableChannel = remember(
        media.id,
        media.streamUrl,
        currentVodEpisode?.id,
        selectedAudioTrack?.streamUrl,
        selectedAudioTrack?.lang,
        selectedPlaybackSource?.streamUrl,
        selectedPlaybackSource?.audioLanguage,
        selectedPlaybackSource?.label
    ) {
        if (media.isSeries && currentVodEpisode != null) {
            currentVodEpisode.toPlayableChannel(media.title, selectedPlaybackSource)
        } else {
            media.toPlayableChannel(selectedAudioTrack, selectedPlaybackSource)
        }
    }

    val activePlayableChannel = remember(rawActivePlayableChannel.id, rawActivePlayableChannel.streamUrl, downloads) {
        com.example.data.OfflineDownloadManager.resolveOfflineAwareChannel(
            context = detailContext,
            channel = rawActivePlayableChannel,
            downloads = downloads
        )
    }

    LaunchedEffect(activePlayableChannel.streamUrl) {
        if (activePlayableChannel.streamUrl.startsWith("http", ignoreCase = true)) {
            com.example.player.NeliLocalStreamEngine.prefetchStreamDnsAsync(activePlayableChannel.streamUrl)
        }
    }

    val isMidnightProtected = media.isAdult
    val isOfflineOrDownloadedContent = isInitialOfflineOrDownloaded ||
        NeliAdManager.isOfflineOrDownloadedSource(activePlayableChannel.id, activePlayableChannel.streamUrl) ||
        !NeliAdManager.isDeviceOnline(detailContext)
    var selectedCastTarget by remember(media.id) { mutableStateOf<com.example.ui.components.SelectedCastTarget?>(null) }

    LaunchedEffect(media.id, isMidnightProtected, isOfflineOrDownloadedContent) {
        NeliAdManager.setMidnightContentActive(isMidnightProtected)
        NeliAdManager.setOfflineContentActive(isOfflineOrDownloadedContent)
        if (isOfflineOrDownloadedContent && isSearchPromoOverlayActive) {
            isSearchPromoOverlayActive = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            NeliAdManager.setMidnightContentActive(false)
            NeliAdManager.setOfflineContentActive(false)
        }
    }

    LaunchedEffect(Unit) {
        com.example.data.ComingSoonReminderManager.initialize(detailContext)
    }
    val remindedMediaIds by com.example.data.ComingSoonReminderManager.remindedMediaIds.collectAsState()
    val isReminded = media.id in remindedMediaIds
    val toggleComingSoonReminder: () -> Unit = {
        val nowReminded = com.example.data.ComingSoonReminderManager.toggleReminder(detailContext, media)
        android.widget.Toast.makeText(
            detailContext,
            if (nowReminded) {
                "Utakumbushwa ${media.title} ikiwa tayari kutazamwa"
            } else {
                "Ukumbusho wa ${media.title} umeondolewa"
            },
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    val availabilityStatus = remember(media.id, media.streamUrl, media.playbackSources, media.releaseDate, media.releaseYear, media.isComingSoon, media.isTmdbDiscoveryOnly, episodes) {
        media.resolvedAvailabilityStatus()
    }
    val hasPlayableStream = activePlayableChannel.streamUrl.isNotBlank() ||
        (media.isSeries && episodes.any { it.streamUrl.isNotBlank() })
    val isComingSoonEntry = !hasPlayableStream && (
        availabilityStatus == AvailabilityStatus.UPCOMING ||
            media.isComingSoon ||
            media.isTmdbDiscoveryOnly ||
            media.releaseYear.startsWith("2026") ||
            media.releaseYear.startsWith("2027")
        )
    val canDownloadNow = hasPlayableStream && media.isDownloadPermitted
    val useInlinePortraitPlayer = !isTvDevice && !media.isVerticalShortDrama && hasPlayableStream && !activePlayableChannel.isEmbedded

    val mediaDownloadingPct = if (media.isSeries && currentVodEpisode != null) {
        downloadProgress[currentVodEpisode.id] ?: downloadProgress[media.id]
    } else {
        downloadProgress[media.id]
    }
    val isMediaAlreadyDownloaded = if (media.isSeries && currentVodEpisode != null) {
        downloadedIds.contains(currentVodEpisode.id)
    } else {
        isDownloaded || downloadedIds.contains(media.id)
    }

    val safeRecommended by androidx.compose.runtime.produceState(
        initialValue = recommendedMedia.filter {
            !it.isSportsCategory && it.id != media.id && it.hasPlayableStream && !it.isTmdbDiscoveryOnly && !it.isComingSoon
        },
        key1 = media.id,
        key2 = recommendedMedia
    ) {
        val computed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val nonSports = recommendedMedia.filter { !it.isSportsCategory && it.id != media.id }
            val playableFromRecs = nonSports.filter {
                it.hasPlayableStream && !it.isTmdbDiscoveryOnly && !it.isComingSoon
            }
            if (playableFromRecs.size >= 6) {
                playableFromRecs
            } else {
                val existingIds = playableFromRecs.mapTo(HashSet()) { it.id }
                val primaryGenreLower = media.primaryGenre.trim().lowercase()
                val catalogPlayable = MediaContentRepository.mediaCatalog.value.asSequence()
                    .filter {
                        it.id != media.id &&
                            it.id !in existingIds &&
                            it.published &&
                            !it.isAdult &&
                            !it.isSportsCategory &&
                            !it.isTmdbDiscoveryOnly &&
                            !it.isComingSoon &&
                            it.hasPlayableStream
                    }
                    .sortedWith(
                        compareByDescending<MediaContent> {
                            primaryGenreLower.isNotBlank() && it.genre.contains(primaryGenreLower, ignoreCase = true)
                        }.thenByDescending { it.isSeries == media.isSeries }
                            .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
                    )
                    .take(18 - playableFromRecs.size)
                    .toList()
                val merged = playableFromRecs + catalogPlayable
                if (merged.isNotEmpty()) merged else nonSports.filter { !it.isComingSoon }
            }
        }
        value = computed
    }
    val gridColumns = when {
        isTvDevice || screenProfile.sizeClass == NeliScreenSizeClass.EXPANDED_TABLET -> 5
        screenProfile.sizeClass == NeliScreenSizeClass.MEDIUM_TABLET -> 4
        else -> 3
    }
    val recommendedRows = remember(safeRecommended, gridColumns) {
        safeRecommended.take(18).chunked(gridColumns)
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 12.dp else maxOf(cutoutTop, statusTop, 22.dp)

    // Helper to check if the running shared ExoPlayer is already playing this exact movie or episode
    // (tolerant to vod_/ep_/dl_ prefixes and resolved proxy/CDN URLs so Landscape -> Portrait NEVER restarts!)
    fun isControllerAlreadyPlayingTarget(cur: LiveChannel, target: LiveChannel): Boolean {
        val cleanCurId = cur.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
        val cleanTargetId = target.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
        val cleanCurEp = cur.episodeId.ifBlank { cleanCurId }
        val cleanTargetEp = target.episodeId.ifBlank { cleanTargetId }
        val sameEpisode = media.isSeries && (
            (target.episodeId.isNotBlank() && (cur.episodeId == target.episodeId || cleanCurEp == cleanTargetEp)) ||
                (episodes.isEmpty() && cur.seriesId == media.id)
            )
        val sameMovie = !media.isSeries && (
            cleanCurId == media.id ||
                cleanCurId == cleanTargetId ||
                cur.id == target.id
            )
        val sameUrl = target.streamUrl.isNotBlank() && (
            cur.streamUrl == target.streamUrl ||
                (cur.backupStreamUrl.isNotBlank() && cur.backupStreamUrl == target.streamUrl) ||
                (cur.proxyStreamUrl.isNotBlank() && cur.proxyStreamUrl == target.streamUrl) ||
                (target.backupStreamUrl.isNotBlank() && cur.streamUrl == target.backupStreamUrl)
            )
        return sameEpisode || sameMovie || sameUrl
    }

    // Shared Single-ExoPlayer Inline Portrait Controller:
    // Reuses NeliApp's sharedPlayerController across Portrait <-> Fullscreen so expanding to fullscreen
    // or returning to portrait NEVER reloads, NEVER re-buffers, and NEVER restarts from 00:00.
    val usesAppSharedPlayer = onAcquireInlinePlayer != null
    val inlinePlayerController: LivePlayerController? = if (useInlinePortraitPlayer) {
        if (usesAppSharedPlayer) {
            remember(
                media.id,
                activePlayableChannel.id,
                activePlayableChannel.episodeId,
                activePlayableChannel.streamUrl,
                sharedInlinePlayerController
            ) {
                val existing = sharedInlinePlayerController
                if (existing != null) {
                    val cur = existing.currentChannel.value
                    if (isControllerAlreadyPlayingTarget(cur, activePlayableChannel)) {
                        existing
                    } else {
                        onAcquireInlinePlayer!!(activePlayableChannel)
                    }
                } else {
                    onAcquireInlinePlayer!!(activePlayableChannel)
                }
            }
        } else {
            val localCtrl = remember(media.id) {
                LivePlayerController(detailContext, activePlayableChannel)
            }
            DisposableEffect(localCtrl) {
                onDispose {
                    runCatching { localCtrl.release() }
                }
            }
            localCtrl
        }
    } else {
        null
    }

    // Never allow a previously playing shared ExoPlayer to keep playing audio in the background
    // while this detail page is showing the 5s promo overlay, "Finding stream...", or a non-inline poster view.
    LaunchedEffect(media.id, useInlinePortraitPlayer, sharedInlinePlayerController) {
        if (!useInlinePortraitPlayer) {
            runCatching { sharedInlinePlayerController?.pause() }
        }
    }

    val inlinePlayerUiState = inlinePlayerController?.uiState?.collectAsState()?.value

    // While the 5-second auto-skip promo overlay is visible for a searched movie/series,
    // allow the resolved stream to pre-buffer silently in the background without leaking audio,
    // then start playback immediately the moment the 5s overlay auto-skips.
    var promoPausedInlinePlayer by remember(media.id) { mutableStateOf(false) }
    LaunchedEffect(isSearchPromoOverlayActive, inlinePlayerController, inlinePlayerUiState) {
        val ctrl = inlinePlayerController ?: return@LaunchedEffect
        if (isSearchPromoOverlayActive) {
            if (inlinePlayerUiState is PlayerUiState.Ready || ctrl.playbackInfo.value.isPlaying) {
                promoPausedInlinePlayer = true
                runCatching { ctrl.pause() }
            }
        } else if (promoPausedInlinePlayer) {
            promoPausedInlinePlayer = false
            runCatching { ctrl.play() }
        }
    }

    // Track exact playback position to restore seamlessly on Continue Watching resume OR mid-stream server switch/failover.
    // CRITICAL: When returning from Landscape Fullscreen (shared player already active on this exact movie/episode),
    // NEVER overwrite live playback position with an older Continue Watching snapshot!
    var pendingResumePositionMs by remember(media.id, currentVodEpisode?.id) {
        val runningShared = sharedInlinePlayerController
        val isReturningFromActiveFullscreen = runningShared != null &&
            isControllerAlreadyPlayingTarget(runningShared.currentChannel.value, activePlayableChannel) &&
            runningShared.playbackInfo.value.currentPosition > 2_000L
        if (isReturningFromActiveFullscreen) {
            mutableLongStateOf(0L)
        } else {
            val epId = currentVodEpisode?.id?.takeIf { it.isNotBlank() }
            val savedEntry = if (media.isSeries && epId != null) {
                NeliWatchProgressManager.continueWatching.value.firstOrNull {
                    it.id == epId || it.id == "ep_$epId"
                }
            } else {
                NeliWatchProgressManager.continueWatching.value.firstOrNull {
                    it.id == media.id
                }
            }
            val initialPos = if (savedEntry != null &&
                savedEntry.lastPositionMs > 10_000L &&
                savedEntry.progressPercent in 2..94
            ) {
                savedEntry.lastPositionMs
            } else {
                0L
            }
            mutableLongStateOf(initialPos)
        }
    }

    // Switch channel ONLY when the actual episode or user-chosen server/audio stream genuinely changed —
    // NEVER restart when returning from Landscape Fullscreen on the exact same movie or episode!
    LaunchedEffect(
        inlinePlayerController,
        activePlayableChannel.id,
        activePlayableChannel.episodeId,
        activePlayableChannel.streamUrl
    ) {
        val ctrl = inlinePlayerController ?: return@LaunchedEffect
        val cur = ctrl.currentChannel.value
        val alreadyLoadedSame = isControllerAlreadyPlayingTarget(cur, activePlayableChannel)
        if (!alreadyLoadedSame && activePlayableChannel.streamUrl.isNotBlank()) {
            val prevPos = ctrl.playbackInfo.value.currentPosition
            val isSameEpisode = cur.id == activePlayableChannel.id &&
                cur.episodeId == activePlayableChannel.episodeId
            if (prevPos > 5_000L && isSameEpisode) {
                pendingResumePositionMs = prevPos
            } else if (!isSameEpisode) {
                pendingResumePositionMs = 0L
            }
            ctrl.switchChannel(activePlayableChannel)
        }
    }

    // Automatic playback fallback across available language/server versions if the current source errors out

    // Seek seamlessly to saved Continue Watching or mid-stream server-switch position once Ready
    LaunchedEffect(inlinePlayerController, inlinePlayerUiState, pendingResumePositionMs) {
        val ctrl = inlinePlayerController ?: return@LaunchedEffect
        val resumeTarget = pendingResumePositionMs
        if (resumeTarget > 5_000L && inlinePlayerUiState is PlayerUiState.Ready) {
            val dur = ctrl.playbackInfo.value.duration
            val curPos = ctrl.playbackInfo.value.currentPosition
            val withinDuration = dur <= 0L || resumeTarget < dur - 8_000L
            if (withinDuration && kotlin.math.abs(curPos - resumeTarget) > 4_000L) {
                runCatching { ctrl.seekTo(resumeTarget) }
            }
            pendingResumePositionMs = 0L
        }
    }

    var liveRehydrateAttempted by remember(media.id, currentVodEpisode?.id) {
        mutableStateOf(false)
    }

    LaunchedEffect(inlinePlayerUiState, activePlaybackSources, selectedPlaybackSource?.streamUrl) {
        if (inlinePlayerUiState is PlayerUiState.Error) {
            val prevPos = inlinePlayerController?.playbackInfo?.value?.currentPosition ?: 0L
            if (prevPos > 5_000L) {
                pendingResumePositionMs = prevPos
            }
            val failingUrl = selectedPlaybackSource?.streamUrl?.takeIf { it.isNotBlank() }
                ?: activePlayableChannel.streamUrl
            val updatedFailed = if (failingUrl.isNotBlank()) failedSourceUrls + failingUrl else failedSourceUrls
            if (updatedFailed != failedSourceUrls) {
                failedSourceUrls = updatedFailed
            }
            val nextDirectWorking = activePlaybackSources.firstOrNull { candidate ->
                candidate.isDirectPlayable &&
                    candidate.streamUrl.isNotBlank() &&
                    candidate.streamUrl !in updatedFailed &&
                    !candidate.availabilityStatus.equals("unavailable", ignoreCase = true)
            }
            if (nextDirectWorking != null && nextDirectWorking.streamUrl != selectedPlaybackSource?.streamUrl) {
                selectedPlaybackSource = nextDirectWorking
                versionFallbackNotice = "Switched to ${nextDirectWorking.resolvedVersionDisplayLabel}"
            } else if (!liveRehydrateAttempted &&
                (media.id.startsWith("hn_", ignoreCase = true) ||
                    com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(failingUrl))
            ) {
                liveRehydrateAttempted = true
                versionFallbackNotice = "Refreshing stream from backup servers..."
                val (freshMedia, freshEps) = runCatching {
                    MediaContentRepository.hydrateHongniuDetailIfNeeded(media, forceRefresh = true)
                }.getOrDefault(media to emptyList())
                if (freshMedia != media) {
                    tmdbEnrichedMedia = freshMedia
                }
                if (freshEps.isNotEmpty() && freshEps != episodes) {
                    tmdbEnrichedEpisodes = freshEps
                }
                val freshDirect = freshMedia.playbackSources.firstOrNull {
                    it.isDirectPlayable && it.streamUrl.isNotBlank() && it.streamUrl !in updatedFailed
                }
                if (freshDirect != null) {
                    selectedPlaybackSource = freshDirect
                    versionFallbackNotice = "Connected to fresh backup server"
                } else {
                    val nextEmbed = activePlaybackSources.firstOrNull { candidate ->
                        candidate.streamUrl.isNotBlank() &&
                            candidate.streamUrl !in updatedFailed &&
                            !candidate.availabilityStatus.equals("unavailable", ignoreCase = true)
                    }
                    if (nextEmbed != null && nextEmbed.streamUrl != selectedPlaybackSource?.streamUrl) {
                        selectedPlaybackSource = nextEmbed
                        versionFallbackNotice = "Switched to ${nextEmbed.resolvedVersionDisplayLabel} • Tap Play"
                    }
                }
            } else {
                val nextAnyWorking = activePlaybackSources.firstOrNull { candidate ->
                    candidate.streamUrl.isNotBlank() &&
                        candidate.streamUrl !in updatedFailed &&
                        !candidate.availabilityStatus.equals("unavailable", ignoreCase = true)
                }
                if (nextAnyWorking != null && nextAnyWorking.streamUrl != selectedPlaybackSource?.streamUrl) {
                    selectedPlaybackSource = nextAnyWorking
                    versionFallbackNotice = if (nextAnyWorking.isDirectPlayable) {
                        "Switched to ${nextAnyWorking.resolvedVersionDisplayLabel}"
                    } else {
                        "Switched to ${nextAnyWorking.resolvedVersionDisplayLabel} • Tap Play"
                    }
                }
            }
        }
    }

    // Automatic stall failover: if a direct server stays stuck Loading/Buffering at 00:00 for 12s,
    // automatically switch ONLY to another direct playable server (never yanking away the inline player)
    LaunchedEffect(inlinePlayerController, inlinePlayerUiState, activePlayableChannel.streamUrl, activePlaybackSources) {
        val ctrl = inlinePlayerController ?: return@LaunchedEffect
        val currentUrl = activePlayableChannel.streamUrl
        val directAlternatives = activePlaybackSources.filter {
            it.isDirectPlayable && it.streamUrl.isNotBlank() && it.streamUrl != currentUrl
        }
        if (currentUrl.isBlank() || directAlternatives.isEmpty()) return@LaunchedEffect
        val isStuckState = inlinePlayerUiState is PlayerUiState.Loading ||
            inlinePlayerUiState is PlayerUiState.Buffering
        if (!isStuckState) return@LaunchedEffect

        delay(12_000L)
        val infoAfterWait = ctrl.playbackInfo.value
        val stateAfterWait = ctrl.uiState.value
        val stillNotPlaying = !infoAfterWait.isPlaying &&
            infoAfterWait.currentPosition <= 1_000L &&
            (stateAfterWait is PlayerUiState.Loading || stateAfterWait is PlayerUiState.Buffering)
        if (stillNotPlaying && ctrl.currentChannel.value.streamUrl == currentUrl) {
            val updatedFailed = failedSourceUrls + currentUrl
            failedSourceUrls = updatedFailed
            val nextWorking = directAlternatives.firstOrNull { candidate ->
                candidate.streamUrl !in updatedFailed &&
                    !candidate.availabilityStatus.equals("unavailable", ignoreCase = true)
            }
            if (nextWorking != null) {
                selectedPlaybackSource = nextWorking
                versionFallbackNotice = "Server slow — switched to ${nextWorking.resolvedVersionDisplayLabel}"
            }
        }
    }

    // Pause inline portrait playback cleanly if user leaves the app while browsing MediaDetailScreen
    val detailLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(detailLifecycleOwner, inlinePlayerController) {
        val ctrl = inlinePlayerController
        if (ctrl == null) {
            onDispose { }
        } else {
            var pausedByBackground = false
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                        if (ctrl.playbackInfo.value.isPlaying) {
                            pausedByBackground = true
                            runCatching { ctrl.pause() }
                        }
                    }
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                        if (pausedByBackground) {
                            pausedByBackground = false
                            if (!ctrl.isPausedByUser()) {
                                runCatching { ctrl.play() }
                            }
                        }
                    }
                    else -> Unit
                }
            }
            detailLifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                detailLifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    val launchFullscreenPlayer: () -> Unit = {
        if (activePlayableChannel.streamUrl.isBlank()) {
            versionFallbackNotice = if (isResolvingStream) {
                "Finding fastest stream server..."
            } else {
                "No direct stream available yet — try another server below"
            }
        } else if (isTvDevice) {
            // On Smart TV: NEVER play in portrait — open Landscape PlayerScreen directly
            onPlayChannel(activePlayableChannel)
        } else {
            val ctrl = inlinePlayerController
            if (ctrl != null) {
                val isMidnightMediaItem = MediaContentRepository.isMidnightMedia(media) || activePlayableChannel.isAdultContent
                val info = ctrl.playbackInfo.value
                if (!isMidnightMediaItem && info.currentPosition > 2_000L && info.duration > 0L) {
                    NeliWatchProgressManager.recordPlaybackProgress(
                        context = detailContext,
                        id = activePlayableChannel.id,
                        title = activePlayableChannel.name,
                        posterUrl = activePlayableChannel.thumbnailUrl.ifBlank { media.posterUrl },
                        genre = media.primaryGenre,
                        isLiveBroadcast = false,
                        positionMs = info.currentPosition,
                        durationMs = info.duration,
                        streamUrl = activePlayableChannel.streamUrl,
                        seriesId = if (media.isSeries) media.id else "",
                        isSeries = media.isSeries,
                        isMidnightContent = false
                    )
                }
                // Do NOT pause or release ctrl when handing off via shared player — keep playing seamlessly!
                if (!usesAppSharedPlayer) {
                    runCatching { ctrl.pause() }
                }
            }
            if (onExpandInlineToFullscreen != null) {
                onExpandInlineToFullscreen(activePlayableChannel)
            } else {
                onPlayChannel(activePlayableChannel)
            }
        }
    }

    LaunchedEffect(isTvDevice, media.id) {
        if (isTvDevice) {
            delay(140L)
            runCatching { tvPrimaryPlayFocusRequester.requestFocus() }
        }
    }

    val backdropImageUrl = remember(media.id, media.backdropUrl, media.posterUrl, media.streamUrl, isMidnightProtected) {
        MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("media_detail_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── 1. TOP PORTRAIT 16:9 VIDEO PLAYER (MovieBox Clean & Simple Layout) ──
            if (useInlinePortraitPlayer && inlinePlayerController != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(top = safeTop)
                ) {
                    val nextVodEpisode = if (media.isSeries && activeEpisodeIndex + 1 < filteredEpisodes.size) {
                        filteredEpisodes[activeEpisodeIndex + 1]
                    } else null
                    val nextVodEpisodeLabel = nextVodEpisode?.let { ep ->
                        val base = "S${ep.seasonNumber} E${ep.episodeNumber}"
                        val extra = ep.name.trim().takeIf { it.isNotBlank() && !it.contains("Episode", ignoreCase = true) }
                        if (extra != null) "$base • $extra" else base
                    }
                    MovieBoxCleanPortraitVideoPlayer(
                        mediaKey = "${media.id}_${currentVodEpisode?.id.orEmpty()}",
                        isMidnightProtected = isMidnightProtected,
                        playerController = inlinePlayerController!!,
                        posterBackdropUrl = backdropImageUrl,
                        hasMultipleServers = activePlaybackSources.size > 1,
                        versionFallbackNotice = versionFallbackNotice,
                        nextEpisodeLabel = nextVodEpisodeLabel,
                        onPlayNextEpisode = {
                            if (activeEpisodeIndex + 1 < filteredEpisodes.size) {
                                activeEpisodeIndex += 1
                            }
                        },
                        onSwitchNextServer = {
                            if (activePlaybackSources.size > 1) {
                                val prevPos = inlinePlayerController?.playbackInfo?.value?.currentPosition ?: 0L
                                if (prevPos > 5_000L) pendingResumePositionMs = prevPos
                                val curIdx = activePlaybackSources.indexOfFirst {
                                    it.streamUrl == selectedPlaybackSource?.streamUrl
                                }
                                val nextIdx = if (curIdx >= 0) (curIdx + 1) % activePlaybackSources.size else 0
                                val nextSource = activePlaybackSources[nextIdx]
                                failedSourceUrls = emptySet()
                                selectedPlaybackSource = nextSource
                                versionFallbackNotice = "Switched to ${nextSource.resolvedVersionDisplayLabel}"
                            }
                        },
                        onBack = onBack,
                        onEnterFullscreen = launchFullscreenPlayer,
                        hideControls = isSearchPromoOverlayActive
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSearchPromoOverlayActive,
                        enter = fadeIn(androidx.compose.animation.core.tween(150)),
                        exit = fadeOut(androidx.compose.animation.core.tween(260)),
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        com.example.ui.components.NeliSearchPreRollPromoOverlay(
                            remainingSeconds = searchPromoRemainingSec,
                            progressFraction = searchPromoProgress
                        )
                    }
                }
            } else if (isSearchPromoOverlayActive) {
                // Dedicated full 16:9 NeliPlay Promo Overlay while searched movie/series resolves stream in background
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(top = safeTop)
                ) {
                    com.example.ui.components.NeliSearchPreRollPromoOverlay(
                        remainingSeconds = searchPromoRemainingSec,
                        progressFraction = searchPromoProgress,
                        onBack = onBack
                    )
                }
            } else {
                // TV / 9:16 Short Drama / Fallback Header with direct Play CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isTvDevice) 275.dp else 230.dp)
                        .background(Color.Black)
                ) {
                    NeliCinemaArtworkImage(
                        mediaId = media.id,
                        primaryUrl = backdropImageUrl,
                        secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false),
                        isBackdrop = true,
                        contentDescription = media.title,
                        useAppLogoFallback = isMidnightProtected,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.55f),
                                    0.5f to Color.Black.copy(alpha = 0.25f),
                                    1.0f to NeliBackground
                                )
                            )
                    )
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = safeTop, start = if (isTvDevice) 20.dp else 10.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.52f))
                            .tvGeminiFocusable(shape = CircleShape, onClick = onBack)
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    if (hasPlayableStream) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .focusRequester(tvPrimaryPlayFocusRequester)
                                .tvGeminiFocusable(shape = CircleShape, onClick = launchFullscreenPlayer)
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(NeliLogoButtonBrush)
                                .clickable(onClick = launchFullscreenPlayer)
                                .testTag("detail_play_now_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    } else if (isResolvingStream) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xD8151520))
                                .border(1.dp, NeliMagenta.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("detail_resolving_stream_badge"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = NeliMagenta,
                                strokeWidth = 2.2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Finding stream...",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(
                                        if (isReminded) NeliGold.copy(alpha = 0.24f) else Color(0xE0151520)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isReminded) NeliGold else NeliGold.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(24.dp)
                                    )
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(24.dp),
                                        onClick = toggleComingSoonReminder
                                    )
                                    .clickable(onClick = toggleComingSoonReminder)
                                    .padding(horizontal = 18.dp, vertical = 11.dp)
                                    .testTag("detail_coming_soon_remind_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isReminded) {
                                        Icons.Default.NotificationsActive
                                    } else {
                                        Icons.Default.NotificationsNone
                                    },
                                    contentDescription = if (isReminded) "Reminder Set" else "Remind Me",
                                    tint = NeliGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = when {
                                        isReminded -> "Coming Soon • Reminded ✓"
                                        isComingSoonEntry -> "Coming Soon • Remind Me"
                                        else -> "Notify Me When Available"
                                    },
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (!isComingSoonEntry) {
                                IconButton(
                                    onClick = { retryResolveTrigger += 1 },
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xD8151520))
                                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                        .testTag("detail_retry_stream_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Retry stream lookup",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── 2. SCROLLABLE MOVIEBOX DETAILS BODY ──
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 14.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!isTvDevice && !isOfflineOrDownloadedContent && !isMidnightProtected) {
                    item(key = "player_portrait_banner", contentType = "ad_banner") {
                        NeliUnityBannerAd(
                            adTag = "player_portrait_banner",
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }

                // Download Banner Notice (if active)
                if (!downloadBannerMessage.isNullOrBlank()) {
                    item(key = "detail_download_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(NeliMagenta.copy(alpha = 0.16f))
                                .border(0.8.dp, NeliMagenta.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = downloadBannerMessage,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissDownloadBanner,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Title + "Info >" + Metadata Line
                item(key = "detail_title_and_meta") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = media.title,
                                color = NeliTextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .tvGeminiFocusable(shape = RoundedCornerShape(6.dp), onClick = { showInfoDialog = true })
                                    .clickable { showInfoDialog = true }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .testTag("detail_info_button"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Info",
                                    color = NeliTextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Movie Info",
                                    tint = NeliTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        // Compact Metadata Row: 🎬 | ★ 7.9 | 2026 | United States | Action | 3 seasons
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (media.isSeries) Icons.Default.Tv else Icons.Default.Movie,
                                contentDescription = null,
                                tint = NeliTextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            val ratingVal = media.rating.toDoubleOrNull()
                            if (ratingVal != null && ratingVal > 0.0) {
                                Text("|", color = NeliTextSecondary.copy(alpha = 0.45f), fontSize = 12.sp)
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = NeliGold,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "%.1f".format(ratingVal),
                                    color = NeliGold,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            val metaParts = buildList {
                                media.releaseYear.take(4).takeIf { it.isNotBlank() }?.let { add(it) }
                                val country = media.productionCountries.firstOrNull()?.takeIf { it.isNotBlank() }
                                    ?: media.production.takeIf { it.isNotBlank() && !it.equals("International", true) }
                                if (!country.isNullOrBlank()) add(country)
                                media.primaryGenre.takeIf { it.isNotBlank() }?.let { add(it) }
                                if (media.isSeries && availableSeasons.isNotEmpty()) {
                                    add("${availableSeasons.size} ${if (availableSeasons.size == 1) "season" else "seasons"}")
                                }
                            }
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = "| " + metaParts.joinToString(" | "),
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Accurate Availability Status + Freshness + Verified Language Summary
                        val freshness = remember(media.id, media.releaseYear, media.newlyAvailableAtMs, media.lastSyncedAtMs) {
                            MediaContentRepository.classifyFreshness(media)
                        }
                        val verifiedLanguages = remember(media.id, media.playbackSources, media.originalLanguage, media.narrated) {
                            media.availableLanguages
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val (statusText, statusBg, statusTextColor) = when {
                                hasPlayableStream -> Triple("Available Now", NeliNeonCyan.copy(alpha = 0.16f), NeliNeonCyan)
                                isComingSoonEntry -> Triple(
                                    if (media.releaseYear.isNotBlank()) "Coming Soon • ${media.releaseYear.take(4)}" else "Coming Soon",
                                    NeliGold.copy(alpha = 0.18f),
                                    NeliGold
                                )
                                else -> Triple("Coming to Neliplay", Color.White.copy(alpha = 0.10f), NeliTextSecondary)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(statusBg)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                    .testTag("detail_availability_status_badge")
                            ) {
                                Text(
                                    text = statusText,
                                    color = statusTextColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (hasPlayableStream && freshness != FreshnessCategory.CATALOG && freshness.badgeLabel.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (freshness == FreshnessCategory.NEW_RELEASE) NeliMagenta.copy(alpha = 0.2f)
                                            else NeliNeonCyan.copy(alpha = 0.16f)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = freshness.badgeLabel,
                                        color = if (freshness == FreshnessCategory.NEW_RELEASE) Color.White else NeliNeonCyan,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (verifiedLanguages.isNotEmpty()) {
                                Text(
                                    text = verifiedLanguages.joinToString(" • "),
                                    color = NeliGold,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // MovieBox Horizontal Pill Action Strip: Add to list, Share, Download, View downloads
                item(key = "detail_action_pills") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        item(key = "pill_add_list") {
                            MovieBoxActionPill(
                                icon = if (isInWatchlist) Icons.Default.Check else Icons.AutoMirrored.Filled.PlaylistAdd,
                                label = if (isInWatchlist) "In my list" else "Add to list",
                                isActive = isInWatchlist,
                                onClick = { onToggleWatchlist(media) },
                                tag = "detail_watchlist_button"
                            )
                        }
                        if (!isTvDevice) {
                            item(key = "pill_share") {
                                MovieBoxActionPill(
                                    icon = Icons.Default.Share,
                                    label = "Share",
                                    isActive = false,
                                    onClick = {
                                        NeliDeepLinkManager.shareMediaContent(
                                            context = detailContext,
                                            media = media
                                        )
                                    },
                                    tag = "detail_action_share"
                                )
                            }
                        }
                        if (canDownloadNow) {
                            item(key = "pill_download") {
                                MovieBoxActionPill(
                                    icon = if (isMediaAlreadyDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                    label = when {
                                        mediaDownloadingPct != null && mediaDownloadingPct in 0..99 -> "$mediaDownloadingPct%"
                                        isMediaAlreadyDownloaded -> "Downloaded"
                                        else -> "Download"
                                    },
                                    isActive = isMediaAlreadyDownloaded,
                                    onClick = {
                                        if (mediaDownloadingPct != null && mediaDownloadingPct in 0..99) {
                                            onOpenDownloadsTab()
                                        } else if (media.isSeries && filteredEpisodes.isNotEmpty()) {
                                            showSeriesDownloadSelectionDialog = true
                                        } else {
                                            showQualityDialogForMedia = true
                                        }
                                    },
                                    tag = "detail_download_pill"
                                )
                            }
                        }
                        if (!hasPlayableStream) {
                            item(key = "pill_remind_me") {
                                MovieBoxActionPill(
                                    icon = if (isReminded) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                                    label = if (isReminded) "Reminded" else "Remind me",
                                    isActive = isReminded,
                                    onClick = toggleComingSoonReminder,
                                    tag = "detail_remind_me_pill"
                                )
                            }
                        }
                        if (hasPlayableStream || isMediaAlreadyDownloaded) {
                            item(key = "pill_view_downloads") {
                                MovieBoxActionPill(
                                    icon = Icons.Default.DownloadDone,
                                    label = "View downloads",
                                    isActive = false,
                                    onClick = onOpenDownloadsTab,
                                    tag = "detail_view_downloads_pill"
                                )
                            }
                        }
                    }
                }

                // ── INLINE CLICKABLE CAST STRIP ──
                if (media.cast.isNotEmpty()) {
                    item(key = "detail_inline_cast_strip") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_cast_section"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Cast",
                                    color = NeliTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Tap star for filmography",
                                    color = NeliTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(media.cast.take(12), key = { "inline_cast_${it.name}_${it.role}" }) { member ->
                                    CinemaCastAvatarItem(
                                        member = member,
                                        context = detailContext,
                                        onClick = {
                                            selectedCastTarget = com.example.ui.components.SelectedCastTarget(
                                                name = member.name,
                                                avatarUrl = member.avatarUrl
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // ── AVAILABLE VERSIONS & LANGUAGES SELECTOR (Section C) ──
                if (activePlaybackSources.isNotEmpty() || versionFallbackNotice != null) {
                    item(key = "detail_available_versions") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .testTag("available_versions_section"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Available Versions (${activePlaybackSources.size})",
                                    color = NeliTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                val notice = versionFallbackNotice
                                if (!notice.isNullOrBlank()) {
                                    Text(
                                        text = notice,
                                        color = NeliNeonCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(
                                    items = activePlaybackSources,
                                    key = { idx, src -> "ver_${idx}_${src.streamUrl}_${src.audioLanguage}" }
                                ) { idx, src ->
                                    val isUnavailable = src.availabilityStatus.equals("unavailable", ignoreCase = true) ||
                                        src.streamUrl in failedSourceUrls
                                    val isSelectedVer = src.streamUrl == selectedPlaybackSource?.streamUrl
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                when {
                                                    isSelectedVer -> NeliMagenta.copy(alpha = 0.22f)
                                                    isUnavailable -> Color(0xFF14141A)
                                                    else -> Color(0xFF1C1C24)
                                                }
                                            )
                                            .border(
                                                width = if (isSelectedVer) 1.2.dp else 0.7.dp,
                                                color = when {
                                                    isSelectedVer -> NeliMagenta
                                                    isUnavailable -> Color.White.copy(alpha = 0.05f)
                                                    else -> Color.White.copy(alpha = 0.12f)
                                                },
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(10.dp),
                                                onClick = { if (!isUnavailable) selectedPlaybackSource = src }
                                            )
                                            .clickable(enabled = !isUnavailable) {
                                                selectedPlaybackSource = src
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag("version_option_$idx"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = src.resolvedVersionDisplayLabel,
                                            color = when {
                                                isUnavailable -> NeliTextSecondary.copy(alpha = 0.5f)
                                                isSelectedVer -> Color.White
                                                else -> NeliTextPrimary
                                            },
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelectedVer) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                        if (isUnavailable) {
                                            Text(
                                                text = "Unavailable",
                                                color = Color(0xFFFF6B6B),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }



                // ── RESOURCE SECTION (Series Episodes OR Movie Quality Cards) ──
                val hasAnyResourceSectionContent = (media.isSeries && (filteredEpisodes.isNotEmpty() || availableSeasons.isNotEmpty())) ||
                    (!media.isSeries && canDownloadNow) ||
                    media.audioTracks.size > 1 ||
                    activePlaybackSources.size > 1
                if (hasAnyResourceSectionContent) {
                item(key = "detail_resource_section") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Resource",
                                color = NeliTextPrimary,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (media.isSeries && filteredEpisodes.isNotEmpty()) {
                                Text(
                                    text = "${filteredEpisodes.size} episodes",
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp
                                )
                            }
                        }

                        // Dropdown chips row: Audio Track + Season selector + Server selector (only when real options exist!)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (media.audioTracks.size > 1) {
                                Box {
                                    MovieBoxDropdownChip(
                                        label = selectedAudioTrack?.label ?: "Original Audio",
                                        onClick = { showAudioMenu = true }
                                    )
                                    DropdownMenu(
                                        expanded = showAudioMenu,
                                        onDismissRequest = { showAudioMenu = false },
                                        containerColor = Color(0xFF1A1A22)
                                    ) {
                                        media.audioTracks.forEach { track ->
                                            DropdownMenuItem(
                                                text = { Text(track.label, color = Color.White, fontSize = 13.sp) },
                                                onClick = {
                                                    selectedAudioTrack = track
                                                    showAudioMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (media.isSeries && availableSeasons.isNotEmpty()) {
                                Box {
                                    MovieBoxDropdownChip(
                                        label = "Season ${selectedSeasonNumber.toString().padStart(2, '0')}",
                                        onClick = { if (availableSeasons.size > 1) showSeasonMenu = true }
                                    )
                                    DropdownMenu(
                                        expanded = showSeasonMenu,
                                        onDismissRequest = { showSeasonMenu = false },
                                        containerColor = Color(0xFF1A1A22)
                                    ) {
                                        availableSeasons.forEach { seasonNum ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "Season ${seasonNum.toString().padStart(2, '0')}",
                                                        color = if (seasonNum == selectedSeasonNumber) NeliMagenta else Color.White,
                                                        fontWeight = if (seasonNum == selectedSeasonNumber) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                onClick = {
                                                    selectedSeasonNumber = seasonNum
                                                    activeEpisodeIndex = 0
                                                    showSeasonMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (media.isSeries && canDownloadNow && filteredEpisodes.size > 1 && !isTvDevice) {
                                Row(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0x28FF2E7E))
                                        .border(1.dp, NeliMagenta.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                        .clickable { showSeriesDownloadSelectionDialog = true }
                                        .padding(horizontal = 11.dp, vertical = 7.dp)
                                        .testTag("detail_download_season_btn"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Download full season",
                                        tint = NeliMagenta,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Download S${selectedSeasonNumber.toString().padStart(2, '0')}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (activePlaybackSources.size > 1) {
                                Box {
                                    MovieBoxDropdownChip(
                                        label = selectedPlaybackSource?.label?.ifBlank {
                                            selectedPlaybackSource?.sourceName?.ifBlank { "Server 1" } ?: "Server 1"
                                        } ?: "Server 1",
                                        onClick = { showServerMenu = true }
                                    )
                                    DropdownMenu(
                                        expanded = showServerMenu,
                                        onDismissRequest = { showServerMenu = false },
                                        containerColor = Color(0xFF1A1A22)
                                    ) {
                                        activePlaybackSources.forEachIndexed { idx, src ->
                                            val isSelectedSrc = src.streamUrl == selectedPlaybackSource?.streamUrl
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        src.label.ifBlank { src.sourceName.ifBlank { "Server ${idx + 1}" } },
                                                        color = if (isSelectedSrc) NeliMagenta else Color.White
                                                    )
                                                },
                                                onClick = {
                                                    selectedPlaybackSource = src
                                                    showServerMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (media.isSeries && filteredEpisodes.isNotEmpty()) {
                            // MovieBox Horizontal Episode Boxes: [ All ] [ 01 ↓ ] [ 02 ↓ ] [ 03 ↓ ]
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item(key = "ep_all_tile") {
                                    Box(
                                        modifier = Modifier
                                            .width(54.dp)
                                            .height(56.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF1C1C23))
                                            .border(0.7.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(8.dp),
                                                onClick = { showSeriesDownloadSelectionDialog = true }
                                            )
                                            .clickable { showSeriesDownloadSelectionDialog = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "All",
                                            color = NeliTextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                itemsIndexed(filteredEpisodes, key = { _, ep -> ep.id }) { idx, ep ->
                                    val isCurrent = idx == activeEpisodeIndex
                                    val isEpDone = downloadedIds.contains(ep.id)
                                    val epPct = downloadProgress[ep.id]
                                    val onSelectEpisode = {
                                        activeEpisodeIndex = idx
                                        pendingResumePositionMs = 0L
                                        val targetEpChannel = com.example.data.OfflineDownloadManager.resolveOfflineAwareChannel(
                                            context = detailContext,
                                            channel = ep.toPlayableChannel(media.title, null),
                                            downloads = downloads
                                        )
                                        if (isTvDevice || !useInlinePortraitPlayer) {
                                            onPlayChannel(targetEpChannel)
                                        } else if (targetEpChannel.streamUrl.isNotBlank()) {
                                            inlinePlayerController?.switchChannel(targetEpChannel)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .width(108.dp)
                                            .height(56.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isCurrent) NeliMagenta.copy(alpha = 0.16f) else Color(0xFF1C1C23))
                                            .border(
                                                width = if (isCurrent) 1.2.dp else 0.7.dp,
                                                color = if (isCurrent) NeliMagenta else Color.White.copy(alpha = 0.08f),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .tvGeminiFocusable(shape = RoundedCornerShape(8.dp), onClick = onSelectEpisode)
                                            .clickable(onClick = onSelectEpisode)
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = ep.episodeNumber.toString().padStart(2, '0'),
                                                color = if (isCurrent) NeliMagenta else NeliTextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = if (ep.runtime > 0) "${ep.runtime}m" else "HD",
                                                color = NeliTextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (epPct != null && epPct in 0..99) {
                                                    onOpenDownloadsTab()
                                                } else {
                                                    pendingEpisodeForQualityDialog = ep
                                                }
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            when {
                                                epPct != null && epPct in 0..99 -> {
                                                    Text(
                                                        text = "$epPct%",
                                                        color = NeliNeonCyan,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                isEpDone -> {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = "Downloaded",
                                                        tint = NeliNeonCyan,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                else -> {
                                                    Icon(
                                                        imageVector = Icons.Default.Download,
                                                        contentDescription = "Download Episode ${ep.episodeNumber}",
                                                        tint = NeliMagenta,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (!media.isSeries && canDownloadNow) {
                            // MovieBox Clean Quality Resource Cards for Single Movies (360P / 480P / 720P / 1080P)
                            val movieQualities: List<Pair<DownloadQualityOption, String>> = remember {
                                listOf(
                                    DownloadQualityOption.LOW_360P to "360P",
                                    DownloadQualityOption.STANDARD_480P to "480P",
                                    DownloadQualityOption.HIGH_720P to "720P",
                                    DownloadQualityOption.FULL_HD_1080P to "1080P"
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                movieQualities.forEach { (qualityOpt, tagLabel) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1A1A22))
                                            .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(10.dp),
                                                onClick = { onDownloadMediaWithQuality(media, qualityOpt) }
                                            )
                                            .clickable { onDownloadMediaWithQuality(media, qualityOpt) }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = "$tagLabel ${media.title}",
                                                color = NeliTextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = listOfNotNull(
                                                    qualityOpt.estimatedMovieSize.takeIf { it.isNotBlank() },
                                                    media.duration.takeIf { it.isNotBlank() }
                                                ).joinToString(" • ").ifBlank { qualityOpt.label },
                                                color = NeliTextSecondary,
                                                fontSize = 12.sp
                                            )
                                        }
                                        Icon(
                                            imageVector = if (isMediaAlreadyDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                                            contentDescription = "Download $tagLabel",
                                            tint = if (isMediaAlreadyDownloaded) NeliNeonCyan else NeliMagenta,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }

                // Ad Banner between Resources and For You (both Movies & Series — 0 ads on TV / Offline / Downloaded / Midnight)
                if (!isTvDevice && !isOfflineOrDownloadedContent && !isMidnightProtected) {
                    item(key = "detail_between_resources_and_foryou_banner", contentType = "ad_banner") {
                        NeliUnityBannerAd(
                            adTag = if (media.isSeries) "series_between_resources_foryou" else "movie_between_resources_foryou",
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }

                // ── "FOR YOU" RECOMMENDED 3-COLUMN GRID (No fake Comments tab!) ──
                if (recommendedRows.isNotEmpty()) {
                    item(key = "detail_for_you_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(modifier = Modifier.width(64.dp)) {
                                Text(
                                    text = "For you",
                                    color = NeliTextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(NeliLogoButtonBrush)
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }
                    }

                    itemsIndexed(
                        items = recommendedRows,
                        key = { idx, row -> "rec_row_${idx}_${row.firstOrNull()?.id.orEmpty()}" }
                    ) { _, rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { rec ->
                                val recIsMidnight = MediaContentRepository.isMidnightMedia(rec)
                                val recPoster = MediaContentRepository.resolveMediaImageUrlForContent(rec, isBackdrop = false)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .tvGeminiFocusable(
                                            shape = RoundedCornerShape(9.dp),
                                            onClick = { onSelectRecommendedMedia(rec) }
                                        )
                                        .clickable { onSelectRecommendedMedia(rec) },
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(Color(0xFF15151C))
                                    ) {
                                        NeliCinemaArtworkImage(
                                            mediaId = rec.id,
                                            primaryUrl = recPoster,
                                            secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(rec, isBackdrop = true),
                                            isBackdrop = false,
                                            contentDescription = rec.title,
                                            widthPx = 240,
                                            heightPx = 360,
                                            useAppLogoFallback = recIsMidnight,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Text(
                                        text = rec.title,
                                        color = NeliTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(gridColumns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // ── FLOATING MOVIEBOX PILL DOWNLOAD CTA AT BOTTOM CENTER (In NeliPlay Signature Brand Gradient) ──
        if (canDownloadNow && !isTvDevice) {
            val isActivelyDownloading = mediaDownloadingPct != null && mediaDownloadingPct in 0..99
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .shadow(14.dp, RoundedCornerShape(28.dp), ambientColor = NeliMagenta, spotColor = NeliMagenta)
                    .clip(RoundedCornerShape(28.dp))
                    .background(NeliLogoButtonBrush)
                    .clickable {
                        if (isActivelyDownloading) {
                            onOpenDownloadsTab()
                        } else if (media.isSeries && filteredEpisodes.isNotEmpty()) {
                            showSeriesDownloadSelectionDialog = true
                        } else {
                            showQualityDialogForMedia = true
                        }
                    }
                    .padding(horizontal = 28.dp, vertical = 12.dp)
                    .testTag("detail_floating_download_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when {
                        isMediaAlreadyDownloaded -> Icons.Default.CheckCircle
                        else -> Icons.Default.Download
                    },
                    contentDescription = "Download",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = when {
                        isActivelyDownloading -> "Downloading $mediaDownloadingPct%"
                        isMediaAlreadyDownloaded -> "Downloaded"
                        else -> "Download"
                    },
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }

    // ── INFO MODAL (Full English Synopsis, TMDB Real Cast Avatars, Director & Genres) ──
    if (showInfoDialog) {
        MovieBoxInfoModalDialog(
            media = media,
            onOpenGenre = { genre ->
                showInfoDialog = false
                onOpenGenre(genre)
            },
            onSelectCast = { member ->
                showInfoDialog = false
                selectedCastTarget = com.example.ui.components.SelectedCastTarget(
                    name = member.name,
                    avatarUrl = member.avatarUrl
                )
            },
            onDismiss = { showInfoDialog = false }
        )
    }

    val activeCastTarget = selectedCastTarget
    if (activeCastTarget != null) {
        val fullCatalog by MediaContentRepository.mediaCatalog.collectAsState()
        com.example.ui.components.NeliCastFilmographyDialog(
            target = activeCastTarget,
            catalog = fullCatalog,
            onPlayOrOpenMedia = { targetMedia ->
                selectedCastTarget = null
                onSelectRecommendedMedia(targetMedia)
            },
            onDismiss = { selectedCastTarget = null }
        )
    }

    // ── MOVIE QUALITY DOWNLOAD DIALOG ──
    if (showQualityDialogForMedia) {
        DownloadQualityDialog(
            title = media.title,
            isEpisode = false,
            selectedQuality = selectedQualityOption,
            onSelectQuality = { selectedQualityOption = it },
            onConfirmDownload = { quality ->
                showQualityDialogForMedia = false
                onDownloadMediaWithQuality(media, quality)
            },
            onDismiss = { showQualityDialogForMedia = false }
        )
    }

    // ── SINGLE EPISODE QUALITY DOWNLOAD DIALOG ──
    val epForDialog = pendingEpisodeForQualityDialog
    if (epForDialog != null) {
        DownloadQualityDialog(
            title = "${media.title} • Episode ${epForDialog.episodeNumber}",
            isEpisode = true,
            selectedQuality = selectedQualityOption,
            onSelectQuality = { selectedQualityOption = it },
            onConfirmDownload = { quality ->
                pendingEpisodeForQualityDialog = null
                onDownloadEpisodeWithQuality(epForDialog, quality)
            },
            onDismiss = { pendingEpisodeForQualityDialog = null }
        )
    }

    // ── SERIES MULTI-SELECT EPISODE DOWNLOAD DIALOG (Tick Episodes or Download All + Quality) ──
    if (showSeriesDownloadSelectionDialog && filteredEpisodes.isNotEmpty()) {
        SeriesDownloadSelectionDialog(
            seriesTitle = media.title,
            seasonNumber = selectedSeasonNumber,
            episodes = filteredEpisodes,
            downloadedIds = downloadedIds,
            selectedQuality = selectedQualityOption,
            onSelectQuality = { selectedQualityOption = it },
            onConfirmDownloadEpisodes = { chosenEpisodes, quality ->
                showSeriesDownloadSelectionDialog = false
                chosenEpisodes.forEach { ep ->
                    onDownloadEpisodeWithQuality(ep, quality)
                }
            },
            onDismiss = { showSeriesDownloadSelectionDialog = false }
        )
    }
}

/**
 * Clean & Simple MovieBox-Style 16:9 Portrait Inline Video Player:
 * - Zero clutter: Back `<` at top-left; Play/Pause + sleek brand scrubber + `00:18/03:35` +
 *   Aspect-Fit toggle + Fullscreen Landscape `[ ]` along the bottom edge.
 */
@OptIn(UnstableApi::class)
@Composable
private fun MovieBoxCleanPortraitVideoPlayer(
    mediaKey: String,
    isMidnightProtected: Boolean,
    playerController: LivePlayerController,
    posterBackdropUrl: String,
    hasMultipleServers: Boolean = false,
    versionFallbackNotice: String? = null,
    nextEpisodeLabel: String? = null,
    onPlayNextEpisode: () -> Unit = {},
    onSwitchNextServer: () -> Unit = {},
    onBack: () -> Unit,
    onEnterFullscreen: () -> Unit,
    hideControls: Boolean = false
) {
    val context = LocalContext.current
    val uiState by playerController.uiState.collectAsState()
    val playbackInfo by playerController.playbackInfo.collectAsState()
    val exoPlayer = remember(playerController) { playerController.initializePlayer() }

    var controlsVisible by remember { mutableStateOf(true) }
    var controlsInteractionTick by remember { mutableIntStateOf(0) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragFraction by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(controlsVisible, playbackInfo.isPlaying, isDraggingSlider, controlsInteractionTick) {
        if (controlsVisible && playbackInfo.isPlaying && !isDraggingSlider) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    val durationMs = playbackInfo.duration.coerceAtLeast(0L)
    val currentPosMs = playbackInfo.currentPosition.coerceAtLeast(0L)
    val progressFraction = if (isDraggingSlider) {
        sliderDragFraction
    } else if (durationMs > 0L) {
        (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    var upNextDismissed by remember(mediaKey, nextEpisodeLabel) { mutableStateOf(false) }
    var upNextCountdownSec by remember(mediaKey, nextEpisodeLabel) { mutableIntStateOf(6) }
    val showUpNextOverlay = !nextEpisodeLabel.isNullOrBlank() &&
        !upNextDismissed &&
        uiState !is PlayerUiState.Error &&
        durationMs > 30_000L &&
        currentPosMs >= (durationMs - 10_000L)

    LaunchedEffect(showUpNextOverlay, mediaKey, nextEpisodeLabel) {
        if (!showUpNextOverlay) {
            upNextCountdownSec = 6
            return@LaunchedEffect
        }
        for (sec in 6 downTo 1) {
            upNextCountdownSec = sec
            delay(1_000L)
        }
        onPlayNextEpisode()
    }

    var portraitPlayerView by remember { mutableStateOf<PlayerView?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .testTag("portrait_inline_player")
    ) {
        val maxHeightCap = if (maxWidth >= 600.dp) 360.dp else 260.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .heightIn(max = maxHeightCap)
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { controlsVisible = !controlsVisible }
        ) {
            // Subtle backdrop visible before first frame renders
            if (!playbackInfo.isPlaying && currentPosMs == 0L && posterBackdropUrl.isNotBlank()) {
                AsyncImage(
                    model = posterBackdropUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            AndroidView(
                factory = { ctx ->
                    val pv = try {
                        LayoutInflater.from(ctx).inflate(R.layout.neli_texture_player_view, null, false) as PlayerView
                    } catch (_: Throwable) {
                        PlayerView(ctx)
                    }
                    pv.apply {
                        useController = false
                        keepScreenOn = true
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        this.resizeMode = resizeMode
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        this.player = exoPlayer
                    }.also { createdPv ->
                        portraitPlayerView = createdPv
                    }
                },
                update = { pv ->
                    if (portraitPlayerView !== pv) portraitPlayerView = pv
                    if (pv.player !== exoPlayer) pv.player = exoPlayer
                    if (pv.resizeMode != resizeMode) pv.resizeMode = resizeMode
                },
                onRelease = { pv ->
                    if (portraitPlayerView === pv) portraitPlayerView = null
                    pv.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // Buffering indicator
            if (uiState is PlayerUiState.Loading || uiState is PlayerUiState.Buffering) {
                CircularProgressIndicator(
                    color = NeliMagenta,
                    strokeWidth = 2.8.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(34.dp)
                )
            }

            // Subtle failover / server-switch status pill
            if (!versionFallbackNotice.isNullOrBlank() && uiState !is PlayerUiState.Error) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xCC0D101B))
                        .border(0.8.dp, NeliNeonCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = versionFallbackNotice,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Instant 1-Tap Recovery Overlay on Stream Error (Retry + Switch Server)
            if (uiState is PlayerUiState.Error) {
                val errorMsg = (uiState as PlayerUiState.Error).userFriendlyMessage
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE610131E))
                        .border(1.dp, NeliMagenta.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("portrait_player_error_recovery"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = errorMsg.ifBlank { "Stream interrupted. Tap Retry or switch server." },
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { playerController.retry() },
                            colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("portrait_player_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Retry stream",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        if (hasMultipleServers) {
                            OutlinedButton(
                                onClick = onSwitchNextServer,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, NeliNeonCyan.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("portrait_player_switch_server_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = "Switch server",
                                    tint = NeliNeonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Switch Server", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Netflix-Style Auto-Play Next Episode Countdown Card (bottom-right)
            if (showUpNextOverlay && !nextEpisodeLabel.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 10.dp, bottom = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xEB0C1020))
                        .border(1.dp, NeliNeonCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("portrait_up_next_card"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "UP NEXT IN ${upNextCountdownSec}s",
                        color = NeliNeonCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = nextEpisodeLabel,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onPlayNextEpisode,
                            colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("portrait_up_next_play_button")
                        ) {
                            Text("Play Now", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = { upNextDismissed = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("portrait_up_next_cancel_button")
                        ) {
                            Text("Cancel", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Minimal Clean Overlay Controls (NEVER shown while the pre-roll promo overlay is active)
            AnimatedVisibility(
                visible = !hideControls && (controlsVisible || !playbackInfo.isPlaying) && uiState !is PlayerUiState.Error,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.55f),
                                0.35f to Color.Transparent,
                                0.65f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.78f)
                            )
                        )
                ) {
                    // Clean Top-Left Back Button matching the seek buttons aesthetic (48dp accessible touch target)
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 6.dp, top = 6.dp)
                            .size(48.dp)
                            .testTag("detail_back_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .border(1.dp, Color.White.copy(alpha = 0.40f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Center Portrait Playback Controls: Rewind 10s | Play / Pause | Forward 10s
                    if (uiState !is PlayerUiState.Loading && uiState !is PlayerUiState.Buffering) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    playerController.seekRelative(-10_000L)
                                    controlsVisible = true
                                    controlsInteractionTick++
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .border(1.dp, Color.White.copy(alpha = 0.40f), CircleShape)
                                    .testTag("portrait_player_rewind_10")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Replay10,
                                    contentDescription = "Rewind 10 seconds",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    playerController.togglePlayPause()
                                    controlsVisible = true
                                    controlsInteractionTick++
                                },
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                                    .testTag("portrait_player_center_play_pause")
                            ) {
                                Icon(
                                    imageVector = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playbackInfo.isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    playerController.seekRelative(10_000L)
                                    controlsVisible = true
                                    controlsInteractionTick++
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .border(1.dp, Color.White.copy(alpha = 0.40f), CircleShape)
                                    .testTag("portrait_player_forward_10")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Forward10,
                                    contentDescription = "Forward 10 seconds",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    // Clean MovieBox Bottom Control Strip: Play/Pause | Scrubber | 00:18/03:35 | Aspect | Fullscreen
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                playerController.togglePlayPause()
                                controlsVisible = true
                                controlsInteractionTick++
                            },
                            modifier = Modifier.testTag("portrait_player_play_pause")
                        ) {
                            Icon(
                                imageVector = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (playbackInfo.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        @kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
                        Slider(
                            value = progressFraction,
                            onValueChange = { frac ->
                                isDraggingSlider = true
                                sliderDragFraction = frac
                            },
                            onValueChangeFinished = {
                                if (durationMs > 0L) {
                                    playerController.seekTo((sliderDragFraction * durationMs).toLong())
                                }
                                isDraggingSlider = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = NeliMagenta,
                                activeTrackColor = NeliMagenta,
                                inactiveTrackColor = Color.White.copy(alpha = 0.32f)
                            ),
                            thumb = {
                                Box(
                                    modifier = Modifier
                                        .size(if (isDraggingSlider) 13.dp else 9.dp)
                                        .clip(CircleShape)
                                        .background(NeliMagenta)
                                )
                            },
                            track = { sliderState ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.30f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(sliderState.value.coerceIn(0f, 1f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(NeliMagenta)
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(22.dp)
                        )

                        Text(
                            text = "${formatCompactPlayerTime(currentPosMs)}/${formatCompactPlayerTime(durationMs)}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )

                        IconButton(
                            onClick = {
                                resizeMode = if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AspectRatio,
                                contentDescription = "Toggle Aspect Fit",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                // Detach portrait PlayerView surface right before expanding so Fullscreen binds cleanly with 0ms lag
                                portraitPlayerView?.player = null
                                onEnterFullscreen()
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("portrait_player_fullscreen")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fullscreen,
                                contentDescription = "Fullscreen Landscape",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompactPlayerTime(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1_000L
    val hours = totalSec / 3_600L
    val mins = (totalSec % 3_600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}

@Composable
private fun MovieBoxActionPill(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (isActive) NeliMagenta.copy(alpha = 0.2f) else Color(0xFF1D1D24))
            .border(
                width = 0.8.dp,
                color = if (isActive) NeliMagenta else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(19.dp)
            )
            .tvGeminiFocusable(shape = RoundedCornerShape(19.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isActive) NeliMagenta else Color.White,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = if (isActive) Color.White else NeliTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MovieBoxDropdownChip(
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1A1A22))
            .border(0.7.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(8.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Icon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = NeliTextSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun MovieBoxInfoModalDialog(
    media: MediaContent,
    onOpenGenre: (String) -> Unit,
    onSelectCast: (CastMember) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF121218))
                .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = media.title,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = NeliTextSecondary)
                }
            }

            if (media.synopsis.isNotBlank()) {
                Text(
                    text = media.synopsis,
                    color = NeliTextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                )
            }

            if (media.director.isNotBlank() && !media.director.equals("Neli Studios", true)) {
                Text(
                    text = "Director: ${media.director}",
                    color = NeliTextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            val genreList = (listOf(media.primaryGenre) + media.subGenres)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(5)
            if (genreList.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(genreList) { g ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(NeliMagenta.copy(alpha = 0.16f))
                                .border(0.7.dp, NeliMagenta.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clickable { onOpenGenre(g) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(text = g, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (media.cast.isNotEmpty()) {
                Text(
                    text = "Cast",
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(media.cast.take(10), key = { "${it.name}_${it.role}" }) { member ->
                        CinemaCastAvatarItem(
                            member = member,
                            context = context,
                            onClick = { onSelectCast(member) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CinemaCastAvatarItem(
    member: CastMember,
    context: android.content.Context,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(10.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(Color(0xFF1F1F28))
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (member.avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(member.avatarUrl).crossfade(true).build(),
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = member.name.take(1).uppercase(),
                    color = NeliMagenta,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        Text(
            text = member.name,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SeriesDownloadSelectionDialog(
    seriesTitle: String,
    seasonNumber: Int,
    episodes: List<EpisodeItem>,
    downloadedIds: Set<String>,
    selectedQuality: DownloadQualityOption,
    onSelectQuality: (DownloadQualityOption) -> Unit,
    onConfirmDownloadEpisodes: (List<EpisodeItem>, DownloadQualityOption) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedEpIds by remember(episodes) {
        mutableStateOf(
            episodes.filterNot { downloadedIds.contains(it.id) }
                .take(1)
                .map { it.id }
                .toSet()
        )
    }
    val allIds = remember(episodes) { episodes.map { it.id }.toSet() }
    val allSelected = selectedEpIds.size == allIds.size && allIds.isNotEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF121218))
                .border(1.dp, NeliLogoGradientBrush, RoundedCornerShape(20.dp))
                .padding(18.dp)
                .testTag("series_download_selection_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                        text = "Season $seasonNumber • ${episodes.size} Episodes",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            // Quality Selector Pills
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DownloadQualityOption.entries) { q ->
                    val active = q == selectedQuality
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) NeliMagenta else Color(0xFF1E1E28))
                            .clickable { onSelectQuality(q) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = q.label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Select All Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Select episodes to download",
                    color = NeliTextSecondary,
                    fontSize = 12.5.sp
                )
                Text(
                    text = if (allSelected) "Clear all" else "Select all (${episodes.size})",
                    color = NeliNeonCyan,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        selectedEpIds = if (allSelected) emptySet() else allIds
                    }
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(episodes, key = { it.id }) { ep ->
                    val checked = selectedEpIds.contains(ep.id)
                    val isDone = downloadedIds.contains(ep.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (checked) NeliMagenta.copy(alpha = 0.16f) else Color(0xFF1A1A22))
                            .clickable {
                                selectedEpIds = if (checked) selectedEpIds - ep.id else selectedEpIds + ep.id
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Ep ${ep.episodeNumber.toString().padStart(2, '0')} • ${ep.name.ifBlank { "Episode ${ep.episodeNumber}" }}",
                            color = Color.White,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = when {
                                isDone -> Icons.Default.CheckCircle
                                checked -> Icons.Default.Check
                                else -> Icons.Default.Download
                            },
                            contentDescription = null,
                            tint = when {
                                isDone -> NeliNeonCyan
                                checked -> NeliMagenta
                                else -> NeliTextSecondary
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onConfirmDownloadEpisodes(episodes, selectedQuality) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Download All", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        val chosen = episodes.filter { it.id in selectedEpIds }.ifEmpty { episodes.take(1) }
                        onConfirmDownloadEpisodes(chosen, selectedQuality)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Download (${selectedEpIds.size.coerceAtLeast(1)})",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadQualityDialog(
    title: String,
    isEpisode: Boolean,
    selectedQuality: DownloadQualityOption,
    onSelectQuality: (DownloadQualityOption) -> Unit,
    onConfirmDownload: (DownloadQualityOption) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF121218))
                .border(1.dp, NeliLogoGradientBrush, RoundedCornerShape(20.dp))
                .padding(20.dp)
                .testTag("download_quality_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.HighQuality,
                        contentDescription = null,
                        tint = NeliNeonCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = if (isEpisode) "Episode Quality" else "Select Download Quality",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = NeliTextSecondary)
                }
            }

            Text(
                text = title,
                color = NeliTextSecondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DownloadQualityOption.entries.forEach { opt ->
                    val isSelected = opt == selectedQuality
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) NeliMagenta.copy(alpha = 0.16f) else Color(0xFF1A1A22))
                            .border(
                                width = if (isSelected) 1.dp else 0.6.dp,
                                color = if (isSelected) NeliMagenta else Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectQuality(opt) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = opt.label,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val sizeText = if (isEpisode) opt.estimatedEpisodeSize else opt.estimatedMovieSize
                            if (sizeText.isNotBlank()) {
                                Text(
                                    text = "$sizeText • ${opt.description}",
                                    color = NeliTextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelectQuality(opt) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = NeliMagenta,
                                unselectedColor = NeliTextSecondary
                            )
                        )
                    }
                }
            }

            Button(
                onClick = { onConfirmDownload(selectedQuality) },
                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Download Now", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}
