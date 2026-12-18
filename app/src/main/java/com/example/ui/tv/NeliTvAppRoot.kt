package com.example.ui.tv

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MediaContentRepository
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
 * Strict 3-page Android TV Architecture:
 * 1. HOME (TV Browse with 16:9 Hero + 16:9 Landscape Rows, 0 ads)
 * 2. SEARCH (Instant TMDB-First Search powered by NeliSearchCoordinator, 0 ads)
 * 3. PLAYER (Dedicated Media3 ExoPlayer with RESIZE_MODE_FIT + auto-failover + D-Pad transport, 0 ads)
 */
enum class TvPrimaryPage {
    HOME,
    SEARCH,
    PLAYER
}

data class TvPlayableTarget(
    val id: String,
    val title: String,
    val streamUrl: String,
    val fallbackUrls: List<String> = emptyList(),
    val subtitle: String = "",
    val isLive: Boolean = false,
    val shouldAutoSkipSwahiliIntro: Boolean = false
)

@Composable
fun NeliTvAppRoot(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var activePage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var previousPage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var activeTarget by remember { mutableStateOf<TvPlayableTarget?>(null) }
    var resolvingTitle by remember { mutableStateOf<String?>(null) }
    var tvNoticeBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tvNoticeBanner) {
        if (tvNoticeBanner != null) {
            delay(3_200L)
            tvNoticeBanner = null
        }
    }

    fun buildTargetFromMedia(media: MediaContent, catalogSnapshot: List<MediaContent>): TvPlayableTarget? {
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

        // Swahili DJ 05:30 intro skip applies STRICTLY when the chosen server is Swahili (NEVER on English/other servers)
        val isActiveServerSwahili = when {
            chosenSource != null -> when {
                chosenSource.isSwahiliAudioSource() -> true
                chosenSource.isExplicitNonSwahiliAudioSource() -> false
                else -> media.isSwahiliNarratedMovie &&
                    (media.streamUrl.isBlank() || chosenSource.streamUrl.equals(media.streamUrl, ignoreCase = true))
            }
            else -> media.isSwahiliNarratedMovie
        }
        val shouldSkipSwahiliIntro = media.isMovie && !media.isSeries && !media.isAdult && isActiveServerSwahili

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
            // Instant TMDB search hit whose Hongniu stream is still resolving: resolve lazily on click!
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

    BackHandler(enabled = activePage != TvPrimaryPage.HOME) {
        when (activePage) {
            TvPrimaryPage.PLAYER -> {
                activeTarget = null
                activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
            }
            TvPrimaryPage.SEARCH -> {
                activePage = TvPrimaryPage.HOME
            }
            TvPrimaryPage.HOME -> Unit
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
                    onOpenSearch = { activePage = TvPrimaryPage.SEARCH },
                    onSelectMedia = openMediaInTvPlayer,
                    onSelectChannel = openChannelInTvPlayer
                )
            }
            TvPrimaryPage.SEARCH -> {
                NeliTvSearchPage(
                    channels = channels,
                    mediaCatalog = mediaCatalog,
                    onBack = { activePage = TvPrimaryPage.HOME },
                    onSelectMedia = openMediaInTvPlayer,
                    onSelectChannel = openChannelInTvPlayer
                )
            }
            TvPrimaryPage.PLAYER -> {
                val target = activeTarget
                if (target != null) {
                    NeliTvPlayerPage(
                        target = target,
                        onBack = {
                            activeTarget = null
                            activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                        }
                    )
                } else {
                    activePage = TvPrimaryPage.HOME
                }
            }
        }

        // Sleek TV stream-resolving overlay when launching an instant TMDB discovery result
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
