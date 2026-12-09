package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ads.AdMobBannerAd
import com.example.ads.NeliAdManager
import com.example.data.MediaContentRepository
import com.example.data.TitleTranslationService
import com.example.data.TmdbRepository
import com.example.model.AudioTrackOption
import com.example.model.CastMember
import com.example.model.DownloadQualityOption
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.model.PlaybackSourceOption
import com.example.model.TmdbMatchStatus
import com.example.ui.theme.NeliBackground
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
import com.example.ui.theme.rememberNeliScreenProfile
import com.example.ui.tv.LocalTvConfiguration
import com.example.ui.tv.NeliTvDetector
import com.example.ui.tv.tvGeminiFocusable

@Composable
fun MediaDetailScreen(
    media: MediaContent,
    episodes: List<EpisodeItem>,
    recommendedMedia: List<MediaContent> = emptyList(),
    isInWatchlist: Boolean,
    isDownloaded: Boolean,
    downloadedIds: Set<String> = emptySet(),
    downloadProgress: Map<String, Int> = emptyMap(),
    downloadBannerMessage: String? = null,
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

    var showQualityDialogForMedia by remember { mutableStateOf(false) }
    var pendingEpisodeForQualityDialog by remember { mutableStateOf<EpisodeItem?>(null) }
    var selectedQualityOption by remember { mutableStateOf(DownloadQualityOption.HIGH_720P) }
    var showSourceSelectorPanel by remember(media.id) { mutableStateOf(false) }
    var showAudioSelectorPanel by remember(media.id) { mutableStateOf(false) }
    var isSynopsisExpanded by remember(media.id) { mutableStateOf(false) }

    var tmdbEnrichedMedia by remember(media) { mutableStateOf(media) }
    var tmdbEnrichedEpisodes by remember(media.id, episodes) { mutableStateOf(episodes) }

    LaunchedEffect(media.id) {
        // 1. Hydrate full provider details (episodes & playback servers)
        val (hydratedMedia, hydratedEpisodes) = MediaContentRepository.hydrateHongniuDetailIfNeeded(media)
        if (hydratedMedia != media) {
            tmdbEnrichedMedia = hydratedMedia
        }
        if (hydratedEpisodes.isNotEmpty() && hydratedEpisodes != episodes) {
            tmdbEnrichedEpisodes = hydratedEpisodes
        }

        // 2. Auto-match & approve TMDB English metadata + auto-translate any Chinese title/synopsis to English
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

    var selectedSeasonNumber by remember(media.id, availableSeasons) {
        mutableIntStateOf(availableSeasons.firstOrNull() ?: 1)
    }

    val filteredEpisodes = remember(episodes, selectedSeasonNumber, availableSeasons) {
        val bySeason = episodes.filter { it.seasonNumber == selectedSeasonNumber }
            .sortedBy { it.episodeNumber }
        bySeason.ifEmpty { episodes.sortedBy { it.episodeNumber } }
    }

    var activeEpisodeIndex by remember(media.id, selectedSeasonNumber, filteredEpisodes) {
        mutableIntStateOf(0)
    }

    val currentVodEpisode = filteredEpisodes.getOrNull(
        activeEpisodeIndex.coerceIn(0, (filteredEpisodes.size - 1).coerceAtLeast(0))
    )

    val activePlaybackSources = remember(media.id, media.playbackSources, currentVodEpisode?.id, currentVodEpisode?.playbackSources) {
        val epSources = if (media.isSeries) currentVodEpisode?.playbackSources.orEmpty() else emptyList()
        epSources.ifEmpty { media.playbackSources }.filter { it.isAuthorized }
    }
    var selectedPlaybackSource by remember(media.id, currentVodEpisode?.id, activePlaybackSources) {
        mutableStateOf<PlaybackSourceOption?>(
            activePlaybackSources.firstOrNull { it.isDirectPlayable } ?: activePlaybackSources.firstOrNull()
        )
    }

    val hasPlayableStream = remember(media.streamUrl, currentVodEpisode?.streamUrl, activePlaybackSources, selectedAudioTrack) {
        (selectedAudioTrack?.streamUrl?.isNotBlank() == true) ||
            activePlaybackSources.any { it.streamUrl.isNotBlank() } ||
            (media.isSeries && currentVodEpisode?.streamUrl?.isNotBlank() == true) ||
            media.streamUrl.isNotBlank()
    }
    var playbackErrorNotice by remember(media.id) { mutableStateOf<String?>(null) }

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

    val safeRecommended = remember(recommendedMedia) {
        recommendedMedia.filter { !it.isSportsCategory }
    }

    val detailContext = LocalContext.current
    val screenProfile = rememberNeliScreenProfile()
    val isNarrow = screenProfile.isSmallPhone || screenProfile.widthDp < 380
    val isTvDevice = LocalTvConfiguration.current.isTvDevice || NeliTvDetector.isTelevision(detailContext)
    val tvPrimaryPlayFocusRequester = remember { FocusRequester() }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val floatingHeaderTopPadding = if (isTvDevice) 16.dp else maxOf(cutoutTop, statusTop, 16.dp) + 8.dp
    val sidePadding = if (isNarrow) 16.dp else 20.dp

    val triggerPrimaryPlay: () -> Unit = {
        if (!hasPlayableStream) {
            playbackErrorNotice = "No playback server is currently available for this title."
        } else {
            playbackErrorNotice = null
            if (media.isSeries && currentVodEpisode != null) {
                onPlayChannel(currentVodEpisode.toPlayableChannel(media.title, selectedPlaybackSource))
            } else {
                onPlayChannel(media.toPlayableChannel(selectedAudioTrack, selectedPlaybackSource))
            }
        }
    }

    LaunchedEffect(isTvDevice, media.id) {
        if (isTvDevice) {
            kotlinx.coroutines.delay(140L)
            runCatching { tvPrimaryPlayFocusRequester.requestFocus() }
        }
    }

    val backdropImageUrl = remember(media.id, media.backdropUrl, media.posterUrl, media.streamUrl) {
        MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.backdropUrl.ifBlank { media.posterUrl },
            media.posterUrl,
            media.streamUrl
        )
    }
    val posterImageUrl = remember(media.id, media.posterUrl, media.backdropUrl, media.streamUrl) {
        MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.posterUrl.ifBlank { media.backdropUrl },
            media.backdropUrl,
            media.streamUrl
        )
    }

    val clickableGenres = remember(media.primaryGenre, media.subGenres, media.genre) {
        val list = linkedSetOf<String>()
        if (media.primaryGenre.isNotBlank() && !media.primaryGenre.equals("Popular", true)) {
            list.add(media.primaryGenre.trim())
        }
        media.subGenres.forEach { g ->
            val clean = g.trim()
            if (clean.isNotBlank() &&
                !clean.equals("Popular", true) &&
                !clean.equals("Movies", true) &&
                !clean.equals("Series", true) &&
                !clean.contains("sport", true) &&
                list.none { it.equals(clean, true) }
            ) {
                list.add(clean)
            }
        }
        if (list.isEmpty() && media.genre.isNotBlank()) {
            media.genre.split(",", "•", "/").map { it.trim() }.filter { it.isNotBlank() }.forEach { list.add(it) }
        }
        list.take(3).toList()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("media_detail_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 64.dp)
        ) {
            // 1. Cinematic Widescreen Backdrop + Floating 2:3 Poster & Editorial Header Lockup
            item(key = "detail_cinema_hero") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isWide = maxWidth >= 600.dp
                    val backdropHeight = if (isWide) 340.dp else 285.dp
                    val backdropRequest = remember(media.id, backdropImageUrl) {
                        ImageRequest.Builder(detailContext)
                            .data(backdropImageUrl)
                            .crossfade(true)
                            .build()
                    }
                    val posterRequest = remember(media.id, posterImageUrl) {
                        ImageRequest.Builder(detailContext)
                            .data(posterImageUrl)
                            .crossfade(true)
                            .build()
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Top Cinematic Backdrop Layer
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(backdropHeight)
                                .background(Color(0xFF0A0A0C))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Movie,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.08f),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(64.dp)
                            )
                            AsyncImage(
                                model = backdropRequest,
                                contentDescription = media.title,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Multi-stop cinema vignette merging seamlessly into OLED black
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color.Black.copy(alpha = 0.58f),
                                                0.28f to Color.Transparent,
                                                0.55f to Color.Black.copy(alpha = 0.35f),
                                                0.82f to Color.Black.copy(alpha = 0.88f),
                                                1.0f to Color.Black
                                            )
                                        )
                                    )
                            )
                        }

                        // Minimal Frosted Floating Top Bar (Back + Watchlist)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = floatingHeaderTopPadding)
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .testTag("detail_back_button")
                                    .tvGeminiFocusable(shape = CircleShape, focusScale = 1.12f, onClick = onBack)
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.48f))
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { onToggleWatchlist(media) },
                                modifier = Modifier
                                    .testTag("detail_watchlist_button")
                                    .tvGeminiFocusable(
                                        shape = CircleShape,
                                        focusScale = 1.12f,
                                        onClick = { onToggleWatchlist(media) }
                                    )
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isInWatchlist) NeliMagenta.copy(alpha = 0.25f)
                                        else Color.Black.copy(alpha = 0.48f)
                                    )
                            ) {
                                Icon(
                                    imageVector = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                                    tint = if (isInWatchlist) NeliMagenta else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Overlapping Floating 2:3 Poster + Editorial Title Lockup
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = backdropHeight - 108.dp)
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            // 2:3 Cinema Poster Card with Subtle Elevation
                            Box(
                                modifier = Modifier
                                    .width(if (isWide) 136.dp else if (isNarrow) 104.dp else 116.dp)
                                    .aspectRatio(2f / 3f)
                                    .shadow(
                                        elevation = 20.dp,
                                        shape = RoundedCornerShape(14.dp),
                                        ambientColor = Color.Black,
                                        spotColor = Color.Black
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF141418))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            ) {
                                AsyncImage(
                                    model = posterRequest,
                                    contentDescription = media.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                // Crisp subtle quality corner tag
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (media.contentTypeTag == "mature_romance") "18+" else "HD",
                                        color = if (media.contentTypeTag == "mature_romance") NeliWarmOrange else NeliGold,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }

                            // Right-Hand Editorial Title & Metadata Stack
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                // Type + TMDB Verification Eyebrow
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = when {
                                            media.isVerticalShortDrama -> "SHORT DRAMA"
                                            media.isSeries -> "SERIES"
                                            else -> "MOVIE"
                                        },
                                        color = NeliMagenta,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 1.1.sp
                                    )
                                    if (media.tmdbMatchStatus == TmdbMatchStatus.MATCHED && media.tmdbId > 0L) {
                                        Icon(
                                            imageVector = Icons.Default.Verified,
                                            contentDescription = "TMDB Verified",
                                            tint = NeliNeonCyan,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    if (media.narrated && media.narrationLanguage.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFF10B981).copy(alpha = 0.2f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = media.narrationLanguage,
                                                color = Color(0xFF34D399),
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                // Crisp English Cinema Display Title
                                Text(
                                    text = media.title,
                                    color = Color.White,
                                    fontSize = if (isWide) 28.sp else if (isNarrow) 21.sp else 24.sp,
                                    lineHeight = if (isWide) 33.sp else if (isNarrow) 26.sp else 29.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-0.5).sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )

                                // Rating Star + Year + Runtime / Seasons Line
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (media.rating.isNotBlank()) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = NeliGold,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = media.rating,
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = "•",
                                            color = Color.White.copy(alpha = 0.35f),
                                            fontSize = 12.sp
                                        )
                                    }

                                    val metaSummary = listOfNotNull(
                                        media.releaseYear.takeIf { it.isNotBlank() },
                                        if (media.isSeries) {
                                            val sCount = media.seasons.size.coerceAtLeast(media.numberOfSeasons).coerceAtLeast(1)
                                            if (sCount == 1) "${filteredEpisodes.size.coerceAtLeast(1)} Eps" else "$sCount Seasons"
                                        } else {
                                            media.duration.takeIf { it.isNotBlank() && !TitleTranslationService.containsCjk(it) }
                                        }
                                    ).joinToString("  •  ")

                                    if (metaSummary.isNotBlank()) {
                                        Text(
                                            text = metaSummary,
                                            color = Color.White.copy(alpha = 0.76f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // Subtle Tappable Genre Breadcrumbs (No Heavy Boxy Borders)
                                if (clickableGenres.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        clickableGenres.forEachIndexed { idx, genreName ->
                                            Text(
                                                text = genreName,
                                                color = Color.White.copy(alpha = 0.88f),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.White.copy(alpha = 0.09f))
                                                    .clickable { onOpenGenre(genreName) }
                                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Clean Primary Play CTA + Minimalist Utility Action Row
            item(key = "detail_action_command_bar") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePadding)
                        .padding(top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (!playbackErrorNotice.isNullOrBlank()) {
                        Text(
                            text = playbackErrorNotice.orEmpty(),
                            color = Color(0xFFFCA5A5),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x28EF4444))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    // Signature Full-Width Cinema Play Button (NeliPlay Logo Gradient)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .focusRequester(tvPrimaryPlayFocusRequester)
                            .tvGeminiFocusable(
                                shape = RoundedCornerShape(14.dp),
                                focusScale = 1.03f,
                                borderWidth = 2.dp,
                                onClick = triggerPrimaryPlay
                            )
                            .height(52.dp)
                            .shadow(
                                elevation = 16.dp,
                                shape = RoundedCornerShape(14.dp),
                                ambientColor = NeliMagenta.copy(alpha = 0.55f),
                                spotColor = NeliMagenta.copy(alpha = 0.55f)
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .background(NeliLogoButtonBrush)
                            .clickable(onClick = triggerPrimaryPlay)
                            .testTag("detail_play_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = when {
                                    isMediaAlreadyDownloaded -> "Watch Offline"
                                    media.isSeries && currentVodEpisode != null -> "Play S${currentVodEpisode.seasonNumber} E${currentVodEpisode.episodeNumber}"
                                    media.isSeries -> "Play Series"
                                    else -> "Play Now"
                                },
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                letterSpacing = 0.2.sp,
                                maxLines = 1
                            )
                        }
                    }

                    // Minimalist Cinema Utility Strip (My List • Download • Server • Audio — NO Like/Dislike/Share)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CinemaActionTile(
                            icon = if (isInWatchlist) Icons.Default.Check else Icons.Default.BookmarkBorder,
                            label = if (isInWatchlist) "Saved" else "Watchlist",
                            isActive = isInWatchlist,
                            activeColor = NeliMagenta,
                            onClick = { onToggleWatchlist(media) },
                            testTag = "detail_action_watchlist"
                        )

                        if (media.isDownloadPermitted && !isTvDevice) {
                            val isActivelyDownloading = !isMediaAlreadyDownloaded && mediaDownloadingPct != null && mediaDownloadingPct < 100
                            CinemaActionTile(
                                icon = when {
                                    isMediaAlreadyDownloaded -> Icons.Default.CheckCircle
                                    isActivelyDownloading -> Icons.Default.Downloading
                                    else -> Icons.Default.Download
                                },
                                label = when {
                                    isActivelyDownloading -> "$mediaDownloadingPct%"
                                    isMediaAlreadyDownloaded -> "Offline"
                                    else -> "Download"
                                },
                                isActive = isMediaAlreadyDownloaded || isActivelyDownloading,
                                activeColor = if (isMediaAlreadyDownloaded) Color(0xFF10B981) else NeliNeonCyan,
                                enabled = !isActivelyDownloading,
                                onClick = {
                                    if (isMediaAlreadyDownloaded) {
                                        triggerPrimaryPlay()
                                    } else if (media.isSeries && currentVodEpisode != null) {
                                        pendingEpisodeForQualityDialog = currentVodEpisode
                                    } else {
                                        showQualityDialogForMedia = true
                                    }
                                },
                                testTag = "detail_download_button"
                            )
                        }

                        if (activePlaybackSources.size > 1) {
                            CinemaActionTile(
                                icon = Icons.Default.Tune,
                                label = selectedPlaybackSource?.label?.substringBefore(" (") ?: "Server",
                                isActive = showSourceSelectorPanel,
                                activeColor = NeliNeonCyan,
                                onClick = {
                                    showSourceSelectorPanel = !showSourceSelectorPanel
                                    if (showSourceSelectorPanel) showAudioSelectorPanel = false
                                },
                                testTag = "detail_toggle_servers"
                            )
                        }

                        if (media.audioTracks.size > 1) {
                            CinemaActionTile(
                                icon = Icons.Default.GraphicEq,
                                label = selectedAudioTrack?.label ?: "Audio",
                                isActive = showAudioSelectorPanel,
                                activeColor = NeliGold,
                                onClick = {
                                    showAudioSelectorPanel = !showAudioSelectorPanel
                                    if (showAudioSelectorPanel) showSourceSelectorPanel = false
                                },
                                testTag = "detail_toggle_audio"
                            )
                        }
                    }

                    // Collapsible Server Picker (clean, only appears when tapped)
                    AnimatedVisibility(
                        visible = showSourceSelectorPanel && activePlaybackSources.size > 1,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF121216))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Select Streaming Server",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(activePlaybackSources, key = { "${it.sourceName}_${it.streamUrl}" }) { src ->
                                    val isChosen = selectedPlaybackSource?.streamUrl == src.streamUrl &&
                                        selectedPlaybackSource?.sourceName == src.sourceName
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isChosen) NeliLogoButtonBrush
                                                else SolidColor(Color.White.copy(alpha = 0.07f))
                                            )
                                            .clickable {
                                                selectedPlaybackSource = src
                                                showSourceSelectorPanel = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                            .testTag("detail_source_${src.sourceName.lowercase()}")
                                    ) {
                                        Text(
                                            text = src.label,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Collapsible Audio Track Picker (clean, only appears when tapped)
                    AnimatedVisibility(
                        visible = showAudioSelectorPanel && media.audioTracks.size > 1,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF121216))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Select Audio Track",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(media.audioTracks, key = { "${it.lang}_${it.label}" }) { track ->
                                    val isChosen = selectedAudioTrack?.lang == track.lang &&
                                        selectedAudioTrack?.label == track.label
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isChosen) NeliLogoButtonBrush
                                                else SolidColor(Color.White.copy(alpha = 0.07f))
                                            )
                                            .clickable {
                                                selectedAudioTrack = track
                                                showAudioSelectorPanel = false
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                            .testTag("detail_audio_track_${track.lang.lowercase()}")
                                    ) {
                                        Text(
                                            text = track.label,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Clean Collapsible Storyline / Overview
            item(key = "detail_synopsis_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sidePadding)
                        .padding(top = 18.dp)
                        .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                ) {
                    val cleanSynopsis = remember(media.synopsis, media.title, media.releaseYear, media.primaryGenre) {
                        val s = media.synopsis.trim()
                        if (s.isNotBlank()) s
                        else "Watch ${media.title} (${media.releaseYear.ifBlank { "Latest" }}) in ${media.primaryGenre.ifBlank { "HD" }}."
                    }

                    Text(
                        text = cleanSynopsis,
                        color = Color(0xFFD4D4D8),
                        fontSize = 13.5.sp,
                        lineHeight = 20.5.sp,
                        maxLines = if (isSynopsisExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { isSynopsisExpanded = !isSynopsisExpanded }
                    )

                    if (cleanSynopsis.length > 130) {
                        Text(
                            text = if (isSynopsisExpanded) "Show less" else "Read more",
                            color = NeliNeonCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clickable { isSynopsisExpanded = !isSynopsisExpanded }
                        )
                    }

                    val creditsLine = remember(media.director, media.productionCountries, media.production) {
                        val parts = mutableListOf<String>()
                        if (media.director.isNotBlank() &&
                            !media.director.equals("Neli Studios", true) &&
                            !media.director.equals("International Cinema", true) &&
                            !TitleTranslationService.containsCjk(media.director)
                        ) {
                            parts.add("Director: ${media.director}")
                        }
                        val region = media.productionCountries.firstOrNull()
                            ?: media.production.takeIf { it.isNotBlank() && !it.equals("International", true) }
                        if (!region.isNullOrBlank() && !TitleTranslationService.containsCjk(region)) {
                            parts.add(region)
                        }
                        parts.joinToString("  •  ")
                    }

                    if (creditsLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = creditsLine,
                            color = Color.White.copy(alpha = 0.52f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 4. MovieBox-Style Seasons & Episodes Section (for Series, Anime, Dramas)
            if (media.isSeries && (filteredEpisodes.isNotEmpty() || media.seasons.isNotEmpty())) {
                item(key = "detail_seasons_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                    ) {
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.08f),
                            modifier = Modifier.padding(horizontal = sidePadding)
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Episodes",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            val downloadableEpisodes = filteredEpisodes.filter { it.isDownloadPermitted }
                            if (downloadableEpisodes.size > 1 && !isTvDevice) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .clickable {
                                            val act = detailContext as? android.app.Activity
                                            val batchAction = {
                                                downloadableEpisodes.forEach { ep ->
                                                    onDownloadEpisode(ep)
                                                }
                                            }
                                            if (act != null) {
                                                NeliAdManager.showDownloadRewardedAd(act) {
                                                    batchAction()
                                                }
                                            } else {
                                                batchAction()
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("download_all_season_episodes_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Download All Season Episodes",
                                        tint = NeliNeonCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Download Season (${filteredEpisodes.size})",
                                        color = NeliNeonCyan,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Season Selector Tabs
                        if (media.seasons.size > 1 || availableSeasons.size > 1) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = sidePadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(availableSeasons, key = { "season_tab_$it" }) { sNum ->
                                    val isSelected = sNum == selectedSeasonNumber
                                    val seasonLabel = media.seasons.firstOrNull { it.seasonNumber == sNum }?.name
                                        ?.takeIf { it.isNotBlank() && !TitleTranslationService.containsCjk(it) }
                                        ?: "Season $sNum"
                                    Box(
                                        modifier = Modifier
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(10.dp),
                                                focusScale = 1.06f,
                                                onClick = { selectedSeasonNumber = sNum }
                                            )
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isSelected) NeliLogoButtonBrush
                                                else SolidColor(Color(0xFF141418))
                                            )
                                            .clickable { selectedSeasonNumber = sNum }
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = seasonLabel,
                                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Quick Episode Number Selector Pills (MovieBox-style fast jump)
                        if (filteredEpisodes.size > 3) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = sidePadding),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(filteredEpisodes, key = { _, ep -> "ep_num_${ep.id}" }) { idx, ep ->
                                    val isSelectedEp = idx == activeEpisodeIndex
                                    Box(
                                        modifier = Modifier
                                            .size(width = 44.dp, height = 38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isSelectedEp) NeliMagenta.copy(alpha = 0.22f)
                                                else Color(0xFF141418)
                                            )
                                            .border(
                                                width = if (isSelectedEp) 1.2.dp else 0.dp,
                                                color = if (isSelectedEp) NeliMagenta else Color.Transparent,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .clickable {
                                                activeEpisodeIndex = idx
                                                val preferredSource = selectedPlaybackSource?.let { sel ->
                                                    ep.playbackSources.firstOrNull {
                                                        it.sourceName.equals(sel.sourceName, ignoreCase = true) && it.isAuthorized
                                                    }
                                                }
                                                onPlayChannel(ep.toPlayableChannel(media.title, preferredSource))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = ep.episodeNumber.toString().padStart(2, '0'),
                                            color = if (isSelectedEp) Color.White else Color.White.copy(alpha = 0.78f),
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isSelectedEp) FontWeight.Black else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                // Clean Borderless Episode Rows
                itemsIndexed(filteredEpisodes, key = { _, ep -> ep.id }) { idx, ep ->
                    val isEpDownloaded = downloadedIds.contains(ep.id)
                    val epProgress = downloadProgress[ep.id]
                    val isSelectedEp = idx == activeEpisodeIndex
                    val playEpisodeAction = {
                        activeEpisodeIndex = idx
                        val preferredSource = selectedPlaybackSource?.let { sel ->
                            ep.playbackSources.firstOrNull { it.sourceName.equals(sel.sourceName, ignoreCase = true) && it.isAuthorized }
                        }
                        onPlayChannel(ep.toPlayableChannel(media.title, preferredSource))
                    }

                    val epThumbUrl = remember(ep.id, ep.stillPath, media.backdropUrl, ep.streamUrl) {
                        MediaContentRepository.resolveGuaranteedMediaImageUrl(
                            ep.stillPath,
                            media.backdropUrl,
                            ep.streamUrl
                        )
                    }
                    val epThumbRequest = remember(ep.id, epThumbUrl) {
                        ImageRequest.Builder(detailContext)
                            .data(epThumbUrl)
                            .size(320, 180)
                            .crossfade(false)
                            .build()
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = sidePadding, vertical = 5.dp)
                            .tvGeminiFocusable(
                                shape = RoundedCornerShape(14.dp),
                                focusScale = 1.02f,
                                borderWidth = 2.dp,
                                onClick = playEpisodeAction
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelectedEp) Color(0xFF17131D) else Color(0xFF0E0E12))
                            .clickable(onClick = playEpisodeAction)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(if (isNarrow) 108.dp else 124.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1C1C22)),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = epThumbRequest,
                                contentDescription = ep.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.25f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.62f))
                                    .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play Episode",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (ep.durationLabel.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(5.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.74f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = ep.durationLabel,
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            val cleanEpTitle = if (TitleTranslationService.containsCjk(ep.name)) {
                                "Episode ${ep.episodeNumber}"
                            } else {
                                ep.name.ifBlank { "Episode ${ep.episodeNumber}" }
                            }
                            Text(
                                text = "${ep.episodeNumber}. $cleanEpTitle",
                                color = if (isSelectedEp) NeliGold else Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            val cleanEpOverview = ep.overview.takeIf { it.isNotBlank() && !TitleTranslationService.containsCjk(it) }
                            if (!cleanEpOverview.isNullOrBlank()) {
                                Text(
                                    text = cleanEpOverview,
                                    color = Color.White.copy(alpha = 0.56f),
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = "Season ${ep.seasonNumber} • Episode ${ep.episodeNumber}",
                                    color = Color.White.copy(alpha = 0.50f),
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        if (ep.isDownloadPermitted && !isTvDevice) {
                            val isEpActivelyDownloading = !isEpDownloaded && epProgress != null && epProgress < 100
                            IconButton(
                                onClick = {
                                    if (isEpDownloaded) {
                                        activeEpisodeIndex = idx
                                        onPlayChannel(ep.toPlayableChannel(media.title))
                                    } else if (!isEpActivelyDownloading) {
                                        pendingEpisodeForQualityDialog = ep
                                    }
                                },
                                enabled = !isEpActivelyDownloading,
                                modifier = Modifier
                                    .size(44.dp)
                                    .testTag("download_episode_${ep.id}")
                            ) {
                                Icon(
                                    imageVector = when {
                                        isEpDownloaded -> Icons.Default.CheckCircle
                                        isEpActivelyDownloading -> Icons.Default.Downloading
                                        else -> Icons.Default.Download
                                    },
                                    contentDescription = if (isEpDownloaded) "Play Downloaded Episode" else "Download Episode",
                                    tint = when {
                                        isEpDownloaded -> Color(0xFF10B981)
                                        isEpActivelyDownloading -> NeliNeonCyan
                                        else -> Color.White.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 5. Sleek Circular Cast & Crew Strip (prioritizes real TMDB cast with real actor photos)
            val realTmdbCast = media.cast.filter {
                it.name.isNotBlank() && (it.avatarUrl.isNotBlank() || it.id.startsWith("tmdb_cast_"))
            }
            val cleanNamedCast = media.cast.filter { it.name.isNotBlank() && !TitleTranslationService.containsCjk(it.name) }
            val displayableCast = (realTmdbCast + cleanNamedCast)
                .distinctBy { it.name.lowercase() }
                .ifEmpty { media.cast.take(10) }
                .take(16)
            if (displayableCast.isNotEmpty()) {
                item(key = "detail_cast_section_item") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .testTag("detail_cast_section")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Top Cast",
                                color = Color.White,
                                fontSize = 17.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (media.director.isNotBlank() && !TitleTranslationService.containsCjk(media.director)) {
                                Text(
                                    text = "Dir. ${media.director}",
                                    color = Color.White.copy(alpha = 0.56f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(displayableCast, key = { it.id }) { member ->
                                CinemaCastAvatarItem(member = member)
                            }
                        }
                    }
                }
            }

            // 6. Curated "More Like This" Poster Rail
            if (safeRecommended.isNotEmpty()) {
                item(key = "detail_recommended_section_item") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 26.dp)
                            .testTag("detail_recommended_section")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "More Like This",
                                color = Color.White,
                                fontSize = 17.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenGenre(media.primaryGenre.ifBlank { "Movies" }) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "See all",
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.68f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = sidePadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(safeRecommended, key = { "rec_${it.id}" }) { recItem ->
                                MediaPosterCard(
                                    media = recItem,
                                    onClick = { onSelectRecommendedMedia(recItem) }
                                )
                            }
                        }
                    }
                }
            }

            // 7. Unobtrusive Bottom Ad Banner (mobile only, below content so hero stays pure cinema)
            if (!isTvDevice) {
                item(key = "detail_bottom_ad") {
                    AdMobBannerAd(
                        adTag = "detail_page_banner",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 22.dp)
                    )
                }
            }
        }
    }

    if (showQualityDialogForMedia) {
        DownloadQualityDialog(
            title = media.title,
            isEpisode = false,
            selectedQuality = selectedQualityOption,
            onSelectQuality = { selectedQualityOption = it },
            onConfirmDownload = { quality ->
                showQualityDialogForMedia = false
                val startDownload = {
                    onDownloadMediaWithQuality(media, quality)
                }
                val act = detailContext as? android.app.Activity
                if (act != null) {
                    NeliAdManager.showDownloadRewardedAd(act) {
                        startDownload()
                    }
                } else {
                    startDownload()
                }
            },
            onDismiss = { showQualityDialogForMedia = false }
        )
    }

    val epToDownload = pendingEpisodeForQualityDialog
    if (epToDownload != null) {
        DownloadQualityDialog(
            title = "${media.title} • S${epToDownload.seasonNumber}E${epToDownload.episodeNumber}",
            isEpisode = true,
            selectedQuality = selectedQualityOption,
            onSelectQuality = { selectedQualityOption = it },
            onConfirmDownload = { quality ->
                pendingEpisodeForQualityDialog = null
                val startDownload = {
                    onDownloadEpisodeWithQuality(epToDownload, quality)
                }
                val act = detailContext as? android.app.Activity
                if (act != null) {
                    NeliAdManager.showDownloadRewardedAd(act) {
                        startDownload()
                    }
                } else {
                    startDownload()
                }
            },
            onDismiss = { pendingEpisodeForQualityDialog = null }
        )
    }
}

@Composable
private fun CinemaActionTile(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    activeColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(12.dp), focusScale = 1.08f, onClick = onClick)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isActive) activeColor else Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            color = if (isActive) activeColor else Color.White.copy(alpha = 0.72f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CinemaCastAvatarItem(member: CastMember) {
    Column(
        modifier = Modifier.width(74.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(CircleShape)
                .background(Color(0xFF18181E))
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = member.name.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (member.avatarUrl.isNotBlank()) {
                val castContext = LocalContext.current
                val avatarReq = remember(member.id, member.avatarUrl) {
                    ImageRequest.Builder(castContext)
                        .data(member.avatarUrl)
                        .size(180, 180)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = avatarReq,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Text(
            text = member.name,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (member.role.isNotBlank() && !member.role.equals("Cast", true)) {
            Text(
                text = member.role,
                color = Color.White.copy(alpha = 0.50f),
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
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
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF101014))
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
                    Column {
                        Text(
                            text = "Download Quality",
                            color = NeliTextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = title,
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = NeliTextSecondary
                    )
                }
            }

            DownloadQualityOption.entries.forEach { option ->
                val isSelected = option == selectedQuality
                val sizeEstimate = if (isEpisode) option.estimatedEpisodeSize else option.estimatedMovieSize

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) Color(0xFF1B1522) else Color(0xFF17171D))
                        .border(
                            width = 1.dp,
                            color = if (isSelected) NeliMagenta else Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectQuality(option) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("quality_option_${option.qualityKey}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelectQuality(option) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = NeliMagenta,
                                unselectedColor = NeliTextSecondary
                            )
                        )
                        Column {
                            Text(
                                text = option.label,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = option.description,
                                color = NeliTextSecondary,
                                fontSize = 10.5.sp
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) NeliMagenta.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.07f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = sizeEstimate,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.78f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Cancel",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Button(
                    onClick = { onConfirmDownload(selectedQuality) },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("confirm_download_quality_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Download ${selectedQuality.resolutionBadge}",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
