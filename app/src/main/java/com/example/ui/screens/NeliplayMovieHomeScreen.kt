package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.data.ContinueWatchingEntry
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.NeliWatchProgressManager
import com.example.data.UserLocationManager
import com.example.model.MediaContent
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neliplay Movie & Series Homepage:
 * - Full-bleed cinematic Hero Slider styled after the official Neliplay Web hero banner.
 * - Tapping Watch Now or Details in the hero slider always opens the Movie Details page first.
 * - Per-session randomized catalog ordering so every user & app open discovers fresh titles.
 * - Clean, restrained editorial surfaces and fast hardware-friendly Coil poster decoding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeliplayMovieHomeTab(
    mediaCatalog: List<MediaContent>,
    watchlistIds: Set<String>,
    isRefreshing: Boolean,
    isTvDevice: Boolean,
    adminSmsMessage: String = "",
    onRefresh: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    onPlayMedia: (MediaContent) -> Unit,
    onToggleWatchlist: (MediaContent) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onOpenSearchDiscovery: () -> Unit,
    onOpenLiveTv: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenGenre: (String) -> Unit = { onOpenSearchDiscovery() },
    modifier: Modifier = Modifier
) {
    val continueWatchingAll by NeliWatchProgressManager.continueWatching.collectAsState()
    val rotationSeed by MediaContentRepository.catalogRotationSeed.collectAsState()
    val syncStatus by HongniuApiService.syncStatus.collectAsState()
    val pipelineMetrics by HongniuApiService.pipelineMetrics.collectAsState()
    val regionInfo by UserLocationManager.regionInfo.collectAsState()

    // Continue Watching auto-hides after 1 day (24h) on Home Page, while staying forever in Watch History
    val continueMovies = remember(continueWatchingAll) {
        NeliWatchProgressManager.filterRecentForHomeContinueWatching(continueWatchingAll)
    }

    // Remove ALL adult & sports categories, and restrict Swahili narrated content strictly to Tanzania (TZ) & Kenya (KE)
    val safeCatalog = remember(mediaCatalog, regionInfo.isSwahiliRegion) {
        mediaCatalog.filter {
            !it.isAdult &&
                !it.isSportsCategory &&
                it.published &&
                (regionInfo.isSwahiliRegion || !isSwahiliNarratedItem(it))
        }
    }

    val internationalApiCatalog = remember(safeCatalog) {
        safeCatalog.filter { !isSwahiliNarratedItem(it) }
    }

    val genreFilters = remember(safeCatalog, regionInfo.isSwahiliRegion) {
        val base = mutableListOf("All", "Movies", "Series", "Action", "Short Drama")
        if (safeCatalog.any { it.isAnime }) base.add("Anime")
        if (safeCatalog.any { it.isDocumentary }) base.add("Documentary")
        if (regionInfo.isSwahiliRegion && safeCatalog.any { isSwahiliNarratedItem(it) }) {
            base.add("Swahili")
        }
        val dynamicGenres = internationalApiCatalog
            .map { it.primaryGenre.trim() }
            .filter {
                it.isNotBlank() &&
                    !it.equals("All", true) &&
                    !it.contains("sport", ignoreCase = true)
            }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(8)
        dynamicGenres.forEach { g ->
            if (base.none { it.equals(g, ignoreCase = true) }) base.add(g)
        }
        base
    }

    var selectedGenre by rememberSaveable { mutableStateOf("All") }
    LaunchedEffect(regionInfo.isSwahiliRegion) {
        if (!regionInfo.isSwahiliRegion && selectedGenre.equals("Swahili", true)) {
            selectedGenre = "All"
        }
    }

    val filteredCatalog = remember(safeCatalog, selectedGenre) {
        when {
            selectedGenre.equals("All", true) -> safeCatalog
            selectedGenre.equals("Swahili", true) -> safeCatalog.filter { isSwahiliNarratedItem(it) }
            selectedGenre.equals("Movies", true) -> safeCatalog.filter { it.isMovie }
            selectedGenre.equals("Series", true) -> safeCatalog.filter { it.isSeries }
            selectedGenre.equals("Anime", true) -> safeCatalog.filter {
                it.isAnime || it.primaryGenre.equals("Anime", true) || it.genre.contains("Anime", true) || it.genre.contains("Animation", true)
            }
            selectedGenre.equals("Short Drama", true) -> safeCatalog.filter {
                it.isVerticalShortDrama || it.primaryGenre.contains("Short Drama", true) || it.genre.contains("Short Drama", true)
            }
            selectedGenre.equals("Documentary", true) -> safeCatalog.filter {
                it.isDocumentary || it.primaryGenre.equals("Documentary", true) || it.genre.contains("Documentary", true)
            }
            else -> safeCatalog.filter {
                it.primaryGenre.equals(selectedGenre, true) ||
                    it.genre.contains(selectedGenre, true) ||
                    it.subGenres.any { sg -> sg.equals(selectedGenre, true) }
            }
        }
    }

    // Hero Slider: refreshes per country (via TMDB productionCountries + region) & rotationSeed
    val heroItems = remember(safeCatalog, rotationSeed, regionInfo.countryCode) {
        pickInternationalActionHeroMovies(
            catalog = safeCatalog,
            rotationSeed = rotationSeed,
            limit = 8,
            userCountryCode = regionInfo.countryCode
        )
    }

    // Country-matched international movies prioritized first; Swahili shown ONLY in TZ & KE (max 25% share)
    val internationalMoviesPool = remember(filteredCatalog, rotationSeed, regionInfo.countryCode) {
        val apiMovies = filteredCatalog.filter { it.isMovie && !isSwahiliNarratedItem(it) }
        val rotated = MediaContentRepository.rotateMediaListForSeed(apiMovies, rotationSeed, "api_movies_primary")
        UserLocationManager.prioritizeByCountry(rotated, regionInfo.countryCode)
    }

    val topTrending = remember(filteredCatalog, internationalMoviesPool, selectedGenre, rotationSeed, regionInfo) {
        val basePool = if (selectedGenre.equals("Swahili", true)) {
            filteredCatalog.distinctBy { it.id }
        } else if (!regionInfo.isSwahiliRegion) {
            UserLocationManager.prioritizeByCountry(
                (internationalMoviesPool + filteredCatalog.filter { !it.isMovie && !isSwahiliNarratedItem(it) }).distinctBy { it.id },
                regionInfo.countryCode
            )
        } else {
            // In TZ & KE: Prioritize API movies in Trending Now, capping Swahili at <= 25%
            applyInternationalSwahiliCap(
                items = (internationalMoviesPool + filteredCatalog.filter { !it.isMovie || isSwahiliNarratedItem(it) }).distinctBy { it.id },
                maxSwahiliRatio = 0.25,
                rotationSeed = rotationSeed,
                salt = "top_trending"
            )
        }
        basePool.take(10)
    }

    // Recommended Movies: prioritizes movies matching the user's country first
    val newReleases = remember(filteredCatalog, internationalMoviesPool, selectedGenre, rotationSeed) {
        if (selectedGenre.equals("Swahili", true)) {
            MediaContentRepository.rotateMediaListForSeed(filteredCatalog, rotationSeed, "sw_movies").take(20)
        } else {
            val apiFirst = internationalMoviesPool.ifEmpty { filteredCatalog.filter { it.isMovie } }
            apiFirst.take(24)
        }
    }

    // Swahili Narrated shelf: shown ONLY in Tanzania (TZ) & Kenya (KE), capped cleanly at 25% share on Home "All"
    val swahiliItems = remember(safeCatalog, internationalApiCatalog.size, selectedGenre, rotationSeed, regionInfo.isSwahiliRegion) {
        if (!regionInfo.isSwahiliRegion) {
            emptyList()
        } else {
            val sw = safeCatalog.filter { isSwahiliNarratedItem(it) }
            val maxSwahiliShown = if (selectedGenre.equals("Swahili", true)) {
                sw.size
            } else {
                ((internationalApiCatalog.size.coerceAtLeast(16) * 0.25).toInt()).coerceIn(4, 10)
            }
            MediaContentRepository.rotateMediaListForSeed(sw, rotationSeed, "swahili_cinema_rail").take(maxSwahiliShown)
        }
    }

    val seriesItems = remember(filteredCatalog, rotationSeed) {
        val series = filteredCatalog.filter { it.isSeries && !it.isAnime && !it.isVerticalShortDrama }
        MediaContentRepository.rotateMediaListForSeed(series, rotationSeed, "series_rail").take(18)
    }

    val animeItems = remember(filteredCatalog, rotationSeed) {
        val anime = filteredCatalog.filter {
            it.isAnime || it.primaryGenre.equals("Anime", true) || it.primaryGenre.contains("Animation", true)
        }
        MediaContentRepository.rotateMediaListForSeed(anime, rotationSeed, "anime_rail").take(18)
    }

    val shortDramaItems = remember(filteredCatalog, rotationSeed) {
        MediaContentRepository.rotateMediaListForSeed(
            filteredCatalog.filter { it.isVerticalShortDrama },
            rotationSeed,
            "short_drama_rail"
        ).take(18)
    }

    val documentaryItems = remember(filteredCatalog, rotationSeed) {
        MediaContentRepository.rotateMediaListForSeed(
            filteredCatalog.filter { it.isDocumentary },
            rotationSeed,
            "doc_rail"
        ).take(18)
    }

    val genreSections = remember(filteredCatalog, selectedGenre, rotationSeed) {
        if (!selectedGenre.equals("All", true)) {
            emptyList()
        } else {
            val excludedDedicated = setOf("Anime", "Japanese Anime", "Chinese Anime", "Anime Movies", "Short Drama", "AI Drama", "Documentary", "Sports VOD", "Sports")
            filteredCatalog
                .filter { !isSwahiliNarratedItem(it) && !it.isSportsCategory }
                .groupBy { it.primaryGenre.ifBlank { "Cinema" } }
                .entries
                .filter { it.value.size >= 2 && excludedDedicated.none { ex -> ex.equals(it.key, true) } }
                .sortedByDescending { it.value.size }
                .take(5)
                .map { (genreKey, items) ->
                    genreKey to MediaContentRepository.rotateMediaListForSeed(items, rotationSeed, "genre_$genreKey").take(16)
                }
        }
    }

    // Endless Scroll Cinema Feed: country-matched movies first; 3 small vertical poster columns on mobile (5 on TV)
    val endlessFeedItems = remember(filteredCatalog, selectedGenre, rotationSeed, regionInfo) {
        if (selectedGenre.equals("Swahili", true)) {
            MediaContentRepository.rotateMediaListForSeed(filteredCatalog, rotationSeed, "endless_sw")
        } else {
            val moviesFirst = UserLocationManager.prioritizeByCountry(
                MediaContentRepository.rotateMediaListForSeed(
                    filteredCatalog.filter { it.isMovie && !isSwahiliNarratedItem(it) },
                    rotationSeed,
                    "endless_movies_intl"
                ),
                regionInfo.countryCode
            )
            val otherApi = UserLocationManager.prioritizeByCountry(
                MediaContentRepository.rotateMediaListForSeed(
                    filteredCatalog.filter { !it.isMovie && !isSwahiliNarratedItem(it) },
                    rotationSeed,
                    "endless_other_intl"
                ),
                regionInfo.countryCode
            )
            if (!regionInfo.isSwahiliRegion) {
                (moviesFirst + otherApi).distinctBy { it.id }
            } else {
                val sw = filteredCatalog.filter { isSwahiliNarratedItem(it) }
                applyInternationalSwahiliCap(
                    items = (moviesFirst + otherApi + sw).distinctBy { it.id },
                    maxSwahiliRatio = 0.25,
                    rotationSeed = rotationSeed,
                    salt = "endless_home_feed"
                )
            }
        }
    }

    val endlessColumns = if (isTvDevice) 5 else 3
    val endlessRows = remember(endlessFeedItems, endlessColumns) {
        endlessFeedItems.chunked(endlessColumns)
    }

    val homeListState = rememberLazyListState()
    var isLoadingMoreEndless by remember { mutableStateOf(false) }
    var endlessExhausted by remember { mutableStateOf(false) }

    val shouldLoadMoreEndless by remember(endlessRows.size, endlessExhausted, isLoadingMoreEndless, selectedGenre) {
        derivedStateOf {
            if (endlessExhausted || isLoadingMoreEndless || selectedGenre.equals("Swahili", true)) {
                false
            } else {
                val layoutInfo = homeListState.layoutInfo
                val totalItems = layoutInfo.totalItemsCount
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                totalItems > 6 && lastVisible >= totalItems - 5
            }
        }
    }

    LaunchedEffect(shouldLoadMoreEndless) {
        if (shouldLoadMoreEndless) {
            isLoadingMoreEndless = true
            try {
                val beforeCount = MediaContentRepository.mediaCatalog.value.size
                MediaContentRepository.syncMoreHongniuPages(pagesToFetch = 1)
                val metricsNow = HongniuApiService.pipelineMetrics.value
                val afterCount = MediaContentRepository.mediaCatalog.value.size
                if (metricsNow.apiPageCount > 0 && metricsNow.lastPageFetched >= metricsNow.apiPageCount && afterCount <= beforeCount) {
                    endlessExhausted = true
                }
            } finally {
                isLoadingMoreEndless = false
            }
        }
    }

    val pullRefreshState = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullRefreshState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
                color = NeliMagenta,
                containerColor = NeliSurface,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("neliplay_movie_home_tab")
    ) {
        LazyColumn(
            state = homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // 1. Full-Bleed Neliplay Cinematic Hero Slider (Watch Now -> Movie Details)
            item(key = "movie_hero_carousel", contentType = "hero") {
                MovieHeroCarouselSection(
                    heroItems = heroItems,
                    watchlistIds = watchlistIds,
                    isTvDevice = isTvDevice,
                    isInitialLoading = safeCatalog.isEmpty() && (syncStatus.isSyncing || isRefreshing),
                    onMediaSelected = onMediaSelected,
                    onToggleWatchlist = onToggleWatchlist,
                    onOpenSearchDiscovery = onOpenSearchDiscovery
                )
            }

            // Optional Admin Notice Banner
            if (adminSmsMessage.isNotBlank()) {
                item(key = "movie_home_admin_notice", contentType = "notice") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        AdminTopSmsNotificationBanner(smsMessage = adminSmsMessage)
                    }
                }
            }

            // 2. Clean Category Filter Strip
            if (safeCatalog.isNotEmpty()) {
                item(key = "movie_genre_chips", contentType = "chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("movie_home_genre_chips")
                    ) {
                        items(genreFilters, key = { "genre_$it" }) { chip ->
                            val isSelected = selectedGenre.equals(chip, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) NeliMagenta else NeliSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Color.Transparent else Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { selectedGenre = chip }
                                    .padding(horizontal = 15.dp, vertical = 9.dp)
                                    .testTag("home_genre_chip_${chip.lowercase()}")
                            ) {
                                Text(
                                    text = chip,
                                    color = if (isSelected) Color.White else NeliTextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // Skeleton shimmer rows during initial fast load (~300ms)
            if (safeCatalog.isEmpty() && (syncStatus.isSyncing || isRefreshing)) {
                item(key = "home_loading_skeleton_1", contentType = "skeleton") {
                    HomePosterSkeletonRow(title = "Featured Movies")
                }
                item(key = "home_loading_skeleton_2", contentType = "skeleton") {
                    HomePosterSkeletonRow(title = "Popular Series")
                }
            }

            // 3. Continue Watching Rail
            if (continueMovies.isNotEmpty() && selectedGenre.equals("All", true)) {
                item(key = "continue_watching_section", contentType = "rail") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MovieSectionHeader(
                            title = "Continue Watching",
                            actionLabel = "Library",
                            onActionClick = onOpenLibrary
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(continueMovies, key = { "cw_${it.id}" }) { entry ->
                                ContinueWatchingMovieCard(
                                    entry = entry,
                                    onClick = { onResumeContinueWatching(entry) }
                                )
                            }
                        }
                    }
                }
            }

            // 4. Top 10 Trending Numbered Rail
            if (topTrending.isNotEmpty()) {
                item(key = "top_10_trending_section", contentType = "rail") {
                    val topTitle = if (selectedGenre.equals("All", true)) "Trending Now" else "Top in $selectedGenre"
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MovieSectionHeader(
                            title = topTitle,
                            actionLabel = "See All",
                            onActionClick = {
                                onOpenGenre(if (selectedGenre.equals("All", true)) "Trending" else selectedGenre)
                            }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(topTrending, key = { _, m -> "top_${m.id}" }) { idx, media ->
                                TopRankedMovieCard(
                                    rank = idx + 1,
                                    media = media,
                                    onClick = { onMediaSelected(media) }
                                )
                            }
                        }
                    }
                }
            }

            // 4.5 Recommended Movies (Country-Matched Movies First!)
            if (newReleases.isNotEmpty()) {
                item(key = "new_releases_section", contentType = "rail") {
                    val recTitle = when {
                        !selectedGenre.equals("All", true) -> "$selectedGenre Movies"
                        regionInfo.countryCode.isNotBlank() && !regionInfo.isSwahiliRegion -> "Top in ${regionInfo.countryName}"
                        else -> "Recommended Movies"
                    }
                    MoviePosterCarouselSection(
                        title = recTitle,
                        items = newReleases,
                        actionLabel = "See All",
                        onActionClick = {
                            onOpenGenre(if (selectedGenre.equals("All", true)) "Movies" else selectedGenre)
                        },
                        onMediaSelected = onMediaSelected
                    )
                }
            }

            // 5. Swahili Narrated Cinema (Tanzania & Kenya ONLY — 25% International Mix)
            if (regionInfo.isSwahiliRegion && swahiliItems.isNotEmpty() && (selectedGenre.equals("All", true) || selectedGenre.equals("Swahili", true))) {
                item(key = "swahili_cinema_section", contentType = "rail") {
                    MoviePosterCarouselSection(
                        title = "Swahili Narrated",
                        items = swahiliItems,
                        actionLabel = "See All",
                        onActionClick = { onOpenGenre("Swahili") },
                        onMediaSelected = onMediaSelected
                    )
                }
            }

            // 6. TV Series & Dramas
            if (seriesItems.isNotEmpty() && !selectedGenre.equals("Movies", true)) {
                item(key = "popular_series_section", contentType = "rail") {
                    MoviePosterCarouselSection(
                        title = "TV Series & Dramas",
                        items = seriesItems,
                        actionLabel = "See All",
                        onActionClick = { onOpenGenre("Series") },
                        onMediaSelected = onMediaSelected
                    )
                }
            }

            // 7. Anime Shelf
            if (animeItems.isNotEmpty() && (selectedGenre.equals("All", true) || selectedGenre.equals("Anime", true))) {
                item(key = "anime_section", contentType = "rail") {
                    MoviePosterCarouselSection(
                        title = "Anime",
                        items = animeItems,
                        actionLabel = "See All",
                        onActionClick = { onOpenGenre("Anime") },
                        onMediaSelected = onMediaSelected
                    )
                }
            }

            // 8. Short Dramas Shelf
            if (shortDramaItems.isNotEmpty() && (selectedGenre.equals("All", true) || selectedGenre.equals("Short Drama", true))) {
                item(key = "short_drama_section", contentType = "rail") {
                    MoviePosterCarouselSection(
                        title = "Short Dramas",
                        items = shortDramaItems,
                        actionLabel = "See All",
                        onActionClick = { onOpenGenre("Short Drama") },
                        onMediaSelected = onMediaSelected
                    )
                }
            }

            // 9. Documentaries Shelf
            if (documentaryItems.isNotEmpty() && (selectedGenre.equals("All", true) || selectedGenre.equals("Documentary", true))) {
                item(key = "documentary_section", contentType = "rail") {
                    MoviePosterCarouselSection(
                        title = "Documentaries",
                        items = documentaryItems,
                        actionLabel = "See All",
                        onActionClick = { onOpenGenre("Documentary") },
                        onMediaSelected = onMediaSelected
                    )
                }
            }

            // 10. Genre Carousels
            items(genreSections, key = { "genre_row_${it.first}" }, contentType = { "rail" }) { (genreName, list) ->
                MoviePosterCarouselSection(
                    title = genreName,
                    items = list,
                    actionLabel = "See All",
                    onActionClick = { onOpenGenre(genreName) },
                    onMediaSelected = onMediaSelected
                )
            }

            // 11. YouTube-Style Endless Scroll Cinema Feed (auto-fetches until all pages finish)
            if (endlessRows.isNotEmpty()) {
                item(key = "endless_feed_header", contentType = "header") {
                    val providerTotal = syncStatus.totalProviderCatalogCount
                    val countLabel = if (providerTotal > safeCatalog.size) {
                        "${"%,d".format(providerTotal)}+ titles"
                    } else {
                        "${endlessFeedItems.size} titles"
                    }
                    MovieSectionHeader(
                        title = "Explore Endless Feed",
                        actionLabel = countLabel,
                        onActionClick = { onOpenGenre("All") }
                    )
                }

                itemsIndexed(
                    items = endlessRows,
                    key = { idx, row -> "endless_row_${idx}_${row.firstOrNull()?.id.orEmpty()}" },
                    contentType = { _, _ -> "endless_grid_row" }
                ) { _, rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { media ->
                            EndlessHomeFeedCard(
                                media = media,
                                onClick = { onMediaSelected(media) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(endlessColumns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                item(key = "endless_feed_footer", contentType = "footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isLoadingMoreEndless -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = NeliMagenta,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Loading more movies & series...",
                                        color = NeliTextSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            endlessExhausted -> {
                                Text(
                                    text = "You've reached the end of the catalog (${endlessFeedItems.size} titles)",
                                    color = NeliTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            else -> {
                                Text(
                                    text = "Scroll down to keep exploring • ${pipelineMetrics.apiPagesFetched} pages loaded",
                                    color = NeliTextSecondary.copy(alpha = 0.72f),
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            }

            // Clean Empty / Retry State (only when not currently loading)
            if (filteredCatalog.isEmpty() && !syncStatus.isSyncing && !isRefreshing) {
                item(key = "empty_movie_home") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (selectedGenre.equals("All", true)) {
                                "Unable to load catalog right now"
                            } else {
                                "No titles found in $selectedGenre"
                            },
                            color = NeliTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(NeliMagenta)
                                .clickable {
                                    if (!selectedGenre.equals("All", true)) selectedGenre = "All"
                                    onRefresh()
                                }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Refresh Catalog",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieHeroCarouselSection(
    heroItems: List<MediaContent>,
    watchlistIds: Set<String>,
    isTvDevice: Boolean,
    isInitialLoading: Boolean,
    onMediaSelected: (MediaContent) -> Unit,
    onToggleWatchlist: (MediaContent) -> Unit,
    onOpenSearchDiscovery: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 14.dp else maxOf(cutoutTop, statusTop, 24.dp) + 10.dp
    // Large, cinematic full-bleed hero matching Neliplay Web proportions
    val heroHeight = if (isTvDevice) 450.dp else 500.dp

    val pagerState = rememberPagerState(pageCount = { heroItems.size.coerceAtLeast(1) })

    LaunchedEffect(heroItems.size) {
        if (heroItems.size > 1) {
            while (true) {
                delay(6_000L)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % heroItems.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .background(Color(0xFF0A0C12))
            .testTag("movie_home_hero_carousel")
    ) {
        if (heroItems.isNotEmpty()) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val media = heroItems[page]
                val isSaved = watchlistIds.contains(media.id)
                val heroArt = if (isTvDevice) {
                    media.backdropUrl.ifBlank { media.posterUrl }
                } else {
                    media.posterUrl.ifBlank { media.backdropUrl }
                }

                val typeLabel = when {
                    media.isAnime -> "Anime"
                    media.isShortDrama -> "Short Drama"
                    media.isDocumentary -> "Documentary"
                    media.isSeries -> "Series"
                    else -> "Movie"
                }

                val metaParts = remember(media.id, media.production, media.primaryGenre, media.releaseYear, media.duration) {
                    listOfNotNull(
                        media.production.takeIf { it.isNotBlank() && !it.equals("International", true) },
                        media.primaryGenre.takeIf { it.isNotBlank() },
                        media.releaseYear.takeIf { it.isNotBlank() },
                        media.duration.takeIf { it.isNotBlank() && !it.equals("HD", true) }
                    ).distinct().take(4).joinToString(" · ")
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onMediaSelected(media) }
                ) {
                    // Full-bleed crisp cinematic poster/backdrop
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(heroArt)
                            .size(900, 1200)
                            .crossfade(true)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .build(),
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Natural filmic left-to-right scrim (matches Neliplay Web hero readability)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color(0xE6080A10),
                                    0.42f to Color(0x99080A10),
                                    0.78f to Color(0x26080A10),
                                    1.0f to Color(0x14080A10)
                                )
                            )
                    )

                    // Natural top-to-bottom cinematic fade into app background
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0x99080A10),
                                    0.22f to Color.Transparent,
                                    0.52f to Color(0x33080A10),
                                    0.80f to Color(0xCC0A0C12),
                                    1.0f to NeliBackground
                                )
                            )
                    )

                    // Bottom-Left Editorial Content Block (Exact Neliplay Web Hierarchy)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(if (isTvDevice) 0.58f else 0.94f)
                            .padding(start = 18.dp, end = 18.dp, bottom = 42.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Metadata Line: Type (NeliPlay Pink) · Country · Genre · Year · Duration
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = typeLabel,
                                color = NeliMagenta,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (metaParts.isNotBlank()) {
                                Text(
                                    text = "· $metaParts",
                                    color = Color(0xFFE5E7EB),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Bold Clean White Editorial Title (no artificial gradient)
                        Text(
                            text = media.title,
                            color = Color.White,
                            fontSize = if (isTvDevice) 38.sp else 32.sp,
                            lineHeight = if (isTvDevice) 42.sp else 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.6).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Clean 2-line description with ellipsis
                        if (media.synopsis.isNotBlank()) {
                            Text(
                                text = media.synopsis,
                                color = Color(0xFFD1D5DB),
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Action Row matching Neliplay Web Screenshot:
                        // 1) Solid Pink "Watch Now" -> ALWAYS opens Movie Details Page first!
                        // 2) Dark Translucent "My List"
                        // 3) Clean "Details"
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeliMagenta)
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { onMediaSelected(media) }
                                    )
                                    .clickable { onMediaSelected(media) }
                                    .padding(horizontal = 20.dp)
                                    .testTag("hero_watch_movie_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Watch Now",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Watch Now",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xD91D202A))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { onToggleWatchlist(media) }
                                    )
                                    .clickable { onToggleWatchlist(media) }
                                    .padding(horizontal = 16.dp)
                                    .testTag("hero_watchlist_btn")
                            ) {
                                Icon(
                                    imageVector = if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = if (isSaved) "Saved" else "My List",
                                    tint = if (isSaved) NeliMagenta else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isSaved) "Saved" else "My List",
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { onMediaSelected(media) }
                                    )
                                    .clickable { onMediaSelected(media) }
                                    .padding(horizontal = 10.dp)
                                    .testTag("hero_details_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = "Details",
                                    tint = Color(0xFFE5E7EB),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Details",
                                    color = Color(0xFFE5E7EB),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        } else if (isInitialLoading) {
            HeroLoadingSkeleton(modifier = Modifier.fillMaxSize())
        }

        // Clean Floating Top Header (NO Live TV button — crisp Neliplay brand + high-visibility Search button)
        if (!isTvDevice) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = safeTop, start = 18.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.testTag("movie_home_brand_header")
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.neli_logo),
                        contentDescription = "Neliplay",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Neli",
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        )
                        Text(
                            text = "play",
                            color = NeliMagenta,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        )
                    }
                }

                // Prominent, larger growing Search pill button (high-visibility over any backdrop)
                val searchInteraction = remember { MutableInteractionSource() }
                val isSearchPressed by searchInteraction.collectIsPressedAsState()
                val searchGrowScale by animateFloatAsState(
                    targetValue = if (isSearchPressed) 1.09f else 1.0f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                    label = "home_search_grow"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier
                        .scale(searchGrowScale)
                        .height(48.dp)
                        .widthIn(min = 162.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xD9161926), Color(0xCC241230))
                            )
                        )
                        .border(
                            width = 1.4.dp,
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.White.copy(alpha = 0.34f), NeliMagenta.copy(alpha = 0.72f))
                            ),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .clickable(
                            interactionSource = searchInteraction,
                            indication = null
                        ) { onOpenSearchDiscovery() }
                        .padding(horizontal = 18.dp)
                        .testTag("movie_home_search_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search Movies & Series",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Search movies...",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        // Top-right subtle < and > slider navigation arrows (matching Neliplay Web screenshot)
        if (heroItems.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = safeTop + 56.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x99121520))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable {
                            coroutineScope.launch {
                                val prev = if (pagerState.currentPage == 0) heroItems.lastIndex else pagerState.currentPage - 1
                                pagerState.animateScrollToPage(prev)
                            }
                        }
                        .testTag("hero_prev_slide_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous slide",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x99121520))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable {
                            coroutineScope.launch {
                                val next = (pagerState.currentPage + 1) % heroItems.size
                                pagerState.animateScrollToPage(next)
                            }
                        }
                        .testTag("hero_next_slide_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next slide",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Left-aligned sleek bar pager indicator directly beneath action row (matches Neliplay Web!)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 18.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(heroItems.size) { index ->
                    val active = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .width(if (active) 24.dp else 8.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active) NeliMagenta else Color.White.copy(alpha = 0.28f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroLoadingSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "hero_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "shimmer_alpha"
    )
    Box(
        modifier = modifier.background(Color(0xFF0E111A))
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, end = 24.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = alpha * 0.4f))
            )
            Box(
                modifier = Modifier
                    .width(240.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = alpha * 0.5f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = alpha * 0.35f))
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(126.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NeliMagenta.copy(alpha = alpha))
                )
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = alpha * 0.25f))
                )
            }
        }
    }
}

@Composable
private fun HomePosterSkeletonRow(title: String) {
    val transition = rememberInfiniteTransition(label = "row_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Reverse),
        label = "row_alpha"
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            color = NeliTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            items(5) {
                Box(
                    modifier = Modifier
                        .width(124.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = alpha))
                )
            }
        }
    }
}

@Composable
private fun MovieSectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = NeliTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp
        )

        if (actionLabel != null && onActionClick != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onActionClick() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = NeliTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = NeliTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingMovieCard(
    entry: ContinueWatchingEntry,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .width(198.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NeliSurface)
            .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable { onClick() }
            .testTag("continue_watching_card_${entry.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF141722))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(entry.posterUrl)
                    .size(400, 225)
                    .crossfade(true)
                    .build(),
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Resume",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            LinearProgressIndicator(
                progress = { (entry.progressPercent / 100f).coerceIn(0.04f, 1f) },
                color = NeliMagenta,
                trackColor = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = entry.title,
                color = NeliTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.lastLineLabel.ifBlank { "${entry.progressPercent}% watched" },
                color = NeliTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TopRankedMovieCard(
    rank: Int,
    media: MediaContent,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .width(142.dp)
            .height(194.dp)
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable { onClick() }
            .testTag("top_ranked_movie_$rank")
    ) {
        // Rank numeral styled with Neliplay app logo gradient
        Text(
            text = "$rank",
            style = TextStyle(
                brush = NeliLogoGradientBrush,
                fontSize = 70.sp,
                fontWeight = FontWeight.Black
            ),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-2).dp, y = 10.dp)
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(116.dp)
                .height(174.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(NeliSurface)
                .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(media.posterUrl.ifBlank { media.backdropUrl })
                    .size(280, 420)
                    .crossfade(true)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                        )
                    )
            )
            Text(
                text = media.title,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )
        }
    }
}

@Composable
private fun MoviePosterCarouselSection(
    title: String,
    items: List<MediaContent>,
    actionLabel: String,
    onActionClick: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MovieSectionHeader(
            title = title,
            actionLabel = actionLabel,
            onActionClick = onActionClick
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            items(items, key = { "${title}_${it.id}" }) { media ->
                NeliplayMoviePosterCard(
                    media = media,
                    onClick = { onMediaSelected(media) }
                )
            }
        }
    }
}

@Composable
fun NeliplayMoviePosterCard(
    media: MediaContent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .width(124.dp)
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable { onClick() }
            .testTag("movie_poster_card_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(NeliSurfaceVariant)
                .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(media.posterUrl.ifBlank { media.backdropUrl })
                    .size(300, 450)
                    .crossfade(true)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle dark rating tag (top-right)
            if (media.rating.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = NeliGold,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = media.rating,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Clean restrained type label only when Series or Anime
            if (media.isSeries || media.isAnime) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (media.isAnime) "Anime" else "Series",
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Text(
            text = media.title,
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = listOfNotNull(
                media.releaseYear.takeIf { it.isNotBlank() },
                media.primaryGenre.takeIf { it.isNotBlank() }
            ).joinToString(" · "),
            color = NeliTextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EndlessHomeFeedCard(
    media: MediaContent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable { onClick() }
            .testTag("endless_feed_card_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(NeliSurfaceVariant)
                .border(0.75.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(media.posterUrl.ifBlank { media.backdropUrl })
                    .size(260, 390)
                    .crossfade(true)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (media.rating.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 4.dp, vertical = 1.5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = NeliGold,
                        modifier = Modifier.size(9.dp)
                    )
                    Text(
                        text = media.rating,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            val badge = when {
                media.isVerticalShortDrama -> "9:16"
                media.isAnime -> "Anime"
                media.isSeries -> "Series"
                isSwahiliNarratedItem(media) -> "SW"
                else -> null
            }
            if (badge != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (badge == "9:16") NeliMagenta else Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 4.5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = badge,
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            text = media.title,
            color = NeliTextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = listOfNotNull(
                media.releaseYear.takeIf { it.isNotBlank() },
                media.primaryGenre.takeIf { it.isNotBlank() }
            ).joinToString(" · "),
            color = NeliTextSecondary,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

internal fun isSwahiliNarratedItem(media: MediaContent): Boolean {
    return media.narrated ||
        media.isSwahiliNarratedMovie ||
        media.narrationLanguage.contains("swahili", ignoreCase = true) ||
        media.originalLanguage.equals("sw", ignoreCase = true)
}

/**
 * Picks Hero Slider movies dynamically refreshed by the user's detected country
 * (via TMDB `productionCountries` & provider region metadata) + per-session [rotationSeed].
 * - e.g. US users receive US/Hollywood movies first in the Hero Slider.
 * - Strictly excludes Swahili narrated movies (which appear in dedicated TZ/KE rows) and sports categories.
 */
internal fun pickInternationalActionHeroMovies(
    catalog: List<MediaContent>,
    rotationSeed: Long,
    limit: Int = 8,
    userCountryCode: String = ""
): List<MediaContent> {
    val nonSwahiliApi = catalog.filter {
        !it.isAdult &&
            !it.isSportsCategory &&
            it.contentTypeTag != "mature_romance" &&
            !it.rating.equals("18+", ignoreCase = true) &&
            it.published &&
            !isSwahiliNarratedItem(it)
    }
    val withArt = nonSwahiliApi.filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }
    val pool = (withArt.ifEmpty { nonSwahiliApi }).distinctBy { it.id }
    if (pool.isEmpty()) return emptyList()

    val westernTokens = setOf("usa", "us", "uk", "united states", "united kingdom", "canada", "australia", "europe", "france", "germany", "spain", "english", "en")
    val actionTokens = setOf("action", "thriller", "sci-fi", "adventure", "crime", "war")

    val normalizedCountry = userCountryCode.trim().uppercase()
    val countrySalt = if (normalizedCountry.isNotBlank()) "country_$normalizedCountry" else "global"

    val scored = pool.map { item ->
        var score = 0
        val countryScore = UserLocationManager.countryAffinityScore(item, normalizedCountry)
        score += countryScore
        if (item.isMovie) score += 50
        val genreLower = "${item.primaryGenre} ${item.genre}".lowercase()
        val prodLower = "${item.production} ${item.productionCountries.joinToString(" ")} ${item.originalLanguage}".lowercase()
        if (actionTokens.any { genreLower.contains(it) }) score += 35
        if (westernTokens.any { prodLower.contains(it) }) score += 25
        if (item.title.any { it in 'A'..'Z' || it in 'a'..'z' } && item.title.none { it.code in 0x4E00..0x9FFF }) {
            score += 20
        }
        if (item.backdropUrl.isNotBlank()) score += 10
        item to score
    }

    val countryTopTier = scored.filter { it.second >= 150 }.map { it.first }
    val topTier = scored.filter { it.second in 75..149 }.map { it.first }
    val secondTier = scored.filter { it.second in 40..74 }.map { it.first }
    val remainder = scored.filter { it.second < 40 }.map { it.first }

    val ordered = (
        MediaContentRepository.rotateMediaListForSeed(countryTopTier, rotationSeed, "hero_${countrySalt}_exact") +
            MediaContentRepository.rotateMediaListForSeed(topTier, rotationSeed, "hero_${countrySalt}_top") +
            MediaContentRepository.rotateMediaListForSeed(secondTier, rotationSeed, "hero_${countrySalt}_mid") +
            MediaContentRepository.rotateMediaListForSeed(remainder, rotationSeed, "hero_${countrySalt}_rest")
        ).distinctBy { it.id }

    return ordered.take(limit)
}

/**
 * Enforces an international recommendation balance where Swahili narrated films
 * represent at most [maxSwahiliRatio] (default 25%) of shown items, with international
 * API movies placed prominently first.
 */
internal fun applyInternationalSwahiliCap(
    items: List<MediaContent>,
    maxSwahiliRatio: Double = 0.25,
    rotationSeed: Long = 0L,
    salt: String = "intl_cap"
): List<MediaContent> {
    val clean = items.filter { !it.isAdult && !it.isSportsCategory }.distinctBy { it.id }
    val intl = MediaContentRepository.rotateMediaListForSeed(
        clean.filter { !isSwahiliNarratedItem(it) },
        rotationSeed,
        "${salt}_intl"
    )
    val sw = MediaContentRepository.rotateMediaListForSeed(
        clean.filter { isSwahiliNarratedItem(it) },
        rotationSeed,
        "${salt}_sw"
    )
    if (intl.isEmpty()) return sw
    if (sw.isEmpty()) return intl

    val maxSwCount = ((intl.size * maxSwahiliRatio) / (1.0 - maxSwahiliRatio)).toInt().coerceAtMost(sw.size)
    val cappedSw = sw.take(maxSwCount)
    if (cappedSw.isEmpty()) return intl

    // Interleave 3 international items per 1 Swahili item (max 25% Swahili share)
    val result = ArrayList<MediaContent>(intl.size + cappedSw.size)
    var iIdx = 0
    var sIdx = 0
    while (iIdx < intl.size || sIdx < cappedSw.size) {
        repeat(3) {
            if (iIdx < intl.size) result.add(intl[iIdx++])
        }
        if (sIdx < cappedSw.size) result.add(cappedSw[sIdx++])
    }
    return result
}

