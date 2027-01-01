package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.data.ChannelRepository
import com.example.data.ContinueWatchingEntry
import com.example.data.FreeLiveScoreMatch
import com.example.data.MediaContentRepository
import com.example.data.NeliFreeSportsLiveEngine
import com.example.data.NeliMatchAlertsManager
import com.example.data.NeliWatchProgressManager
import com.example.data.UserLocationManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.example.ui.screens.NeliCinemaArtworkImage
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliWarmOrange

private data class TvMediaShelf(
    val id: String,
    val title: String,
    val items: List<MediaContent>,
    val isShortsShelf: Boolean = false,
    val showSwahiliBadge: Boolean = false,
    val isRankedTrendingShelf: Boolean = false
)

private data class TvExpandedCategoryState(
    val id: String,
    val title: String,
    val mediaItems: List<MediaContent> = emptyList(),
    val liveChannels: List<LiveChannel> = emptyList(),
    val isShorts: Boolean = false,
    val showSwahiliBadge: Boolean = false
)

private data class TvLiveChannelsBuckets(
    val ordered: List<LiveChannel> = emptyList(),
    val azamAndSports: List<LiveChannel> = emptyList(),
    val movieAndKids: List<LiveChannel> = emptyList(),
    val newsAndMusic: List<LiveChannel> = emptyList(),
    val movieLive: List<LiveChannel> = emptyList()
)

/**
 * PAGE 1 — Complete YouTube-TV style Android TV Home Page:
 * - Centered NeliPlay logo + horizontal navigation bar (Home, Movies, Series, Shorts, Live TV, Midnight, Search, QR Install).
 * - ZERO ads, ZERO login/signup, ZERO left sidebar, ZERO legacy carousel/slider.
 * - Cinematic Featured Content area (backdrop, title, description, year, languages, Play, More Info).
 * - Visually separated horizontal shelves using real catalog metadata (omitting empty shelves, no duplicates per shelf).
 * - Swahili Movies shown strictly in Tanzania & Kenya.
 * - Category expansion inside Home with preserved scroll state on BACK.
 */
@Composable
fun NeliTvHomePage(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    selectedDestination: TvNavDestination,
    isPageVisible: Boolean = true,
    onSelectDestination: (TvNavDestination) -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectSeriesEpisode: (MediaContent, Int) -> Unit,
    onSelectShortTv: (MediaContent, List<MediaContent>) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val allContinueEntries by NeliWatchProgressManager.continueWatching.collectAsState()

    val isSwahiliRegion = regionInfo.isSwahiliRegion // Strictly TZ and KE

    // Dedicated LazyListState per TV tab so switching Home/Movies/Series/Midnight preserves exact scroll position
    val scrollStatesByDest = remember { mutableMapOf<TvNavDestination, LazyListState>() }
    val homeScrollState: LazyListState = remember(selectedDestination) {
        scrollStatesByDest.getOrPut(selectedDestination) { LazyListState() }
    }
    var expandedCategory by remember { mutableStateOf<TvExpandedCategoryState?>(null) }
    var moreInfoMedia by remember { mutableStateOf<MediaContent?>(null) }
    val initialPlayFocusRequester = remember { FocusRequester() }
    val headerFocusRequester = remember { FocusRequester() }

    val tvContext = androidx.compose.ui.platform.LocalContext.current

    var isSyncingMidnight by remember { mutableStateOf(false) }
    var isSyncingShorts by remember { mutableStateOf(false) }

    val freeLiveScores by NeliFreeSportsLiveEngine.liveScores.collectAsState()
    LaunchedEffect(Unit) {
        // Yield initial launch frames so TV D-pad focus & first-install browse stay 100% responsive
        delay(1_800L)
        NeliFreeSportsLiveEngine.startAutoRefresh()
    }

    // Offload catalog partitioning to Dispatchers.Default so TV D-pad scrolling stays locked at 60fps
    // even while thousands of titles hydrate in the background!
    val partitioned by produceState(
        initialValue = TvCatalogPartitions(emptyList(), emptyList(), emptyList(), emptyList()),
        key1 = mediaCatalog
    ) {
        value = withContext(Dispatchers.Default) {
            val playable = mediaCatalog.filter { it.published }
            val allMidnight = playable.filter { it.isAdultContent }.distinctBy { it.id }
            val realMidnight = allMidnight.filter { !MediaContentRepository.isSeededLocalMidnightId(it.id) }
            val midnight = (if (realMidnight.isNotEmpty()) realMidnight else allMidnight)
                .sortedByDescending { item ->
                    val hasArt = MediaContentRepository.resolveMediaImageUrlForContent(item, isBackdrop = true).isNotBlank() ||
                        MediaContentRepository.resolveMediaImageUrlForContent(item, isBackdrop = false).isNotBlank()
                    if (hasArt) 1 else 0
                }
            val shorts = playable.filter { !it.isAdultContent && (it.isVerticalShortDrama || it.isShortDrama) }.distinctBy { it.id }
            val movies = playable.filter { !it.isAdultContent && !it.isVerticalShortDrama && !it.isShortDrama && it.isMovie }.distinctBy { it.id }
            val series = playable.filter { !it.isAdultContent && !it.isVerticalShortDrama && !it.isShortDrama && it.isSeries }.distinctBy { it.id }
            TvCatalogPartitions(
                movies = movies,
                series = series,
                shorts = shorts,
                midnight = midnight
            )
        }
    }

    // Automatically hydrate Midnight (with real cover thumbnails) and Short Dramas when entering those tabs or when sparse.
    // Debounced slightly (350ms) so fast D-pad Left/Right tab hopping never triggers unnecessary network storms.
    LaunchedEffect(selectedDestination) {
        expandedCategory = null
        when (selectedDestination) {
            TvNavDestination.MIDNIGHT -> {
                delay(350L)
                val realCount = partitioned.midnight.count { !MediaContentRepository.isSeededLocalMidnightId(it.id) }
                if (realCount < 24 && !isSyncingMidnight) {
                    isSyncingMidnight = true
                    runCatching {
                        MediaContentRepository.syncMoreMidnightPages(
                            context = tvContext,
                            pagesToFetch = 3,
                            forceRefresh = realCount == 0
                        )
                    }
                    isSyncingMidnight = false
                }
            }
            TvNavDestination.SHORTS -> {
                delay(350L)
                if (partitioned.shorts.size < 25 && !isSyncingShorts) {
                    isSyncingShorts = true
                    runCatching {
                        MediaContentRepository.syncMoreShortDramaPages(
                            context = tvContext,
                            pagesToFetch = 3,
                            forceRefresh = partitioned.shorts.size < 10
                        )
                    }
                    isSyncingShorts = false
                }
            }
            else -> Unit
        }
    }

    // Gentle background prefetch of Short Dramas once on Home if catalog only has <= 10 shorts
    LaunchedEffect(Unit) {
        delay(5_000L)
        if (partitioned.shorts.size < 15 && !isSyncingShorts) {
            runCatching {
                MediaContentRepository.syncMoreShortDramaPages(
                    context = tvContext,
                    pagesToFetch = 2,
                    forceRefresh = false
                )
            }
        }
    }

    val midnightIds = remember(partitioned.midnight) {
        partitioned.midnight.map { it.id }.toSet()
    }

    LaunchedEffect(midnightIds.size) {
        if (midnightIds.isNotEmpty()) {
            NeliWatchProgressManager.purgeMidnightHistory(tvContext)
        }
    }

    // Active Continue Watching for TV Home ONLY (strictly excludes completed >= 95%, live broadcasts, and ALL Midnight content)
    val continueWatchingItems = remember(allContinueEntries, midnightIds) {
        allContinueEntries
            .filter { entry ->
                !entry.isLiveBroadcast &&
                    entry.progressPercent < 95 &&
                    entry.lastPositionMs > 0L &&
                    entry.id !in midnightIds &&
                    entry.seriesId !in midnightIds &&
                    !NeliWatchProgressManager.isMidnightEntry(entry)
            }
            .distinctBy { it.seriesId.ifBlank { it.id } }
            .take(18)
    }

    // Prioritized regional Live TV channel buckets computed OFF the Main Thread on Dispatchers.Default
    val liveBuckets by produceState(
        initialValue = TvLiveChannelsBuckets(),
        channels,
        regionInfo.countryCode,
        regionInfo.isTanzania
    ) {
        value = withContext(Dispatchers.Default) {
            val ordered = ChannelRepository.deduplicateChannelsByIdentity(
                ChannelRepository.getPrioritizedAllChannels(channels)
                    .filter { ChannelRepository.isChannelAllowedInCurrentRegion(it) }
            )
            val azamAndSports = ChannelRepository.deduplicateChannelsByIdentity(
                ordered.filter { ch ->
                    val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                    ch.isAzam ||
                        ch.name.contains("azam", true) ||
                        ch.name.contains("sinema zetu", true) ||
                        cat == com.example.model.WorldChannelCategory.SPORTS ||
                        ch.name.contains("sport", true) || ch.name.contains("epl", true) || ch.name.contains("bein", true)
                }
            ).sortedByDescending { ch ->
                when {
                    ch.name.contains("azam sport", true) -> 340
                    ch.name.contains("azam one", true) -> 330
                    ch.name.contains("azam two", true) -> 320
                    ch.name.contains("sinema zetu", true) -> 310
                    ch.name.contains("super sport", true) || ch.name.contains("epl", true) -> 280
                    else -> 100
                }
            }
            val movieAndKids = ordered.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.MOVIES ||
                    cat == com.example.model.WorldChannelCategory.KIDS ||
                    ch.name.contains("sinema", true) || ch.name.contains("azam one", true) ||
                    ch.name.contains("azam two", true) || ch.name.contains("kix", true) ||
                    ch.name.contains("nickelodeon", true) || ch.name.contains("mr bean", true) ||
                    ch.name.contains("mr. bean", true)
            }.sortedByDescending { ch ->
                when {
                    ch.name.contains("azam one", true) || ch.name.contains("sinema zetu", true) -> 300
                    ch.name.contains("azam two", true) -> 280
                    ch.name.contains("kix", true) || ch.name.contains("nickelodeon", true) -> 240
                    else -> 100
                }
            }
            val newsAndMusic = ordered.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.NEWS ||
                    cat == com.example.model.WorldChannelCategory.MUSIC ||
                    ch.name.equals("utv", true) || ch.name.contains("azam two", true) ||
                    ch.name.contains("tbc", true) || ch.name.contains("crown", true) || ch.name.contains("clown", true)
            }.sortedByDescending { ch ->
                when {
                    ch.name.contains("azam", true) || ch.name.equals("utv", true) -> 300
                    else -> 100
                }
            }
            val movieLive = ordered.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.MOVIES ||
                    ch.name.contains("sinema", true) || ch.name.contains("azam one", true) ||
                    ch.name.contains("azam two", true) || ch.name.contains("kix", true)
            }.take(16)
            TvLiveChannelsBuckets(
                ordered = ordered,
                azamAndSports = azamAndSports,
                movieAndKids = movieAndKids,
                newsAndMusic = newsAndMusic,
                movieLive = movieLive
            )
        }
    }
    val orderedChannels = liveBuckets.ordered
    val tvAzamAndSportsChannels = liveBuckets.azamAndSports
    val tvMovieAndKidsChannels = liveBuckets.movieAndKids
    val tvNewsAndMusicChannels = liveBuckets.newsAndMusic
    val tvMovieLiveChannels = liveBuckets.movieLive

    // Featured hero slider kept ONLY for HOME & MIDNIGHT (removed on MOVIES & SERIES tabs per user spec)
    val shouldShowHeroSlider = selectedDestination == TvNavDestination.HOME ||
        selectedDestination == TvNavDestination.MIDNIGHT

    val featuredByDest = remember { mutableStateMapOf<TvNavDestination, List<MediaContent>>() }
    val featuredKeyByDest = remember { mutableMapOf<TvNavDestination, TvCatalogPartitions>() }
    LaunchedEffect(selectedDestination, partitioned, shouldShowHeroSlider) {
        if (!shouldShowHeroSlider) return@LaunchedEffect
        if (featuredKeyByDest[selectedDestination] != partitioned) {
            val built = withContext(Dispatchers.Default) {
                val pool = when (selectedDestination) {
                    TvNavDestination.MIDNIGHT -> partitioned.midnight
                    else -> (partitioned.movies + partitioned.series)
                }
                val withArt = pool.filter { item ->
                    MediaContentRepository.resolveMediaImageUrlForContent(item, isBackdrop = true).isNotBlank() ||
                        MediaContentRepository.resolveMediaImageUrlForContent(item, isBackdrop = false).isNotBlank()
                }
                val preferred = (
                    withArt.filter { it.featured && it.hasPlayableStream } +
                        withArt.filter { it.isTrending && it.hasPlayableStream } +
                        withArt.filter { it.hasPlayableStream } +
                        withArt +
                        pool
                    ).distinctBy { it.id }
                preferred.take(6)
            }
            featuredByDest[selectedDestination] = built
            featuredKeyByDest[selectedDestination] = partitioned
        }
    }
    val featuredSliderItems = if (shouldShowHeroSlider) featuredByDest[selectedDestination].orEmpty() else emptyList()

    val countryName = regionInfo.countryName.trim()

    // Cache computed shelves per destination off the main thread so switching Home/Movies/Series/Midnight
    // is 0ms instant on revisit and never flashes empty during background first-install syncs!
    val shelvesByDest = remember { mutableStateMapOf<TvNavDestination, List<TvMediaShelf>>() }
    val shelvesKeyByDest = remember { mutableMapOf<TvNavDestination, Triple<TvCatalogPartitions, Boolean, String>>() }
    val currentShelfKey = remember(partitioned, isSwahiliRegion, countryName) {
        Triple(partitioned, isSwahiliRegion, countryName)
    }
    LaunchedEffect(selectedDestination, currentShelfKey) {
        if (shelvesKeyByDest[selectedDestination] != currentShelfKey) {
            val built = withContext(Dispatchers.Default) {
                when (selectedDestination) {
                    TvNavDestination.MOVIES -> buildMovieDestinationShelves(partitioned.movies, isSwahiliRegion, countryName)
                    TvNavDestination.SERIES -> buildSeriesDestinationShelves(partitioned.series, isSwahiliRegion)
                    TvNavDestination.MIDNIGHT -> buildMidnightShelves(partitioned.midnight)
                    TvNavDestination.HOME -> buildHomeShelves(
                        movies = partitioned.movies,
                        series = partitioned.series,
                        shorts = partitioned.shorts,
                        midnight = partitioned.midnight,
                        isSwahiliRegion = isSwahiliRegion,
                        countryName = countryName
                    )
                    else -> emptyList()
                }
            }
            shelvesByDest[selectedDestination] = built
            shelvesKeyByDest[selectedDestination] = currentShelfKey
        }
    }
    val shelvesToRender = shelvesByDest[selectedDestination].orEmpty()

    // Request safe focus on first load ONLY when Home is actually visible (never steal focus from TV Search)
    LaunchedEffect(isPageVisible, selectedDestination, expandedCategory == null, moreInfoMedia == null, featuredSliderItems.isNotEmpty()) {
        if (isPageVisible && moreInfoMedia == null && expandedCategory == null) {
            if (shouldShowHeroSlider && featuredSliderItems.isNotEmpty()) {
                runCatching { initialPlayFocusRequester.requestFocus() }
            } else {
                runCatching { headerFocusRequester.requestFocus() }
            }
        }
    }

    // Layered Back handling inside Home Page (only active when Home is visible)
    BackHandler(enabled = isPageVisible && (moreInfoMedia != null || expandedCategory != null || selectedDestination != TvNavDestination.HOME)) {
        when {
            moreInfoMedia != null -> moreInfoMedia = null
            expandedCategory != null -> expandedCategory = null
            selectedDestination != TvNavDestination.HOME -> onSelectDestination(TvNavDestination.HOME)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NeliBlackBlueDeep, NeliBlackBlueSurface, NeliBlackBlueDeep)
                )
            )
            .testTag("tv_home_page")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Shared Global TV Header (Centered Logo + Horizontal Navigation, NO Sidebar)
            NeliTvGlobalHeader(
                selectedDestination = selectedDestination,
                onSelectDestination = onSelectDestination,
                initialFocusDestination = selectedDestination,
                initialFocusRequester = headerFocusRequester
            )

            val currentExpanded = expandedCategory
            if (currentExpanded != null) {
                TvExpandedCategoryGridView(
                    category = currentExpanded,
                    orderedChannels = orderedChannels,
                    shortsPool = partitioned.shorts,
                    onBack = { expandedCategory = null },
                    onSelectMedia = onSelectMedia,
                    onSelectShort = onSelectShortTv,
                    onSelectChannel = onSelectChannel,
                    modifier = Modifier.weight(1f)
                )
            } else {
                when (selectedDestination) {
                    TvNavDestination.SHORTS -> {
                        TvShortsDestinationGrid(
                            shorts = partitioned.shorts,
                            isLoadingMore = isSyncingShorts,
                            onSelectShort = { chosen -> onSelectShortTv(chosen, partitioned.shorts) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TvNavDestination.LIVE_TV -> {
                        TvLiveTvDestinationView(
                            channels = orderedChannels,
                            onSelectChannel = onSelectChannel,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    else -> {
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            val heroBannerHeight = (maxHeight * 0.72f).coerceIn(410.dp, 500.dp)

                            LazyColumn(
                                state = homeScrollState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("tv_home_shelves_list"),
                                contentPadding = PaddingValues(bottom = 44.dp),
                                verticalArrangement = Arrangement.spacedBy(26.dp)
                            ) {
                                // B. Large Cinematic Featured Hero Slider (HOME & MIDNIGHT only; removed on MOVIES & SERIES)
                                if (shouldShowHeroSlider && featuredSliderItems.isNotEmpty()) {
                                    item(
                                        key = "tv_featured_hero_${selectedDestination.name}",
                                        contentType = "hero_slider"
                                    ) {
                                        val isHeroVisible by remember(homeScrollState) {
                                            androidx.compose.runtime.derivedStateOf {
                                                homeScrollState.firstVisibleItemIndex == 0
                                            }
                                        }
                                        TvFeaturedContentArea(
                                            items = featuredSliderItems,
                                            bannerHeight = heroBannerHeight,
                                            playFocusRequester = initialPlayFocusRequester,
                                            isAutoAdvanceEnabled = isPageVisible && isHeroVisible,
                                            onPlay = { activeHero ->
                                                if (activeHero.isVerticalShortDrama || activeHero.isShortDrama) {
                                                    onSelectShortTv(activeHero, partitioned.shorts)
                                                } else {
                                                    onSelectMedia(activeHero)
                                                }
                                            },
                                            onMoreInfo = { activeHero -> moreInfoMedia = activeHero }
                                        )
                                    }
                                }

                                // INTERLEAVED HOME ROW 1 (Below Hero): Azam TV & Live Sports
                                if (selectedDestination == TvNavDestination.HOME && tvAzamAndSportsChannels.isNotEmpty()) {
                                    item(key = "tv_home_top_azam_live", contentType = "live_tv_shelf") {
                                        TvLiveChannelShelfRow(
                                            title = "📺 Azam TV & Live Sports",
                                            channels = tvAzamAndSportsChannels,
                                            onOpenCategory = {
                                                expandedCategory = TvExpandedCategoryState(
                                                    id = "live_tv_azam_sports",
                                                    title = "Azam TV & Live Sports",
                                                    liveChannels = tvAzamAndSportsChannels
                                                )
                                            },
                                            onSelectChannel = onSelectChannel
                                        )
                                    }
                                }

                                // REAL-TIME FREE LIVE SCORES & UPCOMING MATCHES SHELF ON ANDROID TV
                                if (selectedDestination == TvNavDestination.HOME && freeLiveScores.isNotEmpty()) {
                                    item(key = "tv_home_free_live_scores", contentType = "tv_live_scores_shelf") {
                                        TvLiveScoresShelfRow(
                                            matches = freeLiveScores,
                                            onSelectMatch = { match ->
                                                val matchedChannel = NeliMatchAlertsManager.resolvePlayableChannelForMatch(
                                                    channels = orderedChannels,
                                                    matchItem = match.toScheduleItem()
                                                ) ?: tvAzamAndSportsChannels.firstOrNull()
                                                if (matchedChannel != null) {
                                                    onSelectChannel(matchedChannel)
                                                } else {
                                                    onSelectDestination(TvNavDestination.LIVE_TV)
                                                }
                                            }
                                        )
                                    }
                                }

                                // Live Movie & Series Channels inside TV MOVIES & SERIES tabs
                                if ((selectedDestination == TvNavDestination.MOVIES || selectedDestination == TvNavDestination.SERIES) &&
                                    tvMovieLiveChannels.isNotEmpty()
                                ) {
                                    item(key = "tv_movie_series_live_channels", contentType = "live_tv_shelf") {
                                        TvLiveChannelShelfRow(
                                            title = "🎬 Live Movie & Series Channels",
                                            channels = tvMovieLiveChannels,
                                            onOpenCategory = {
                                                expandedCategory = TvExpandedCategoryState(
                                                    id = "live_tv_movies",
                                                    title = "Live Movie & Series Channels",
                                                    liveChannels = tvMovieLiveChannels
                                                )
                                            },
                                            onSelectChannel = onSelectChannel
                                        )
                                    }
                                }

                                // C. Interleaved Content Shelves (Azam TV -> Movie -> Movie/Kids Live -> Movie -> News/Music Live -> Movies)
                                val nonEmptyShelves = shelvesToRender.filter { it.items.isNotEmpty() }
                                nonEmptyShelves.forEachIndexed { shelfIdx, shelf ->
                                    item(
                                        key = "tv_shelf_${selectedDestination.name}_${shelf.id}",
                                        contentType = if (shelf.isShortsShelf) "shorts_shelf" else "media_shelf"
                                    ) {
                                        TvMediaShelfRow(
                                            shelf = shelf,
                                            onOpenCategory = {
                                                expandedCategory = TvExpandedCategoryState(
                                                    id = shelf.id,
                                                    title = shelf.title,
                                                    mediaItems = shelf.items,
                                                    isShorts = shelf.isShortsShelf,
                                                    showSwahiliBadge = shelf.showSwahiliBadge
                                                )
                                            },
                                            onSelectMedia = { media ->
                                                if (shelf.isShortsShelf) {
                                                    onSelectShortTv(media, shelf.items)
                                                } else {
                                                    onSelectMedia(media)
                                                }
                                            }
                                        )
                                    }
                                    if (selectedDestination == TvNavDestination.HOME && shelfIdx == 0 && tvMovieAndKidsChannels.isNotEmpty()) {
                                        item(key = "tv_home_interleaved_movie_kids", contentType = "live_tv_shelf") {
                                            TvLiveChannelShelfRow(
                                                title = "🎬 Movie & Kids Live TV",
                                                channels = tvMovieAndKidsChannels,
                                                onOpenCategory = {
                                                    expandedCategory = TvExpandedCategoryState(
                                                        id = "live_tv_movie_kids",
                                                        title = "Movie & Kids Live TV",
                                                        liveChannels = tvMovieAndKidsChannels
                                                    )
                                                },
                                                onSelectChannel = onSelectChannel
                                            )
                                        }
                                    }
                                    if (selectedDestination == TvNavDestination.HOME && shelfIdx == 1 && tvNewsAndMusicChannels.isNotEmpty()) {
                                        item(key = "tv_home_interleaved_news_music", contentType = "live_tv_shelf") {
                                            TvLiveChannelShelfRow(
                                                title = "📰 News & Music Live TV",
                                                channels = tvNewsAndMusicChannels,
                                                onOpenCategory = {
                                                    expandedCategory = TvExpandedCategoryState(
                                                        id = "live_tv_news_music",
                                                        title = "News & Music Live TV",
                                                        liveChannels = tvNewsAndMusicChannels
                                                    )
                                                },
                                                onSelectChannel = onSelectChannel
                                            )
                                        }
                                    }
                                }
                                if (selectedDestination == TvNavDestination.HOME && nonEmptyShelves.isEmpty()) {
                                    if (tvMovieAndKidsChannels.isNotEmpty()) {
                                        item(key = "tv_home_fallback_movie_kids", contentType = "live_tv_shelf") {
                                            TvLiveChannelShelfRow(
                                                title = "🎬 Movie & Kids Live TV",
                                                channels = tvMovieAndKidsChannels,
                                                onOpenCategory = {
                                                    expandedCategory = TvExpandedCategoryState(
                                                        id = "live_tv_movie_kids",
                                                        title = "Movie & Kids Live TV",
                                                        liveChannels = tvMovieAndKidsChannels
                                                    )
                                                },
                                                onSelectChannel = onSelectChannel
                                            )
                                        }
                                    }
                                    if (tvNewsAndMusicChannels.isNotEmpty()) {
                                        item(key = "tv_home_fallback_news_music", contentType = "live_tv_shelf") {
                                            TvLiveChannelShelfRow(
                                                title = "📰 News & Music Live TV",
                                                channels = tvNewsAndMusicChannels,
                                                onOpenCategory = {
                                                    expandedCategory = TvExpandedCategoryState(
                                                        id = "live_tv_news_music",
                                                        title = "News & Music Live TV",
                                                        liveChannels = tvNewsAndMusicChannels
                                                    )
                                                },
                                                onSelectChannel = onSelectChannel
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

        // Full-screen Leanback More Info & Series Episode Browser overlay
        val infoTarget = moreInfoMedia
        if (infoTarget != null) {
            TvMediaMoreInfoOverlay(
                media = infoTarget,
                onPlayMedia = { target ->
                    moreInfoMedia = null
                    onSelectMedia(target)
                },
                onPlaySeriesEpisode = { seriesMedia, epIdx ->
                    moreInfoMedia = null
                    onSelectSeriesEpisode(seriesMedia, epIdx)
                },
                onDismiss = { moreInfoMedia = null }
            )
        }
    }
}

@Composable
private fun TvFeaturedContentArea(
    items: List<MediaContent>,
    bannerHeight: Dp,
    playFocusRequester: FocusRequester,
    isAutoAdvanceEnabled: Boolean = true,
    onPlay: (MediaContent) -> Unit,
    onMoreInfo: (MediaContent) -> Unit
) {
    if (items.isEmpty()) return
    var activeIndex by remember(items.map { it.id }) { mutableIntStateOf(0) }
    val safeIndex = activeIndex.coerceIn(0, items.lastIndex)
    val media = items[safeIndex]
    var isHeroFocused by remember { mutableStateOf(false) }

    // Gentle auto-advance every 8 seconds ONLY when hero is visible on screen and not focused
    LaunchedEffect(items.size, safeIndex, isHeroFocused, isAutoAdvanceEnabled) {
        if (items.size > 1 && !isHeroFocused && isAutoAdvanceEnabled) {
            delay(8_000L)
            activeIndex = (safeIndex + 1) % items.size
        }
    }

    val languageSummary = remember(media.id, media.availableLanguages, media.narrated, media.narrationLanguage) {
        media.availableLanguages
            .filter { it.isNotBlank() && !it.equals("Unknown Language", ignoreCase = true) }
            .take(3)
            .joinToString(" • ")
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(bannerHeight)
            .clip(RoundedCornerShape(24.dp))
            .background(NeliBlackBlueElevated)
            .border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
            .onFocusChanged { isHeroFocused = it.hasFocus }
            .testTag("tv_featured_hero")
    ) {
        val (heroBackdropUrl, heroHasTrueBackdrop) = rememberTvBackdropUrl(media)
        val heroSecondaryUrl = remember(media.id, media.posterUrl) {
            MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
        }
        NeliCinemaArtworkImage(
            mediaId = media.id,
            primaryUrl = heroBackdropUrl,
            secondaryUrl = heroSecondaryUrl,
            isBackdrop = true,
            alignment = if (heroHasTrueBackdrop) Alignment.Center else androidx.compose.ui.BiasAlignment(0f, -0.35f),
            widthPx = 960,
            heightPx = 540,
            contentDescription = media.cleanDisplayTitle,
            modifier = Modifier.fillMaxSize()
        )

        // Left-to-right cinematic gradient for crystal-clear typography from 10 feet away
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            NeliBlackBlueDeep.copy(alpha = 0.95f),
                            NeliBlackBlueDeep.copy(alpha = 0.72f),
                            Color(0x28040712),
                            Color.Transparent
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0x33040712), NeliBlackBlueDeep.copy(alpha = 0.88f))
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.62f)
                .padding(horizontal = 38.dp, vertical = 34.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(NeliPinkOrangeBrush)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = when {
                            media.isAdultContent -> "MIDNIGHT 18+"
                            media.isSeries -> "FEATURED SERIES"
                            else -> "FEATURED"
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.8.sp
                    )
                }

                if (media.releaseYear.isNotBlank()) {
                    Text(
                        text = media.releaseYear,
                        color = Color(0xFFDDE5F8),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (media.rating.isNotBlank() && media.rating != "0.0") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Rating",
                            tint = NeliWarmOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = media.rating,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (languageSummary.isNotBlank()) {
                    Text(
                        text = "•  $languageSummary",
                        color = NeliWarmOrange,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = media.cleanDisplayTitle,
                color = Color.White,
                fontSize = 42.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (media.synopsis.isNotBlank()) {
                Text(
                    text = media.synopsis,
                    color = Color(0xFFDCE4F7),
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .focusRequester(playFocusRequester)
                        .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.07f, onClick = { onPlay(media) })
                        .clip(RoundedCornerShape(50))
                        .background(NeliPinkOrangeBrush)
                        .clickable { onPlay(media) }
                        .padding(horizontal = 30.dp, vertical = 14.dp)
                        .testTag("tv_featured_play_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "Watch Now",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Row(
                    modifier = Modifier
                        .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.07f, onClick = { onMoreInfo(media) })
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC111B33))
                        .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(50))
                        .clickable { onMoreInfo(media) }
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .testTag("tv_featured_more_info_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = "More Info",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (media.isSeries) "Episodes & Info" else "More Info",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (items.size > 1) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .tvButtonGrow(
                                shape = CircleShape,
                                focusScale = 1.08f,
                                onClick = { activeIndex = (safeIndex - 1 + items.size) % items.size }
                            )
                            .clip(CircleShape)
                            .background(Color(0xB3111B33))
                            .border(1.dp, Color(0x44FFFFFF), CircleShape)
                            .clickable { activeIndex = (safeIndex - 1 + items.size) % items.size }
                            .testTag("tv_featured_prev_slide"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous featured slide",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .tvButtonGrow(
                                shape = CircleShape,
                                focusScale = 1.08f,
                                onClick = { activeIndex = (safeIndex + 1) % items.size }
                            )
                            .clip(CircleShape)
                            .background(Color(0xB3111B33))
                            .border(1.dp, Color(0x44FFFFFF), CircleShape)
                            .clickable { activeIndex = (safeIndex + 1) % items.size }
                            .testTag("tv_featured_next_slide"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next featured slide",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // Slide indicator pills at bottom-right
        if (items.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 34.dp, bottom = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.indices.forEach { idx ->
                    val active = idx == safeIndex
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (active) 28.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) NeliPinkOrangeBrush else Brush.horizontalGradient(
                                    listOf(Color(0x66FFFFFF), Color(0x66FFFFFF))
                                )
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun TvShelfHeaderRow(
    title: String,
    count: Int,
    onOpenCategory: (() -> Unit)? = null
) {
    var seeAllFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(50))
                    .background(NeliPinkOrangeBrush)
            )
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.2.sp
            )
        }

        if (onOpenCategory != null && count > 4) {
            val pillShape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .onFocusChanged { seeAllFocused = it.isFocused || it.hasFocus }
                    .focusable()
                    .onKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp &&
                            (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                        ) {
                            onOpenCategory()
                            true
                        } else false
                    }
                    .clip(pillShape)
                    .background(if (seeAllFocused) Color.White else NeliBlackBlueElevated.copy(alpha = 0.8f))
                    .border(
                        width = if (seeAllFocused) 2.dp else 1.dp,
                        color = if (seeAllFocused) NeliPink else NeliBlackBlueBorder,
                        shape = pillShape
                    )
                    .clickable(onClick = onOpenCategory)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("tv_shelf_see_all_${title.lowercase().replace(" ", "_")}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "See All ($count)",
                    color = if (seeAllFocused) NeliBlackBlueDeep else Color(0xFFD5DEF2),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Browse $title",
                    tint = if (seeAllFocused) NeliPink else NeliWarmOrange,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun TvContinueWatchingShelfRow(
    entries: List<ContinueWatchingEntry>,
    mediaCatalog: List<MediaContent>,
    onResume: (ContinueWatchingEntry) -> Unit
) {
    val catalogById = remember(mediaCatalog) { mediaCatalog.associateBy { it.id } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvShelfHeaderRow(title = "Continue Watching", count = entries.size)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.testTag("tv_shelf_row_continue_watching")
        ) {
            items(entries, key = { it.id }) { entry ->
                val resolvedMedia = catalogById[entry.seriesId.ifBlank { entry.id }] ?: catalogById[entry.id]
                TvContinueWatchingCard(
                    entry = entry,
                    resolvedMedia = resolvedMedia,
                    onClick = { onResume(entry) }
                )
            }
        }
    }
}

@Composable
private fun TvMediaShelfRow(
    shelf: TvMediaShelf,
    onOpenCategory: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit
) {
    val visibleItems = remember(shelf.items) { shelf.items.take(24) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvShelfHeaderRow(
            title = shelf.title,
            count = shelf.items.size,
            onOpenCategory = onOpenCategory
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.testTag("tv_shelf_row_${shelf.id}")
        ) {
            itemsIndexed(visibleItems, key = { _, it -> "${shelf.id}_${it.id}" }) { idx, media ->
                if (shelf.isShortsShelf) {
                    TvShortPosterCard(
                        media = media,
                        onClick = { onSelectMedia(media) }
                    )
                } else {
                    TvLandscapeMediaCard(
                        media = media,
                        showSwahiliBadge = shelf.showSwahiliBadge,
                        rankBadge = if (shelf.isRankedTrendingShelf) idx + 1 else null,
                        onClick = { onSelectMedia(media) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TvLiveChannelShelfRow(
    title: String,
    channels: List<LiveChannel>,
    onOpenCategory: () -> Unit,
    onSelectChannel: (LiveChannel) -> Unit
) {
    val visibleChannels = remember(channels) { channels.take(24) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvShelfHeaderRow(
            title = title,
            count = channels.size,
            onOpenCategory = onOpenCategory
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.testTag("tv_shelf_row_live_tv")
        ) {
            itemsIndexed(visibleChannels, key = { _, ch -> ch.id }) { idx, channel ->
                TvLiveChannelCard(
                    channel = channel,
                    channelNumber = idx + 1,
                    onClick = { onSelectChannel(channel) }
                )
            }
        }
    }
}

private val TvScoreCardShape = RoundedCornerShape(14.dp)

@Composable
private fun TvLiveScoresShelfRow(
    matches: List<FreeLiveScoreMatch>,
    onSelectMatch: (FreeLiveScoreMatch) -> Unit
) {
    val visibleMatches = remember(matches) { matches.take(20) }
    val liveCount = remember(matches) { matches.count { it.isLive } }
    val shelfTitle = if (liveCount > 0) {
        "⚽ Live Scores ($liveCount LIVE) & Upcoming"
    } else {
        "⚽ Live Scores & Upcoming Matches"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvShelfHeaderRow(
            title = shelfTitle,
            count = matches.size,
            onOpenCategory = null
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.testTag("tv_shelf_row_live_scores")
        ) {
            items(visibleMatches, key = { "${it.leagueSlug}_${it.eventId}" }) { match ->
                TvLiveScoreMatchCard(
                    match = match,
                    onClick = { onSelectMatch(match) }
                )
            }
        }
    }
}

@Composable
private fun TvLiveScoreMatchCard(
    match: FreeLiveScoreMatch,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.055f else 1.0f,
        animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
        label = "tv_score_card_scale"
    )
    val statusColor = when {
        match.isLive -> NeliPink
        match.isEnded -> NeliGold
        else -> NeliWarmOrange
    }

    Column(
        modifier = Modifier
            .width(268.dp)
            .zIndex(if (isFocused) 14f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { state ->
                val focusedNow = state.isFocused || state.hasFocus
                if (isFocused != focusedNow) isFocused = focusedNow
            }
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp &&
                    (keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clip(TvScoreCardShape)
            .background(NeliBlackBlueElevated)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) Color.White else if (match.isLive) NeliPink.copy(alpha = 0.65f) else NeliBlackBlueBorder,
                shape = TvScoreCardShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("tv_live_score_card_${match.eventId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = match.leagueName,
                color = Color(0xFFA8B7D8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(statusColor.copy(alpha = if (match.isLive) 0.24f else 0.16f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (match.isLive) "● ${match.statusClock}" else match.statusClock,
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }

        TvLiveScoreTeamRow(
            logoUrl = match.homeLogo,
            teamName = match.homeShortName.ifBlank { match.homeTeam },
            scoreText = match.homeScore?.toString() ?: "-",
            highlight = match.isLive
        )
        TvLiveScoreTeamRow(
            logoUrl = match.awayLogo,
            teamName = match.awayShortName.ifBlank { match.awayTeam },
            scoreText = match.awayScore?.toString() ?: "-",
            highlight = match.isLive
        )
    }
}

@Composable
private fun TvLiveScoreTeamRow(
    logoUrl: String,
    teamName: String,
    scoreText: String,
    highlight: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (logoUrl.isNotBlank()) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = teamName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = teamName,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = scoreText,
            color = if (highlight) NeliPink else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black
        )
    }
}

@Composable
private fun TvExpandedCategoryGridView(
    category: TvExpandedCategoryState,
    orderedChannels: List<LiveChannel>,
    shortsPool: List<MediaContent>,
    onBack: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectShort: (MediaContent, List<MediaContent>) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(category.id) {
        runCatching { backFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
            .testTag("tv_expanded_category_${category.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .focusRequester(backFocus)
                    .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.07f, onClick = onBack)
                    .clip(RoundedCornerShape(50))
                    .background(NeliBlackBlueElevated)
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(50))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 16.dp, vertical = 9.dp)
                    .testTag("tv_expanded_category_back"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Back",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = category.title,
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black
            )

            val totalCount = if (category.liveChannels.isNotEmpty()) category.liveChannels.size else category.mediaItems.size
            Text(
                text = "$totalCount titles",
                color = NeliWarmOrange,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (category.liveChannels.isNotEmpty()) {
            val rows = remember(category.liveChannels) { category.liveChannels.chunked(4) }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                itemsIndexed(rows) { rowIdx, rowChannels ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        rowChannels.forEachIndexed { colIdx, channel ->
                            val globalNum = orderedChannels.indexOfFirst { it.id == channel.id }.let {
                                if (it >= 0) it + 1 else (rowIdx * 4 + colIdx + 1)
                            }
                            TvLiveChannelCard(
                                channel = channel,
                                channelNumber = globalNum,
                                onClick = { onSelectChannel(channel) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - rowChannels.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (category.isShorts) {
            val rows = remember(category.mediaItems) { category.mediaItems.chunked(5) }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        rowItems.forEach { item ->
                            TvShortPosterCard(
                                media = item,
                                onClick = { onSelectShort(item, shortsPool.ifEmpty { category.mediaItems }) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(5 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            val rows = remember(category.mediaItems) { category.mediaItems.chunked(4) }
            LazyColumn(
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        rowItems.forEach { media ->
                            TvLandscapeMediaCard(
                                media = media,
                                showSwahiliBadge = category.showSwahiliBadge,
                                onClick = { onSelectMedia(media) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvShortsDestinationGrid(
    shorts: List<MediaContent>,
    isLoadingMore: Boolean = false,
    onSelectShort: (MediaContent) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember(shorts) { shorts.chunked(5) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp)
            .testTag("tv_destination_shorts")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (shorts.isNotEmpty()) "Shorts (${shorts.size})" else "Shorts",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black
            )
            if (isLoadingMore) {
                CircularProgressIndicator(
                    color = NeliWarmOrange,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Loading more Shorts...",
                    color = NeliWarmOrange,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (shorts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (isLoadingMore) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = NeliWarmOrange, modifier = Modifier.size(28.dp))
                        Text(
                            text = "Loading Short Dramas...",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = "No Shorts available right now.",
                        color = Color(0xFF9AA8C7),
                        fontSize = 16.sp
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 44.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        rowItems.forEach { item ->
                            TvShortPosterCard(
                                media = item,
                                onClick = { onSelectShort(item) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(5 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLiveTvDestinationView(
    channels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryGroups = remember(channels) {
        val grouped = linkedMapOf<String, MutableList<LiveChannel>>()
        channels.forEach { ch ->
            val primaryCat = ch.categories.firstOrNull { it.isNotBlank() && !it.equals("All", true) } ?: "Live Channels"
            grouped.getOrPut(primaryCat) { mutableListOf() }.add(ch)
        }
        grouped.entries.filter { it.value.isNotEmpty() }.map { it.key to it.value.toList() }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tv_destination_live_tv"),
        contentPadding = PaddingValues(bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        if (channels.isNotEmpty()) {
            item(key = "live_all_channels") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvShelfHeaderRow(title = "All Live Channels", count = channels.size)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        itemsIndexed(channels, key = { _, ch -> "all_${ch.id}" }) { idx, channel ->
                            TvLiveChannelCard(
                                channel = channel,
                                channelNumber = idx + 1,
                                entranceIndex = idx,
                                onClick = { onSelectChannel(channel) }
                            )
                        }
                    }
                }
            }
        }

        categoryGroups.forEach { (catTitle, catChannels) ->
            item(key = "live_cat_$catTitle") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvShelfHeaderRow(title = catTitle, count = catChannels.size)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        itemsIndexed(catChannels, key = { _, it -> "${catTitle}_${it.id}" }) { idx, channel ->
                            val chNum = channels.indexOfFirst { it.id == channel.id }.let { if (it >= 0) it + 1 else 1 }
                            TvLiveChannelCard(
                                channel = channel,
                                channelNumber = chNum,
                                entranceIndex = idx,
                                onClick = { onSelectChannel(channel) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class TvCatalogPartitions(
    val movies: List<MediaContent>,
    val series: List<MediaContent>,
    val shorts: List<MediaContent>,
    val midnight: List<MediaContent>
)

private fun MediaContent.matchesGenreKeyword(vararg keywords: String): Boolean {
    val hay = buildString {
        append(genre.lowercase()).append(' ')
        subGenres.forEach { append(it.lowercase()).append(' ') }
        append(contentTypeTag.lowercase())
    }
    return keywords.any { hay.contains(it) }
}

private fun buildHomeShelves(
    movies: List<MediaContent>,
    series: List<MediaContent>,
    shorts: List<MediaContent>,
    midnight: List<MediaContent>,
    isSwahiliRegion: Boolean,
    countryName: String = ""
): List<TvMediaShelf> = buildList {
    fun addIfNotEmpty(
        id: String,
        title: String,
        list: List<MediaContent>,
        isShorts: Boolean = false,
        swBadge: Boolean = false,
        isRankedTrending: Boolean = false
    ) {
        val unique = list.distinctBy { it.id }
        if (unique.isNotEmpty()) {
            add(
                TvMediaShelf(
                    id = id,
                    title = title,
                    items = unique,
                    isShortsShelf = isShorts,
                    showSwahiliBadge = swBadge,
                    isRankedTrendingShelf = isRankedTrending
                )
            )
        }
    }

    val allGeneral = (movies + series).distinctBy { it.id }

    // Trending in [Country] Today — rendered in 16:9 widescreen backdrops (NEVER vertical posters)
    val trendingByCountry = allGeneral
        .sortedWith(
            compareByDescending<MediaContent> { if (isSwahiliRegion && (it.isSwahiliNarratedMovie || it.hasSwahiliBadge)) 1 else 0 }
                .thenByDescending { it.isTrending }
                .thenByDescending { it.viewsCount }
                .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
                .thenByDescending { it.releaseYear.toIntOrNull() ?: 0 }
        )
        .take(10)
    val trendingTitle = if (countryName.isNotBlank()) "Trending in $countryName Today" else "Top 10 Trending Today"
    addIfNotEmpty("trending_country", trendingTitle, trendingByCountry, isRankedTrending = true)

    val recommended = allGeneral
        .sortedWith(
            compareByDescending<MediaContent> { it.featured }
                .thenByDescending { it.isTrending }
                .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
                .thenByDescending { it.viewsCount }
        )
    addIfNotEmpty("recommended", "Recommended for You", recommended)

    val latestMovies = movies.sortedWith(
        compareByDescending<MediaContent> { it.newlyAvailableAtMs.coerceAtLeast(it.createdAtEpochMs) }
            .thenByDescending { it.releaseYear.toIntOrNull() ?: 0 }
    )
    addIfNotEmpty("latest_movies", "Latest Movies", latestMovies)

    val newReleases = movies.filter { (it.releaseYear.toIntOrNull() ?: 0) >= 2024 }
        .sortedByDescending { it.releaseYear.toIntOrNull() ?: 0 }
    addIfNotEmpty("new_releases", "New Releases", newReleases)

    val popularMovies = movies.sortedWith(
        compareByDescending<MediaContent> { it.isTrending }
            .thenByDescending { it.viewsCount }
            .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
    )
    addIfNotEmpty("popular_movies", "Popular Movies", popularMovies)

    addIfNotEmpty("action_movies", "Action Movies", movies.filter { it.matchesGenreKeyword("action", "war", "martial") })
    addIfNotEmpty("comedy_movies", "Comedy Movies", movies.filter { it.matchesGenreKeyword("comedy") })
    addIfNotEmpty("romance_movies", "Romance Movies", movies.filter { it.matchesGenreKeyword("romance", "romantic") })
    addIfNotEmpty("horror_movies", "Horror Movies", movies.filter { it.matchesGenreKeyword("horror", "thriller") })
    addIfNotEmpty("adventure_movies", "Adventure Movies", movies.filter { it.matchesGenreKeyword("adventure", "fantasy", "sci-fi") })
    addIfNotEmpty("animation", "Animation", allGeneral.filter { it.isAnime || it.isKids || it.matchesGenreKeyword("animation", "anime", "cartoon", "family") })

    // Strictly ONLY in Tanzania (TZ) and Kenya (KE)
    if (isSwahiliRegion) {
        val swahiliMovies = movies.filter { it.isSwahiliNarratedMovie || it.hasSwahiliBadge }
        addIfNotEmpty("swahili_movies", "Swahili Movies", swahiliMovies, swBadge = true)
    }

    val internationalMovies = movies.filter { !it.isSwahiliNarratedMovie && !it.hasSwahiliBadge }
    addIfNotEmpty("international_movies", "International Movies", internationalMovies)

    val trendingSeries = series.sortedWith(
        compareByDescending<MediaContent> { it.isTrending }
            .thenByDescending { it.featured }
            .thenByDescending { it.releaseYear.toIntOrNull() ?: 0 }
    )
    addIfNotEmpty("trending_series", "Trending Series", trendingSeries)

    val popularSeries = series.sortedWith(
        compareByDescending<MediaContent> { it.viewsCount }
            .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
    )
    addIfNotEmpty("popular_series", "Popular Series", popularSeries)

    addIfNotEmpty("shorts", "Shorts", shorts, isShorts = true)
    addIfNotEmpty("midnight", "Midnight", midnight)
}

private fun buildMovieDestinationShelves(
    movies: List<MediaContent>,
    isSwahiliRegion: Boolean,
    countryName: String = ""
): List<TvMediaShelf> = buildList {
    fun addIfNotEmpty(
        id: String,
        title: String,
        list: List<MediaContent>,
        swBadge: Boolean = false,
        isRankedTrending: Boolean = false
    ) {
        val unique = list.distinctBy { it.id }
        if (unique.isNotEmpty()) {
            add(
                TvMediaShelf(
                    id = id,
                    title = title,
                    items = unique,
                    showSwahiliBadge = swBadge,
                    isRankedTrendingShelf = isRankedTrending
                )
            )
        }
    }
    val trendingMovies = movies.sortedWith(
        compareByDescending<MediaContent> { it.isTrending }
            .thenByDescending { it.viewsCount }
            .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
    ).take(10)
    val trendingLabel = if (countryName.isNotBlank()) "Trending Movies in $countryName" else "Top 10 Trending Movies"
    addIfNotEmpty("movies_trending_country", trendingLabel, trendingMovies, isRankedTrending = true)
    addIfNotEmpty("movies_latest", "Latest Movies", movies.sortedByDescending { it.newlyAvailableAtMs.coerceAtLeast(it.createdAtEpochMs) })
    addIfNotEmpty("movies_popular", "Popular Movies", movies.sortedByDescending { it.viewsCount })
    if (isSwahiliRegion) {
        addIfNotEmpty("movies_swahili", "Swahili Movies", movies.filter { it.isSwahiliNarratedMovie || it.hasSwahiliBadge }, swBadge = true)
    }
    addIfNotEmpty("movies_action", "Action Movies", movies.filter { it.matchesGenreKeyword("action", "war") })
    addIfNotEmpty("movies_comedy", "Comedy Movies", movies.filter { it.matchesGenreKeyword("comedy") })
    addIfNotEmpty("movies_romance", "Romance Movies", movies.filter { it.matchesGenreKeyword("romance") })
    addIfNotEmpty("movies_horror", "Horror & Thriller", movies.filter { it.matchesGenreKeyword("horror", "thriller") })
    addIfNotEmpty("movies_adventure", "Adventure & Sci-Fi", movies.filter { it.matchesGenreKeyword("adventure", "sci-fi", "fantasy") })
    addIfNotEmpty("movies_animation", "Animation", movies.filter { it.isAnime || it.isKids || it.matchesGenreKeyword("animation", "anime") })
    addIfNotEmpty("movies_international", "International Movies", movies.filter { !it.isSwahiliNarratedMovie && !it.hasSwahiliBadge })
}

private fun buildSeriesDestinationShelves(
    series: List<MediaContent>,
    isSwahiliRegion: Boolean
): List<TvMediaShelf> = buildList {
    fun addIfNotEmpty(id: String, title: String, list: List<MediaContent>, swBadge: Boolean = false) {
        val unique = list.distinctBy { it.id }
        if (unique.isNotEmpty()) add(TvMediaShelf(id = id, title = title, items = unique, showSwahiliBadge = swBadge))
    }
    addIfNotEmpty("series_trending", "Trending Series", series.sortedByDescending { if (it.isTrending) 1 else 0 })
    addIfNotEmpty("series_popular", "Popular Series", series.sortedByDescending { it.viewsCount })
    if (isSwahiliRegion) {
        addIfNotEmpty("series_swahili", "Swahili Series", series.filter { it.hasSwahiliBadge }, swBadge = true)
    }
    addIfNotEmpty("series_action", "Action & Thriller Series", series.filter { it.matchesGenreKeyword("action", "thriller", "crime") })
    addIfNotEmpty("series_drama", "Drama & Romance Series", series.filter { it.matchesGenreKeyword("drama", "romance") })
    addIfNotEmpty("series_animation", "Anime & Animation", series.filter { it.isAnime || it.matchesGenreKeyword("animation", "anime") })
    addIfNotEmpty("series_all", "All Series", series)
}

private fun buildMidnightShelves(midnight: List<MediaContent>): List<TvMediaShelf> = buildList {
    if (midnight.isEmpty()) return@buildList
    add(TvMediaShelf("midnight_featured", "Midnight Spotlight", midnight.sortedByDescending { it.viewsCount }))
    val latest = midnight.sortedByDescending { it.createdAtEpochMs }
    if (latest.size > 4) {
        add(TvMediaShelf("midnight_latest", "Latest Midnight Releases", latest))
    }
}
