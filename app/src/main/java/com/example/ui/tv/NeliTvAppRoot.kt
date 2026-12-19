package com.example.ui.tv

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ai.NeliAiVoiceController
import com.example.ai.NeliAiVoiceState
import com.example.ai.NeliMultilingualVoicePredictor
import com.example.ai.NeliVoiceActionType
import com.example.ai.NeliVoicePredictionResult
import com.example.data.MediaContentRepository
import com.example.data.UserLocationManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.model.rankPlaybackSourcesPreferEnglish
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Strict 3-page Android TV Architecture (ZERO sidebar):
 * 1. HOME (NeliPlay Wordmark + Search/Mic/Install-QR Top Bar + Large Responsive Hero Slider + Full Categories)
 * 2. SEARCH (Instant TMDB-First Search + Voice Mic + Gemini Focus Glow)
 * 3. PLAYER (YouTube Forward/Back Cache + Loader + 5s Auto-Caption + Series Episodes + ShortTV ▲/▼ Surfing)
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
    val fallbackUrls: List<String> = emptyList()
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
    val shouldAutoSkipSwahiliIntro: Boolean = false
) {
    val hasNextEpisode: Boolean get() = seriesEpisodes.size > 1 && currentEpisodeIndex + 1 < seriesEpisodes.size
    val hasPreviousEpisode: Boolean get() = seriesEpisodes.size > 1 && currentEpisodeIndex > 0
}

@Composable
fun NeliTvAppRoot(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val regionInfo by UserLocationManager.regionInfo.collectAsState()

    var activePage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var previousPage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var activeTarget by remember { mutableStateOf<TvPlayableTarget?>(null) }
    var activeShortQueue by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var activeShortQueueIndex by remember { mutableIntStateOf(0) }
    var resolvingTitle by remember { mutableStateOf<String?>(null) }
    var tvNoticeBanner by remember { mutableStateOf<String?>(null) }

    // Popups (no sidebar!)
    var showQrInstallPopup by remember { mutableStateOf(false) }
    var showVoicePopup by remember { mutableStateOf(false) }

    // Always-On In-App "Hey Neli" Hands-Free State on TV
    var handsFreeCaptionVisible by remember { mutableStateOf(false) }
    var handsFreeCaptionText by remember { mutableStateOf("") }
    var handsFreeMatchedTitle by remember { mutableStateOf("") }
    var voicePausedPlayer by remember { mutableStateOf(false) }
    var voiceActionSignal by remember { mutableStateOf<Pair<Int, NeliVoiceActionType>?>(null) }
    var voiceActionSeq by remember { mutableIntStateOf(0) }

    // Double-back safety so returning from Player/Search NEVER accidentally closes the TV app
    var lastBackHandledMs by remember { mutableLongStateOf(0L) }
    var lastHomeBackHintMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        com.example.data.NeliAppUpdateManager.onAppEnteredForeground(context)
        withContext(Dispatchers.IO) {
            runCatching {
                com.example.data.NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = false)
            }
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
                .filter { it.isAuthorized && it.streamUrl.isNotBlank() && !it.format.equals("embed", ignoreCase = true) }
            val primary = ranked.firstOrNull { it.isDirectPlayable }?.streamUrl
                ?: ranked.firstOrNull()?.streamUrl
                ?: ep.streamUrl
            val fallbacks = ranked.map { it.streamUrl.trim() }
                .filter { it.isNotBlank() && !it.equals(primary.trim(), ignoreCase = true) }
                .distinct()
            TvEpisodeEntry(
                id = ep.id.ifBlank { "${media.id}_s${ep.seasonNumber}_e${ep.episodeNumber}" },
                title = ep.name.ifBlank { "Episode ${ep.episodeNumber.coerceAtLeast(idx + 1)}" },
                seasonNumber = ep.seasonNumber.coerceAtLeast(1),
                episodeNumber = ep.episodeNumber.coerceAtLeast(idx + 1),
                streamUrl = primary,
                fallbackUrls = fallbacks
            )
        }
    }

    fun buildTargetFromMedia(
        media: MediaContent,
        catalogSnapshot: List<MediaContent>,
        episodeIndex: Int = 0,
        asShortTv: Boolean = media.isVerticalShortDrama
    ): TvPlayableTarget? {
        val episodes = buildEpisodesForMedia(media)
        if (episodes.isNotEmpty() && (media.isSeries || asShortTv)) {
            val safeIdx = episodeIndex.coerceIn(0, episodes.lastIndex)
            val chosenEp = episodes[safeIdx]
            return TvPlayableTarget(
                id = media.id,
                title = media.title,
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
                shouldAutoSkipSwahiliIntro = false
            )
        }

        val rankedSources = MediaContentRepository.findAllLanguageVersionsInCatalog(media, catalogSnapshot)
            .ifEmpty { rankPlaybackSourcesPreferEnglish(media.playbackSources) }
            .filter { it.isAuthorized && it.streamUrl.isNotBlank() && !it.format.equals("embed", ignoreCase = true) }

        val chosenSource = rankedSources.firstOrNull { it.isDirectPlayable }
            ?: rankedSources.firstOrNull()
        val primaryUrl = chosenSource?.streamUrl?.takeIf { it.isNotBlank() }
            ?: media.streamUrl.ifBlank { media.playbackUrl }
        if (primaryUrl.isBlank()) return null

        val fallbacks = rankedSources
            .map { it.streamUrl.trim() }
            .filter { it.isNotBlank() && !it.equals(primaryUrl.trim(), ignoreCase = true) }
            .distinct()

        val isActiveServerSwahili = when {
            chosenSource != null -> when {
                chosenSource.isSwahiliAudioSource() -> true
                chosenSource.isExplicitNonSwahiliAudioSource() -> false
                else -> media.isSwahiliNarratedMovie &&
                    (media.streamUrl.isBlank() || chosenSource.streamUrl.equals(media.streamUrl, ignoreCase = true))
            }
            else -> media.isSwahiliNarratedMovie
        }
        val shouldSkipSwahiliIntro = media.isMovie && !media.isSeries && !media.isAdult && !asShortTv && isActiveServerSwahili

        return TvPlayableTarget(
            id = media.id,
            title = media.title,
            streamUrl = primaryUrl,
            fallbackUrls = fallbacks,
            subtitle = listOf(
                media.releaseYear,
                media.genre,
                chosenSource?.audioLanguage?.takeIf { it.isNotBlank() && !it.equals("Unknown Language", true) }
            ).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "),
            isLive = false,
            isSeries = media.isSeries,
            isShortTv = asShortTv,
            isAdult = media.isAdultContent,
            seasonNumber = 1,
            episodeNumber = if (media.isSeries) 1 else 0,
            seriesEpisodes = episodes,
            currentEpisodeIndex = 0,
            shouldAutoSkipSwahiliIntro = shouldSkipSwahiliIntro
        )
    }

    val openMediaInTvPlayer: (MediaContent) -> Unit = { media ->
        val immediateTarget = buildTargetFromMedia(media, mediaCatalog)
        if (immediateTarget != null) {
            previousPage = activePage
            activeTarget = immediateTarget
            activePage = TvPrimaryPage.PLAYER
        } else {
            scope.launch {
                resolvingTitle = media.title
                val resolvedMedia = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(5_500L) {
                        runCatching { MediaContentRepository.resolveStreamForUnlinkedMedia(media)?.first }.getOrNull()
                    }
                }
                resolvingTitle = null
                val resolvedTarget = resolvedMedia?.let { buildTargetFromMedia(it, mediaCatalog) }
                if (resolvedTarget != null) {
                    previousPage = activePage
                    activeTarget = resolvedTarget
                    activePage = TvPrimaryPage.PLAYER
                } else {
                    tvNoticeBanner = "Stream is not available yet for \"${media.title}\""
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
            openMediaInTvPlayer(chosen)
        }
    }

    val openChannelInTvPlayer: (LiveChannel) -> Unit = { channel ->
        if (channel.streamUrl.isNotBlank()) {
            previousPage = activePage
            activeTarget = TvPlayableTarget(
                id = channel.id,
                title = channel.name,
                streamUrl = channel.streamUrl,
                fallbackUrls = listOfNotNull(channel.backupStreamUrl.takeIf { it.isNotBlank() }),
                subtitle = "LIVE TV",
                isLive = true,
                shouldAutoSkipSwahiliIntro = false
            )
            activePage = TvPrimaryPage.PLAYER
        }
    }

    // Unified Silent Voice AI Action Executor (works for both Mic Popup and Hands-Free "Hey Neli")
    fun executeVoicePrediction(prediction: NeliVoicePredictionResult) {
        voicePausedPlayer = false
        when (prediction.action) {
            NeliVoiceActionType.PLAY_MEDIA -> {
                prediction.matchedMedia?.let { openMediaInTvPlayer(it) }
                    ?: run {
                        searchInitialQuery = prediction.normalizedQuery
                        activePage = TvPrimaryPage.SEARCH
                    }
            }
            NeliVoiceActionType.PLAY_CHANNEL -> {
                prediction.matchedChannel?.let { openChannelInTvPlayer(it) }
                    ?: run {
                        searchInitialQuery = prediction.normalizedQuery
                        activePage = TvPrimaryPage.SEARCH
                    }
            }
            NeliVoiceActionType.SEARCH_QUERY -> {
                searchInitialQuery = prediction.normalizedQuery
                activePage = TvPrimaryPage.SEARCH
            }
            NeliVoiceActionType.OPEN_INSTALL_QR -> {
                showQrInstallPopup = true
            }
            NeliVoiceActionType.GO_HOME -> {
                activeTarget = null
                activePage = TvPrimaryPage.HOME
            }
            NeliVoiceActionType.GO_BACK -> {
                if (activePage == TvPrimaryPage.PLAYER) {
                    activeTarget = null
                    activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                } else if (activePage == TvPrimaryPage.SEARCH) {
                    activePage = TvPrimaryPage.HOME
                }
            }
            NeliVoiceActionType.OPEN_SECTION -> {
                if (prediction.targetSection == "SHORT_TV") {
                    val shorts = mediaCatalog.filter { it.published && !it.isAdultContent && it.isVerticalShortDrama }
                    if (shorts.isNotEmpty()) {
                        openShortTvInPlayer(shorts.first(), shorts)
                        return
                    }
                }
                searchInitialQuery = prediction.targetSection.lowercase().replace("_", " ")
                activePage = TvPrimaryPage.SEARCH
            }
            NeliVoiceActionType.NEXT_ITEM,
            NeliVoiceActionType.PREVIOUS_ITEM,
            NeliVoiceActionType.PAUSE,
            NeliVoiceActionType.RESUME,
            NeliVoiceActionType.SEEK_FORWARD,
            NeliVoiceActionType.SEEK_BACKWARD -> {
                if (activePage == TvPrimaryPage.PLAYER) {
                    voiceActionSeq += 1
                    voiceActionSignal = voiceActionSeq to prediction.action
                }
            }
            else -> Unit
        }
    }

    // Always-On In-App Hands-Free "Hey Neli" Controller on Android TV (only active while app is open!)
    val hasMicPerm = remember(context, showVoicePopup) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val handsFreeController = remember(context) {
        NeliAiVoiceController(
            context = context,
            onWakeWordDetected = { chained ->
                if (activePage == TvPrimaryPage.PLAYER) {
                    voicePausedPlayer = true
                }
                handsFreeCaptionVisible = true
                handsFreeCaptionText = chained?.takeIf { it.isNotBlank() } ?: "Listening..."
                handsFreeMatchedTitle = ""
                if (chained.isNullOrBlank()) {
                    // Wait 3 seconds for follow-up command; if silent, auto-resume movie!
                    scope.launch {
                        delay(3_000L)
                        if (handsFreeCaptionVisible && handsFreeCaptionText == "Listening...") {
                            handsFreeCaptionVisible = false
                            voicePausedPlayer = false
                        }
                    }
                }
            },
            onRecognizedQuery = { transcript ->
                val pred = NeliMultilingualVoicePredictor.predict(
                    rawTranscript = transcript,
                    mediaCatalog = mediaCatalog,
                    channels = channels,
                    countryCode = regionInfo.countryCode,
                    isInPlayer = activePage == TvPrimaryPage.PLAYER
                )
                if (pred.action == NeliVoiceActionType.WAKE_ONLY) {
                    // User said only "Hey Neli" -> open 3-second active listening window, then auto-resume if silent!
                    handsFreeCaptionVisible = true
                    handsFreeCaptionText = "Listening..."
                    if (activePage == TvPrimaryPage.PLAYER) voicePausedPlayer = true
                } else {
                    handsFreeCaptionVisible = true
                    handsFreeCaptionText = pred.displayCaption.ifBlank { transcript }
                    handsFreeMatchedTitle = pred.matchedMedia?.title ?: pred.matchedChannel?.name ?: ""
                    executeVoicePrediction(pred)
                    scope.launch {
                        delay(1_400L)
                        handsFreeCaptionVisible = false
                    }
                }
            },
            onCommandWindowExpired = {
                handsFreeCaptionVisible = false
                voicePausedPlayer = false
            }
        ).apply {
            voiceReplyEnabled = false // Silent direct execution — never overlaps TV audio!
            voiceCancellationEnabled = true
            passiveWakeWordGateEnabled = true
        }
    }

    val hfVoiceState by handsFreeController.voiceState.collectAsState()
    LaunchedEffect(hfVoiceState) {
        val st = hfVoiceState
        if (st is NeliAiVoiceState.Listening && st.partialText.isNotBlank()) {
            handsFreeCaptionVisible = true
            handsFreeCaptionText = st.partialText
        }
    }

    LaunchedEffect(hasMicPerm, showVoicePopup) {
        if (hasMicPerm && !showVoicePopup) {
            handsFreeController.startPassiveWakeListening()
        } else {
            handsFreeController.handsFreeActive = false
            handsFreeController.stopListening()
        }
    }

    DisposableEffect(Unit) {
        onDispose { handsFreeController.release() }
    }

    // Rock-solid BackHandler: ALWAYS navigates cleanly Player -> Search/Home -> Home (double-back to exit)
    BackHandler(enabled = true) {
        val now = System.currentTimeMillis()
        when {
            showQrInstallPopup -> {
                showQrInstallPopup = false
                lastBackHandledMs = now
            }
            showVoicePopup -> {
                showVoicePopup = false
                lastBackHandledMs = now
            }
            activePage == TvPrimaryPage.PLAYER -> {
                activeTarget = null
                voicePausedPlayer = false
                activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                lastBackHandledMs = now
            }
            activePage == TvPrimaryPage.SEARCH -> {
                activePage = TvPrimaryPage.HOME
                lastBackHandledMs = now
            }
            else -> {
                // Prevent stray KeyUp right after leaving Player/Search from closing the app!
                if (now - lastBackHandledMs < 1_500L) return@BackHandler
                if (now - lastHomeBackHintMs < 2_500L) {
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
            .background(Color(0xFF06070B))
            .testTag("neli_tv_app_root")
    ) {
        when (activePage) {
            TvPrimaryPage.HOME -> {
                NeliTvHomePage(
                    channels = channels,
                    mediaCatalog = mediaCatalog,
                    onOpenSearch = {
                        searchInitialQuery = ""
                        activePage = TvPrimaryPage.SEARCH
                    },
                    onOpenVoicePopup = { showVoicePopup = true },
                    onOpenQrInstallPopup = { showQrInstallPopup = true },
                    onSelectMedia = openMediaInTvPlayer,
                    onSelectShortTv = openShortTvInPlayer,
                    onSelectChannel = openChannelInTvPlayer
                )
            }
            TvPrimaryPage.SEARCH -> {
                NeliTvSearchPage(
                    channels = channels,
                    mediaCatalog = mediaCatalog,
                    initialQuery = searchInitialQuery,
                    onOpenVoicePopup = { showVoicePopup = true },
                    onBack = {
                        lastBackHandledMs = System.currentTimeMillis()
                        activePage = TvPrimaryPage.HOME
                    },
                    onSelectMedia = openMediaInTvPlayer,
                    onSelectChannel = openChannelInTvPlayer
                )
            }
            TvPrimaryPage.PLAYER -> {
                val target = activeTarget
                if (target != null) {
                    NeliTvPlayerPage(
                        target = target,
                        voicePausedForListening = voicePausedPlayer,
                        externalVoiceAction = voiceActionSignal,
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
                            // First move episode within current ShortTV drama if available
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
                                // Seamlessly transition to next/previous Short TV content (zero blank end screen!)
                                val nextShortIdx = ((activeShortQueueIndex + delta) % activeShortQueue.size + activeShortQueue.size) % activeShortQueue.size
                                activeShortQueueIndex = nextShortIdx
                                val nextShortMedia = activeShortQueue[nextShortIdx]
                                val rebuilt = buildTargetFromMedia(nextShortMedia, mediaCatalog, episodeIndex = 0, asShortTv = true)
                                if (rebuilt != null) {
                                    activeTarget = rebuilt
                                }
                            }
                        },
                        onBack = {
                            lastBackHandledMs = System.currentTimeMillis()
                            activeTarget = null
                            voicePausedPlayer = false
                            activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                        }
                    )
                } else {
                    activePage = TvPrimaryPage.HOME
                }
            }
        }

        // Centered QR Install App Popup (Latest GitHub Release)
        if (showQrInstallPopup) {
            NeliTvQrInstallPopup(onDismiss = { showQrInstallPopup = false })
        }

        // Centered Voice AI Mic Popup
        if (showVoicePopup) {
            NeliVoiceMicPopup(
                mediaCatalog = mediaCatalog,
                channels = channels,
                isInPlayer = activePage == TvPrimaryPage.PLAYER,
                onPredictionResolved = { pred -> executeVoicePrediction(pred) },
                onDismiss = { showVoicePopup = false }
            )
        }

        // Sleek Google TV Bottom Live-Caption Bar when "Hey Neli" wakes hands-free
        NeliInAppVoiceCaptionBar(
            visible = handsFreeCaptionVisible && !showVoicePopup,
            captionText = handsFreeCaptionText,
            matchedTitle = handsFreeMatchedTitle,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Stream-resolving overlay when launching an instant TMDB discovery result
        val loadingTitle = resolvingTitle
        if (loadingTitle != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB806070B))
                    .testTag("tv_resolving_stream_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xF0141826))
                        .border(1.dp, NeliGenreCyan.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = NeliGenreCyan,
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
                            color = NeliGenreCyan,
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
                    .padding(bottom = 36.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE181C2E))
                    .border(1.dp, NeliMagenta.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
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
