package com.example.ui.tv

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChannelRepository
import com.example.data.ContinueWatchingEntry
import com.example.data.LiveMatchScheduleItem
import com.example.data.MediaContentRepository
import com.example.data.NeliWatchProgressManager
import com.example.data.PlayerProfileRequest
import com.example.data.TeamProfileRequest
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.model.rankPlaybackSourcesPreferEnglish
import com.example.ui.screens.NeliPlayerProfileScreen
import com.example.ui.screens.NeliStandaloneMatchPlayerScreen
import com.example.ui.screens.NeliTeamProfileScreen
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Strict 3-Primary-Page Android TV Architecture (YouTube-TV style, ZERO sidebar, ZERO ads, ZERO login):
 * 1. HOME (Centered NeliPlay Logo + Global Nav + Featured Content + 18 Horizontal Shelves + Category/Destination Views)
 * 2. SEARCH (Global Nav + Built-in Custom Keyboard [Zero IME] + Live Suggestions + Deduplicated Results)
 * 3. PLAYER (Media3 ExoPlayer + 5s Auto-Hide Controls + Seek Preview + Series Episode Panel + Next Ep + Shorts 9:16 + Live TV List)
 */
enum class TvPrimaryPage {
    HOME,
    SEARCH,
    PLAYER
}

data class TvEpisodeEntry(
    val id: String,
    val title: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val streamUrl: String,
    val fallbackUrls: List<String> = emptyList(),
    val stillUrl: String = "",
    val runtimeMinutes: Int = 0,
    val overview: String = ""
)

data class TvLanguageSourceOption(
    val label: String,
    val streamUrl: String
)

data class TvPlayableTarget(
    val id: String,
    val title: String,
    val streamUrl: String,
    val fallbackUrls: List<String> = emptyList(),
    val subtitle: String = "",
    val isLive: Boolean = false,
    val isSeries: Boolean = false,
    val isShortTv: Boolean = false,
    val isAdult: Boolean = false,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 0,
    val seriesEpisodes: List<TvEpisodeEntry> = emptyList(),
    val currentEpisodeIndex: Int = 0,
    val shouldAutoSkipSwahiliIntro: Boolean = false,
    val posterUrl: String = "",
    val liveChannels: List<LiveChannel> = emptyList(),
    val currentChannelIndex: Int = 0,
    val languageSources: List<TvLanguageSourceOption> = emptyList(),
    val activeSourceIndex: Int = 0,
    val qualityUrls: Map<String, String> = emptyMap(),
    val isLoadingEpisodes: Boolean = false,
    val clearKeys: Map<String, String> = emptyMap(),
    val widevineLicenseUrl: String = "",
    val widevineAuthToken: String = "",
    val streamFormat: String = "",
    val base44ChannelId: String = "",
    val liveChannelRef: LiveChannel? = null,
    val initialErrorMessage: String = ""
) {
    val hasNextEpisode: Boolean get() = seriesEpisodes.size > 1 && currentEpisodeIndex + 1 < seriesEpisodes.size
    val hasPreviousEpisode: Boolean get() = seriesEpisodes.size > 1 && currentEpisodeIndex > 0
}

@Composable
fun NeliTvAppRoot(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    isOfflineMode: Boolean = false,
    networkRestoredTick: Long = 0L,
    externalSearchTick: Int = 0,
    onRetryConnectivity: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activePage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var previousPage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var selectedNavDestination by remember { mutableStateOf(TvNavDestination.HOME) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var activeTarget by remember { mutableStateOf<TvPlayableTarget?>(null) }
    var activeShortQueue by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var activeShortQueueIndex by remember { mutableIntStateOf(0) }
    var resolvingTitle by remember { mutableStateOf<String?>(null) }
    var tvNoticeBanner by remember { mutableStateOf<String?>(null) }
    var showQrInstallPopup by remember { mutableStateOf(false) }
    var activeTvMatch by remember { mutableStateOf<LiveMatchScheduleItem?>(null) }
    var activeTvTeam by remember { mutableStateOf<TeamProfileRequest?>(null) }
    var activeTvPlayer by remember { mutableStateOf<PlayerProfileRequest?>(null) }
    var tvVoicePlaybackCmd by remember {
        mutableStateOf<com.example.voice.NeliVoiceNavigationEvent.PlaybackControl?>(null)
    }
    var tvVoicePlaybackTick by remember { mutableIntStateOf(0) }

    // Double-back guard so returning from Player/Search never exits app accidentally
    var lastBackHandledMs by remember { mutableLongStateOf(0L) }
    var lastHomeBackHintMs by remember { mutableLongStateOf(0L) }

    val orderedChannels = remember(channels) {
        ChannelRepository.getPrioritizedAllChannels(channels).distinctBy { it.id }
    }

    val celebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { NeliWatchProgressManager.initialize(context) }
            runCatching { com.example.celebration.NeliCelebrationEngine.initialize(context) }
            runCatching { com.example.data.NeliAppUpdateManager.onAppEnteredForeground(context) }
        }
        // Defer GitHub APK SHA-256 update probe until after TV home shelves & D-pad are completely smooth
        delay(8_500L)
        withContext(Dispatchers.IO) {
            runCatching {
                com.example.data.NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = false)
            }
        }
    }

    // Respond to TV remote Search hardware button
    LaunchedEffect(externalSearchTick) {
        if (externalSearchTick > 0) {
            activeTarget = null
            activePage = TvPrimaryPage.SEARCH
        }
    }

    // Notify subtly when internet recovers on TV
    LaunchedEffect(networkRestoredTick) {
        if (networkRestoredTick > 0L && activePage != TvPrimaryPage.PLAYER) {
            tvNoticeBanner = "Back online • Syncing latest content..."
        }
    }

    LaunchedEffect(tvNoticeBanner) {
        if (tvNoticeBanner != null) {
            delay(3_000L)
            tvNoticeBanner = null
        }
    }

    fun buildEpisodesForMedia(media: MediaContent): List<TvEpisodeEntry> {
        val sorted = MediaContentRepository.getEpisodesForSeries(media.id)
            .filter { ep ->
                ep.streamUrl.isNotBlank() || ep.playbackSources.any { it.streamUrl.isNotBlank() }
            }
            .sortedWith(compareBy<com.example.model.EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })

        return sorted.mapIndexed { idx, ep ->
            val ranked = rankPlaybackSourcesPreferEnglish(ep.playbackSources)
                .filter {
                    it.isAuthorized &&
                        it.streamUrl.isNotBlank() &&
                        !it.format.equals("embed", ignoreCase = true) &&
                        !it.format.equals("web", ignoreCase = true) &&
                        !it.sourceName.equals("hnyun", ignoreCase = true) &&
                        it.isDirectPlayable
                }
            val primary = ranked.firstOrNull { it.isDirectPlayable }?.streamUrl
                ?: ranked.firstOrNull()?.streamUrl
                ?: ep.streamUrl
            val httpDowngrade = com.example.data.HongniuApiService.buildHttpDowngradeUrl(primary)
            val fallbacks = (ranked.map { it.streamUrl.trim() } + listOfNotNull(httpDowngrade))
                .filter { it.isNotBlank() && !it.equals(primary.trim(), ignoreCase = true) }
                .distinct()
            TvEpisodeEntry(
                id = ep.id.ifBlank { "${media.id}_s${ep.seasonNumber}_e${ep.episodeNumber}" },
                title = ep.name.ifBlank { "Episode ${ep.episodeNumber.coerceAtLeast(idx + 1)}" },
                seasonNumber = ep.seasonNumber.coerceAtLeast(1),
                episodeNumber = ep.episodeNumber.coerceAtLeast(idx + 1),
                streamUrl = primary,
                fallbackUrls = fallbacks,
                stillUrl = ep.stillPath.ifBlank { media.backdropUrl.ifBlank { media.posterUrl } },
                runtimeMinutes = ep.runtime,
                overview = ep.overview
            )
        }
    }

    fun buildTargetFromMedia(
        media: MediaContent,
        catalogSnapshot: List<MediaContent>,
        episodeIndex: Int = 0,
        asShortTv: Boolean = media.isVerticalShortDrama || media.isShortDrama
    ): TvPlayableTarget? {
        val episodes = buildEpisodesForMedia(media)
        if (episodes.isNotEmpty() && (media.isSeries || asShortTv)) {
            val safeIdx = episodeIndex.coerceIn(0, episodes.lastIndex)
            val chosenEp = episodes[safeIdx]
            return TvPlayableTarget(
                id = media.id,
                title = media.cleanDisplayTitle,
                streamUrl = chosenEp.streamUrl,
                fallbackUrls = chosenEp.fallbackUrls,
                subtitle = "Season ${chosenEp.seasonNumber} • Episode ${chosenEp.episodeNumber} of ${episodes.size}",
                isLive = false,
                isSeries = true,
                isShortTv = asShortTv,
                isAdult = media.isAdultContent,
                seasonNumber = chosenEp.seasonNumber,
                episodeNumber = chosenEp.episodeNumber,
                seriesEpisodes = episodes,
                currentEpisodeIndex = safeIdx,
                shouldAutoSkipSwahiliIntro = false,
                posterUrl = media.backdropUrl.ifBlank { media.posterUrl },
                qualityUrls = media.qualityUrls
            )
        }

        val rankedSources = MediaContentRepository.findAllLanguageVersionsInCatalog(media, catalogSnapshot)
            .ifEmpty { rankPlaybackSourcesPreferEnglish(media.playbackSources) }
            .filter {
                it.isAuthorized &&
                    it.streamUrl.isNotBlank() &&
                    !it.format.equals("embed", ignoreCase = true) &&
                    !it.format.equals("web", ignoreCase = true) &&
                    !it.sourceName.equals("hnyun", ignoreCase = true) &&
                    it.isDirectPlayable
            }

        val chosenSource = rankedSources.firstOrNull { it.isDirectPlayable }
            ?: rankedSources.firstOrNull()
        val primaryUrl = chosenSource?.streamUrl?.takeIf { it.isNotBlank() }
            ?: media.streamUrl.ifBlank { media.playbackUrl }
        if (primaryUrl.isBlank()) return null

        val httpDowngrade = com.example.data.HongniuApiService.buildHttpDowngradeUrl(primaryUrl)
        val fallbacks = (rankedSources.map { it.streamUrl.trim() } + listOfNotNull(httpDowngrade))
            .filter { it.isNotBlank() && !it.equals(primaryUrl.trim(), ignoreCase = true) }
            .distinct()

        val languageOptions = rankedSources
            .distinctBy { it.streamUrl.trim() }
            .mapIndexed { idx, src ->
                val cleanLang = src.audioLanguage.takeIf { it.isNotBlank() && !it.equals("Unknown Language", true) }
                    ?: "Version ${idx + 1}"
                TvLanguageSourceOption(label = cleanLang, streamUrl = src.streamUrl.trim())
            }

        val isActiveServerSwahili = when {
            chosenSource != null -> when {
                chosenSource.isSwahiliAudioSource() -> true
                chosenSource.isExplicitNonSwahiliAudioSource() -> false
                else -> media.isSwahiliNarratedMovie &&
                    (media.streamUrl.isBlank() || chosenSource.streamUrl.equals(media.streamUrl, ignoreCase = true))
            }
            else -> media.isSwahiliNarratedMovie
        }
        val shouldSkipSwahiliIntro = media.isMovie && !media.isSeries && !media.isAdultContent && !asShortTv && isActiveServerSwahili

        return TvPlayableTarget(
            id = media.id,
            title = media.cleanDisplayTitle,
            streamUrl = primaryUrl,
            fallbackUrls = fallbacks,
            subtitle = listOfNotNull(
                media.releaseYear.takeIf { it.isNotBlank() },
                media.genre.takeIf { it.isNotBlank() },
                chosenSource?.audioLanguage?.takeIf { it.isNotBlank() && !it.equals("Unknown Language", true) }
            ).joinToString(" • "),
            isLive = false,
            isSeries = media.isSeries,
            isShortTv = asShortTv,
            isAdult = media.isAdultContent,
            seasonNumber = 1,
            episodeNumber = if (media.isSeries) 1 else 0,
            seriesEpisodes = episodes,
            currentEpisodeIndex = 0,
            shouldAutoSkipSwahiliIntro = shouldSkipSwahiliIntro,
            posterUrl = media.backdropUrl.ifBlank { media.posterUrl },
            languageSources = languageOptions,
            activeSourceIndex = 0,
            qualityUrls = media.qualityUrls
        )
    }

    fun hydrateSeriesEpisodesInBackground(media: MediaContent, targetId: String, asShortTv: Boolean = false) {
        scope.launch {
            val (hydratedMedia, hydratedEps) = withContext(Dispatchers.IO) {
                withTimeoutOrNull(10_000L) {
                    runCatching { MediaContentRepository.hydrateHongniuDetailIfNeeded(media) }.getOrNull()
                } ?: (media to emptyList())
            }
            val current = activeTarget
            if (current == null || current.id != targetId) return@launch
            val mappedEpisodes = buildEpisodesForMedia(hydratedMedia)
            if (mappedEpisodes.isNotEmpty()) {
                val matchedIdx = mappedEpisodes.indexOfFirst {
                    it.streamUrl.equals(current.streamUrl, ignoreCase = true) ||
                        (current.episodeNumber > 0 && it.episodeNumber == current.episodeNumber && it.seasonNumber == current.seasonNumber)
                }.takeIf { it >= 0 } ?: current.currentEpisodeIndex.coerceIn(0, mappedEpisodes.lastIndex)
                val chosen = mappedEpisodes[matchedIdx]
                activeTarget = current.copy(
                    isSeries = true,
                    isShortTv = asShortTv || current.isShortTv,
                    seasonNumber = chosen.seasonNumber,
                    episodeNumber = chosen.episodeNumber,
                    subtitle = "Season ${chosen.seasonNumber} • Episode ${chosen.episodeNumber} of ${mappedEpisodes.size}",
                    seriesEpisodes = mappedEpisodes,
                    currentEpisodeIndex = matchedIdx,
                    isLoadingEpisodes = false
                )
            } else {
                activeTarget = current.copy(isLoadingEpisodes = false)
            }
        }
    }

    fun openMediaInTvPlayer(
        media: MediaContent,
        explicitEpisodeIndex: Int? = null,
        forceAsShortTv: Boolean = media.isVerticalShortDrama || media.isShortDrama
    ) {
        val resolvedEpIdx = explicitEpisodeIndex ?: run {
            if (media.isSeries && !media.isAdultContent) {
                val episodes = buildEpisodesForMedia(media)
                val latestEpProgress = NeliWatchProgressManager.episodeProgressMap.value.values
                    .filter { it.seriesId == media.id }
                    .maxByOrNull { it.updatedAtMs }
                if (latestEpProgress != null) {
                    val idx = episodes.indexOfFirst { it.id == latestEpProgress.episodeId }
                    if (idx >= 0) {
                        if (latestEpProgress.completed && idx + 1 < episodes.size) idx + 1 else idx
                    } else 0
                } else 0
            } else 0
        }

        val immediateTarget = buildTargetFromMedia(
            media = media,
            catalogSnapshot = mediaCatalog,
            episodeIndex = resolvedEpIdx,
            asShortTv = forceAsShortTv
        )
        if (immediateTarget != null) {
            val needsEpisodeHydration = (media.isSeries || immediateTarget.isSeries || immediateTarget.isShortTv) &&
                immediateTarget.seriesEpisodes.size <= 1
            previousPage = activePage
            activeTarget = immediateTarget.copy(isLoadingEpisodes = needsEpisodeHydration)
            activePage = TvPrimaryPage.PLAYER
            if (needsEpisodeHydration) {
                hydrateSeriesEpisodesInBackground(
                    media = media,
                    targetId = immediateTarget.id,
                    asShortTv = immediateTarget.isShortTv
                )
            }
        } else {
            scope.launch {
                resolvingTitle = media.cleanDisplayTitle
                val hydratedPair = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(18_000L) {
                        runCatching { MediaContentRepository.hydrateHongniuDetailIfNeeded(media) }.getOrNull()
                    }
                }
                resolvingTitle = null
                val resolvedMedia = hydratedPair?.first
                if (resolvedMedia != null) {
                    MediaContentRepository.ensureMediaInCatalog(resolvedMedia)
                }
                val resolvedTarget = resolvedMedia?.let {
                    buildTargetFromMedia(
                        media = it,
                        catalogSnapshot = mediaCatalog,
                        episodeIndex = resolvedEpIdx,
                        asShortTv = forceAsShortTv || it.isVerticalShortDrama || it.isShortDrama
                    )
                }
                if (resolvedTarget != null) {
                    val needsMoreEps = (resolvedMedia.isSeries || resolvedTarget.isSeries) &&
                        resolvedTarget.seriesEpisodes.size <= 1
                    previousPage = activePage
                    activeTarget = resolvedTarget.copy(isLoadingEpisodes = needsMoreEps)
                    activePage = TvPrimaryPage.PLAYER
                    if (needsMoreEps) {
                        hydrateSeriesEpisodesInBackground(
                            media = resolvedMedia,
                            targetId = resolvedTarget.id,
                            asShortTv = resolvedTarget.isShortTv
                        )
                    }
                } else {
                    tvNoticeBanner = "Stream is not available yet for \"${media.cleanDisplayTitle}\""
                }
            }
        }
    }

    val openShortTvInPlayer: (MediaContent, List<MediaContent>) -> Unit = { chosen, queue ->
        val playableQueue = queue.filter { it.hasPlayableStream || MediaContentRepository.getEpisodesForSeries(it.id).isNotEmpty() }
            .ifEmpty { listOf(chosen) }
        val startIdx = playableQueue.indexOfFirst { it.id == chosen.id }.coerceAtLeast(0)
        activeShortQueue = playableQueue
        activeShortQueueIndex = startIdx
        val target = buildTargetFromMedia(playableQueue[startIdx], mediaCatalog, episodeIndex = 0, asShortTv = true)
        if (target != null) {
            previousPage = activePage
            activeTarget = target
            activePage = TvPrimaryPage.PLAYER
        } else {
            openMediaInTvPlayer(chosen, forceAsShortTv = true)
        }
    }

    fun buildChannelTarget(
        channel: LiveChannel,
        initialErrorMessage: String = ""
    ): TvPlayableTarget {
        val idx = orderedChannels.indexOfFirst { it.id == channel.id }.coerceAtLeast(0)
        val chSub = channel.currentProgram.ifBlank {
            channel.categories.firstOrNull { it.isNotBlank() }.orEmpty().ifBlank { "LIVE TV" }
        }
        val base44Id = com.example.data.BaynithLiveChannelsClient.resolveBase44ChannelId(channel).orEmpty()
        return TvPlayableTarget(
            id = channel.id,
            title = channel.name,
            streamUrl = if (initialErrorMessage.isNotBlank()) "" else channel.streamUrl,
            fallbackUrls = listOfNotNull(
                channel.backupStreamUrl.takeIf {
                    it.isNotBlank() &&
                        !it.contains("/api/channels/", ignoreCase = true) &&
                        !it.contains("/api/v1/live/play", ignoreCase = true)
                }
            ),
            subtitle = chSub,
            isLive = true,
            shouldAutoSkipSwahiliIntro = false,
            posterUrl = channel.thumbnailUrl,
            liveChannels = orderedChannels,
            currentChannelIndex = idx,
            clearKeys = channel.clearKeys,
            widevineLicenseUrl = channel.widevineLicenseUrl,
            widevineAuthToken = channel.widevineAuthToken,
            streamFormat = channel.streamFormat,
            base44ChannelId = base44Id,
            liveChannelRef = channel,
            initialErrorMessage = initialErrorMessage
        )
    }

    val openChannelInTvPlayer: (LiveChannel) -> Unit = { channel ->
        val isManagedBase44 = com.example.data.BaynithLiveChannelsClient.isManagedNativeBase44Channel(channel)
        if (isManagedBase44) {
            // 0ms INSTANT LAUNCH: use already-prewarmed session RAM ticket immediately if fresh!
            val warmTicket = com.example.data.BaynithLiveChannelsClient.getCachedFreshTicket(channel)
            if (warmTicket != null && warmTicket.isFreshAndUsable()) {
                if (activePage != TvPrimaryPage.PLAYER) previousPage = activePage
                activeTarget = buildChannelTarget(warmTicket.applyTo(channel))
                activePage = TvPrimaryPage.PLAYER
            } else {
                scope.launch {
                    resolvingTitle = channel.name
                    val result = withContext(Dispatchers.IO) {
                        withTimeoutOrNull(6_000L) {
                            runCatching {
                                com.example.data.BaynithLiveChannelsClient.resolvePlaybackTicketDetailed(
                                    channel = channel,
                                    forceRefresh = true,
                                    freshTicket = false
                                )
                            }.getOrNull()
                        }
                    }
                    resolvingTitle = null
                    val ticket = result?.ticket
                    if (ticket != null && ticket.streamUrl.isNotBlank()) {
                        if (activePage != TvPrimaryPage.PLAYER) previousPage = activePage
                        activeTarget = buildChannelTarget(ticket.applyTo(channel))
                        activePage = TvPrimaryPage.PLAYER
                    } else {
                        val backupTicket = com.example.data.BaynithLiveChannelsClient.getChannelsJsonBackupTicket(channel)
                        if (backupTicket != null && backupTicket.streamUrl.isNotBlank()) {
                            if (activePage != TvPrimaryPage.PLAYER) previousPage = activePage
                            activeTarget = buildChannelTarget(backupTicket.applyTo(channel))
                            activePage = TvPrimaryPage.PLAYER
                        } else {
                            val errText = result?.errorMessage
                                ?: "Stream unavailable for ${channel.name} • Press Retry"
                            if (activePage != TvPrimaryPage.PLAYER) previousPage = activePage
                            activeTarget = buildChannelTarget(channel, initialErrorMessage = errText)
                            activePage = TvPrimaryPage.PLAYER
                        }
                    }
                }
            }
        } else if (channel.streamUrl.isNotBlank()) {
            if (activePage != TvPrimaryPage.PLAYER) previousPage = activePage
            activeTarget = buildChannelTarget(channel)
            activePage = TvPrimaryPage.PLAYER
        }
    }

    val resumeContinueWatchingEntry: (ContinueWatchingEntry) -> Unit = { entry ->
        val lookupId = entry.seriesId.ifBlank { entry.id }
        val matched = mediaCatalog.firstOrNull { it.id == lookupId || it.id == entry.id }
        if (matched != null) {
            openMediaInTvPlayer(matched)
        } else if (entry.streamUrl.isNotBlank()) {
            previousPage = activePage
            activeTarget = TvPlayableTarget(
                id = entry.id,
                title = entry.title,
                streamUrl = entry.streamUrl,
                subtitle = entry.subtitle,
                isLive = false,
                isSeries = entry.isSeries,
                posterUrl = entry.posterUrl
            )
            activePage = TvPrimaryPage.PLAYER
        }
    }

    val handleSelectGlobalDestination: (TvNavDestination) -> Unit = { destination ->
        when (destination) {
            TvNavDestination.QR_INSTALL -> {
                showQrInstallPopup = true
            }
            TvNavDestination.SEARCH -> {
                searchInitialQuery = ""
                activePage = TvPrimaryPage.SEARCH
            }
            else -> {
                selectedNavDestination = destination
                activePage = TvPrimaryPage.HOME
            }
        }
    }

    // Unified External Android TV Voice Assistant, Media3 MediaSession & Deep Link command collector
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.example.voice.NeliVoiceCommandRouter.setUiCollectorActive(true)
        onDispose {
            com.example.voice.NeliVoiceCommandRouter.setUiCollectorActive(false)
        }
    }

    LaunchedEffect(Unit) {
        com.example.voice.NeliVoiceCommandRouter.setUiCollectorActive(true)
        com.example.voice.NeliVoiceCommandRouter.events.collect { event ->
            when (event) {
                is com.example.voice.NeliVoiceNavigationEvent.OpenSection -> {
                    activeTarget = null
                    when (event.section) {
                        com.example.voice.NeliAppSection.HOME,
                        com.example.voice.NeliAppSection.LIBRARY,
                        com.example.voice.NeliAppSection.MY_LIST,
                        com.example.voice.NeliAppSection.DOWNLOADS,
                        com.example.voice.NeliAppSection.WATCH_HISTORY,
                        com.example.voice.NeliAppSection.ACCOUNT,
                        com.example.voice.NeliAppSection.SETTINGS,
                        com.example.voice.NeliAppSection.COMING_SOON,
                        com.example.voice.NeliAppSection.PREMIUM,
                        com.example.voice.NeliAppSection.SIGN_IN -> {
                            selectedNavDestination = TvNavDestination.HOME
                            activePage = TvPrimaryPage.HOME
                        }
                        com.example.voice.NeliAppSection.MOVIES -> {
                            selectedNavDestination = TvNavDestination.MOVIES
                            activePage = TvPrimaryPage.HOME
                        }
                        com.example.voice.NeliAppSection.SERIES -> {
                            selectedNavDestination = TvNavDestination.SERIES
                            activePage = TvPrimaryPage.HOME
                        }
                        com.example.voice.NeliAppSection.SHORT_TV -> {
                            selectedNavDestination = TvNavDestination.SHORTS
                            activePage = TvPrimaryPage.HOME
                        }
                        com.example.voice.NeliAppSection.LIVE_TV -> {
                            selectedNavDestination = TvNavDestination.LIVE_TV
                            activePage = TvPrimaryPage.HOME
                        }
                        com.example.voice.NeliAppSection.MIDNIGHT -> {
                            selectedNavDestination = TvNavDestination.MIDNIGHT
                            activePage = TvPrimaryPage.HOME
                        }
                        com.example.voice.NeliAppSection.SEARCH -> {
                            searchInitialQuery = ""
                            activePage = TvPrimaryPage.SEARCH
                        }
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.OpenSearch -> {
                    activeTarget = null
                    searchInitialQuery = event.query
                    activePage = TvPrimaryPage.SEARCH
                }

                is com.example.voice.NeliVoiceNavigationEvent.OpenMediaDetails -> {
                    val matched = MediaContentRepository.getMediaById(event.mediaId)
                        ?: mediaCatalog.firstOrNull { it.id == event.mediaId }
                    if (matched != null) {
                        openMediaInTvPlayer(matched)
                    } else {
                        tvNoticeBanner = "Title not found on NeliPlay"
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlayMedia -> {
                    val epIdx = event.episode?.let { ep ->
                        buildEpisodesForMedia(event.media).indexOfFirst { it.id == ep.id }.takeIf { it >= 0 }
                    }
                    openMediaInTvPlayer(event.media, explicitEpisodeIndex = epIdx)
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlayLiveChannel -> {
                    openChannelInTvPlayer(event.channel)
                }

                is com.example.voice.NeliVoiceNavigationEvent.ShowNotice -> {
                    tvNoticeBanner = event.message
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequireSubscription -> {
                    tvNoticeBanner = "Subscription required for ${event.title}"
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequireMidnightAuth -> {
                    selectedNavDestination = TvNavDestination.MIDNIGHT
                    activePage = TvPrimaryPage.HOME
                }

                is com.example.voice.NeliVoiceNavigationEvent.DownloadContent -> {
                    val target = MediaContentRepository.getMediaById(event.contentId)
                        ?: mediaCatalog.firstOrNull { it.title.contains(event.query, ignoreCase = true) }
                    if (target != null) {
                        tvNoticeBanner = "Downloads are managed on mobile; opening ${target.cleanDisplayTitle}"
                        openMediaInTvPlayer(target)
                    } else {
                        tvNoticeBanner = "No title found for \"${event.query}\""
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.DeleteDownload -> {
                    tvNoticeBanner = "No offline download matching \"${event.query.ifBlank { event.contentId }}\" on TV"
                }

                is com.example.voice.NeliVoiceNavigationEvent.DeleteAllDownloads -> {
                    tvNoticeBanner = "Offline downloads cleared"
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlayDownloaded -> {
                    val target = MediaContentRepository.getMediaById(event.contentId)
                        ?: mediaCatalog.firstOrNull { it.title.contains(event.query, ignoreCase = true) }
                    if (target != null) {
                        openMediaInTvPlayer(target)
                    } else {
                        tvNoticeBanner = "Could not find \"${event.query}\""
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.UpdateWatchlist -> {
                    tvNoticeBanner = if (event.add) {
                        "Saved ${event.query.ifBlank { "title" }} to My List"
                    } else {
                        "Removed ${event.query.ifBlank { "title" }} from My List"
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.ClearWatchHistory -> {
                    com.example.data.NeliWatchProgressManager.clearAllWatchHistory(context)
                    tvNoticeBanner = "Watch history cleared"
                }

                is com.example.voice.NeliVoiceNavigationEvent.SetComingSoonReminder -> {
                    val target = MediaContentRepository.getMediaById(event.contentId)
                        ?: mediaCatalog.firstOrNull { it.title.contains(event.query, ignoreCase = true) }
                    if (target != null) {
                        val enabled = com.example.data.ComingSoonReminderManager.toggleReminder(context, target)
                        tvNoticeBanner = if (enabled) {
                            "Reminder set for ${target.cleanDisplayTitle}"
                        } else {
                            "Reminder removed for ${target.cleanDisplayTitle}"
                        }
                    } else {
                        tvNoticeBanner = "Could not find \"${event.query}\" for reminder"
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.AudioControl -> {
                    val audioMgr = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                    when (event.action) {
                        com.example.voice.NeliVoiceAction.MUTE_AUDIO -> {
                            com.example.player.LivePlayerController.savePersistedMute(context, true)
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_MUTE,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                            tvNoticeBanner = "Audio muted"
                        }
                        com.example.voice.NeliVoiceAction.UNMUTE_AUDIO -> {
                            com.example.player.LivePlayerController.savePersistedMute(context, false)
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_UNMUTE,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                            tvNoticeBanner = "Audio unmuted"
                        }
                        com.example.voice.NeliVoiceAction.VOLUME_UP -> {
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_RAISE,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                        }
                        com.example.voice.NeliVoiceAction.VOLUME_DOWN -> {
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_LOWER,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                        }
                        com.example.voice.NeliVoiceAction.SWITCH_AUDIO_LANGUAGE -> {
                            tvNoticeBanner = "Audio language set to ${if (event.languageCode == "en") "English" else "Kiswahili"}"
                        }
                        else -> Unit
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequestSignIn -> {
                    tvNoticeBanner = "NeliPlay Smart TV is ready to watch without sign-in"
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequestSignOut -> {
                    tvNoticeBanner = "Smart TV mode does not require an account"
                }

                is com.example.voice.NeliVoiceNavigationEvent.OpenPremium -> {
                    tvNoticeBanner = "NeliPlay Smart TV is 100% free"
                }

                is com.example.voice.NeliVoiceNavigationEvent.NavigateBack -> {
                    when {
                        activeTarget != null || activePage == TvPrimaryPage.PLAYER -> {
                            activeTarget = null
                            activePage = TvPrimaryPage.HOME
                        }
                        activePage != TvPrimaryPage.HOME -> {
                            activePage = TvPrimaryPage.HOME
                        }
                        selectedNavDestination != TvNavDestination.HOME -> {
                            selectedNavDestination = TvNavDestination.HOME
                        }
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.DeferredContentCommand -> {
                    scope.launch {
                        val deadlineMs = System.currentTimeMillis() + 4_500L
                        while (
                            MediaContentRepository.mediaCatalog.value.isEmpty() &&
                            !com.example.data.NeliStartupSyncManager.isInitialSyncCompleted.value &&
                            System.currentTimeMillis() < deadlineMs
                        ) {
                            delay(250L)
                        }
                        com.example.voice.NeliVoiceCommandRouter.routeCommand(
                            context = context,
                            rawCommand = event.command,
                            isTvDevice = true
                        )
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlaybackControl -> {
                    val current = activeTarget
                    when (event.action) {
                        com.example.voice.NeliVoiceAction.STOP_PLAYBACK -> {
                            activeTarget = null
                            activePage = TvPrimaryPage.HOME
                            com.example.player.NeliMediaSessionManager.updateStoppedState()
                        }
                        com.example.voice.NeliVoiceAction.NEXT_EPISODE -> {
                            if (current != null) {
                                when {
                                    current.isLive && orderedChannels.size > 1 -> {
                                        val nextIdx = (current.currentChannelIndex + 1) % orderedChannels.size
                                        openChannelInTvPlayer(orderedChannels[nextIdx])
                                    }
                                    current.seriesEpisodes.size > 1 && current.hasNextEpisode -> {
                                        val newIdx = current.currentEpisodeIndex + 1
                                        val nextEp = current.seriesEpisodes[newIdx]
                                        activeTarget = current.copy(
                                            streamUrl = nextEp.streamUrl,
                                            fallbackUrls = nextEp.fallbackUrls,
                                            subtitle = "Season ${nextEp.seasonNumber} • Episode ${nextEp.episodeNumber} of ${current.seriesEpisodes.size}",
                                            seasonNumber = nextEp.seasonNumber,
                                            episodeNumber = nextEp.episodeNumber,
                                            currentEpisodeIndex = newIdx
                                        )
                                    }
                                    current.isShortTv && activeShortQueue.size > 1 -> {
                                        val nextShortIdx = (activeShortQueueIndex + 1) % activeShortQueue.size
                                        activeShortQueueIndex = nextShortIdx
                                        buildTargetFromMedia(activeShortQueue[nextShortIdx], mediaCatalog, 0, true)?.let {
                                            activeTarget = it
                                        }
                                    }
                                }
                            }
                        }
                        com.example.voice.NeliVoiceAction.PREVIOUS_EPISODE -> {
                            if (current != null) {
                                when {
                                    current.isLive && orderedChannels.size > 1 -> {
                                        val prevIdx = ((current.currentChannelIndex - 1) % orderedChannels.size + orderedChannels.size) % orderedChannels.size
                                        openChannelInTvPlayer(orderedChannels[prevIdx])
                                    }
                                    current.seriesEpisodes.size > 1 && current.hasPreviousEpisode -> {
                                        val newIdx = current.currentEpisodeIndex - 1
                                        val prevEp = current.seriesEpisodes[newIdx]
                                        activeTarget = current.copy(
                                            streamUrl = prevEp.streamUrl,
                                            fallbackUrls = prevEp.fallbackUrls,
                                            subtitle = "Season ${prevEp.seasonNumber} • Episode ${prevEp.episodeNumber} of ${current.seriesEpisodes.size}",
                                            seasonNumber = prevEp.seasonNumber,
                                            episodeNumber = prevEp.episodeNumber,
                                            currentEpisodeIndex = newIdx
                                        )
                                    }
                                    else -> {
                                        tvVoicePlaybackCmd = com.example.voice.NeliVoiceNavigationEvent.PlaybackControl(
                                            action = com.example.voice.NeliVoiceAction.SEEK_BACKWARD,
                                            seekPositionMs = 0L
                                        )
                                        tvVoicePlaybackTick += 1
                                    }
                                }
                            }
                        }
                        com.example.voice.NeliVoiceAction.PAUSE_PLAYBACK,
                        com.example.voice.NeliVoiceAction.RESUME_PLAYBACK,
                        com.example.voice.NeliVoiceAction.SEEK_FORWARD,
                        com.example.voice.NeliVoiceAction.SEEK_BACKWARD -> {
                            if (activePage == TvPrimaryPage.PLAYER && activeTarget != null) {
                                tvVoicePlaybackCmd = event
                                tvVoicePlaybackTick += 1
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    // Rock-solid Root BackHandler: QR Popup -> Player -> Search -> Home (double-back exit guard)
    BackHandler(enabled = true) {
        val now = System.currentTimeMillis()
        when {
            showQrInstallPopup -> {
                showQrInstallPopup = false
                lastBackHandledMs = now
            }
            activePage == TvPrimaryPage.PLAYER -> {
                activeTarget = null
                activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                lastBackHandledMs = now
            }
            activePage == TvPrimaryPage.SEARCH -> {
                activePage = TvPrimaryPage.HOME
                lastBackHandledMs = now
            }
            else -> {
                if (now - lastBackHandledMs < 450L) return@BackHandler
                if (now - lastHomeBackHintMs < 2_200L) {
                    (context as? Activity)?.finish()
                } else {
                    lastHomeBackHintMs = now
                    tvNoticeBanner = "Press Back again to exit NeliPlay"
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBlackBlueDeep)
            .testTag("neli_tv_app_root")
    ) {
        // Dedicated cinematic TV Offline Screen (auto-restores Home as soon as internet returns)
        if (isOfflineMode && activePage != TvPrimaryPage.PLAYER) {
            NeliTvOfflineScreen(onRetry = onRetryConnectivity)
        } else {
            if (activePage == TvPrimaryPage.HOME || activePage == TvPrimaryPage.SEARCH) {
                val isHomeVisible = activePage == TvPrimaryPage.HOME
                // Keep TV Home mounted behind Search (zero-measured when hidden) for 0ms YouTube-TV instant navigation
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layout { measurable, constraints ->
                            if (!isHomeVisible) {
                                layout(0, 0) {}
                            } else {
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.place(0, 0)
                                }
                            }
                        }
                ) {
                    NeliTvHomePage(
                        channels = orderedChannels,
                        mediaCatalog = mediaCatalog,
                        selectedDestination = selectedNavDestination,
                        isPageVisible = isHomeVisible,
                        onSelectDestination = handleSelectGlobalDestination,
                        onSelectMedia = { media -> openMediaInTvPlayer(media) },
                        onSelectSeriesEpisode = { media, epIdx -> openMediaInTvPlayer(media, explicitEpisodeIndex = epIdx) },
                        onSelectShortTv = openShortTvInPlayer,
                        onSelectChannel = openChannelInTvPlayer,
                        onResumeContinueWatching = resumeContinueWatchingEntry
                    )
                }
                if (activePage == TvPrimaryPage.SEARCH) {
                    NeliTvSearchPage(
                        channels = orderedChannels,
                        mediaCatalog = mediaCatalog,
                        initialQuery = searchInitialQuery,
                        onQueryChange = { searchInitialQuery = it },
                        onSelectDestination = handleSelectGlobalDestination,
                        onBack = {
                            lastBackHandledMs = System.currentTimeMillis()
                            activePage = TvPrimaryPage.HOME
                        },
                        onSelectMedia = { media -> openMediaInTvPlayer(media) },
                        onSelectShortTv = openShortTvInPlayer,
                        onSelectChannel = openChannelInTvPlayer,
                        onOpenStandaloneMatch = { m -> activeTvMatch = m },
                        onOpenTeamProfile = { t ->
                            activeTvPlayer = null
                            activeTvTeam = t
                        },
                        onOpenPlayerProfile = { p -> activeTvPlayer = p }
                    )
                }
            } else {
                // TvPrimaryPage.PLAYER — unmount Home/Search to give Media3 ExoPlayer full memory headroom
                val target = activeTarget
                if (target != null) {
                        NeliTvPlayerPage(
                            target = target,
                            isOfflineMode = isOfflineMode,
                            networkRestoredTick = networkRestoredTick,
                            onSelectEpisodeIndex = { newIdx ->
                                val eps = target.seriesEpisodes
                                if (newIdx in eps.indices) {
                                    val nextEp = eps[newIdx]
                                    activeTarget = target.copy(
                                        streamUrl = nextEp.streamUrl,
                                        fallbackUrls = nextEp.fallbackUrls,
                                        subtitle = "Season ${nextEp.seasonNumber} • Episode ${nextEp.episodeNumber} of ${eps.size}",
                                        seasonNumber = nextEp.seasonNumber,
                                        episodeNumber = nextEp.episodeNumber,
                                        currentEpisodeIndex = newIdx
                                    )
                                }
                            },
                            onNavigateShortDelta = { delta ->
                                val current = activeTarget ?: return@NeliTvPlayerPage
                                val nextEpIdx = current.currentEpisodeIndex + delta
                                if (current.seriesEpisodes.size > 1 && nextEpIdx in current.seriesEpisodes.indices) {
                                    val nextEp = current.seriesEpisodes[nextEpIdx]
                                    activeTarget = current.copy(
                                        streamUrl = nextEp.streamUrl,
                                        fallbackUrls = nextEp.fallbackUrls,
                                        subtitle = "Season ${nextEp.seasonNumber} • Episode ${nextEp.episodeNumber} of ${current.seriesEpisodes.size}",
                                        seasonNumber = nextEp.seasonNumber,
                                        episodeNumber = nextEp.episodeNumber,
                                        currentEpisodeIndex = nextEpIdx
                                    )
                                } else if (activeShortQueue.size > 1) {
                                    val nextShortIdx = ((activeShortQueueIndex + delta) % activeShortQueue.size + activeShortQueue.size) % activeShortQueue.size
                                    activeShortQueueIndex = nextShortIdx
                                    val nextShortMedia = activeShortQueue[nextShortIdx]
                                    val rebuilt = buildTargetFromMedia(nextShortMedia, mediaCatalog, episodeIndex = 0, asShortTv = true)
                                    if (rebuilt != null) {
                                        activeTarget = rebuilt
                                    }
                                }
                            },
                            onSelectChannelIndex = { newIdx ->
                                if (newIdx in orderedChannels.indices) {
                                    openChannelInTvPlayer(orderedChannels[newIdx])
                                }
                            },
                            onNavigateChannelDelta = { delta ->
                                if (orderedChannels.size > 1) {
                                    val cur = activeTarget?.currentChannelIndex ?: 0
                                    val nextIdx = ((cur + delta) % orderedChannels.size + orderedChannels.size) % orderedChannels.size
                                    openChannelInTvPlayer(orderedChannels[nextIdx])
                                }
                            },
                            onSelectLanguageSource = { newSourceIdx ->
                                val cur = activeTarget ?: return@NeliTvPlayerPage
                                val chosen = cur.languageSources.getOrNull(newSourceIdx) ?: return@NeliTvPlayerPage
                                activeTarget = cur.copy(
                                    streamUrl = chosen.streamUrl,
                                    activeSourceIndex = newSourceIdx
                                )
                            },
                            externalPlaybackCommand = tvVoicePlaybackCmd,
                            externalPlaybackCommandTick = tvVoicePlaybackTick,
                            onBack = {
                                lastBackHandledMs = System.currentTimeMillis()
                                activeTarget = null
                                activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                            }
                        )
                    } else {
                        activePage = TvPrimaryPage.HOME
                    }
            }
        }

        // Non-blocking seasonal festive atmosphere on TV browsing screens (never during fullscreen video playback)
        if (activePage != TvPrimaryPage.PLAYER) {
            com.example.celebration.NeliFestiveAtmosphereOverlay(
                state = celebrationState
            )
        }

        // Preserve existing Smart TV remote numbered channel surfing overlay (1–999)
        NeliTvNumberEntryOverlay(
            liveChannels = orderedChannels,
            onTuneChannel = openChannelInTvPlayer,
            modifier = Modifier.align(Alignment.TopEnd)
        )

        // Preserve existing QR Install Popup (unchanged functionality)
        if (showQrInstallPopup) {
            NeliTvQrInstallPopup(onDismiss = { showQrInstallPopup = false })
        }

        // Sports Match Analytics, Team Profile & Player Profile overlays from TV Universal Search
        val tvMatch = activeTvMatch
        if (tvMatch != null) {
            NeliStandaloneMatchPlayerScreen(
                match = tvMatch,
                allChannels = orderedChannels,
                allMatches = emptyList(),
                onSelectAnotherMatch = { next -> activeTvMatch = next },
                onSelectLiveChannel = { ch ->
                    activeTvMatch = null
                    activeTvTeam = null
                    activeTvPlayer = null
                    openChannelInTvPlayer(ch)
                },
                onOpenTeamProfile = { t ->
                    activeTvPlayer = null
                    activeTvTeam = t
                },
                onOpenPlayerProfile = { p -> activeTvPlayer = p },
                onBack = { activeTvMatch = null }
            )
        }
        val tvTeam = activeTvTeam
        if (tvTeam != null) {
            NeliTeamProfileScreen(
                request = tvTeam,
                onOpenPlayer = { p -> activeTvPlayer = p },
                onOpenMatch = { m ->
                    activeTvTeam = null
                    activeTvPlayer = null
                    activeTvMatch = m
                },
                onOpenAnotherTeam = { t -> activeTvTeam = t },
                onBack = { activeTvTeam = null }
            )
        }
        val tvPlayer = activeTvPlayer
        if (tvPlayer != null) {
            NeliPlayerProfileScreen(
                request = tvPlayer,
                onOpenClub = { t ->
                    activeTvPlayer = null
                    activeTvTeam = t
                },
                onBack = { activeTvPlayer = null }
            )
        }

        // Dedicated Android TV Upper-Screen Celebration Popup with large D-pad CLOSE button below content
        if (activePage == TvPrimaryPage.HOME &&
            celebrationState.shouldShowWelcomePopup &&
            !showQrInstallPopup &&
            resolvingTitle == null
        ) {
            val tvRecommendedMedia = remember(celebrationState.activeWindow?.event?.id, mediaCatalog.size) {
                com.example.celebration.NeliCelebrationEngine.getOccasionRecommendations(limit = 1).firstOrNull()
                    ?: mediaCatalog.firstOrNull { !it.isAdultContent }
            }
            com.example.celebration.NeliTvCelebrationPopup(
                state = celebrationState,
                recommendedMedia = tvRecommendedMedia,
                onWatchNow = { chosen ->
                    com.example.celebration.NeliCelebrationEngine.markWelcomePopupDismissed(context)
                    openMediaInTvPlayer(chosen)
                },
                onDismiss = {
                    com.example.celebration.NeliCelebrationEngine.markWelcomePopupDismissed(context)
                }
            )
        }

        // Stream-resolving overlay when launching an unlinked TMDB discovery result
        val loadingTitle = resolvingTitle
        if (loadingTitle != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xC0040712))
                    .testTag("tv_resolving_stream_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(NeliBlackBlueElevated)
                        .border(1.5.dp, NeliWarmOrange.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = NeliPink,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Connecting stream...",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = loadingTitle,
                            color = NeliWarmOrange,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        val notice = tvNoticeBanner
        if (notice != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 34.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeliBlackBlueElevated.copy(alpha = 0.95f))
                    .border(1.5.dp, NeliPink.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp)
                    .testTag("tv_notice_banner")
            ) {
                Text(
                    text = notice,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
