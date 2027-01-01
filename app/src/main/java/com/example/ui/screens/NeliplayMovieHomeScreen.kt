package com.example.ui.screens

import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import com.example.ui.components.neliFlyingCardMotion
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.R
import com.example.ads.NeliAdManager
import com.example.ads.NeliUnityBannerAd
import com.example.data.ContinueWatchingEntry
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliWatchProgressManager
import com.example.data.TmdbRepository
import com.example.data.UserLocationManager
import com.example.model.FreshnessCategory
import com.example.model.MediaContent
import com.example.security.NeliMidnightSecurityManager
import com.example.ui.components.NeliCastFilmographyDialog
import com.example.ui.components.NeliCategoryCastShowcaseSection
import com.example.ui.components.SelectedCastTarget
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliScreenSizeClass
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.theme.rememberNeliScreenProfile
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HERO_NON_ALNUM_REGEX = Regex("[^a-z0-9]")

private data class HomeComputedSectionsState(
    val hasComputedInitial: Boolean = false,
    val safeCatalog: List<MediaContent> = emptyList(),
    val matureCatalog: List<MediaContent> = emptyList(),
    val activeTabCatalog: List<MediaContent> = emptyList(),
    val becauseYouWatchedRail: com.example.data.BecauseYouWatchedRail? = null,
    val topTenTodayItems: List<MediaContent> = emptyList(),
    val heroItems: List<MediaContent> = emptyList(),
    val smartRecommendedItems: List<MediaContent> = emptyList(),
    val recentAddedItems: List<MediaContent> = emptyList(),
    val searchHintTitles: List<String> = listOf("Search Movies, Series, Shorts..."),
    val seriesSubFilters: List<String> = listOf("Popular", "TOP100"),
    val rankedSeries: List<MediaContent> = emptyList(),
    val movieSubFilters: List<String> = listOf("Popular"),
    val rankedMovies: List<MediaContent> = emptyList(),
    val animeSubFilters: List<String> = listOf("Trending", "TOP100"),
    val rankedAnime: List<MediaContent> = emptyList(),
    val swahiliItems: List<MediaContent> = emptyList(),
    val shortDramas: List<MediaContent> = emptyList(),
    val newReleases2026: List<MediaContent> = emptyList(),
    val hotReturnings2026: List<MediaContent> = emptyList(),
    val freeNowItems: List<MediaContent> = emptyList(),
    val kDramaItems: List<MediaContent> = emptyList(),
    val cDramaItems: List<MediaContent> = emptyList(),
    val actionMovieItems: List<MediaContent> = emptyList(),
    val comingSoonItems: List<MediaContent> = emptyList(),
    val quickCategoryTiles: List<Pair<String, String>> = emptyList(),
    val endlessFeedItems: List<MediaContent> = emptyList(),
    val endlessRows: List<List<MediaContent>> = emptyList(),
    val horizontalCategoryShelves: List<HorizontalCategoryShelf> = emptyList(),
    val allCategoryTabItems: List<MediaContent> = emptyList(),
    val allCategoryTabRows: List<List<MediaContent>> = emptyList()
)

private data class HomeLiveChannelsBuckets(
    val preview: List<com.example.model.LiveChannel> = emptyList(),
    val azamAndSports: List<com.example.model.LiveChannel> = emptyList(),
    val movieAndKids: List<com.example.model.LiveChannel> = emptyList(),
    val newsAndMusic: List<com.example.model.LiveChannel> = emptyList(),
    val movieTab: List<com.example.model.LiveChannel> = emptyList(),
    val kidsTab: List<com.example.model.LiveChannel> = emptyList()
)

private class HomeComputeInputs(
    val mediaCatalog: List<MediaContent>,
    val continueWatchingAll: List<ContinueWatchingEntry>,
    val continueMovies: List<ContinueWatchingEntry>,
    val watchlistIds: Set<String>,
    val userInterests: Set<String>,
    val regionInfo: com.example.data.UserRegionInfo,
    val tmdbSpotlight: TmdbRepository.TmdbTrendingSpotlight,
    val rotationSeed: Long,
    val monthlyEffectiveSeed: Long,
    val isFamilyMode: Boolean,
    val selectedTopTab: String,
    val activeLanguageFilter: String,
    val selectedSeriesFilter: String,
    val selectedMovieFilter: String,
    val selectedAnimeFilter: String,
    val selectedShortFilter: String,
    val selectedCategorySortMode: String,
    val endlessColumns: Int,
    val tasteUpdatedAtMs: Long = 0L
) {
    fun matches(other: HomeComputeInputs?): Boolean {
        if (other == null) return false
        return mediaCatalog === other.mediaCatalog &&
            continueWatchingAll === other.continueWatchingAll &&
            continueMovies === other.continueMovies &&
            watchlistIds === other.watchlistIds &&
            userInterests === other.userInterests &&
            regionInfo.countryCode == other.regionInfo.countryCode &&
            regionInfo.isSwahiliRegion == other.regionInfo.isSwahiliRegion &&
            tmdbSpotlight === other.tmdbSpotlight &&
            rotationSeed == other.rotationSeed &&
            monthlyEffectiveSeed == other.monthlyEffectiveSeed &&
            isFamilyMode == other.isFamilyMode &&
            selectedTopTab == other.selectedTopTab &&
            activeLanguageFilter == other.activeLanguageFilter &&
            selectedSeriesFilter == other.selectedSeriesFilter &&
            selectedMovieFilter == other.selectedMovieFilter &&
            selectedAnimeFilter == other.selectedAnimeFilter &&
            selectedShortFilter == other.selectedShortFilter &&
            selectedCategorySortMode == other.selectedCategorySortMode &&
            endlessColumns == other.endlessColumns &&
            tasteUpdatedAtMs == other.tasteUpdatedAtMs
    }

    fun hasSameUiFiltersAs(other: HomeComputeInputs?): Boolean {
        if (other == null) return false
        return isFamilyMode == other.isFamilyMode &&
            selectedTopTab == other.selectedTopTab &&
            activeLanguageFilter == other.activeLanguageFilter &&
            selectedSeriesFilter == other.selectedSeriesFilter &&
            selectedMovieFilter == other.selectedMovieFilter &&
            selectedAnimeFilter == other.selectedAnimeFilter &&
            selectedShortFilter == other.selectedShortFilter &&
            selectedCategorySortMode == other.selectedCategorySortMode &&
            endlessColumns == other.endlessColumns
    }
}

private object NeliHomeSectionsMemoryCache {
    @Volatile
    private var cachedState: HomeComputedSectionsState? = null

    @Volatile
    private var cachedIsFamilyMode: Boolean = false

    @Volatile
    private var lastTmdbSpotlightRefreshMs: Long = 0L

    private const val TMDB_REFRESH_COOLDOWN_MS = 5 * 60 * 1000L

    fun getInitialState(
        isFamilyMode: Boolean
    ): HomeComputedSectionsState {
        val existing = cachedState ?: return HomeComputedSectionsState()
        if (!existing.hasComputedInitial || existing.safeCatalog.isEmpty()) {
            return HomeComputedSectionsState()
        }
        // Always restore the last valid Home state on Frame 0 (respecting Family Mode)
        // so returning from Fullscreen Player or any route NEVER flashes empty N-logo skeletons.
        return if (cachedIsFamilyMode == isFamilyMode) existing else HomeComputedSectionsState()
    }

    fun save(
        inputs: HomeComputeInputs,
        state: HomeComputedSectionsState
    ) {
        if (state.hasComputedInitial && state.safeCatalog.isNotEmpty()) {
            cachedIsFamilyMode = inputs.isFamilyMode
            cachedState = state
        }
    }

    fun shouldRefreshTmdbSpotlightNow(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastTmdbSpotlightRefreshMs < TMDB_REFRESH_COOLDOWN_MS) return false
        lastTmdbSpotlightRefreshMs = now
        return true
    }
}

private object NeliLoadedArtworkCache {
    private const val MAX_ENTRIES = 600
    private val loadedUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun isLoaded(url: String): Boolean = url.isNotBlank() && loadedUrls.contains(url)

    fun markLoaded(url: String) {
        if (url.isBlank()) return
        if (loadedUrls.size >= MAX_ENTRIES) {
            loadedUrls.clear()
        }
        loadedUrls.add(url)
    }

    fun markFailed(url: String) {
        if (url.isNotBlank()) loadedUrls.remove(url)
    }
}

private fun computeHomeSectionsOffMainThread(
    mediaCatalog: List<MediaContent>,
    continueWatchingAll: List<ContinueWatchingEntry>,
    continueMovies: List<ContinueWatchingEntry>,
    watchlistIds: Set<String>,
    userInterests: Set<String>,
    regionInfo: com.example.data.UserRegionInfo,
    tmdbSpotlight: TmdbRepository.TmdbTrendingSpotlight,
    rotationSeed: Long,
    monthlyEffectiveSeed: Long,
    isFamilyMode: Boolean,
    selectedTopTab: String,
    activeLanguageFilter: String,
    selectedSeriesFilter: String,
    selectedMovieFilter: String,
    selectedAnimeFilter: String,
    selectedShortFilter: String,
    selectedCategorySortMode: String,
    endlessColumns: Int
): HomeComputedSectionsState {
    val isLightweightDedicatedTab = selectedTopTab == "ShortTV" || selectedTopTab == "Midnight" || selectedTopTab == "Swahili"

    val matureCatalog = if (isFamilyMode) {
        emptyList()
    } else {
        val allMature = mediaCatalog.filter {
            it.published && MediaContentRepository.isMidnightMedia(it)
        }
        val realMature = allMature.filter { !MediaContentRepository.isSeededLocalMidnightId(it.id) }
        if (realMature.isNotEmpty()) realMature else allMature
    }

    val safeBaseAll = mediaCatalog.filter {
        !it.isAdult &&
            it.classification != com.example.model.ContentClassification.MIDNIGHT &&
            !it.type.equals("adult", ignoreCase = true) &&
            !it.isSportsCategory &&
            it.contentTypeTag != "mature_romance" &&
            !it.rating.equals("18+", true) &&
            it.published
    }
    // Never flood Home, Hero, or shelves with unplayable Coming Soon / TMDB discovery stubs
    val safeBasePlayable = safeBaseAll.filter {
        it.hasPlayableStream && !it.isTmdbDiscoveryOnly && !it.isComingSoon
    }
    val safeBase = safeBasePlayable.ifEmpty { safeBaseAll }
    val safeCatalog = if (regionInfo.isSwahiliRegion) {
        safeBase
    } else {
        safeBase.filter { !isSwahiliNarratedItem(it) }.ifEmpty { safeBase }
    }

    val tabPool = when (selectedTopTab) {
        "Movie" -> safeCatalog.filter { it.isMovie && !it.isSeries }
        "Series", "TV" -> safeCatalog.filter { it.isSeries && !it.isVerticalShortDrama }
        "ShortTV" -> safeCatalog.filter {
            it.isVerticalShortDrama || it.isShortDrama || it.genre.contains("Short Drama", true)
        }
        "Anime" -> safeCatalog.filter {
            it.isAnime || it.genre.contains("Anime", true) || it.genre.contains("Animation", true)
        }
        "Kids" -> safeCatalog.filter {
            it.isKids || it.genre.contains("Animation", true) || it.genre.contains("Family", true) || it.genre.contains("Kids", true)
        }
        "Midnight" -> matureCatalog
        "Swahili" -> safeCatalog.filter { isSwahiliNarratedItem(it) }
        else -> safeCatalog
    }
    val activeTabCatalog = MediaContentRepository.filterCatalogByLanguage(activeLanguageFilter, tabPool)

    val becauseYouWatchedRail = if (isLightweightDedicatedTab) {
        null
    } else {
        com.example.data.NeliUserTasteEngine.buildBecauseYouWatchedRail(
            mediaCatalog = safeCatalog,
            continueWatching = continueMovies,
            limit = 14
        )
    }

    // Precompute score ONCE per item instead of recomputing inside O(N log N) comparator
    val topTenTodayItems = if (isLightweightDedicatedTab) {
        emptyList()
    } else {
        val scored = safeCatalog.mapNotNull { item ->
            if (item.isVerticalShortDrama || isSwahiliNarratedItem(item)) return@mapNotNull null
            val poster = MediaContentRepository.resolveMediaImageUrlForContent(item, isBackdrop = false)
            if (poster.isBlank()) return@mapNotNull null
            val score = (if (item.hasPlayableStream) 10_000 else 0) +
                TmdbRepository.tmdbLatestAndTrendingBoost(item, tmdbSpotlight) +
                UserLocationManager.countryAffinityScore(item, regionInfo.countryCode) +
                ((item.rating.toDoubleOrNull() ?: 6.5) * 8.0).toInt() +
                (if (item.releaseYear.startsWith("2026")) 45 else if (item.releaseYear.startsWith("2025")) 25 else 0)
            Triple(item, score, poster)
        }
        val seenPosters = HashSet<String>(24)
        val pool = scored
            .sortedByDescending { it.second }
            .mapNotNull { (item, _, poster) ->
                if (seenPosters.add("p:$poster")) item else null
            }
            .take(18)
        val rotated = if (rotationSeed > 0L && pool.size > 10) {
            MediaContentRepository.rotateMediaListForSeed(pool, rotationSeed, "top10_today")
        } else pool
        rotated.take(10)
    }

    val heroItems = when (selectedTopTab) {
        "Trending", "Movie" -> pickInternationalActionHeroMovies(
            catalog = safeCatalog,
            rotationSeed = monthlyEffectiveSeed,
            limit = 10,
            userCountryCode = regionInfo.countryCode,
            tmdbSpotlight = tmdbSpotlight,
            continueWatching = continueWatchingAll,
            watchlistIds = watchlistIds
        )
        "Midnight" -> {
            val withRealArt = activeTabCatalog.filter {
                MediaContentRepository.resolveMediaImageUrlForContent(it, isBackdrop = true).isNotBlank() ||
                    MediaContentRepository.resolveMediaImageUrlForContent(it, isBackdrop = false).isNotBlank()
            }
            (if (withRealArt.isNotEmpty()) withRealArt else activeTabCatalog)
                .sortedByDescending {
                    (it.releaseYear.take(4).toIntOrNull() ?: 0) * 10 + (it.rating.toDoubleOrNull()?.toInt() ?: 6)
                }
                .take(10)
        }
        else -> activeTabCatalog
            .filter { it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank() }
            .sortedByDescending {
                (it.releaseYear.take(4).toIntOrNull() ?: 0) * 10 + (it.rating.toDoubleOrNull()?.toInt() ?: 6)
            }
            .take(10)
    }

    val smartRecommendedItems = if (isLightweightDedicatedTab) {
        emptyList()
    } else {
        val sourcePool = if (selectedTopTab == "Trending") safeCatalog else activeTabCatalog
        buildSmartRecommendedForYou(
            catalog = sourcePool,
            continueWatching = continueWatchingAll,
            watchlistIds = watchlistIds,
            selectedInterests = userInterests,
            excludeIds = heroItems.take(3).map { it.id }.toSet(),
            userCountryCode = regionInfo.countryCode,
            tmdbSpotlight = tmdbSpotlight,
            rotationSeed = monthlyEffectiveSeed,
            limit = 16
        )
    }

    val recentPool = if (selectedTopTab == "Trending") safeCatalog else activeTabCatalog
    val recentRanked = recentPool
        .filter {
            val yr = it.releaseYear.trim().take(4).toIntOrNull() ?: 0
            yr >= 2024 || it.isComingSoon || it.newlyAvailableAtMs > 0L
        }
        .map { item ->
            val yr = item.releaseYear.trim().take(4).toIntOrNull() ?: 0
            val tier = when {
                yr >= 2026 && !item.isComingSoon -> 500
                item.isComingSoon || yr >= 2026 -> 450
                yr == 2025 -> 350
                yr == 2024 -> 250
                else -> 100
            }
            val score = tier * 1000L + (if (item.hasPlayableStream) 500L else 0L) + ((item.rating.toDoubleOrNull() ?: 0.0) * 10).toLong()
            item to score
        }
        .sortedByDescending { it.second }
        .map { it.first }
        .take(28)
    val recentAddedItems = (if (rotationSeed > 0L) {
        MediaContentRepository.rotateMediaListForSeed(recentRanked, rotationSeed, "recent_added_pull")
    } else recentRanked).take(16)

    val searchHintTitles = (heroItems + safeCatalog.take(10))
        .map { it.title.trim() }
        .filter { it.length in 3..34 }
        .distinct()
        .ifEmpty { listOf("Search Movies, Series, Shorts...") }

    val allSeries = if (isLightweightDedicatedTab) {
        emptyList()
    } else {
        safeCatalog.filter { it.isSeries && !it.isVerticalShortDrama }
            .map { item ->
                val score = (if (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank()) 100_000 else 0) +
                    (if (item.hasPlayableStream) 10_000 else 0) +
                    (if (item.releaseYear.startsWith("2026")) 30 else if (item.releaseYear.startsWith("2025")) 20 else 0) +
                    (item.rating.toDoubleOrNull()?.times(3)?.toInt() ?: 15) +
                    (if (item.tmdbId > 0L) 15 else 0)
                item to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { item ->
                val poster = item.posterUrl.ifBlank { item.backdropUrl }
                if (poster.isNotBlank()) "p:$poster" else "id:${item.id}"
            }
    }
    val seriesSubFilters = buildList {
        add("Popular")
        add("TOP100")
        if (allSeries.any { it.isAnime }) add("Anime")
        if (allSeries.any { it.production.contains("Korea", true) || it.originalLanguage.equals("ko", true) || it.productionCountries.any { c -> c.contains("Korea", true) } }) add("K-Drama")
        if (allSeries.any { it.production.contains("China", true) || it.originalLanguage.equals("zh", true) || it.productionCountries.any { c -> c.contains("China", true) } }) add("C-Drama")
        if (allSeries.any { it.production.contains("Nigeria", true) || it.production.contains("Africa", true) || it.genre.contains("Drama", true) }) add("Black Drama")
        if (allSeries.any { it.genre.contains("Action", true) }) add("Action")
        if (allSeries.any { it.genre.contains("Crime", true) }) add("Crime")
    }
    val rankedSeries = if (allSeries.isEmpty()) {
        emptyList()
    } else {
        val base = when (selectedSeriesFilter) {
            "TOP100" -> allSeries.sortedByDescending {
                (if (it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank()) 1000.0 else 0.0) +
                    (it.rating.toDoubleOrNull() ?: 6.5) * 10.0 + (if (it.tmdbId > 0L) 8.0 else 0.0)
            }
            "Anime" -> allSeries.filter { it.isAnime }
            "K-Drama" -> allSeries.filter { it.production.contains("Korea", true) || it.originalLanguage.equals("ko", true) || it.productionCountries.any { c -> c.contains("Korea", true) } }
            "C-Drama" -> allSeries.filter { it.production.contains("China", true) || it.originalLanguage.equals("zh", true) || it.productionCountries.any { c -> c.contains("China", true) } }
            "Black Drama" -> allSeries.filter { it.production.contains("Nigeria", true) || it.production.contains("South Africa", true) || it.production.contains("Africa", true) || it.genre.contains("Drama", true) }
            "Popular" -> allSeries
            else -> allSeries.filter { it.genre.contains(selectedSeriesFilter, true) }
        }.ifEmpty { allSeries }.take(24)
        (if (rotationSeed > 0L) MediaContentRepository.rotateMediaListForSeed(base, rotationSeed, "ranked_series_$selectedSeriesFilter") else base).take(12)
    }

    val allMovies = if (isLightweightDedicatedTab) {
        emptyList()
    } else {
        safeCatalog.filter { it.isMovie && !it.isSeries && !isSwahiliNarratedItem(it) }
            .map { item ->
                val score = (if (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank()) 100_000 else 0) +
                    (if (item.hasPlayableStream) 10_000 else 0) +
                    UserLocationManager.countryAffinityScore(item, regionInfo.countryCode) +
                    TmdbRepository.tmdbLatestAndTrendingBoost(item, tmdbSpotlight) +
                    (if (item.releaseYear.startsWith("2026")) 50 else if (item.releaseYear.startsWith("2025")) 30 else 0)
                item to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { item ->
                val poster = item.posterUrl.ifBlank { item.backdropUrl }
                if (poster.isNotBlank()) "p:$poster" else "id:${item.id}"
            }
    }
    val movieSubFilters = buildList {
        add("Popular")
        if (allMovies.any { it.production.contains("Nigeria", true) || it.productionCountries.any { c -> c.contains("Nigeria", true) } }) {
            add("Nollywood")
        }
        listOf("Action", "Crime", "Horror", "Romance", "Comedy", "Sci-Fi", "Thriller", "Drama").forEach { g ->
            if (allMovies.any { it.genre.contains(g, true) || it.primaryGenre.equals(g, true) }) {
                add(g)
            }
        }
    }
    val rankedMovies = if (allMovies.isEmpty()) {
        emptyList()
    } else {
        val base = when (selectedMovieFilter) {
            "Popular" -> allMovies
            "Nollywood" -> allMovies.filter { it.production.contains("Nigeria", true) || it.productionCountries.any { c -> c.contains("Nigeria", true) } }
            else -> allMovies.filter { it.genre.contains(selectedMovieFilter, true) || it.primaryGenre.equals(selectedMovieFilter, true) }
        }.ifEmpty { allMovies }.take(24)
        (if (rotationSeed > 0L) MediaContentRepository.rotateMediaListForSeed(base, rotationSeed, "ranked_movies_$selectedMovieFilter") else base).take(12)
    }

    val allAnime = if (isLightweightDedicatedTab) {
        emptyList()
    } else {
        safeCatalog.filter { it.isAnime || it.genre.contains("Anime", true) }
            .sortedWith(
                compareByDescending<MediaContent> { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }
                    .thenByDescending { it.hasPlayableStream }
                    .thenByDescending { it.rating.toDoubleOrNull() ?: 6.8 }
            )
            .distinctBy { item ->
                val poster = item.posterUrl.ifBlank { item.backdropUrl }
                if (poster.isNotBlank()) "p:$poster" else "id:${item.id}"
            }
    }
    val animeSubFilters = buildList {
        add("Trending")
        add("TOP100")
        if (allAnime.any { it.genre.contains("Action", true) || it.subGenres.any { sg -> sg.contains("Fantasy", true) } }) add("Super Power")
        listOf("Action", "Fantasy", "Adventure", "Comedy").forEach { g ->
            if (allAnime.any { it.genre.contains(g, true) || it.subGenres.any { sg -> sg.contains(g, true) } }) add(g)
        }
    }
    val rankedAnime = if (allAnime.isEmpty()) {
        emptyList()
    } else {
        val base = when (selectedAnimeFilter) {
            "Trending" -> allAnime
            "TOP100" -> allAnime.sortedByDescending { (it.rating.toDoubleOrNull() ?: 7.0) * 10 + (if (it.releaseYear.startsWith("2026")) 6 else 0) }
            "Super Power" -> allAnime.filter { it.genre.contains("Action", true) || it.subGenres.any { sg -> sg.contains("Fantasy", true) || sg.contains("Sci-Fi", true) } }
            else -> allAnime.filter { it.genre.contains(selectedAnimeFilter, true) || it.subGenres.any { sg -> sg.contains(selectedAnimeFilter, true) } }
        }.ifEmpty { allAnime }.take(24)
        (if (rotationSeed > 0L) MediaContentRepository.rotateMediaListForSeed(base, rotationSeed, "ranked_anime_$selectedAnimeFilter") else base).take(12)
    }

    val swahiliItems = if (!regionInfo.isSwahiliRegion) {
        emptyList()
    } else {
        MediaContentRepository.rotateMediaListForSeed(
            safeCatalog.filter { isSwahiliNarratedItem(it) },
            monthlyEffectiveSeed,
            "swahili_cinema"
        ).take(18)
    }

    val shortDramasBase = safeCatalog.filter {
        it.isVerticalShortDrama || it.isShortDrama || it.genre.contains("Short Drama", true)
    }
    val shortDramas = when (selectedShortFilter) {
        "Hottest" -> shortDramasBase.sortedByDescending { it.viewsCount + (it.rating.toDoubleOrNull()?.times(1000)?.toLong() ?: 0L) }
        "Latest" -> shortDramasBase.sortedByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
        else -> shortDramasBase
    }

    val newReleases2026 = if (isLightweightDedicatedTab) emptyList() else {
        val ranked = safeCatalog
            .filter { (it.releaseYear.startsWith("2026") || it.releaseDate.startsWith("2026")) && !it.isComingSoon }
            .ifEmpty { recentAddedItems }
            .sortedByDescending { (if (it.hasPlayableStream) 40 else 0) + (it.rating.toDoubleOrNull()?.times(4)?.toInt() ?: 16) }
            .take(28)
        (if (rotationSeed > 0L) MediaContentRepository.rotateMediaListForSeed(ranked, rotationSeed, "new_releases_2026") else ranked).take(14)
    }

    val hotReturnings2026 = if (isLightweightDedicatedTab) emptyList() else {
        val ranked = allSeries
            .filter { it.numberOfSeasons >= 2 || it.releaseYear.startsWith("2026") || it.releaseYear.startsWith("2025") }
            .ifEmpty { allSeries }
            .sortedByDescending { (it.numberOfSeasons * 12) + (it.rating.toDoubleOrNull()?.times(4)?.toInt() ?: 16) }
            .take(26)
        (if (rotationSeed > 0L) MediaContentRepository.rotateMediaListForSeed(ranked, rotationSeed, "hot_returnings_2026") else ranked).take(14)
    }

    val freeNowItems = if (isLightweightDedicatedTab) emptyList() else {
        MediaContentRepository.rotateMediaListForSeed(
            safeCatalog.filter { it.hasPlayableStream && !isSwahiliNarratedItem(it) },
            monthlyEffectiveSeed,
            "free_now_2026"
        ).take(14)
    }

    val kDramaItems = if (isLightweightDedicatedTab) emptyList() else {
        safeCatalog.filter {
            it.originalLanguage.equals("ko", true) ||
                it.production.contains("Korea", true) ||
                it.productionCountries.any { c -> c.contains("Korea", true) } ||
                it.providerCategoryName.contains("韩", true)
        }.sortedByDescending { (if (it.releaseYear.startsWith("2026")) 30 else 0) + (it.rating.toDoubleOrNull()?.times(3)?.toInt() ?: 15) }
            .take(14)
    }

    val cDramaItems = if (isLightweightDedicatedTab) emptyList() else {
        safeCatalog.filter {
            !it.isVerticalShortDrama && (
                it.originalLanguage.equals("zh", true) ||
                    it.production.contains("China", true) ||
                    it.productionCountries.any { c -> c.contains("China", true) }
                ) && (it.isSeries || it.genre.contains("Drama", true) || it.genre.contains("Romance", true))
        }.sortedByDescending { (if (it.releaseYear.startsWith("2026")) 30 else 0) + (it.rating.toDoubleOrNull()?.times(3)?.toInt() ?: 15) }
            .take(14)
    }

    val actionMovieItems = if (isLightweightDedicatedTab) emptyList() else {
        allMovies.filter {
            it.genre.contains("Action", true) ||
                it.primaryGenre.equals("Action", true) ||
                it.subGenres.any { g -> g.contains("Action", true) }
        }.take(14)
    }

    // Coming Soon shelf temporarily disabled on Home
    val comingSoonItems: List<MediaContent> = emptyList()

    val quickCategoryTiles = if (selectedTopTab != "Trending") {
        emptyList()
    } else {
        buildList {
            add("All" to safeCatalog.firstOrNull { it.backdropUrl.isNotBlank() }?.backdropUrl.orEmpty())
            val candidates = buildList {
                add("Hollywood")
                add("Bollywood")
                add("Nollywood")
                add("K-Drama")
                add("C-Drama")
                add("Anime")
                add("Action")
                add("Sci-Fi")
                add("Horror")
                add("Comedy")
                if (regionInfo.isSwahiliRegion && safeCatalog.any { isSwahiliNarratedItem(it) }) add("Swahili")
            }
            candidates.forEach { cat ->
                val sample = safeCatalog.firstOrNull { m ->
                    when (cat) {
                        "Hollywood" -> m.originalLanguage.equals("en", true) || m.production.contains("USA", true) || m.productionCountries.any { it.contains("United States", true) }
                        "Bollywood" -> m.originalLanguage.equals("hi", true) || m.production.contains("India", true) || m.productionCountries.any { it.contains("India", true) }
                        "Nollywood" -> m.production.contains("Nigeria", true) || m.productionCountries.any { it.contains("Nigeria", true) }
                        "K-Drama" -> m.originalLanguage.equals("ko", true) || m.production.contains("Korea", true)
                        "C-Drama" -> m.originalLanguage.equals("zh", true) || m.production.contains("China", true)
                        "Swahili" -> isSwahiliNarratedItem(m)
                        else -> m.genre.contains(cat, true) || m.primaryGenre.equals(cat, true)
                    }
                }
                if (sample != null) {
                    add(cat to (sample.backdropUrl.ifBlank { sample.posterUrl }))
                }
            }
        }
    }

    val endlessFeedItems = if (selectedTopTab == "Swahili" || selectedTopTab == "Midnight" || selectedTopTab == "ShortTV") {
        activeTabCatalog
    } else {
        val moviesFirst = UserLocationManager.prioritizeByCountry(
            MediaContentRepository.rotateMediaListForSeed(
                activeTabCatalog.filter { it.isMovie && !isSwahiliNarratedItem(it) },
                monthlyEffectiveSeed,
                "mb_endless_movies_$selectedTopTab"
            ),
            regionInfo.countryCode
        )
        val rest = MediaContentRepository.rotateMediaListForSeed(
            activeTabCatalog.filter { !it.isMovie && !isSwahiliNarratedItem(it) },
            monthlyEffectiveSeed,
            "mb_endless_rest_$selectedTopTab"
        )
        (moviesFirst + rest).distinctBy { it.id }
    }
    val endlessRows = endlessFeedItems.chunked(endlessColumns.coerceAtLeast(2))

    val horizontalCategoryShelves = if (selectedTopTab == "Trending" || selectedTopTab == "Matches" || selectedTopTab == "ShortTV") {
        emptyList()
    } else {
        buildHorizontalCategoryShelvesForTab(
            tab = selectedTopTab,
            tabCatalog = activeTabCatalog,
            safeCatalog = safeCatalog,
            matureCatalog = matureCatalog,
            swahiliItems = swahiliItems,
            kDramaItems = kDramaItems,
            cDramaItems = cDramaItems
        )
    }

    val rawCategoryTabList = when (selectedTopTab) {
        "Trending", "Matches" -> emptyList()
        "ShortTV" -> shortDramas.ifEmpty { activeTabCatalog }
        "Midnight" -> activeTabCatalog.ifEmpty { matureCatalog }
        "Swahili" -> activeTabCatalog.ifEmpty { swahiliItems }
        "Movie" -> activeTabCatalog.ifEmpty {
            safeCatalog.filter { !it.isSeries && !it.isShortDrama && !it.isVerticalShortDrama }
        }
        "Series", "TV" -> activeTabCatalog.ifEmpty {
            safeCatalog.filter { it.isSeries && !it.isShortDrama && !it.isVerticalShortDrama }
        }
        "Kids" -> activeTabCatalog.ifEmpty {
            safeCatalog.filter {
                it.genre.contains("Kids", true) ||
                    it.genre.contains("Family", true) ||
                    it.genre.contains("Animation", true) ||
                    it.genre.contains("Cartoon", true)
            }
        }
        "Anime" -> activeTabCatalog.ifEmpty {
            safeCatalog.filter {
                it.genre.contains("Anime", true) || it.genre.contains("Animation", true)
            }
        }
        else -> activeTabCatalog
    }
    val allCategoryTabItems = if (rawCategoryTabList.isEmpty()) {
        emptyList()
    } else {
        sortCatalogByYearAndTrending(rawCategoryTabList, selectedCategorySortMode)
    }
    val allCategoryTabRows = allCategoryTabItems.chunked(endlessColumns.coerceAtLeast(2))

    return HomeComputedSectionsState(
        hasComputedInitial = true,
        safeCatalog = safeCatalog,
        matureCatalog = matureCatalog,
        activeTabCatalog = activeTabCatalog,
        becauseYouWatchedRail = becauseYouWatchedRail,
        topTenTodayItems = topTenTodayItems,
        heroItems = heroItems,
        smartRecommendedItems = smartRecommendedItems,
        recentAddedItems = recentAddedItems,
        searchHintTitles = searchHintTitles,
        seriesSubFilters = seriesSubFilters,
        rankedSeries = rankedSeries,
        movieSubFilters = movieSubFilters,
        rankedMovies = rankedMovies,
        animeSubFilters = animeSubFilters,
        rankedAnime = rankedAnime,
        swahiliItems = swahiliItems,
        shortDramas = shortDramas,
        newReleases2026 = newReleases2026,
        hotReturnings2026 = hotReturnings2026,
        freeNowItems = freeNowItems,
        kDramaItems = kDramaItems,
        cDramaItems = cDramaItems,
        actionMovieItems = actionMovieItems,
        comingSoonItems = comingSoonItems,
        quickCategoryTiles = quickCategoryTiles,
        endlessFeedItems = endlessFeedItems,
        endlessRows = endlessRows,
        horizontalCategoryShelves = horizontalCategoryShelves,
        allCategoryTabItems = allCategoryTabItems,
        allCategoryTabRows = allCategoryTabRows
    )
}

/**
 * MovieBox-Style NeliPlay Home Screen in NeliPlay's Signature OLED Dark & Magenta/Cyan/Gold Palette:
 * - Top bar: NeliPlay Logo + Pill Search Bar with rotating title hint + Red Update Arrow ONLY when a new app update exists.
 * - Clean horizontal category tabs: LIVE pill, Trending, Movie, TV, ShortTV, Anime, Kids, Midnight 18+ (when Family Mode is off), Swahili (TZ/KE only).
 * - Full-bleed 2026/2025 TMDB Single-Movie Hero Banner with floating rounded poster & play info strip.
 * - Ranked Series, Movie & Anime carousels with inline genre filter chips and numbered rank badges (#1/#2/#3).
 * - Dedicated MovieBox-style ShortTV vertical card showcase tab & Categories quick tiles.
 * - Responsive endless 3/4/5-column poster grid across Phones, Tablets, and Smart TVs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeliplayMovieHomeTab(
    mediaCatalog: List<MediaContent>,
    watchlistIds: Set<String>,
    isRefreshing: Boolean,
    isTvDevice: Boolean,
    isScreenActive: Boolean = true,
    adminSmsMessage: String = "",
    onRefresh: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    onPlayMedia: (MediaContent) -> Unit,
    onToggleWatchlist: (MediaContent) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onOpenSearchDiscovery: () -> Unit,
    onOpenLiveTv: () -> Unit,
    onChannelSelected: (com.example.model.LiveChannel) -> Unit = { onOpenLiveTv() },
    onOpenStandaloneMatch: (com.example.data.LiveMatchScheduleItem) -> Unit = {},
    onOpenTeamProfile: (com.example.data.TeamProfileRequest) -> Unit = {},
    onOpenLibrary: () -> Unit,
    onOpenGenre: (String) -> Unit = { onOpenSearchDiscovery() },
    externalSelectedTopTab: String? = null,
    onExternalSelectTopTab: ((String) -> Unit)? = null,
    selectedLanguageFilter: String = "All Languages",
    onLanguageFilterSelected: ((String) -> Unit)? = null,
    homeListState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    val continueWatchingAll by NeliWatchProgressManager.continueWatching.collectAsState()
    val rotationSeed by MediaContentRepository.catalogRotationSeed.collectAsState()
    val isPhase1CatalogHydrated by com.example.data.NeliStartupSyncManager.isPhase1CatalogHydrated.collectAsState()
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val tmdbSpotlight by TmdbRepository.tmdbTrendingSpotlight.collectAsState()
    val userInterests by MediaContentRepository.userInterests.collectAsState()
    val directSponsorAds by com.example.ads.NeliDirectAdsManager.ads.collectAsState()
    val subState by com.example.data.NeliSubscriptionManager.subscriptionState.collectAsState()
    val isAdminSession by com.example.data.NeliAdminManager.isAdminSessionActive.collectAsState()
    val isAdInventoryPaused by com.example.ads.NeliAdManager.isInventoryPaused.collectAsState()
    val adPlacementCfg by com.example.ads.NeliAdManager.placementConfig.collectAsState()
    val isFamilyMode = NeliThemeManager.isFamilyModeEnabled
    val isLightMode = NeliThemeManager.isLightMode
    val screenProfile = rememberNeliScreenProfile()
    val movieHomeContext = LocalContext.current
    val categoryTabScope = rememberCoroutineScope()
    val canEmitAdsBase = !isTvDevice &&
        !subState.isActiveNow &&
        !isAdminSession &&
        !isAdInventoryPaused &&
        !com.example.ads.NeliAdManager.isRunningOnEmulator() &&
        com.example.ads.NeliAdManager.isAdsAllowed(movieHomeContext)
    val canEmitHomeBannerItem = canEmitAdsBase && adPlacementCfg.homepageBannerEnabled
    val canEmitShortsBannerItem = canEmitAdsBase && adPlacementCfg.shortsPlayerBannerEnabled

    var selectedCastTarget by remember { mutableStateOf<SelectedCastTarget?>(null) }
    var isAutoRecoveringCatalog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { MediaContentRepository.loadUserInterests(movieHomeContext) }
            if (NeliHomeSectionsMemoryCache.shouldRefreshTmdbSpotlightNow()) {
                runCatching { TmdbRepository.refreshTmdbTrendingAndLatest() }
            }
        }
    }

    LaunchedEffect(isTvDevice, mediaCatalog.size) {
        if (isTvDevice && mediaCatalog.none { it.providerName == HongniuApiService.PROVIDER_NAME }) {
            MediaContentRepository.syncLocalJsonCatalogWithTmdb(movieHomeContext, forceRefresh = false)
        }
    }

    val tasteProfile by com.example.data.NeliUserTasteEngine.tasteProfile.collectAsState()
    val continueMovies = remember(continueWatchingAll) {
        NeliWatchProgressManager.filterRecentForHomeContinueWatching(continueWatchingAll)
    }

    var localSelectedTopTab by rememberSaveable { mutableStateOf("Trending") }
    val selectedTopTab = externalSelectedTopTab ?: localSelectedTopTab
    val setSelectedTopTab: (String) -> Unit = { tab ->
        localSelectedTopTab = tab
        onExternalSelectTopTab?.invoke(tab)
    }

    var localLanguageFilter by rememberSaveable { mutableStateOf("All Languages") }
    val activeLanguageFilter = if (onLanguageFilterSelected != null) selectedLanguageFilter else localLanguageFilter
    val setActiveLanguageFilter: (String) -> Unit = { lang ->
        localLanguageFilter = lang
        onLanguageFilterSelected?.invoke(lang)
    }

    var selectedSeriesFilter by rememberSaveable { mutableStateOf("Popular") }
    var selectedMovieFilter by rememberSaveable { mutableStateOf("Popular") }
    var selectedAnimeFilter by rememberSaveable { mutableStateOf("Trending") }
    var selectedShortFilter by rememberSaveable { mutableStateOf("Latest") }
    var selectedCategorySortMode by remember(selectedTopTab) { mutableStateOf("Trending & Year") }

    // Keep top navigation tabs ALWAYS stable from frame 0 so ShortTV / Matches / Anime / Kids NEVER disappear & jump back in!
    val topTabs = remember(regionInfo.isSwahiliRegion, isFamilyMode) {
        buildList {
            add("Trending")
            add("Movie")
            add("Series")
            add("ShortTV")
            if (!isFamilyMode) add("Midnight")
            add("Matches")
            add("Anime")
            add("Kids")
            if (regionInfo.isSwahiliRegion) add("Swahili")
        }
    }

    val monthlyEffectiveSeed = remember(rotationSeed) {
        val cal = java.util.Calendar.getInstance()
        val monthBucket = cal.get(java.util.Calendar.YEAR) * 12L + cal.get(java.util.Calendar.MONTH)
        rotationSeed xor (monthBucket * 31_337L)
    }

    // Responsive 3/4/5 column endless feed
    val endlessColumns = when {
        isTvDevice || screenProfile.sizeClass == NeliScreenSizeClass.EXPANDED_TABLET -> 5
        screenProfile.sizeClass == NeliScreenSizeClass.MEDIUM_TABLET -> 4
        else -> 3
    }

    // Compute ALL heavy Home catalog sorting, scoring, ranking & shelf partitions OFF THE MAIN THREAD
    // on Dispatchers.Default. Restore the last computed Home state synchronously on Frame 0 so
    // returning from Search / Live TV / Library / Detail NEVER flashes empty N-logo skeletons,
    // and collect updates via non-cancelling conflated snapshotFlow so background search merges
    // NEVER cancel or starve in-flight Home recomputation!
    var computedSections by remember {
        mutableStateOf(
            NeliHomeSectionsMemoryCache.getInitialState(
                isFamilyMode = isFamilyMode
            )
        )
    }

    val latestComputeInputsState = rememberUpdatedState(
        HomeComputeInputs(
            mediaCatalog = mediaCatalog,
            continueWatchingAll = continueWatchingAll,
            continueMovies = continueMovies,
            watchlistIds = watchlistIds,
            userInterests = userInterests,
            regionInfo = regionInfo,
            tmdbSpotlight = tmdbSpotlight,
            rotationSeed = rotationSeed,
            monthlyEffectiveSeed = monthlyEffectiveSeed,
            isFamilyMode = isFamilyMode,
            selectedTopTab = selectedTopTab,
            activeLanguageFilter = activeLanguageFilter,
            selectedSeriesFilter = selectedSeriesFilter,
            selectedMovieFilter = selectedMovieFilter,
            selectedAnimeFilter = selectedAnimeFilter,
            selectedShortFilter = selectedShortFilter,
            selectedCategorySortMode = selectedCategorySortMode,
            endlessColumns = endlessColumns,
            tasteUpdatedAtMs = tasteProfile.updatedAtMs
        )
    )
    val latestIsScreenActiveState = rememberUpdatedState(isScreenActive)

    LaunchedEffect(Unit) {
        var lastProcessed: HomeComputeInputs? = null
        snapshotFlow { Pair(latestIsScreenActiveState.value, latestComputeInputsState.value) }
            .conflate()
            .collect { (screenActive, triggeredInputs) ->
                // Pause background Home recomputation while the user is on Live TV / Discovery / Library / Me
                if (!screenActive && computedSections.hasComputedInitial && computedSections.safeCatalog.isNotEmpty()) {
                    return@collect
                }
                if (triggeredInputs.matches(lastProcessed) &&
                    computedSections.hasComputedInitial &&
                    computedSections.safeCatalog.isNotEmpty()
                ) {
                    return@collect
                }
                // Coalesce rapid background first-install catalog updates gently (350ms) when real posters
                // are already painted, while keeping 0ms instant response when user switches tabs or filters!
                if (computedSections.hasComputedInitial &&
                    computedSections.safeCatalog.isNotEmpty() &&
                    lastProcessed != null &&
                    triggeredInputs.hasSameUiFiltersAs(lastProcessed)
                ) {
                    delay(350L)
                }
                val activeInputs = latestComputeInputsState.value
                if (activeInputs.matches(lastProcessed) &&
                    computedSections.hasComputedInitial &&
                    computedSections.safeCatalog.isNotEmpty()
                ) {
                    return@collect
                }
                val next = withContext(Dispatchers.Default) {
                    computeHomeSectionsOffMainThread(
                        mediaCatalog = activeInputs.mediaCatalog,
                        continueWatchingAll = activeInputs.continueWatchingAll,
                        continueMovies = activeInputs.continueMovies,
                        watchlistIds = activeInputs.watchlistIds,
                        userInterests = activeInputs.userInterests,
                        regionInfo = activeInputs.regionInfo,
                        tmdbSpotlight = activeInputs.tmdbSpotlight,
                        rotationSeed = activeInputs.rotationSeed,
                        monthlyEffectiveSeed = activeInputs.monthlyEffectiveSeed,
                        isFamilyMode = activeInputs.isFamilyMode,
                        selectedTopTab = activeInputs.selectedTopTab,
                        activeLanguageFilter = activeInputs.activeLanguageFilter,
                        selectedSeriesFilter = activeInputs.selectedSeriesFilter,
                        selectedMovieFilter = activeInputs.selectedMovieFilter,
                        selectedAnimeFilter = activeInputs.selectedAnimeFilter,
                        selectedShortFilter = activeInputs.selectedShortFilter,
                        selectedCategorySortMode = activeInputs.selectedCategorySortMode,
                        endlessColumns = activeInputs.endlessColumns
                    )
                }
                if (next.safeCatalog.isNotEmpty() || !computedSections.hasComputedInitial) {
                    computedSections = next
                    NeliHomeSectionsMemoryCache.save(activeInputs, next)
                }
                lastProcessed = activeInputs
            }
    }

    val safeCatalog = computedSections.safeCatalog
    val matureCatalog = computedSections.matureCatalog
    val activeTabCatalog = computedSections.activeTabCatalog
    val becauseYouWatchedRail = computedSections.becauseYouWatchedRail
    val topTenTodayItems = computedSections.topTenTodayItems
    val heroItems = computedSections.heroItems
    val smartRecommendedItems = computedSections.smartRecommendedItems
    val recentAddedItems = computedSections.recentAddedItems
    val searchHintTitles = computedSections.searchHintTitles
    val seriesSubFilters = computedSections.seriesSubFilters
    val rankedSeries = computedSections.rankedSeries
    val movieSubFilters = computedSections.movieSubFilters
    val rankedMovies = computedSections.rankedMovies
    val animeSubFilters = computedSections.animeSubFilters
    val rankedAnime = computedSections.rankedAnime
    val swahiliItems = computedSections.swahiliItems
    val shortDramas = computedSections.shortDramas
    val newReleases2026 = computedSections.newReleases2026
    val hotReturnings2026 = computedSections.hotReturnings2026
    val freeNowItems = computedSections.freeNowItems
    val kDramaItems = computedSections.kDramaItems
    val cDramaItems = computedSections.cDramaItems
    val actionMovieItems = computedSections.actionMovieItems
    val comingSoonItems = computedSections.comingSoonItems
    val quickCategoryTiles = computedSections.quickCategoryTiles
    val endlessFeedItems = computedSections.endlessFeedItems
    val endlessRows = computedSections.endlessRows
    val horizontalCategoryShelves = computedSections.horizontalCategoryShelves
    val allCategoryTabItems = computedSections.allCategoryTabItems
    val allCategoryTabRows = computedSections.allCategoryTabRows

    LaunchedEffect(matureCatalog.size) {
        if (matureCatalog.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                NeliWatchProgressManager.purgeMidnightHistory(movieHomeContext)
            }
        }
    }

    // Self-healing startup hydration for BOTH Mobile and TV: only runs if catalog is genuinely empty.
    LaunchedEffect(mediaCatalog.isEmpty(), isPhase1CatalogHydrated) {
        if (mediaCatalog.none { it.published && !it.isAdult }) {
            isAutoRecoveringCatalog = true
            try {
                withContext(Dispatchers.IO) {
                    runCatching { MediaContentRepository.initializeAndPrewarmFromCache(movieHomeContext) }
                    if (MediaContentRepository.mediaCatalog.value.none { it.published && !it.isAdult }) {
                        runCatching {
                            MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                                context = movieHomeContext,
                                forceRefresh = false
                            )
                        }
                    }
                }
            } finally {
                isAutoRecoveringCatalog = false
            }
        } else {
            isAutoRecoveringCatalog = false
        }
    }

    // Only show loading skeletons when no movies are painted yet — never keep "loading" state once titles are visible!
    val isCatalogLoading = safeCatalog.isEmpty() && (
        !computedSections.hasComputedInitial ||
            !isPhase1CatalogHydrated ||
            isAutoRecoveringCatalog ||
            isRefreshing
        )

    val tzSliderAds = remember(directSponsorAds, regionInfo.countryCode, isTvDevice, selectedTopTab) {
        if (selectedTopTab == "Midnight") {
            emptyList()
        } else {
            com.example.ads.NeliDirectAdsManager.getActiveAdsForPlacement(
                context = movieHomeContext,
                placement = com.example.ads.NeliDirectAdsManager.PLACEMENT_SLIDER,
                countryCode = regionInfo.countryCode,
                isMidnightContext = selectedTopTab == "Midnight"
            )
        }
    }
    val tzInlineBannerAd = remember(directSponsorAds, regionInfo.countryCode, isTvDevice, selectedTopTab) {
        if (isTvDevice || selectedTopTab == "Midnight" || selectedTopTab == "ShortTV") {
            null
        } else {
            com.example.ads.NeliDirectAdsManager.getActiveAdsForPlacement(
                context = movieHomeContext,
                placement = com.example.ads.NeliDirectAdsManager.PLACEMENT_BANNER,
                countryCode = regionInfo.countryCode,
                isMidnightContext = selectedTopTab == "Midnight"
            ).firstOrNull()
        }
    }

    LaunchedEffect(topTabs, selectedTopTab) {
        if (selectedTopTab !in topTabs) {
            setSelectedTopTab("Trending")
        }
    }

    LaunchedEffect(selectedTopTab, isScreenActive) {
        NeliAdManager.setMidnightContentActive(isScreenActive && selectedTopTab == "Midnight")
        NeliMidnightSecurityManager.setMidnightSensitiveUiActive(false)
        if (!isScreenActive) return@LaunchedEffect
        if (selectedTopTab == "Midnight") {
            delay(320L)
            val realCount = MediaContentRepository.mediaCatalog.value.count {
                it.published && MediaContentRepository.isMidnightMedia(it) && !MediaContentRepository.isSeededLocalMidnightId(it.id)
            }
            if (realCount < 20) {
                kotlinx.coroutines.withTimeoutOrNull(9_000L) {
                    MediaContentRepository.syncMoreMidnightPages(
                        context = movieHomeContext,
                        pagesToFetch = 3,
                        forceRefresh = false
                    )
                }
            }
        } else if (selectedTopTab == "ShortTV") {
            delay(320L)
            val currentShorts = MediaContentRepository.mediaCatalog.value.count {
                it.published && !it.isAdult && (it.isVerticalShortDrama || it.isShortDrama)
            }
            if (currentShorts < 36) {
                kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                    MediaContentRepository.syncMoreShortDramaPages(
                        context = movieHomeContext,
                        pagesToFetch = 5,
                        forceRefresh = false
                    )
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            NeliAdManager.setMidnightContentActive(false)
            NeliMidnightSecurityManager.setMidnightSensitiveUiActive(false)
        }
    }

    val livePreviewChannelsRaw by com.example.data.ChannelRepository.liveChannelsFlow.collectAsState()
    val liveBuckets by androidx.compose.runtime.produceState(
        initialValue = HomeLiveChannelsBuckets(),
        livePreviewChannelsRaw,
        regionInfo.countryCode,
        regionInfo.isTanzania
    ) {
        value = withContext(Dispatchers.Default) {
            val preview = com.example.data.ChannelRepository.deduplicateChannelsByIdentity(
                com.example.data.ChannelRepository.getPrioritizedAllChannels(livePreviewChannelsRaw)
                    .filter { com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(it) }
            )
            val azamAndSports = com.example.data.ChannelRepository.deduplicateChannelsByIdentity(
                preview.filter { ch ->
                    val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                    ch.isAzam ||
                        ch.name.contains("azam", true) ||
                        ch.name.contains("sinema zetu", true) ||
                        cat == com.example.model.WorldChannelCategory.SPORTS ||
                        ch.name.contains("sport", true) ||
                        ch.name.contains("epl", true) ||
                        ch.name.contains("football", true) ||
                        ch.name.contains("bein", true)
                }
            ).sortedByDescending { ch ->
                when {
                    ch.name.contains("azam sport", true) -> 340
                    ch.name.contains("azam one", true) -> 330
                    ch.name.contains("azam two", true) -> 320
                    ch.name.contains("sinema zetu", true) -> 310
                    ch.name.contains("super sport", true) || ch.name.contains("epl", true) -> 280
                    ch.name.contains("tv3 sport", true) -> 220
                    else -> 100
                }
            }
            val movieAndKids = preview.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.MOVIES ||
                    cat == com.example.model.WorldChannelCategory.KIDS ||
                    ch.name.contains("sinema", true) ||
                    ch.name.contains("azam one", true) ||
                    ch.name.contains("azam two", true) ||
                    ch.name.contains("kix", true) ||
                    ch.name.contains("nickelodeon", true) ||
                    ch.name.contains("mr bean", true) ||
                    ch.name.contains("mr. bean", true) ||
                    ch.name.contains("tom and jerry", true) ||
                    ch.name.contains("tiny pop", true)
            }.sortedByDescending { ch ->
                when {
                    ch.name.contains("azam one", true) || ch.name.contains("sinema zetu", true) -> 300
                    ch.name.contains("azam two", true) -> 280
                    ch.name.contains("kix", true) || ch.name.contains("nickelodeon", true) -> 240
                    else -> 100
                }
            }
            val newsAndMusic = preview.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.NEWS ||
                    cat == com.example.model.WorldChannelCategory.MUSIC ||
                    ch.name.equals("utv", true) ||
                    ch.name.contains("azam two", true) ||
                    ch.name.contains("tbc", true) ||
                    ch.name.contains("crown", true) ||
                    ch.name.contains("clown", true) ||
                    ch.name.contains("wasafi", true) ||
                    ch.name.contains("zbc", true)
            }.sortedByDescending { ch ->
                when {
                    ch.name.contains("azam", true) || ch.name.equals("utv", true) -> 300
                    ch.name.contains("tbc", true) || ch.name.contains("crown", true) || ch.name.contains("clown", true) -> 240
                    else -> 100
                }
            }
            val movieTab = preview.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.MOVIES ||
                    ch.name.contains("sinema", true) ||
                    ch.name.contains("azam one", true) ||
                    ch.name.contains("azam two", true) ||
                    ch.name.contains("kix", true)
            }.take(16)
            val kidsTab = preview.filter { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
                cat == com.example.model.WorldChannelCategory.KIDS ||
                    ch.name.contains("nickelodeon", true) ||
                    ch.name.contains("nick", true) ||
                    ch.name.contains("mr bean", true) ||
                    ch.name.contains("mr. bean", true) ||
                    ch.name.contains("tom and jerry", true) ||
                    ch.name.contains("tiny pop", true) ||
                    ch.name.contains("lego", true) ||
                    ch.name.contains("cartoon", true)
            }.take(16)
            HomeLiveChannelsBuckets(
                preview = preview,
                azamAndSports = azamAndSports,
                movieAndKids = movieAndKids,
                newsAndMusic = newsAndMusic,
                movieTab = movieTab,
                kidsTab = kidsTab
            )
        }
    }
    val livePreviewChannels = liveBuckets.preview
    val liveAzamAndSportsChannels = liveBuckets.azamAndSports
    val liveMovieAndKidsChannels = liveBuckets.movieAndKids
    val liveNewsAndMusicChannels = liveBuckets.newsAndMusic
    val liveMovieTabChannels = liveBuckets.movieTab
    val liveKidsTabChannels = liveBuckets.kidsTab

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { com.example.data.ComingSoonReminderManager.initialize(movieHomeContext) }
        }
    }
    val remindedMediaIds by com.example.data.ComingSoonReminderManager.remindedMediaIds.collectAsState()
    val notificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { _ -> }

    var isLoadingMoreEndless by remember { mutableStateOf(false) }
    var endlessExhausted by remember(selectedTopTab) { mutableStateOf(false) }

    val shouldLoadMoreEndless by remember(endlessRows.size, endlessExhausted, isLoadingMoreEndless, selectedTopTab) {
        derivedStateOf {
            if (endlessExhausted || isLoadingMoreEndless || selectedTopTab == "Swahili") {
                false
            } else {
                val layoutInfo = homeListState.layoutInfo
                val totalItems = layoutInfo.totalItemsCount
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                if (selectedTopTab == "Midnight") {
                    totalItems > 2 && lastVisible >= totalItems - 3
                } else {
                    totalItems > 5 && lastVisible >= totalItems - 4
                }
            }
        }
    }

    LaunchedEffect(shouldLoadMoreEndless, selectedTopTab) {
        if (shouldLoadMoreEndless) {
            isLoadingMoreEndless = true
            try {
                if (selectedTopTab == "Midnight") {
                    val beforeMidnight = MediaContentRepository.mediaCatalog.value.count {
                        MediaContentRepository.isMidnightMedia(it) && !MediaContentRepository.isSeededLocalMidnightId(it.id)
                    }
                    val res = kotlinx.coroutines.withTimeoutOrNull(9_000L) {
                        MediaContentRepository.syncMoreMidnightPages(
                            context = movieHomeContext,
                            pagesToFetch = 2,
                            forceRefresh = false
                        )
                    }
                    val afterMidnight = MediaContentRepository.mediaCatalog.value.count {
                        MediaContentRepository.isMidnightMedia(it) && !MediaContentRepository.isSeededLocalMidnightId(it.id)
                    }
                    if (res == null || (res.getOrDefault(0) == 0 && afterMidnight <= beforeMidnight)) {
                        endlessExhausted = true
                    }
                } else {
                    val beforeCount = MediaContentRepository.mediaCatalog.value.size
                    kotlinx.coroutines.withTimeoutOrNull(9_000L) {
                        MediaContentRepository.syncMoreHongniuPages(pagesToFetch = 1)
                    }
                    val metricsNow = HongniuApiService.pipelineMetrics.value
                    val afterCount = MediaContentRepository.mediaCatalog.value.size
                    if (metricsNow.apiPageCount > 0 && metricsNow.lastPageFetched >= metricsNow.apiPageCount && afterCount <= beforeCount) {
                        endlessExhausted = true
                    }
                }
            } finally {
                isLoadingMoreEndless = false
            }
        }
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 10.dp else maxOf(cutoutTop, statusTop, 24.dp) + 6.dp
    val pullRefreshState = rememberPullToRefreshState()

    // Pressing device Back while on Midnight / Movie / TV / ShortTV / Anime / Kids / Swahili returns cleanly to Trending
    BackHandler(enabled = isScreenActive && selectedTopTab != "Trending") {
        setSelectedTopTab("Trending")
        categoryTabScope.launch {
            homeListState.scrollToItem(0)
        }
    }

    selectedCastTarget?.let { castTarget ->
        NeliCastFilmographyDialog(
            target = castTarget,
            catalog = mediaCatalog,
            onPlayOrOpenMedia = { targetMedia ->
                selectedCastTarget = null
                onMediaSelected(targetMedia)
            },
            onDismiss = { selectedCastTarget = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("neliplay_movie_home_tab")
    ) {
        // ── Atmospheric Top Glow Canopy (hero light extending softly up behind header & tabs) ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isLightMode) {
                        Brush.verticalGradient(listOf(NeliBackground, NeliBackground))
                    } else {
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to com.example.ui.theme.NeliPink.copy(alpha = 0.26f),
                                0.48f to NeliWarmOrange.copy(alpha = 0.14f),
                                0.82f to Color(0xFF0A142E).copy(alpha = 0.65f),
                                1.0f to NeliBackground
                            )
                        )
                    }
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // ── MovieBox-Style Top Bar: Logo + Pill Search + Conditional Red Up-Arrow Update Button ──
                if (!isTvDevice) {
                    MovieBoxHomeTopHeader(
                        searchHintTitles = searchHintTitles,
                        isScreenActive = isScreenActive,
                        hasNewAppUpdate = releaseInfo.isNewUpdateAvailable,
                        topPadding = safeTop,
                        isLightMode = isLightMode,
                        onOpenSearch = onOpenSearchDiscovery,
                        onTapUpdateArrow = {
                            NeliAppUpdateManager.openInAppUpdatePopupFromHeader(movieHomeContext)
                        }
                    )
                }

                // ── MovieBox-Style Category Tab Strip (LIVE pill + Trending / Movie / TV / ShortTV / Midnight / Anime / Kids / Swahili) ──
                MovieBoxHomeCategoryTabBar(
                    tabs = topTabs,
                    selectedTab = selectedTopTab,
                    isLightMode = isLightMode,
                    onOpenLiveTv = onOpenLiveTv,
                    onSelectTab = { tab ->
                        setSelectedTopTab(tab)
                        categoryTabScope.launch {
                            homeListState.scrollToItem(0)
                        }
                    }
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                com.example.data.NeliMatchAlertsManager.syncMatchesFromGitHubAsync(
                    context = movieHomeContext,
                    forceRefresh = true
                )
                onRefresh()
            },
            state = pullRefreshState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    color = NeliMagenta,
                    containerColor = Color(0xFF0E1730),
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                state = homeListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = if (screenProfile.isTablet) 104.dp else 82.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Optional Admin Notice Banner
                if (adminSmsMessage.isNotBlank()) {
                    item(key = "movie_home_admin_notice", contentType = "notice") {
                        Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                            AdminTopSmsNotificationBanner(smsMessage = adminSmsMessage)
                        }
                    }
                }

                // ── 1. DEDICATED LIVE & UPCOMING MATCHES PAGE (opened by top LIVE pill or Matches tab) ──
                if (selectedTopTab == "Matches") {
                    item(key = "home_matches_tab_page", contentType = "matches_tab") {
                        com.example.ui.components.NeliMatchesTabPageSection(
                            channels = livePreviewChannels,
                            onSelectChannel = onChannelSelected,
                            onOpenLiveTvFallback = onOpenLiveTv,
                            onOpenStandaloneMatch = onOpenStandaloneMatch,
                            onOpenTeamProfile = onOpenTeamProfile
                        )
                    }
                } else if (selectedTopTab == "ShortTV") {
                    // ── 2. SHORT TV DEDICATED SHOWCASE (Clean horizontal ShortTV categories only) ──
                    item(key = "short_tv_vertical_hero", contentType = "short_hero") {
                        MovieBoxShortTvHeroSection(
                            shorts = shortDramas.take(8),
                            selectedFilter = selectedShortFilter,
                            onSelectFilter = { selectedShortFilter = it },
                            onOpenAllShorts = { onOpenGenre("Short Drama") },
                            onSelectShort = onMediaSelected
                        )
                    }
                    if (canEmitShortsBannerItem) {
                        item(key = "shorts_below_filters_banner", contentType = "ad_banner") {
                            NeliUnityBannerAd(
                                adTag = "shorts_below_filters_banner",
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                    }
                    val romanceShorts = shortDramas.filter {
                        it.genre.contains("Romance", true) || it.title.contains("Love", true) ||
                            it.title.contains("Marriage", true) || it.title.contains("Wife", true) ||
                            it.title.contains("Bride", true)
                    }.ifEmpty { shortDramas.take(12) }
                    val asianShorts = shortDramas.filter {
                        it.genre.contains("Asian", true) || it.genre.contains("Drama", true) ||
                            it.genre.contains("Chinese", true) || it.genre.contains("Korean", true) ||
                            it.title.contains("Emperor", true) || it.title.contains("Palace", true)
                    }.ifEmpty { shortDramas.drop(4).take(14) }
                    val ceoRevengeShorts = shortDramas.filter {
                        it.title.contains("CEO", true) || it.title.contains("Billionaire", true) ||
                            it.title.contains("Revenge", true) || it.title.contains("King", true) ||
                            it.title.contains("Boss", true) || it.title.contains("Reborn", true)
                    }.ifEmpty { shortDramas.drop(8).take(14) }

                    if (shortDramas.isNotEmpty()) {
                        item(key = "short_tv_new_arrivals", contentType = "rail") {
                            MoviePosterCarouselSection(
                                title = "🔥 Trending Short Dramas",
                                items = shortDramas.take(18),
                                actionLabel = "All >",
                                onActionClick = { onOpenGenre("Short Drama") },
                                onMediaSelected = onMediaSelected
                            )
                        }
                    }
                    if (romanceShorts.isNotEmpty()) {
                        item(key = "short_tv_romance_row", contentType = "rail") {
                            MoviePosterCarouselSection(
                                title = "💕 Romance & Passion",
                                items = romanceShorts.take(16),
                                actionLabel = "All >",
                                onActionClick = { onOpenGenre("Short Drama") },
                                onMediaSelected = onMediaSelected
                            )
                        }
                    }
                    if (asianShorts.isNotEmpty()) {
                        item(key = "short_tv_asian_land_row", contentType = "rail") {
                            MoviePosterCarouselSection(
                                title = "⭐ Asian Land",
                                items = asianShorts.take(16),
                                actionLabel = "All >",
                                onActionClick = { onOpenGenre("Short Drama") },
                                onMediaSelected = onMediaSelected
                            )
                        }
                    }
                    if (ceoRevengeShorts.isNotEmpty()) {
                        item(key = "short_tv_ceo_revenge_row", contentType = "rail") {
                            MoviePosterCarouselSection(
                                title = "👑 CEO, Billionaire & Revenge",
                                items = ceoRevengeShorts.take(16),
                                actionLabel = "All >",
                                onActionClick = { onOpenGenre("Short Drama") },
                                onMediaSelected = onMediaSelected
                            )
                        }
                    }
                    if (allCategoryTabRows.isNotEmpty()) {
                        item(key = "all_short_tv_header", contentType = "header") {
                            CategoryAllCatalogHeaderWithSort(
                                title = "All Short TV",
                                totalCount = allCategoryTabItems.size,
                                selectedSort = selectedCategorySortMode,
                                onSelectSort = { selectedCategorySortMode = it },
                                onSeeAll = { onOpenGenre("Short Drama") }
                            )
                        }
                        itemsIndexed(
                            items = allCategoryTabRows,
                            key = { idx, row -> "cat_all_ShortTV_${selectedCategorySortMode}_${idx}_${row.firstOrNull()?.id.orEmpty()}" },
                            contentType = { _, _ -> "endless_grid_row" }
                        ) { rowIdx, rowItems ->
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                if (canEmitHomeBannerItem && (rowIdx + 1) % 8 == 0) {
                                    NeliUnityBannerAd(
                                        adTag = "home_endless_banner_ShortTV_$rowIdx",
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        item(key = "short_tv_all_footer", contentType = "footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMoreEndless) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = NeliMagenta,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Loading more Short TV...",
                                            color = NeliTextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "${allCategoryTabItems.size} Short TV titles • Sorted by $selectedCategorySortMode",
                                        color = NeliTextSecondary.copy(alpha = 0.72f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                } else if (selectedTopTab != "Trending") {
                    // ── 3. HORIZONTAL CATEGORY SHELVES + FULL YEAR & TMDB TRENDING CATALOG FOR EVERY TAB ──
                    if (horizontalCategoryShelves.isNotEmpty()) {
                        itemsIndexed(
                            items = horizontalCategoryShelves,
                            key = { idx, shelf -> "cat_shelf_${selectedTopTab}_${idx}_${shelf.title}" },
                            contentType = { _, _ -> "category_horizontal_rail" }
                        ) { _, shelf ->
                            MoviePosterCarouselSection(
                                title = shelf.title,
                                items = shelf.items,
                                actionLabel = "All >",
                                onActionClick = { onOpenGenre(shelf.genreQuery) },
                                onMediaSelected = onMediaSelected
                            )
                        }

                        // Unity Banner between horizontal category shelves and the full "All <Tab>" grid (0 ads on Midnight/TV/Offline)
                        if (canEmitHomeBannerItem && selectedTopTab != "Midnight") {
                            item(key = "cat_tab_mid_banner_$selectedTopTab", contentType = "ad_banner") {
                                NeliUnityBannerAd(
                                    adTag = "home_tab_banner_$selectedTopTab",
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (allCategoryTabRows.isNotEmpty()) {
                            val allSectionTitle = when (selectedTopTab) {
                                "Movie" -> "All Movies"
                                "TV", "Series" -> "All Series"
                                "Midnight" -> "All Midnight"
                                "Anime" -> "All Anime"
                                "Kids" -> "All Kids"
                                "Swahili" -> "All Swahili"
                                else -> "All $selectedTopTab"
                            }
                            item(key = "cat_all_header_$selectedTopTab", contentType = "header") {
                                CategoryAllCatalogHeaderWithSort(
                                    title = allSectionTitle,
                                    totalCount = allCategoryTabItems.size,
                                    selectedSort = selectedCategorySortMode,
                                    onSelectSort = { selectedCategorySortMode = it },
                                    onSeeAll = { onOpenGenre(selectedTopTab) }
                                )
                            }
                            itemsIndexed(
                                items = allCategoryTabRows,
                                key = { idx, row -> "cat_all_${selectedTopTab}_${selectedCategorySortMode}_${idx}_${row.firstOrNull()?.id.orEmpty()}" },
                                contentType = { _, _ -> "endless_grid_row" }
                            ) { rowIdx, rowItems ->
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                    if (canEmitHomeBannerItem && selectedTopTab != "Midnight" && (rowIdx + 1) % 8 == 0) {
                                        NeliUnityBannerAd(
                                            adTag = "home_endless_banner_${selectedTopTab}_$rowIdx",
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                            item(key = "cat_all_footer_$selectedTopTab", contentType = "footer") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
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
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Loading more titles...",
                                                    color = NeliTextSecondary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                        endlessExhausted -> {
                                            Text(
                                                text = "All ${allCategoryTabItems.size} titles shown",
                                                color = NeliTextSecondary,
                                                fontSize = 12.sp
                                            )
                                        }
                                        else -> {
                                            Text(
                                                text = "${allCategoryTabItems.size} titles • Sorted by $selectedCategorySortMode",
                                                color = NeliTextSecondary.copy(alpha = 0.72f),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (isCatalogLoading) {
                        item(key = "tab_loading_skeleton_1", contentType = "skeleton") {
                            HomePosterSkeletonRow(title = "Loading $selectedTopTab")
                        }
                        item(key = "tab_loading_skeleton_2", contentType = "skeleton") {
                            HomePosterSkeletonRow(title = "Featured Categories")
                        }
                    } else {
                        item(key = "empty_category_tab_$selectedTopTab") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No titles available in $selectedTopTab right now",
                                    color = NeliTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(NeliLogoButtonBrush)
                                        .clickable {
                                            setSelectedTopTab("Trending")
                                            setActiveLanguageFilter("All Languages")
                                            onRefresh()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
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
                } else {
                    // ── 4. TRENDING TAB ONLY (preserved exactly as designed) ──
                    item(key = "movie_hero_carousel", contentType = "hero") {
                        MovieBoxHeroCarouselSection(
                            heroItems = heroItems,
                            directSliderAds = tzSliderAds,
                            isTvDevice = isTvDevice,
                            isInitialLoading = safeCatalog.isEmpty() && isCatalogLoading,
                            isScreenActive = isScreenActive,
                            onMediaSelected = onMediaSelected,
                            onPlayMedia = onPlayMedia
                        )
                    }

                // ── 1A-0. Compact Live & Upcoming Matches Row (auto-synced from GitHub, zero clutter) ──
                if (selectedTopTab == "Trending") {
                    item(key = "home_upcoming_matches_row", contentType = "upcoming_matches") {
                        com.example.ui.components.NeliUpcomingMatchesHomeBannerRow(
                            channels = livePreviewChannels,
                            onSelectChannel = onChannelSelected,
                            onOpenLiveTvFallback = onOpenLiveTv,
                            onSeeAllMatchesTab = {
                                setSelectedTopTab("Matches")
                                categoryTabScope.launch { homeListState.scrollToItem(0) }
                            },
                            onOpenStandaloneMatch = onOpenStandaloneMatch
                        )
                    }
                }

                // ── 1A. Interleaved Row 1 (Top below slider): Azam TV & Live Sports ──
                if (selectedTopTab == "Trending" && liveAzamAndSportsChannels.isNotEmpty()) {
                    item(key = "home_top_azam_live_section", contentType = "live_preview") {
                        MovieBoxLivePreviewSection(
                            title = "📺 Azam TV & Live Sports",
                            channels = liveAzamAndSportsChannels.take(16),
                            onOpenLiveTv = onOpenLiveTv,
                            onChannelSelected = onChannelSelected
                        )
                    }
                }

                // Loading Skeletons during fast cold sync
                if (safeCatalog.isEmpty() && isCatalogLoading) {
                    item(key = "home_loading_skeleton_1", contentType = "skeleton") {
                        HomePosterSkeletonRow(title = "Movie Rankings")
                    }
                    item(key = "home_loading_skeleton_2", contentType = "skeleton") {
                        HomePosterSkeletonRow(title = "Series Rankings")
                    }
                }

                // ── Unity Ads Banner directly below Hero Slider (Mobile/Tablet ONLY — zero ads on TV & zero blank gaps when suppressed) ──
                if (canEmitHomeBannerItem && selectedTopTab != "ShortTV" && selectedTopTab != "Midnight") {
                    item(key = "unity_home_hero_banner", contentType = "ad_banner") {
                        NeliUnityBannerAd(
                            adTag = "home_hero_banner_$selectedTopTab",
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }

                val isSeriesTab = selectedTopTab == "Series" || selectedTopTab == "TV"

                // ── 1A-2. MovieBox-Style Collapsible 4-Row Filter Matrix on Mobile Movie & Series Tabs ──
                if (!isTvDevice && (selectedTopTab == "Movie" || isSeriesTab) && activeTabCatalog.isNotEmpty()) {
                    item(key = "mb_multi_filter_matrix_$selectedTopTab", contentType = "filter_matrix") {
                        com.example.ui.components.NeliMovieBoxMultiFilterMatrix(
                            tabTitle = selectedTopTab,
                            items = activeTabCatalog,
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // Continue Watching stays exclusively on the Library / Watched page (kept off public Home feed)

                // ── 1C. Netflix-Style Personalized "Because You Watched" Rail ──
                if (becauseYouWatchedRail != null &&
                    (selectedTopTab == "Trending" || selectedTopTab == "Movie" || isSeriesTab)
                ) {
                    item(key = "home_because_you_watched_section", contentType = "because_you_watched") {
                        Box(modifier = Modifier.testTag("home_because_you_watched_rail")) {
                            MoviePosterCarouselSection(
                                title = becauseYouWatchedRail.headerTitle,
                                items = becauseYouWatchedRail.items,
                                actionLabel = "More >",
                                onActionClick = { onOpenGenre("Movies") },
                                onMediaSelected = onMediaSelected
                            )
                        }
                    }
                }

                // ── 1D. Netflix-Style "TOP 10 TODAY" Ranked Row with Oversized Rank Numerals (1..10) ──
                if (topTenTodayItems.isNotEmpty() && selectedTopTab == "Trending") {
                    item(key = "home_top_10_today_section", contentType = "top_10_today") {
                        com.example.ui.components.NeliTopTenTodayRail(
                            items = topTenTodayItems,
                            countryName = regionInfo.countryName,
                            isTvMode = isTvDevice,
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 2. Movie Rankings with Inline Filter Pills (MovieBox Screenshot 2) ──
                if (rankedMovies.isNotEmpty() && (selectedTopTab == "Trending" || selectedTopTab == "Movie")) {
                    item(key = "movie_rankings_section", contentType = "rankings") {
                        MovieBoxRankedCarouselSection(
                            title = if (selectedTopTab == "Movie") "Trending Movies" else "Movie Rankings",
                            filterChips = movieSubFilters,
                            selectedFilter = selectedMovieFilter,
                            items = rankedMovies,
                            onSelectFilter = { selectedMovieFilter = it },
                            onOpenAll = { onOpenGenre("Movies") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 2B. Interleaved Row 3 (Channel -> Movie -> Channel): Movie & Kids Live TV ──
                if (selectedTopTab == "Trending" && liveMovieAndKidsChannels.isNotEmpty()) {
                    item(key = "home_interleaved_live_movie_kids_section", contentType = "live_preview") {
                        MovieBoxLivePreviewSection(
                            title = "🎬 Movie & Kids Live TV",
                            channels = liveMovieAndKidsChannels.take(16),
                            onOpenLiveTv = onOpenLiveTv,
                            onChannelSelected = onChannelSelected
                        )
                    }
                }

                // ── 3. Series Rankings with Inline Filter Pills ──
                if (rankedSeries.isNotEmpty() && (selectedTopTab == "Trending" || isSeriesTab)) {
                    item(key = "series_rankings_section", contentType = "rankings") {
                        MovieBoxRankedCarouselSection(
                            title = if (isSeriesTab) "Trending Series" else "Series Rankings",
                            filterChips = seriesSubFilters,
                            selectedFilter = selectedSeriesFilter,
                            items = rankedSeries,
                            onSelectFilter = { selectedSeriesFilter = it },
                            onOpenAll = { onOpenGenre("Series") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                    if (canEmitHomeBannerItem && selectedTopTab != "Midnight") {
                        item(key = "unity_home_after_series_banner", contentType = "ad_banner") {
                            NeliUnityBannerAd(
                                adTag = "home_after_series_banner",
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                    }
                }

                // ── Live Movie & Series Channels inside Movie & Series tabs ──
                if (liveMovieTabChannels.isNotEmpty() && (selectedTopTab == "Movie" || isSeriesTab)) {
                    item(key = "movie_series_live_channels_section", contentType = "live_preview") {
                        MovieBoxLivePreviewSection(
                            title = "🎬 Live Movie & Series Channels",
                            channels = liveMovieTabChannels,
                            onOpenLiveTv = onOpenLiveTv,
                            onChannelSelected = onChannelSelected
                        )
                    }
                }

                // ── Live Kids & Animation Channels inside Anime & Kids tabs ──
                if (liveKidsTabChannels.isNotEmpty() && (selectedTopTab == "Kids" || selectedTopTab == "Anime")) {
                    item(key = "kids_anime_live_channels_section", contentType = "live_preview") {
                        MovieBoxLivePreviewSection(
                            title = "🧸 Kids & Animation Live TV",
                            channels = liveKidsTabChannels,
                            onOpenLiveTv = onOpenLiveTv,
                            onChannelSelected = onChannelSelected
                        )
                    }
                }

                // Categories quick tiles removed from Trending Home to keep feed tight & clutter-free

                // ── 5. New Releases 2026 (MovieBox Screenshot 3) ──
                if (newReleases2026.isNotEmpty() && selectedTopTab != "ShortTV") {
                    item(key = "new_releases_2026_section", contentType = "rail") {
                        val sectionTitle = when (selectedTopTab) {
                            "Kids" -> "New Kids Releases"
                            "Midnight" -> "Midnight 18+ Spotlight"
                            else -> "New Releases 2026"
                        }
                        MoviePosterCarouselSection(
                            title = sectionTitle,
                            items = if (selectedTopTab == "Trending") newReleases2026 else recentAddedItems,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre(if (selectedTopTab == "Trending") "Popular" else selectedTopTab) },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 5B. Interleaved Row 5 (Channel -> Movie -> Channel -> Movie): News & Music Live TV ──
                if (selectedTopTab == "Trending" && liveNewsAndMusicChannels.isNotEmpty()) {
                    item(key = "home_interleaved_live_news_music_section", contentType = "live_preview") {
                        MovieBoxLivePreviewSection(
                            title = "📰 News & Music Live TV",
                            channels = liveNewsAndMusicChannels.take(16),
                            onOpenLiveTv = onOpenLiveTv,
                            onChannelSelected = onChannelSelected
                        )
                    }
                }

                // ── Tanzania Direct Sponsor Wide Banner (Cleanly separated from Unity Ads banners) ──
                if (tzInlineBannerAd != null) {
                    item(key = "tz_direct_sponsor_banner_${tzInlineBannerAd.id}", contentType = "direct_sponsor_banner") {
                        com.example.ads.NeliDirectHomeBannerCard(
                            ad = tzInlineBannerAd,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                }

                // ── 6. Hot Returnings 2026 (MovieBox Screenshot 3) ──
                if (hotReturnings2026.isNotEmpty() && (selectedTopTab == "Trending" || isSeriesTab)) {
                    item(key = "hot_returnings_2026_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "Hot Returnings 2026",
                            items = hotReturnings2026,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre("Series") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 7. Free Now! (MovieBox Screenshot 3) ──
                if (freeNowItems.isNotEmpty() && selectedTopTab == "Trending") {
                    item(key = "free_now_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "Free Now!",
                            items = freeNowItems,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre("Movies") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 8. Smart "Picked For You" Rail (removed bulky Pick-Interest chip box to save space) ──
                if (smartRecommendedItems.isNotEmpty() && selectedTopTab != "ShortTV") {
                    item(key = "smart_recommended_for_you_section", contentType = "rail") {
                        val recTitle = if (continueWatchingAll.isNotEmpty() || watchlistIds.isNotEmpty() || userInterests.isNotEmpty()) {
                            "Recommended For You"
                        } else {
                            "Picked For You"
                        }
                        MoviePosterCarouselSection(
                            title = recTitle,
                            items = smartRecommendedItems,
                            actionLabel = "More >",
                            onActionClick = { onOpenGenre(if (selectedTopTab == "Trending") "Popular" else selectedTopTab) },
                            onMediaSelected = onMediaSelected
                        )
                    }
                    if (canEmitHomeBannerItem && selectedTopTab != "Midnight") {
                        item(key = "unity_home_after_picked_banner", contentType = "ad_banner") {
                            NeliUnityBannerAd(
                                adTag = "home_after_picked_banner_$selectedTopTab",
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }
                    }
                }

                // ── 9. Anime Rankings with Inline Filter Pills (MovieBox Screenshot 4) ──
                if (rankedAnime.isNotEmpty() && (selectedTopTab == "Trending" || selectedTopTab == "Anime")) {
                    item(key = "anime_rankings_section", contentType = "rankings") {
                        MovieBoxRankedCarouselSection(
                            title = "Anime Rankings",
                            filterChips = animeSubFilters,
                            selectedFilter = selectedAnimeFilter,
                            items = rankedAnime,
                            onSelectFilter = { selectedAnimeFilter = it },
                            onOpenAll = { onOpenGenre("Anime") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // Live TV categories are cleanly interleaved above (Azam TV -> Movies -> Movie/Kids Live -> Series/New Releases -> News/Music Live -> Movies)

                // ── 11. K-Drama Row (MovieBox Screenshot 4) ──
                if (kDramaItems.isNotEmpty() && (selectedTopTab == "Trending" || isSeriesTab)) {
                    item(key = "home_kdrama_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "K-Drama",
                            items = kDramaItems,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre("K-Drama") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 12. C-Drama Row (MovieBox Screenshot 5) ──
                if (cDramaItems.isNotEmpty() && (selectedTopTab == "Trending" || isSeriesTab)) {
                    item(key = "home_cdrama_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "C-Drama",
                            items = cDramaItems,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre("C-Drama") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 13. Action Movies Row (MovieBox Screenshot 5) ──
                if (actionMovieItems.isNotEmpty() && (selectedTopTab == "Trending" || selectedTopTab == "Movie")) {
                    item(key = "home_action_movies_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "Action Movies",
                            items = actionMovieItems,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre("Action") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 14. Trending Short Drama Row ──
                if (shortDramas.isNotEmpty() && selectedTopTab == "Trending") {
                    item(key = "home_trending_short_drama_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "Trending Short Drama",
                            items = shortDramas.take(14),
                            actionLabel = "All >",
                            onActionClick = { setSelectedTopTab("ShortTV") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // Coming Soon section hidden for now per user request

                // ── 16. Swahili Narrated Cinema (Tanzania & Kenya ONLY) ──
                if (regionInfo.isSwahiliRegion && swahiliItems.isNotEmpty() &&
                    (selectedTopTab == "Trending" || selectedTopTab == "Swahili")
                ) {
                    item(key = "swahili_cinema_section", contentType = "rail") {
                        MoviePosterCarouselSection(
                            title = "Swahili Narrated",
                            items = swahiliItems,
                            actionLabel = "All >",
                            onActionClick = { onOpenGenre("Swahili") },
                            onMediaSelected = onMediaSelected
                        )
                    }
                }

                // ── 17. Stars & Cast grouped by Category (Western / Chinese / K-Drama / Anime / All Stars) ──
                if (safeCatalog.isNotEmpty() && selectedTopTab != "ShortTV" && selectedTopTab != "Midnight") {
                    item(key = "home_category_cast_showcase", contentType = "cast_showcase") {
                        NeliCategoryCastShowcaseSection(
                            catalog = safeCatalog,
                            activeHomeTab = selectedTopTab,
                            onSelectCast = { target -> selectedCastTarget = target }
                        )
                    }
                }

                // ── 9. Endless 3/4/5-Column Poster Feed (Explore More / All ShortTV / All Midnight) ──
                if (endlessRows.isNotEmpty()) {
                    item(key = "endless_feed_header", contentType = "header") {
                        val providerTotal = HongniuApiService.syncStatus.value.totalProviderCatalogCount
                        val countLabel = if (providerTotal > safeCatalog.size && selectedTopTab == "Trending") {
                            "${"%,d".format(providerTotal)}+ titles >"
                        } else {
                            "All >"
                        }
                        MovieSectionHeader(
                            title = when (selectedTopTab) {
                                "Trending" -> "Explore More"
                                "ShortTV" -> "All Short TV"
                                else -> "All $selectedTopTab"
                            },
                            actionLabel = countLabel,
                            onActionClick = { onOpenGenre(if (selectedTopTab == "Trending") "Popular" else selectedTopTab) }
                        )
                    }

                    itemsIndexed(
                        items = endlessRows,
                        key = { idx, row -> "endless_row_${selectedTopTab}_${idx}_${row.firstOrNull()?.id.orEmpty()}" },
                        contentType = { _, _ -> "endless_grid_row" }
                    ) { rowIdx, rowItems ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                            // Lightweight Ad Banner every 8 grid rows (prevents Chromium WebView memory/ANR overload)
                            if (canEmitHomeBannerItem && selectedTopTab != "Midnight" && (rowIdx + 1) % 8 == 0) {
                                NeliUnityBannerAd(
                                    adTag = "home_endless_banner_${selectedTopTab}_$rowIdx",
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    item(key = "endless_feed_footer", contentType = "footer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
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
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Loading more titles...",
                                            color = NeliTextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                endlessExhausted -> {
                                    Text(
                                        text = "End of catalog (${endlessFeedItems.size} titles)",
                                        color = NeliTextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                else -> {
                                    val pagesSynced = HongniuApiService.pipelineMetrics.value.apiPagesFetched
                                    Text(
                                        text = if (pagesSynced > 0) {
                                            "Scroll down to load more • $pagesSynced pages synced"
                                        } else {
                                            "Scroll down to load more"
                                        },
                                        color = NeliTextSecondary.copy(alpha = 0.65f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Clean Empty / Retry State (ONLY shown after startup & sync finish with genuinely 0 items)
                if (activeTabCatalog.isEmpty() && !isCatalogLoading) {
                    item(key = "empty_movie_home") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "No titles available in $selectedTopTab right now",
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeliLogoButtonBrush)
                                    .clickable {
                                        setSelectedTopTab("Trending")
                                        setActiveLanguageFilter("All Languages")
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
    }
}

@Composable
private fun MovieBoxHomeTopHeader(
    searchHintTitles: List<String>,
    isScreenActive: Boolean,
    hasNewAppUpdate: Boolean,
    topPadding: androidx.compose.ui.unit.Dp,
    isLightMode: Boolean,
    onOpenSearch: () -> Unit,
    onTapUpdateArrow: () -> Unit
) {
    // Isolate hint rotation strictly inside the tiny top bar so the 5,000-line Home feed NEVER recomposes every 4.5s!
    var hintIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(searchHintTitles, isScreenActive) {
        if (isScreenActive && searchHintTitles.size > 1) {
            while (true) {
                delay(4_500L)
                hintIndex = (hintIndex + 1) % searchHintTitles.size
            }
        }
    }
    val searchHint = searchHintTitles.getOrElse(hintIndex) { "Search Movies, Series..." }
    val celebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
    val activeHolidayTheme = celebrationState.effectiveThemeId
    val isHolidayActive = activeHolidayTheme != com.example.celebration.CelebrationThemeId.DEFAULT
    val holidayAccent = if (isHolidayActive) Color(activeHolidayTheme.accentHex) else com.example.ui.theme.NeliPink
    val holidaySecondary = if (isHolidayActive) Color(activeHolidayTheme.secondaryHex) else NeliWarmOrange
    val searchPillBg = when {
        isLightMode -> Color(0xFFFFEDE7)
        isHolidayActive -> Color(activeHolidayTheme.bannerEndHex).copy(alpha = 0.86f)
        else -> Color(0xFF0E1730)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHolidayActive && !isLightMode) {
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(
                                Color(activeHolidayTheme.bannerStartHex).copy(alpha = 0.92f),
                                Color(activeHolidayTheme.bannerEndHex).copy(alpha = 0.45f),
                                Color.Transparent
                            )
                        )
                    )
                } else Modifier
            )
            .padding(top = topPadding, bottom = 6.dp, start = 14.dp, end = 14.dp)
            .testTag("moviebox_home_top_bar")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Dynamic NeliPlay App Logo (automatically switches to New Year / Christmas / Eid seasonal logo!)
            com.example.celebration.NeliDynamicBrandLogo(
                size = 34.dp,
                themeId = celebrationState.effectiveLogoId,
                cornerRadius = 9.dp,
                contentDescription = "NeliPlay"
            )

            // Pill Search Bar with rotating title hint & holiday-adaptive NeliPlay accents
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(searchPillBg)
                    .border(
                        width = if (isHolidayActive) 1.1.dp else 0.8.dp,
                        brush = Brush.horizontalGradient(
                            listOf(
                                holidayAccent.copy(alpha = if (isLightMode) 0.45f else 0.72f),
                                holidaySecondary.copy(alpha = if (isLightMode) 0.45f else 0.65f),
                                if (isHolidayActive) holidayAccent.copy(alpha = 0.35f) else com.example.ui.theme.NeliBlackBlueBorder
                            )
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 12.dp)
                    .testTag("home_search_bar_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = holidaySecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = searchHint,
                    color = NeliTextSecondary,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Search",
                    color = holidayAccent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

        // Red Circular Up-Arrow Button — SHOWN ONLY WHEN A NEW APP UPDATE EXISTS (48dp touch target)
        AnimatedVisibility(visible = hasNewAppUpdate) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .tvGeminiFocusable(shape = CircleShape, onClick = onTapUpdateArrow)
                    .clickable(onClick = onTapUpdateArrow)
                    .testTag("home_header_update_arrow"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE51937)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Install New App Update",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        }

        // Sleek compact holiday celebration strip (e.g., Happy New Year 2027) — visible ONLY on active holidays!
        if (isHolidayActive) {
            val activeEventName = celebrationState.activeWindow?.event?.name
            val bannerText = when {
                activeHolidayTheme == com.example.celebration.CelebrationThemeId.NEW_YEAR -> {
                    val yr = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                    "✨ Happy New Year $yr • Enjoy NeliPlay!"
                }
                !activeEventName.isNullOrBlank() -> "✨ ${activeHolidayTheme.badgeLabel} • $activeEventName"
                else -> "✨ ${activeHolidayTheme.badgeLabel} • NeliPlay Celebration"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(activeHolidayTheme.bannerStartHex),
                                Color(activeHolidayTheme.bannerEndHex),
                                Color(activeHolidayTheme.accentHex).copy(alpha = 0.28f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = holidayAccent.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("home_holiday_theme_ribbon"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = bannerText,
                    color = holidaySecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "LIVE THEME",
                    color = holidayAccent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun MovieBoxHomeCategoryTabBar(
    tabs: List<String>,
    selectedTab: String,
    isLightMode: Boolean,
    onOpenLiveTv: () -> Unit,
    onSelectTab: (String) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .testTag("movie_home_genre_chips"),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LIVE pill button above slider -> opens Live & Upcoming Matches widget page (NOT Live TV!)
        item(key = "tab_live_pill") {
            val isLiveMatchesSelected = selectedTab.equals("Matches", ignoreCase = true)
            Row(
                modifier = Modifier
                    .tvGeminiFocusable(shape = RoundedCornerShape(14.dp), onClick = { onSelectTab("Matches") })
                    .clip(RoundedCornerShape(14.dp))
                    .background(com.example.ui.theme.NeliPinkOrangeBrush)
                    .then(
                        if (isLiveMatchesSelected) {
                            Modifier.border(1.5.dp, Color.White, RoundedCornerShape(14.dp))
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelectTab("Matches") }
                    .padding(horizontal = 11.dp, vertical = 5.dp)
                    .testTag("home_tab_live_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp
                )
            }
        }

        items(tabs, key = { "top_tab_$it" }) { tab ->
            val isSelected = selectedTab.equals(tab, ignoreCase = true)
            Row(
                modifier = Modifier
                    .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onSelectTab(tab) })
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("home_genre_chip_${tab.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tab,
                    color = when {
                        isSelected && isLightMode -> Color(0xFF16101B)
                        isSelected -> Color.White
                        else -> NeliTextSecondary
                    },
                    fontSize = if (isSelected) 16.5.sp else 14.5.sp,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                )
                if (tab == "Midnight") {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFFE51937).copy(alpha = 0.22f))
                            .border(0.7.dp, Color(0xFFE51937), CircleShape)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "18",
                            color = Color(0xFFFF4D6D),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }
    }
}

private sealed interface HeroCarouselSlideEntry {
    data class MovieSlide(val media: MediaContent) : HeroCarouselSlideEntry
    data class DirectAdSlide(val ad: com.example.ads.NeliDirectAdItem) : HeroCarouselSlideEntry
}

@Composable
private fun MovieBoxHeroCarouselSection(
    heroItems: List<MediaContent>,
    directSliderAds: List<com.example.ads.NeliDirectAdItem> = emptyList(),
    isTvDevice: Boolean,
    isInitialLoading: Boolean,
    isScreenActive: Boolean = true,
    onMediaSelected: (MediaContent) -> Unit,
    onPlayMedia: (MediaContent) -> Unit
) {
    val context = LocalContext.current
    val screenProfile = rememberNeliScreenProfile()
    val heroBannerHeight = when {
        isTvDevice -> 300.dp
        screenProfile.isTablet && screenProfile.widthDp >= screenProfile.heightDp -> 345.dp
        screenProfile.isTablet -> 380.dp
        screenProfile.isSmallPhone -> 285.dp
        else -> 325.dp
    }

    val slides = remember(heroItems, directSliderAds) {
        buildList<HeroCarouselSlideEntry> {
            heroItems.forEachIndexed { idx, media ->
                add(HeroCarouselSlideEntry.MovieSlide(media))
                if (idx == 0 && directSliderAds.isNotEmpty()) {
                    directSliderAds.take(2).forEach { ad ->
                        add(HeroCarouselSlideEntry.DirectAdSlide(ad))
                    }
                }
            }
            if (heroItems.isEmpty() && directSliderAds.isNotEmpty()) {
                directSliderAds.take(2).forEach { ad ->
                    add(HeroCarouselSlideEntry.DirectAdSlide(ad))
                }
            }
        }
    }

    if (slides.isEmpty()) {
        if (isInitialLoading) {
            HeroLoadingSkeleton(modifier = Modifier.height(heroBannerHeight))
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val coroutineScope = rememberCoroutineScope()
    // Automatic smooth movie slider change every 4.5s (pauses naturally while user drags or Home is hidden)
    LaunchedEffect(pagerState, slides.size, isScreenActive) {
        if (isScreenActive && slides.size > 1) {
            while (true) {
                delay(4_500L)
                if (!pagerState.isScrollInProgress && slides.size > 1) {
                    val nextPage = (pagerState.currentPage + 1) % slides.size
                    runCatching {
                        pagerState.animateScrollToPage(
                            page = nextPage,
                            animationSpec = tween(durationMillis = 550)
                        )
                    }
                }
            }
        }
    }

    val activeSlide = slides[pagerState.currentPage.coerceIn(0, slides.lastIndex)]
    val nextSlide = if (slides.size > 1) slides[(pagerState.currentPage + 1) % slides.size] else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("movie_home_hero_carousel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroBannerHeight)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (val entry = slides[page]) {
                    is HeroCarouselSlideEntry.DirectAdSlide -> {
                        com.example.ads.NeliDirectHeroSliderSlide(
                            ad = entry.ad,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    is HeroCarouselSlideEntry.MovieSlide -> {
                        val media = entry.media
                        val isMidnightHero = MediaContentRepository.isMidnightMedia(media)
                        val artUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true)
                        val posterFallbackUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
                        val heroPrimaryClick = {
                            if (isTvDevice && media.hasPlayableStream && !media.isSeries) {
                                onPlayMedia(media)
                            } else {
                                onMediaSelected(media)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0A1124))
                                .tvGeminiFocusable(
                                    shape = RoundedCornerShape(0.dp),
                                    onClick = heroPrimaryClick
                                )
                                .clickable(onClick = heroPrimaryClick)
                        ) {
                            NeliCinemaArtworkImage(
                                mediaId = media.id,
                                primaryUrl = artUrl,
                                secondaryUrl = posterFallbackUrl,
                                isBackdrop = true,
                                contentDescription = media.title,
                                alignment = Alignment.TopCenter,
                                widthPx = if (isTvDevice) 1280 else 960,
                                heightPx = if (isTvDevice) 720 else 540,
                                useAppLogoFallback = isMidnightHero,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Ambient Pink & Orange top aura + smooth subtle Black-Blue bottom merge
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.0f to com.example.ui.theme.NeliPink.copy(alpha = 0.16f),
                                                0.18f to NeliWarmOrange.copy(alpha = 0.08f),
                                                0.48f to Color.Transparent,
                                                0.82f to NeliBackground.copy(alpha = 0.82f),
                                                1.0f to NeliBackground
                                            )
                                        )
                                    )
                            )
                        }
                    }
                }
            }

            // Graceful 60fps Flying Birds across the Hero sky canopy
            com.example.ui.components.NeliFlyingBirdsSkyOverlay(
                isActive = isScreenActive,
                isLightMode = NeliThemeManager.isLightMode,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(155.dp)
            )

            // MovieBox Overlapping Flying Info Card Strip at Bottom of Hero
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (activeSlide) {
                    is HeroCarouselSlideEntry.DirectAdSlide -> {
                        com.example.ads.NeliDirectHeroFloatingStripCard(
                            ad = activeSlide.ad,
                            modifier = Modifier
                                .weight(if (nextSlide != null && !isTvDevice) 0.84f else 1f)
                                .neliFlyingCardMotion(
                                    phaseOffset = 0.2f,
                                    amplitudeDp = 3.5f,
                                    tiltDegrees = 1.2f,
                                    isActive = isScreenActive
                                )
                        )
                    }
                    is HeroCarouselSlideEntry.MovieSlide -> {
                        val activeHero = activeSlide.media
                        MovieBoxHeroFloatingStripCard(
                            media = activeHero,
                            onClick = {
                                if (isTvDevice && activeHero.hasPlayableStream && !activeHero.isSeries) {
                                    onPlayMedia(activeHero)
                                } else {
                                    onMediaSelected(activeHero)
                                }
                            },
                            onQuickAction = {
                                if (isTvDevice && activeHero.hasPlayableStream) {
                                    onPlayMedia(activeHero)
                                } else {
                                    onMediaSelected(activeHero)
                                }
                            },
                            modifier = Modifier
                                .weight(if (nextSlide != null && !isTvDevice) 0.84f else 1f)
                                .neliFlyingCardMotion(
                                    phaseOffset = 0.2f,
                                    amplitudeDp = 3.5f,
                                    tiltDegrees = 1.2f,
                                    isActive = isScreenActive
                                )
                        )
                    }
                }
                if (nextSlide != null && !isTvDevice) {
                    // Subtle right-edge flying peek card
                    Box(
                        modifier = Modifier
                            .weight(0.16f)
                            .neliFlyingCardMotion(
                                phaseOffset = 1.8f,
                                amplitudeDp = 3.5f,
                                tiltDegrees = 1.2f,
                                isActive = isScreenActive
                            )
                            .height(66.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xF00B1328))
                            .border(1.dp, com.example.ui.theme.NeliPinkOrangeBrush, RoundedCornerShape(14.dp))
                            .clickable {
                                val targetPage = (pagerState.currentPage + 1) % slides.size
                                coroutineScope.launch {
                                    runCatching { pagerState.animateScrollToPage(targetPage) }
                                }
                            }
                            .padding(6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        when (nextSlide) {
                            is HeroCarouselSlideEntry.DirectAdSlide -> {
                                AsyncImage(
                                    model = nextSlide.ad.resolvedImageModel(),
                                    contentDescription = nextSlide.ad.advertiserName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            is HeroCarouselSlideEntry.MovieSlide -> {
                                val nextHero = nextSlide.media
                                val isMidnightPeek = MediaContentRepository.isMidnightMedia(nextHero)
                                val peekUrl = MediaContentRepository.resolveMediaImageUrlForContent(nextHero, isBackdrop = false)
                                NeliCinemaArtworkImage(
                                    mediaId = nextHero.id,
                                    primaryUrl = peekUrl,
                                    secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(nextHero, isBackdrop = true),
                                    isBackdrop = false,
                                    contentDescription = nextHero.title,
                                    widthPx = 180,
                                    heightPx = 270,
                                    useAppLogoFallback = isMidnightPeek,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Animated Auto-Slider Pill Indicators
        if (slides.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .testTag("hero_slider_indicators"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                slides.forEachIndexed { index, _ ->
                    val isSelected = index == pagerState.currentPage
                    val dotWidth by animateDpAsState(
                        targetValue = if (isSelected) 20.dp else 6.dp,
                        animationSpec = tween(durationMillis = 280),
                        label = "hero_indicator_width"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(5.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .then(
                                if (isSelected) {
                                    Modifier.background(com.example.ui.theme.NeliPinkOrangeBrush)
                                } else {
                                    Modifier.background(Color.White.copy(alpha = 0.28f))
                                }
                            )
                            .clickable {
                                coroutineScope.launch {
                                    runCatching { pagerState.animateScrollToPage(index) }
                                }
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun MovieBoxHeroFloatingStripCard(
    media: MediaContent,
    onClick: () -> Unit,
    onQuickAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isMidnightStrip = MediaContentRepository.isMidnightMedia(media)
    val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
    Row(
        modifier = modifier
            .height(66.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xF5111B33),
                        Color(0xF50A1022)
                    )
                )
            )
            .border(
                width = 1.15.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        com.example.ui.theme.NeliPink.copy(alpha = 0.78f),
                        NeliWarmOrange.copy(alpha = 0.72f),
                        com.example.ui.theme.NeliBlackBlueGlow.copy(alpha = 0.6f)
                    )
                ),
                shape = RoundedCornerShape(14.dp)
            )
            .tvGeminiFocusable(shape = RoundedCornerShape(14.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        NeliCinemaArtworkImage(
            mediaId = media.id,
            primaryUrl = posterUrl,
            secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
            isBackdrop = false,
            contentDescription = media.cleanDisplayTitle,
            widthPx = 180,
            heightPx = 270,
            useAppLogoFallback = isMidnightStrip,
            modifier = Modifier
                .width(38.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(7.dp))
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = media.cleanDisplayTitle,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (media.isSeries) Icons.Default.Tv else Icons.Default.Movie,
                    contentDescription = null,
                    tint = NeliTextSecondary,
                    modifier = Modifier.size(12.dp)
                )
                val year = media.releaseYear.take(4).ifBlank { "2026" }
                val genre = media.primaryGenre.ifBlank { "Action" }
                Text(
                    text = "| $year | $genre",
                    color = NeliTextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Brand-colored circular Play button (48.dp minimum touch target)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(34.dp)
                .clip(CircleShape)
                .background(NeliLogoButtonBrush)
                .tvGeminiFocusable(shape = CircleShape, onClick = onQuickAction)
                .clickable(onClick = onQuickAction),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Watch ${media.cleanDisplayTitle}",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MovieBoxShortTvHeroSection(
    shorts: List<MediaContent>,
    selectedFilter: String,
    onSelectFilter: (String) -> Unit,
    onOpenAllShorts: () -> Unit,
    onSelectShort: (MediaContent) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("short_tv_wave_hero_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (shorts.isNotEmpty()) {
            val initialStart = if (shorts.size >= 3) 1 else 0
            val pagerState = rememberPagerState(initialPage = initialStart, pageCount = { shorts.size })

            // Smooth automatic wave advance every 3 seconds (pauses cleanly while user drags)
            LaunchedEffect(pagerState, shorts.size) {
                if (shorts.size > 1) {
                    while (true) {
                        delay(3_000L)
                        if (!pagerState.isScrollInProgress) {
                            val nextPage = (pagerState.currentPage + 1) % shorts.size
                            runCatching {
                                pagerState.animateScrollToPage(
                                    page = nextPage,
                                    animationSpec = tween(durationMillis = 550)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = 64.dp),
                pageSpacing = 14.dp,
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(448.dp)
                    .testTag("short_tv_wave_pager")
            ) { page ->
                val item = shorts[page]
                val poster = remember(item.id, item.posterUrl, item.backdropUrl) {
                    MediaContentRepository.resolveGuaranteedMediaImageUrl(
                        item.posterUrl,
                        item.backdropUrl,
                        item.streamUrl
                    )
                }
                val imageRequest = remember(context, item.id, poster) {
                    ImageRequest.Builder(context)
                        .data(poster)
                        .size(480, 720)
                        .crossfade(false)
                        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                        .build()
                }
                val isCenterHighlight by remember(page) {
                    derivedStateOf { pagerState.currentPage == page }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(374.dp)
                        .graphicsLayer {
                            // Read pagerState offset inside graphicsLayer (draw phase) for ZERO recompositions per frame!
                            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                            val waveCos = kotlin.math.cos(pageOffset.coerceIn(-1.5f, 1.5f) * Math.PI).toFloat()
                            val waveScale = (0.90f + 0.10f * ((waveCos + 1f) * 0.5f)).coerceIn(0.88f, 1.0f)
                            val waveAlpha = (0.84f + 0.16f * ((waveCos + 1f) * 0.5f)).coerceIn(0.78f, 1.0f)
                            // Positive waveCos (center) -> dips DOWN (+28.dp); Negative waveCos (sides) -> rises UP (-24.dp)
                            val yDp = if (waveCos >= 0f) waveCos * 28f else waveCos * 24f
                            translationY = yDp * density
                            scaleX = waveScale
                            scaleY = waveScale
                            alpha = waveAlpha
                            rotationZ = (-pageOffset * 2.8f).coerceIn(-4.5f, 4.5f)
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .background(NeliSurface)
                        .border(
                            width = if (isCenterHighlight) 1.5.dp else 0.9.dp,
                            brush = if (isCenterHighlight) {
                                Brush.linearGradient(
                                    listOf(com.example.ui.theme.NeliPink, NeliWarmOrange)
                                )
                            } else {
                                Brush.linearGradient(
                                    listOf(Color.White.copy(alpha = 0.22f), Color(0xFF283A66))
                                )
                            },
                            shape = RoundedCornerShape(20.dp)
                        )
                        .tvGeminiFocusable(shape = RoundedCornerShape(20.dp), onClick = { onSelectShort(item) })
                        .clickable { onSelectShort(item) }
                        .testTag("short_wave_card_$page")
                ) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0x22080E1E),
                                    0.52f to Color.Transparent,
                                    1.0f to Color(0xEE060A16)
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp, end = 64.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.primaryGenre.isNotBlank()) {
                            Text(
                                text = item.primaryGenre,
                                color = com.example.ui.theme.NeliOrangeLight,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(NeliLogoButtonBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play Short Drama",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }

        // Latest / Hottest / All dark rounded filter tiles (MovieBox Screenshot 16)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selectedFilter == "Latest") NeliWarmOrange.copy(alpha = 0.20f) else Color(0xFF0E1730))
                    .border(
                        1.dp,
                        if (selectedFilter == "Latest") NeliWarmOrange else Color(0xFF1F2F57),
                        RoundedCornerShape(10.dp)
                    )
                    .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onSelectFilter("Latest") })
                    .clickable { onSelectFilter("Latest") }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NewReleases,
                    contentDescription = null,
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(20.dp)
                )
                Text("Latest", color = NeliTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selectedFilter == "Hottest") NeliMagenta.copy(alpha = 0.20f) else Color(0xFF0E1730))
                    .border(
                        1.dp,
                        if (selectedFilter == "Hottest") NeliMagenta else Color(0xFF1F2F57),
                        RoundedCornerShape(10.dp)
                    )
                    .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onSelectFilter("Hottest") })
                    .clickable { onSelectFilter("Hottest") }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = NeliMagenta,
                    modifier = Modifier.size(20.dp)
                )
                Text("Hottest", color = NeliTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            Box(
                modifier = Modifier
                    .width(62.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0E1730))
                    .border(1.dp, Color(0xFF1F2F57), RoundedCornerShape(10.dp))
                    .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onOpenAllShorts)
                    .clickable(onClick = onOpenAllShorts),
                contentAlignment = Alignment.Center
            ) {
                Text("All", color = NeliTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MovieBoxRankedCarouselSection(
    title: String,
    filterChips: List<String>,
    selectedFilter: String,
    items: List<MediaContent>,
    onSelectFilter: (String) -> Unit,
    onOpenAll: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MovieSectionHeader(
            title = title,
            actionLabel = "All >",
            onActionClick = onOpenAll
        )

        if (filterChips.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filterChips, key = { "${title}_chip_$it" }) { chip ->
                    val isSelected = selectedFilter.equals(chip, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) Color(0xFF262630) else Color.Transparent)
                            .border(
                                width = if (isSelected) 0.8.dp else 0.dp,
                                color = if (isSelected) NeliMagenta.copy(alpha = 0.65f) else Color.Transparent,
                                shape = RoundedCornerShape(18.dp)
                            )
                            .tvGeminiFocusable(shape = RoundedCornerShape(18.dp), onClick = { onSelectFilter(chip) })
                            .clickable { onSelectFilter(chip) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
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

        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(items, key = { _, m -> "${title}_rank_${m.id}" }) { index, media ->
                TopRankedMovieCard(
                    rank = index + 1,
                    media = media,
                    onClick = { onMediaSelected(media) }
                )
            }
        }
    }
}

@Composable
private fun MovieBoxCategoriesQuickStrip(
    tiles: List<Pair<String, String>>,
    onSelectCategory: (String) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MovieSectionHeader(
            title = "Categories",
            actionLabel = "",
            onActionClick = {}
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tiles, key = { "cat_tile_${it.first}" }) { (label, artUrl) ->
                Box(
                    modifier = Modifier
                        .width(126.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0E1730))
                        .border(0.7.dp, Color(0xFF20325A), RoundedCornerShape(10.dp))
                        .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onSelectCategory(label) })
                        .clickable { onSelectCategory(label) }
                ) {
                    if (artUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(artUrl).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xE00A1226),
                                        Color(0x99121B36)
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = label,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (label == "All") {
                            Icon(
                                imageVector = Icons.Default.FilterAlt,
                                contentDescription = "Filter all",
                                tint = NeliNeonCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroLoadingSkeleton(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "hero_skeleton")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "skeleton_alpha"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
    ) {
        NeliAppLogoArtPlaceholder(
            contentDescription = "Loading NeliPlay movies",
            isBackdrop = true,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun HomePosterSkeletonRow(title: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "row_skeleton")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse),
        label = "row_skeleton_alpha"
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            color = NeliTextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .graphicsLayer { this.alpha = alpha }
                ) {
                    NeliAppLogoArtPlaceholder(
                        contentDescription = title,
                        isBackdrop = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun MovieSectionHeader(
    title: String,
    actionLabel: String,
    onActionClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(21.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(com.example.ui.theme.NeliLogoVerticalBarBrush)
            )
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 18.5.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel.isNotBlank()) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onActionClick)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = actionLabel.removeSuffix(">").trim(),
                    color = NeliWarmOrange,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingMovieCard(
    entry: ContinueWatchingEntry,
    floatPhase: Float = 0f,
    isScreenActive: Boolean = true,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .neliFlyingCardMotion(
                phaseOffset = floatPhase,
                amplitudeDp = 3.0f,
                tiltDegrees = 1.1f,
                isActive = isScreenActive
            )
            .width(168.dp)
            .tvGeminiFocusable(shape = cardShape, onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("continue_watching_card_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(cardShape)
                .background(com.example.ui.theme.NeliBlackBlueSurface)
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            com.example.ui.theme.NeliPink.copy(alpha = 0.55f),
                            NeliWarmOrange.copy(alpha = 0.48f),
                            com.example.ui.theme.NeliBlackBlueBorder
                        )
                    ),
                    shape = cardShape
                )
        ) {
            NeliCinemaArtworkImage(
                mediaId = entry.id,
                primaryUrl = entry.posterUrl,
                secondaryUrl = "",
                isBackdrop = true,
                contentDescription = entry.title,
                widthPx = 320,
                heightPx = 200,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(com.example.ui.theme.NeliPinkOrangeBrush)
                    .border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Resume",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            val remainingMins = ((entry.durationMs - entry.lastPositionMs).coerceAtLeast(0L) / 60_000L).toInt()
            val badgeLabel = when {
                entry.durationMs > 60_000L && remainingMins >= 1 -> "${remainingMins}m left"
                else -> "${entry.progressPercent.coerceIn(1, 99)}%"
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badgeLabel,
                    color = NeliNeonCyan,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            LinearProgressIndicator(
                progress = { (entry.progressPercent / 100f).coerceIn(0.05f, 1f) },
                color = NeliMagenta,
                trackColor = Color.White.copy(alpha = 0.25f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
        Text(
            text = entry.title,
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = entry.subtitle.ifBlank { entry.genre.ifBlank { "Resume watching" } },
            color = NeliTextSecondary,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TopRankedMovieCard(
    rank: Int,
    media: MediaContent,
    onClick: () -> Unit
) {
    val isMidnightCard = MediaContentRepository.isMidnightMedia(media)
    val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
    val badgeBg = when (rank) {
        1 -> NeliMagenta
        2 -> NeliWarmOrange
        3 -> NeliGold
        else -> Color(0xCC2A2A35)
    }
    val badgeTextColor = if (rank == 3) Color.Black else Color.White

    Column(
        modifier = Modifier
            .width(122.dp)
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("top_ranked_card_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF15151C))
        ) {
            NeliCinemaArtworkImage(
                mediaId = media.id,
                primaryUrl = posterUrl,
                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                isBackdrop = false,
                contentDescription = media.title,
                widthPx = 240,
                heightPx = 360,
                useAppLogoFallback = isMidnightCard,
                modifier = Modifier.fillMaxSize()
            )
            // MovieBox Top-Left Crisp Numbered Rank Badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomEnd = 8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "$rank",
                    color = badgeTextColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black
                )
            }
            val langBadgeText = when {
                isSwahiliNarratedItem(media) -> "Swahili"
                media.originalLanguage.equals("en", true) ||
                    media.playbackSources.any { it.audioLanguage.contains("English", true) } -> "English"
                else -> ""
            }
            if (langBadgeText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = langBadgeText,
                        color = if (langBadgeText == "Swahili") NeliGold else Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MovieSectionHeader(
            title = title,
            actionLabel = actionLabel,
            onActionClick = onActionClick
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
    val isMidnightCard = MediaContentRepository.isMidnightMedia(media)
    val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
    Column(
        modifier = modifier
            .width(120.dp)
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("movie_poster_card_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF15151C))
        ) {
            NeliCinemaArtworkImage(
                mediaId = media.id,
                primaryUrl = posterUrl,
                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                isBackdrop = false,
                contentDescription = media.title,
                widthPx = 240,
                heightPx = 360,
                useAppLogoFallback = isMidnightCard,
                modifier = Modifier.fillMaxSize()
            )

            // Subtle 18+ Badge in Upper-Right Corner for Midnight items (no lock gate)
            val isMidnightBadge = media.contentTypeTag == "mature_romance" || media.isAdult || media.rating.equals("18+", true)
            if (isMidnightBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(0.8.dp, Color(0xFFE51937), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "18+",
                        color = Color(0xFFFF4D6D),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            if (media.hasSwahiliBadge && !isMidnightCard) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(NeliMagenta.copy(alpha = 0.92f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "SWAHILI",
                        color = Color.White,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            val ratingNum = media.rating.toDoubleOrNull()
            if (ratingNum != null && ratingNum > 0.0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = NeliGold,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = "%.1f".format(ratingNum),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            text = media.cleanDisplayTitle,
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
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
    val isMidnightCard = MediaContentRepository.isMidnightMedia(media)
    val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
    Column(
        modifier = modifier
            .tvGeminiFocusable(shape = RoundedCornerShape(9.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("endless_movie_card_${media.id}"),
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
                mediaId = media.id,
                primaryUrl = posterUrl,
                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                isBackdrop = false,
                contentDescription = media.title,
                widthPx = 240,
                heightPx = 360,
                useAppLogoFallback = isMidnightCard,
                modifier = Modifier.fillMaxSize()
            )
            if (isMidnightCard) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(0.8.dp, Color(0xFFE51937), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "18+",
                        color = Color(0xFFFF4D6D),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            val freshness = remember(media.id, media.releaseYear, media.newlyAvailableAtMs, media.lastSyncedAtMs) {
                MediaContentRepository.classifyFreshness(media)
            }
            val cornerTag = when {
                isSwahiliNarratedItem(media) -> "SW"
                freshness == FreshnessCategory.NEW_RELEASE -> media.releaseYear.take(4).ifBlank { "NEW" }
                freshness == FreshnessCategory.NEWLY_AVAILABLE -> "ADDED"
                media.isSeries -> "TV"
                else -> ""
            }
            if (cornerTag.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            when (cornerTag) {
                                "ADDED" -> NeliNeonCyan.copy(alpha = 0.85f)
                                "SW", "TV" -> Color.Black.copy(alpha = 0.72f)
                                else -> NeliMagenta
                            }
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = cornerTag,
                        color = when (cornerTag) {
                            "SW" -> NeliGold
                            "ADDED" -> Color.Black
                            else -> Color.White
                        },
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            if (media.availableVersionCount > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.76f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${media.availableVersionCount}v",
                        color = NeliNeonCyan,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            text = media.title,
            color = NeliTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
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
 * Picks Hero Slider movies dynamically refreshed by TMDB latest/trending metadata + the user's country:
 * 1. Strictly prioritizes **Single Movies** (`isMovie && !isSeries`) available in the app catalog.
 * 2. Strictly prioritizes **current & latest 2026 and 2025 releases** (TMDB-verified / trending 2026 ->
 *    other in-app 2026 -> TMDB-verified / trending 2025 -> other in-app 2025 -> fallback in-app single movies).
 * 3. Excludes Swahili narrated movies (which appear in dedicated TZ/KE rows), sports VOD, and adult content.
 */
internal fun pickInternationalActionHeroMovies(
    catalog: List<MediaContent>,
    rotationSeed: Long,
    limit: Int = 10,
    userCountryCode: String = "",
    tmdbSpotlight: TmdbRepository.TmdbTrendingSpotlight = TmdbRepository.tmdbTrendingSpotlight.value,
    continueWatching: List<ContinueWatchingEntry> = emptyList(),
    watchlistIds: Set<String> = emptySet()
): List<MediaContent> {
    val nonSwahiliApiAll = catalog.filter {
        !it.isAdult &&
            !it.isSportsCategory &&
            it.contentTypeTag != "mature_romance" &&
            !it.rating.equals("18+", ignoreCase = true) &&
            it.published &&
            !isSwahiliNarratedItem(it)
    }
    // Strictly prefer immediately playable movies so unplayable Coming Soon TMDB stubs NEVER hijack the Hero slider
    val nonSwahiliPlayable = nonSwahiliApiAll.filter {
        it.hasPlayableStream && !it.isTmdbDiscoveryOnly && !it.isComingSoon
    }
    val nonSwahiliApi = nonSwahiliPlayable.ifEmpty { nonSwahiliApiAll }
    val withArt = nonSwahiliApi.filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }
    val allEligible = (withArt.ifEmpty { nonSwahiliApi }).distinctBy { it.id }
    if (allEligible.isEmpty()) return emptyList()

    val singleMoviesOnly = allEligible.filter { it.isMovie && !it.isSeries }
    val pool = singleMoviesOnly.ifEmpty { allEligible }

    val westernTokens = setOf("usa", "us", "uk", "united states", "united kingdom", "canada", "australia", "europe", "france", "germany", "spain", "english", "en")
    val actionTokens = setOf("action", "thriller", "sci-fi", "adventure", "crime", "war")

    // Personal genre affinity from watch history & watchlist to subtly personalize hero ordering
    val preferredGenres = mutableMapOf<String, Int>()
    continueWatching.forEach { cw ->
        cw.genre.split(",", "/", "|", "•").map { it.trim().lowercase() }.filter { it.length >= 3 }.forEach { g ->
            preferredGenres[g] = (preferredGenres[g] ?: 0) + 2
        }
    }
    catalog.filter { it.id in watchlistIds }.forEach { saved ->
        "${saved.primaryGenre},${saved.genre}".split(",", "/", "|").map { it.trim().lowercase() }.filter { it.length >= 3 }.forEach { g ->
            preferredGenres[g] = (preferredGenres[g] ?: 0) + 3
        }
    }

    val normalizedCountry = userCountryCode.trim().uppercase()
    val countrySalt = if (normalizedCountry.isNotBlank()) "country_$normalizedCountry" else "global"

    fun isTmdbVerifiedOrTrending(item: MediaContent): Boolean {
        if (item.tmdbId > 0L) return true
        val normTitle = item.title.lowercase().replace(HERO_NON_ALNUM_REGEX, "")
        return normTitle.isNotBlank() && normTitle in tmdbSpotlight.trendingNormalizedTitles
    }

    fun scoreHeroCandidate(item: MediaContent): Int {
        var score = 0
        score += UserLocationManager.countryAffinityScore(item, normalizedCountry)
        score += TmdbRepository.tmdbLatestAndTrendingBoost(item, tmdbSpotlight)
        if (item.isMovie && !item.isSeries) score += 120
        val genreLower = "${item.primaryGenre} ${item.genre}".lowercase()
        val prodLower = "${item.production} ${item.productionCountries.joinToString(" ")} ${item.originalLanguage}".lowercase()
        if (actionTokens.any { genreLower.contains(it) }) score += 35
        if (westernTokens.any { prodLower.contains(it) }) score += 25
        // Personal taste boost (capped so 2026/2025 TMDB latest single movies still lead)
        val personalAffinity = preferredGenres.entries.sumOf { (g, weight) ->
            if (genreLower.contains(g)) weight * 6 else 0
        }.coerceAtMost(45)
        score += personalAffinity
        if (item.title.any { it in 'A'..'Z' || it in 'a'..'z' } && item.title.none { it.code in 0x4E00..0x9FFF }) {
            score += 20
        }
        if (item.backdropUrl.isNotBlank()) score += 12
        return score
    }

    val tier2026Tmdb = mutableListOf<Pair<MediaContent, Int>>()
    val tier2026App = mutableListOf<Pair<MediaContent, Int>>()
    val tier2025Tmdb = mutableListOf<Pair<MediaContent, Int>>()
    val tier2025App = mutableListOf<Pair<MediaContent, Int>>()
    val tierOlderFallback = mutableListOf<Pair<MediaContent, Int>>()

    pool.forEach { item ->
        val year = item.releaseYear.trim().take(4).toIntOrNull() ?: 0
        val isTmdb = isTmdbVerifiedOrTrending(item)
        val entry = item to scoreHeroCandidate(item)
        when {
            year >= 2026 && isTmdb -> tier2026Tmdb.add(entry)
            year >= 2026 -> tier2026App.add(entry)
            year == 2025 && isTmdb -> tier2025Tmdb.add(entry)
            year == 2025 -> tier2025App.add(entry)
            else -> tierOlderFallback.add(entry)
        }
    }

    fun rankAndRotateTier(entries: List<Pair<MediaContent, Int>>, tierSalt: String): List<MediaContent> {
        if (entries.isEmpty()) return emptyList()
        val sorted = entries.sortedByDescending { it.second }.map { it.first }
        if (sorted.size <= 3) return sorted
        val topLead = sorted.take(3)
        val rotatedRest = MediaContentRepository.rotateMediaListForSeed(
            sorted.drop(3),
            rotationSeed,
            "hero_${tierSalt}_$countrySalt"
        )
        return topLead + rotatedRest
    }

    val ordered = buildList {
        addAll(rankAndRotateTier(tier2026Tmdb, "2026_tmdb"))
        addAll(rankAndRotateTier(tier2026App, "2026_app"))
        addAll(rankAndRotateTier(tier2025Tmdb, "2025_tmdb"))
        addAll(rankAndRotateTier(tier2025App, "2025_app"))
        if (size < limit) {
            addAll(rankAndRotateTier(tierOlderFallback, "fallback"))
        }
    }.distinctBy { it.id }

    return ordered.take(limit)
}

/**
 * Smart Personalized Recommendation System for NeliPlay:
 * Scores catalog titles by combining:
 * 1. User Watch History & Watchlist genre, language, and movie/series format affinity
 * 2. 2026 & 2025 TMDB trending & freshness boost
 * 3. User regional country affinity
 * 4. Quality rating + anti-repetition (excludes already watched/hero top items) + genre diversity cap
 */
internal fun buildSmartRecommendedForYou(
    catalog: List<MediaContent>,
    continueWatching: List<ContinueWatchingEntry>,
    watchlistIds: Set<String>,
    excludeIds: Set<String> = emptySet(),
    userCountryCode: String = "",
    tmdbSpotlight: TmdbRepository.TmdbTrendingSpotlight = TmdbRepository.tmdbTrendingSpotlight.value,
    rotationSeed: Long = 0L,
    limit: Int = 16,
    selectedInterests: Set<String> = emptySet()
): List<MediaContent> {
    if (catalog.isEmpty()) return emptyList()

    val watchedIds = continueWatching.map { it.id }.toSet() +
        continueWatching.mapNotNull { it.seriesId.takeIf { s -> s.isNotBlank() } }.toSet()

    val genreWeights = mutableMapOf<String, Int>()
    val languageWeights = mutableMapOf<String, Int>()
    var prefersMoviesCount = 0
    var prefersSeriesCount = 0

    // Learn taste profile from watch history (weighted by recency & watch completion)
    continueWatching.take(20).forEachIndexed { idx, entry ->
        val recencyWeight = (10 - (idx / 2)).coerceAtLeast(2)
        val completionBonus = if (entry.durationMs > 0L && entry.lastPositionMs > entry.durationMs / 3) 4 else 1
        val totalW = recencyWeight + completionBonus
        entry.genre.split(",", "/", "|", "•")
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .forEach { g -> genreWeights[g] = (genreWeights[g] ?: 0) + totalW }
        if (entry.isSeries) prefersSeriesCount += totalW else prefersMoviesCount += totalW
    }

    // Learn taste profile from Watchlist items
    catalog.filter { it.id in watchlistIds }.forEach { saved ->
        "${saved.primaryGenre},${saved.genre}".split(",", "/", "|")
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .forEach { g -> genreWeights[g] = (genreWeights[g] ?: 0) + 12 }
        saved.originalLanguage.trim().lowercase().takeIf { it.isNotBlank() }?.let { lang ->
            languageWeights[lang] = (languageWeights[lang] ?: 0) + 10
        }
        if (saved.isSeries) prefersSeriesCount += 8 else prefersMoviesCount += 8
    }

    val normalizedCountry = userCountryCode.trim().uppercase()
    val rawCandidates = catalog.filter { item ->
        item.published &&
            !item.isAdult &&
            !item.isSportsCategory &&
            item.id !in excludeIds &&
            item.id !in watchedIds &&
            (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank())
    }.distinctBy { it.id }
    val playableCandidates = rawCandidates.filter {
        it.hasPlayableStream && !it.isTmdbDiscoveryOnly && !it.isComingSoon
    }
    val candidates = playableCandidates.ifEmpty { rawCandidates }

    if (candidates.isEmpty()) return emptyList()

    val scored = candidates.map { item ->
        var score = 0
        // 1. Personal genre & user Pick-Interest match
        val itemGenres = "${item.primaryGenre},${item.genre}".split(",", "/", "|")
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .distinct()
        val genreScore = itemGenres.sumOf { g -> (genreWeights[g] ?: 0) * 3 }.coerceAtMost(140)
        score += genreScore
        if (selectedInterests.isNotEmpty()) {
            val haystack = "${item.primaryGenre} ${item.genre} ${item.production} ${item.contentTypeTag} ${item.title}".lowercase()
            val interestHits = selectedInterests.count { interest ->
                val cleanInt = interest.trim().lowercase()
                when (cleanInt) {
                    "k-drama" -> haystack.contains("korea") || item.originalLanguage.equals("ko", true)
                    "c-drama" -> haystack.contains("china") || item.originalLanguage.equals("zh", true)
                    "anime" -> item.isAnime || haystack.contains("anime")
                    "short drama" -> item.isVerticalShortDrama || item.isShortDrama || haystack.contains("short")
                    else -> haystack.contains(cleanInt)
                }
            }
            score += (interestHits * 65).coerceAtMost(130)
        }

        // 2. Language & format preference
        val langKey = item.originalLanguage.trim().lowercase()
        score += (languageWeights[langKey] ?: 0).coerceAtMost(30)
        if (prefersMoviesCount > prefersSeriesCount && item.isMovie && !item.isSeries) score += 22
        else if (prefersSeriesCount > prefersMoviesCount && item.isSeries) score += 22
        else if (item.isMovie && !item.isSeries) score += 12

        // 3. 2026 / 2025 Freshness + TMDB Trending Boost
        val year = item.releaseYear.trim().take(4).toIntOrNull() ?: 0
        when {
            year >= 2026 -> score += 65
            year == 2025 -> score += 42
            year == 2024 -> score += 18
        }
        score += (TmdbRepository.tmdbLatestAndTrendingBoost(item, tmdbSpotlight) / 2)

        // 4. Country affinity + rating quality
        score += (UserLocationManager.countryAffinityScore(item, normalizedCountry) / 2)
        val ratingVal = item.rating.toDoubleOrNull() ?: 6.5
        score += (ratingVal * 5.0).toInt()
        if (item.tmdbId > 0L) score += 18

        // 5. Gentle deterministic jitter from rotationSeed so recommendations refresh naturally
        val tieHash = ((item.id.hashCode().toLong() xor rotationSeed) and 0x7FFFFFFFL) % 19L
        score += tieHash.toInt()

        item to score
    }.sortedByDescending { it.second }

    // Enforce genre diversity (max 4 items per primary genre) so the rail feels richly curated
    val genreCounts = mutableMapOf<String, Int>()
    val result = mutableListOf<MediaContent>()
    for ((item, _) in scored) {
        if (result.size >= limit) break
        val primary = item.primaryGenre.trim().lowercase().ifBlank { "general" }
        val count = genreCounts[primary] ?: 0
        if (count < 4 || scored.size <= limit) {
            result.add(item)
            genreCounts[primary] = count + 1
        }
    }
    return result
}

internal fun applyInternationalSwahiliCap(
    items: List<MediaContent>,
    maxSwahiliRatio: Double,
    rotationSeed: Long,
    salt: String = "swahili_cap"
): List<MediaContent> {
    val clean = items.distinctBy { it.id }
    val international = MediaContentRepository.rotateMediaListForSeed(
        clean.filter { !isSwahiliNarratedItem(it) },
        rotationSeed,
        "${salt}_intl"
    )
    val swahili = MediaContentRepository.rotateMediaListForSeed(
        clean.filter { isSwahiliNarratedItem(it) },
        rotationSeed,
        "${salt}_sw"
    )
    if (international.isEmpty()) return swahili
    if (swahili.isEmpty()) return international

    val maxSwahiliAllowed = ((international.size * maxSwahiliRatio) / (1.0 - maxSwahiliRatio))
        .toInt()
        .coerceAtLeast(1)
    val cappedSwahili = swahili.take(maxSwahiliAllowed)

    val merged = mutableListOf<MediaContent>()
    var swIndex = 0
    international.forEachIndexed { idx, intlItem ->
        merged.add(intlItem)
        if ((idx + 1) % 4 == 0 && swIndex < cappedSwahili.size) {
            merged.add(cappedSwahili[swIndex++])
        }
    }
    return merged
}

@Composable
private fun PickInterestChipStrip(
    selectedInterests: Set<String>,
    onToggleInterest: (String) -> Unit
) {
    val isLightMode = NeliThemeManager.isLightMode
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pick_interest_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Pick Your Interest",
                color = NeliTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (selectedInterests.isNotEmpty()) {
                Text(
                    text = "${selectedInterests.size} selected",
                    color = NeliMagenta,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(MediaContentRepository.AVAILABLE_USER_INTERESTS, key = { "interest_$it" }) { interest ->
                val selected = interest in selectedInterests
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            when {
                                selected -> NeliMagenta
                                isLightMode -> Color(0xFFFFECE6)
                                else -> Color(0xFF101932)
                            }
                        )
                        .border(
                            width = 0.85.dp,
                            color = if (selected) NeliWarmOrange else Color(0xFF23355E),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .tvGeminiFocusable(shape = RoundedCornerShape(18.dp), onClick = { onToggleInterest(interest) })
                        .clickable { onToggleInterest(interest) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("pick_interest_chip_${interest.lowercase().replace(" ", "_")}")
                ) {
                    Text(
                        text = interest,
                        color = if (selected) Color.White else NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MovieBoxLivePreviewSection(
    title: String = "Live TV",
    channels: List<com.example.model.LiveChannel>,
    onOpenLiveTv: () -> Unit,
    onChannelSelected: (com.example.model.LiveChannel) -> Unit = { onOpenLiveTv() }
) {
    val context = LocalContext.current
    val subState by com.example.data.NeliSubscriptionManager.subscriptionState.collectAsState()
    val lockAllForFree by com.example.data.NeliAdminManager.areAllChannelsLocked.collectAsState()
    val lockAllAzamForFree by com.example.data.NeliAdminManager.areAllAzamChannelsLocked.collectAsState()
    val lockedChannelIds by com.example.data.NeliAdminManager.lockedChannelIds.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MovieSectionHeader(
            title = title,
            actionLabel = "All >",
            onActionClick = onOpenLiveTv
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(channels, key = { "home_live_${title.hashCode()}_${it.id}" }) { ch ->
                val isLocked = com.example.data.NeliAdminManager.isChannelLockedForUser(
                    channelId = ch.id,
                    channelObj = ch,
                    isPremiumActive = subState.isActiveNow,
                    context = context
                )
                val isMonthlyOnly = com.example.data.NeliAdminManager.isMonthlyOnlyExclusiveChannel(ch)
                val isTvCardMode = com.example.ui.tv.LocalTvConfiguration.current.isTvDevice
                Column(
                    modifier = Modifier
                        .width(172.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0C1428))
                        .border(0.75.dp, Color(0xFF1F3058), RoundedCornerShape(12.dp))
                        .then(
                            if (isTvCardMode) {
                                Modifier.tvGeminiFocusable(shape = RoundedCornerShape(12.dp), onClick = { onChannelSelected(ch) })
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onChannelSelected(ch) }
                        .testTag("home_live_card_${ch.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF2B1028), Color(0xFF1B1228), Color(0xFF0B1630))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val primaryLogoUrl = remember(ch.id, ch.thumbnailUrl) {
                            com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(ch)
                        }
                        val fallbackLogoUrl = remember(ch.id, ch.name) {
                            com.example.data.ChannelRepository.resolveFallbackChannelLogoUrl(ch)
                        }
                        var activeLogoUrl by remember(ch.id, primaryLogoUrl) {
                            mutableStateOf(primaryLogoUrl.ifBlank { fallbackLogoUrl })
                        }
                        var logoFailed by remember(ch.id, activeLogoUrl) {
                            mutableStateOf(activeLogoUrl.isBlank())
                        }
                        if (activeLogoUrl.isNotBlank() && !logoFailed) {
                            AsyncImage(
                                model = remember(ch.id, activeLogoUrl) {
                                    ImageRequest.Builder(context)
                                        .data(activeLogoUrl)
                                        .addHeader(
                                            "User-Agent",
                                            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                                        )
                                        .size(320, 180)
                                        .memoryCachePolicy(CachePolicy.ENABLED)
                                        .diskCachePolicy(CachePolicy.ENABLED)
                                        .crossfade(false)
                                        .build()
                                },
                                onError = {
                                    if (fallbackLogoUrl.isNotBlank() &&
                                        !activeLogoUrl.equals(fallbackLogoUrl, ignoreCase = true)
                                    ) {
                                        activeLogoUrl = fallbackLogoUrl
                                    } else {
                                        logoFailed = true
                                    }
                                },
                                contentDescription = ch.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp)
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = ch.name,
                                    tint = NeliNeonCyan,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = ch.name.split(" ")
                                        .filter { it.isNotBlank() }
                                        .take(2)
                                        .joinToString(" ")
                                        .uppercase(),
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFFE51937))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        if (isLocked) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xE6F59E0B))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isMonthlyOnly) "MONTHLY" else "VIP",
                                    color = Color(0xFF120C00),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                    Text(
                        text = ch.name,
                        color = NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MovieBoxComingSoonSection(
    items: List<MediaContent>,
    remindedIds: Set<String>,
    onToggleRemind: (String) -> Unit,
    onMediaSelected: (MediaContent) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MovieSectionHeader(
            title = "Coming Soon",
            actionLabel = "",
            onActionClick = {}
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { "coming_soon_${it.id}" }) { media ->
                val isReminded = media.id in remindedIds
                val isMidnightCard = MediaContentRepository.isMidnightMedia(media)
                val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
                val dateBadge = media.releaseDate.takeIf { it.length >= 7 }?.let { raw ->
                    val parts = raw.split("-")
                    val monthName = when (parts.getOrNull(1)) {
                        "01" -> "Jan"; "02" -> "Feb"; "03" -> "Mar"; "04" -> "Apr"
                        "05" -> "May"; "06" -> "Jun"; "07" -> "Jul"; "08" -> "Aug"
                        "09" -> "Sep"; "10" -> "Oct"; "11" -> "Nov"; "12" -> "Dec"
                        else -> media.releaseYear.ifBlank { "2026" }
                    }
                    val day = parts.getOrNull(2)?.take(2).orEmpty()
                    if (day.isNotBlank()) "$monthName\n$day" else monthName
                } ?: media.releaseYear.ifBlank { "2026" }

                Column(
                    modifier = Modifier
                        .width(122.dp)
                        .testTag("coming_soon_card_${media.id}"),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF15151C))
                            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onMediaSelected(media) })
                            .clickable { onMediaSelected(media) }
                    ) {
                        NeliCinemaArtworkImage(
                            mediaId = media.id,
                            primaryUrl = posterUrl,
                            secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                            isBackdrop = false,
                            contentDescription = media.title,
                            widthPx = 240,
                            heightPx = 360,
                            useAppLogoFallback = isMidnightCard,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .clip(RoundedCornerShape(topStart = 10.dp, bottomEnd = 8.dp))
                                .background(Color(0xFF0FA97A))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dateBadge,
                                color = Color.White,
                                fontSize = 10.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Black
                            )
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isReminded) NeliMagenta.copy(alpha = 0.22f) else Color(0xFF191B24))
                            .border(
                                0.7.dp,
                                if (isReminded) NeliMagenta else NeliNeonCyan.copy(alpha = 0.35f),
                                RoundedCornerShape(7.dp)
                            )
                            .clickable { onToggleRemind(media.id) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = if (isReminded) "✓ Reminded" else "+ Remind me",
                            color = if (isReminded) NeliMagenta else NeliNeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NeliAppLogoArtPlaceholder(
    contentDescription: String,
    isBackdrop: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                listOf(Color(0xFF241029), Color(0xFF12152E), Color(0xFF060B1A))
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.neli_logo),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(if (isBackdrop) 0.34f else 0.56f)
                .padding(8.dp)
        )
    }
}

@Composable
internal fun NeliCinemaArtworkImage(
    mediaId: String,
    primaryUrl: String,
    secondaryUrl: String,
    isBackdrop: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    widthPx: Int? = null,
    heightPx: Int? = null,
    useAppLogoFallback: Boolean = false
) {
    val context = LocalContext.current
    val isTvNow = com.example.ui.tv.LocalTvConfiguration.current.isTvDevice
    val targetW = widthPx ?: if (isBackdrop) 480 else 300
    val targetH = heightPx ?: if (isBackdrop) 270 else 450

    // Permanent integrated poster exemption (e.g., Spider-Man: Brand New Day) — loads instantly in 0ms even offline
    val exemptedDrawableRes = remember(contentDescription, primaryUrl, secondaryUrl) {
        com.example.data.NeliPosterExemptions.bundledPosterDrawableResOrNull(title = contentDescription)
    }
    if (exemptedDrawableRes != null) {
        AsyncImage(
            model = remember(exemptedDrawableRes, targetW, targetH, isTvNow) {
                ImageRequest.Builder(context)
                    .data(exemptedDrawableRes)
                    .size(targetW, targetH)
                    .allowHardware(true)
                    .crossfade(if (isTvNow) 0 else 120)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
            },
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            modifier = modifier
        )
        return
    }

    val safePrimary = remember(primaryUrl) {
        val clean = primaryUrl.trim()
        if (clean.isBlank() || (useAppLogoFallback && MediaContentRepository.isGenericFallbackCinemaArtUrl(clean))) "" else clean
    }
    val safeSecondary = remember(secondaryUrl) {
        val clean = secondaryUrl.trim()
        if (clean.isBlank() || (useAppLogoFallback && MediaContentRepository.isGenericFallbackCinemaArtUrl(clean))) "" else clean
    }

    var stage by remember(mediaId, safePrimary, safeSecondary) { mutableIntStateOf(0) }
    val initialCandidateUrl = safePrimary.ifBlank { safeSecondary }
    var isPosterLoaded by remember(mediaId, safePrimary, safeSecondary) {
        mutableStateOf(NeliLoadedArtworkCache.isLoaded(initialCandidateUrl))
    }
    var retryNonce by remember(mediaId, safePrimary, safeSecondary) { mutableIntStateOf(0) }
    var autoRetryAttempts by remember(mediaId, safePrimary, safeSecondary) { mutableIntStateOf(0) }

    // Only subscribe to network recovery & spawn retry coroutines when an image actually failed —
    // avoids 60+ idle StateFlow collectors & LaunchedEffects per visible screen during fast scrolling!
    if (!isPosterLoaded && stage >= 2 && (safePrimary.isNotBlank() || safeSecondary.isNotBlank())) {
        val networkRetryEpoch by com.example.data.NeliPosterRecoveryBus.posterRetryEpoch.collectAsState()
        LaunchedEffect(networkRetryEpoch) {
            if (networkRetryEpoch > 0L) {
                stage = 0
                retryNonce += 1
                autoRetryAttempts = 0
            }
        }
        LaunchedEffect(stage, autoRetryAttempts) {
            if (autoRetryAttempts < 2 && com.example.data.NeliPosterRecoveryBus.isNetworkValidated.value) {
                delay(if (autoRetryAttempts == 0) 4_500L else 10_000L)
                if (!isPosterLoaded) {
                    autoRetryAttempts += 1
                    stage = 0
                    retryNonce += 1
                }
            }
        }
    }

    val candidateUrl = when (stage) {
        0 -> safePrimary.ifBlank { safeSecondary }
        1 -> safeSecondary.takeIf { it.isNotBlank() && it != safePrimary }.orEmpty()
        else -> ""
    }

    // Always show the crisp NeliPlay app logo first (while offline or loading online),
    // then snap cleanly into the real movie poster once loaded (0ms crossfade like YouTube).
    if (candidateUrl.isBlank()) {
        NeliAppLogoArtPlaceholder(
            contentDescription = contentDescription,
            isBackdrop = isBackdrop,
            modifier = modifier
        )
        return
    }

    Box(modifier = modifier) {
        if (!isPosterLoaded) {
            NeliAppLogoArtPlaceholder(
                contentDescription = contentDescription,
                isBackdrop = isBackdrop,
                modifier = Modifier.fillMaxSize()
            )
        }
        AsyncImage(
            model = remember(mediaId, candidateUrl, targetW, targetH, retryNonce) {
                ImageRequest.Builder(context)
                    .data(candidateUrl)
                    .size(targetW, targetH)
                    .allowHardware(true)
                    .crossfade(0)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(if (retryNonce > 0) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
                    .setParameter("neli_retry", retryNonce, memoryCacheKey = null)
                    .build()
            },
            onSuccess = {
                NeliLoadedArtworkCache.markLoaded(candidateUrl)
                if (!isPosterLoaded) isPosterLoaded = true
            },
            onError = {
                NeliLoadedArtworkCache.markFailed(candidateUrl)
                isPosterLoaded = false
                if (stage < 2) {
                    stage += 1
                }
            },
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            alignment = alignment,
            modifier = Modifier.fillMaxSize()
        )
    }
}

internal fun android.content.Context.findFragmentActivityHost(): FragmentActivity? {
    var ctx: android.content.Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private data class HorizontalCategoryShelf(
    val title: String,
    val genreQuery: String,
    val items: List<MediaContent>
)

/**
 * Builds distinct horizontal genre/category shelves for Movie, Series, Kids, Anime, Midnight & Swahili tabs
 * so only the Trending tab uses the Trending layout.
 */
private fun buildHorizontalCategoryShelvesForTab(
    tab: String,
    tabCatalog: List<MediaContent>,
    safeCatalog: List<MediaContent>,
    matureCatalog: List<MediaContent>,
    swahiliItems: List<MediaContent>,
    kDramaItems: List<MediaContent>,
    cDramaItems: List<MediaContent>
): List<HorizontalCategoryShelf> {
    val source: List<MediaContent> = when (tab) {
        "Midnight" -> tabCatalog.ifEmpty { matureCatalog }
        "Swahili" -> tabCatalog.ifEmpty { swahiliItems }
        else -> tabCatalog.ifEmpty {
            when (tab) {
                "Movie" -> safeCatalog.filter { !it.isSeries && !it.isShortDrama && !it.isVerticalShortDrama }
                "Series", "TV" -> safeCatalog.filter { it.isSeries && !it.isShortDrama && !it.isVerticalShortDrama }
                "Kids" -> safeCatalog.filter {
                    it.genre.contains("Kids", true) ||
                        it.genre.contains("Family", true) ||
                        it.genre.contains("Animation", true) ||
                        it.genre.contains("Cartoon", true)
                }
                "Anime" -> safeCatalog.filter {
                    it.genre.contains("Anime", true) || it.genre.contains("Animation", true)
                }
                else -> safeCatalog
            }
        }
    }
    if (source.isEmpty()) return emptyList()

    fun matchesKeywords(media: MediaContent, vararg keywords: String): Boolean {
        val hay = "${media.genre} ${media.title} ${media.productionCountries.joinToString(" ")} ${media.originalLanguage} ${media.narrationLanguage}".lowercase()
        return keywords.any { kw -> hay.contains(kw) }
    }

    val shelves = mutableListOf<HorizontalCategoryShelf>()
    val usedIds = HashSet<String>()

    fun addShelf(title: String, genreQuery: String, candidates: List<MediaContent>, minCount: Int = 2) {
        val distinct = sortCatalogByYearAndTrending(candidates, "Trending & Year").take(24)
        if (distinct.size >= minCount) {
            shelves.add(HorizontalCategoryShelf(title = title, genreQuery = genreQuery, items = distinct))
            distinct.forEach { usedIds.add(it.id) }
        }
    }

    when (tab) {
        "Movie" -> {
            addShelf("Action Movies", "Action", source.filter { matchesKeywords(it, "action", "martial", "war", "superhero") })
            addShelf("Comedy Movies", "Comedy", source.filter { matchesKeywords(it, "comedy", "funny", "parody") })
            addShelf("Thriller & Crime", "Thriller", source.filter { matchesKeywords(it, "thriller", "crime", "mystery", "suspense") })
            addShelf("Drama & Romance", "Drama", source.filter { matchesKeywords(it, "drama", "romance", "love") })
            addShelf("Sci-Fi & Fantasy", "Sci-Fi", source.filter { matchesKeywords(it, "sci-fi", "science fiction", "fantasy", "magic") })
            addShelf("Horror & Supernatural", "Horror", source.filter { matchesKeywords(it, "horror", "zombie", "ghost", "vampire", "supernatural") })
            addShelf("Adventure & Family", "Adventure", source.filter { matchesKeywords(it, "adventure", "family", "animation") })
            addShelf("2026 New Movies", "Movies", source.filter { it.releaseYear.startsWith("2026") || it.releaseYear.startsWith("2025") })
            val remaining = source.filter { it.id !in usedIds }
            addShelf("More Movies", "Movies", remaining, minCount = 1)
        }
        "Series", "TV" -> {
            addShelf("Action & Thriller Series", "Action", source.filter { matchesKeywords(it, "action", "thriller", "crime", "spy") })
            addShelf("Drama Series", "Drama", source.filter { matchesKeywords(it, "drama") })
            addShelf("K-Drama", "K-Drama", kDramaItems.ifEmpty { source.filter { matchesKeywords(it, "korea", "k-drama", "korean") } })
            addShelf("C-Drama", "C-Drama", cDramaItems.ifEmpty { source.filter { matchesKeywords(it, "china", "chinese", "c-drama") } })
            addShelf("Comedy Series", "Comedy", source.filter { matchesKeywords(it, "comedy", "sitcom") })
            addShelf("Sci-Fi & Fantasy Series", "Sci-Fi", source.filter { matchesKeywords(it, "sci-fi", "science fiction", "fantasy") })
            addShelf("Romance Series", "Romance", source.filter { matchesKeywords(it, "romance", "love") })
            addShelf("2026 New Series", "Series", source.filter { it.releaseYear.startsWith("2026") || it.releaseYear.startsWith("2025") })
            val remaining = source.filter { it.id !in usedIds }
            addShelf("More Series", "Series", remaining, minCount = 1)
        }
        "Kids" -> {
            addShelf("Animated Movies", "Animation", source.filter { !it.isSeries && matchesKeywords(it, "animation", "cartoon", "anime", "pixar", "disney") })
            addShelf("Cartoons & Kids Shows", "Kids", source.filter { it.isSeries || matchesKeywords(it, "cartoon", "kids", "nick", "toon") })
            addShelf("Family Adventure", "Family", source.filter { matchesKeywords(it, "adventure", "family") })
            addShelf("Comedy & Fun", "Comedy", source.filter { matchesKeywords(it, "comedy", "fun") })
            addShelf("Fantasy & Magic", "Fantasy", source.filter { matchesKeywords(it, "fantasy", "magic", "fairy", "princess") })
            addShelf("New Kids Releases", "Kids", source.filter { it.releaseYear.startsWith("2026") || it.releaseYear.startsWith("2025") })
            val remaining = source.filter { it.id !in usedIds }
            addShelf("More Kids & Family", "Kids", remaining, minCount = 1)
        }
        "Anime" -> {
            addShelf("Action & Shonen Anime", "Anime", source.filter { matchesKeywords(it, "action", "shonen", "battle", "martial") })
            addShelf("Fantasy & Isekai", "Fantasy", source.filter { matchesKeywords(it, "fantasy", "isekai", "magic", "demon") })
            addShelf("Adventure & Sci-Fi", "Adventure", source.filter { matchesKeywords(it, "adventure", "sci-fi", "mecha") })
            addShelf("Romance & Slice of Life", "Romance", source.filter { matchesKeywords(it, "romance", "drama", "school", "comedy") })
            addShelf("Latest Anime", "Anime", source.filter { it.releaseYear.startsWith("2026") || it.releaseYear.startsWith("2025") })
            val remaining = source.filter { it.id !in usedIds }
            addShelf("More Anime", "Anime", remaining, minCount = 1)
        }
        "Midnight" -> {
            addShelf("Featured Midnight", "Midnight", source.take(20), minCount = 1)
            addShelf("Romance & Passion", "Romance", source.filter { matchesKeywords(it, "romance", "passion", "love", "erotic") })
            addShelf("Drama & Thriller", "Drama", source.filter { matchesKeywords(it, "drama", "thriller", "mystery") })
            val remaining = source.filter { it.id !in usedIds }
            addShelf("More Midnight", "Midnight", remaining, minCount = 1)
        }
        "Swahili" -> {
            addShelf("Swahili Action", "Swahili", source.filter { matchesKeywords(it, "action", "thriller", "war") })
            addShelf("Swahili Drama & Romance", "Swahili", source.filter { matchesKeywords(it, "drama", "romance") })
            addShelf("Swahili Comedy", "Swahili", source.filter { matchesKeywords(it, "comedy") })
            addShelf("Swahili Series", "Swahili", source.filter { it.isSeries })
            val remaining = source.filter { it.id !in usedIds }
            addShelf("More Swahili Narrated", "Swahili", remaining, minCount = 1)
        }
        else -> {
            addShelf("Featured $tab", tab, source.take(24), minCount = 1)
        }
    }

    if (shelves.isEmpty() && source.isNotEmpty()) {
        shelves.add(HorizontalCategoryShelf(title = "All $tab", genreQuery = tab, items = sortCatalogByYearAndTrending(source, "Trending & Year").take(24)))
    }
    return shelves
}

/**
 * Sorts any category tab's complete catalog cleanly by release year and TMDB trending/popularity signals.
 * - "Trending & Year" (default): newest years (2026/2025/2024...) + TMDB trending/featured/rating combined rank.
 * - "Latest Year": strictly newest release year descending, then TMDB rating & recency.
 * - "Top Rated": highest TMDB rating descending, then newest release year.
 */
fun sortCatalogByYearAndTrending(
    items: List<MediaContent>,
    sortMode: String = "Trending & Year"
): List<MediaContent> {
    if (items.size <= 1) return items.distinctBy { it.id }
    val distinct = items.distinctBy { it.id }
    fun parseYear(m: MediaContent): Int {
        val raw = m.releaseYear.ifBlank { m.releaseDate }.trim()
        return Regex("(19|20)\\d{2}").find(raw)?.value?.toIntOrNull() ?: 0
    }
    fun parseRating(m: MediaContent): Double {
        return m.rating.trim().toDoubleOrNull() ?: 0.0
    }
    fun trendingScore(m: MediaContent): Double {
        val year = parseYear(m)
        val rating = parseRating(m)
        val yearBonus = when {
            year >= 2027 -> 42.0
            year == 2026 -> 38.0
            year == 2025 -> 30.0
            year == 2024 -> 22.0
            year >= 2020 -> 14.0
            year > 0 -> 6.0
            else -> 0.0
        }
        val tmdbBonus = (if (m.tmdbId > 0L) 10.0 else 0.0) +
            (if (m.tmdbMatchStatus == com.example.model.TmdbMatchStatus.MATCHED) 6.0 else 0.0) +
            (if (m.featured) 12.0 else 0.0) +
            (if (m.hasPlayableStream) 8.0 else 0.0)
        return yearBonus + tmdbBonus + (rating * 3.5)
    }

    return when (sortMode) {
        "Latest Year" -> distinct.sortedWith(
            compareByDescending<MediaContent> { parseYear(it) }
                .thenByDescending { parseRating(it) }
                .thenByDescending { it.updatedAtMs }
        )
        "Top Rated" -> distinct.sortedWith(
            compareByDescending<MediaContent> { parseRating(it) }
                .thenByDescending { parseYear(it) }
                .thenByDescending { it.featured }
        )
        else -> distinct.sortedWith(
            compareByDescending<MediaContent> { trendingScore(it) }
                .thenByDescending { parseYear(it) }
                .thenByDescending { parseRating(it) }
                .thenByDescending { it.updatedAtMs }
        )
    }
}

@Composable
private fun CategoryAllCatalogHeaderWithSort(
    title: String,
    totalCount: Int,
    selectedSort: String,
    onSelectSort: (String) -> Unit,
    onSeeAll: () -> Unit
) {
    val sortOptions = listOf("Trending & Year", "Latest Year", "Top Rated")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MovieSectionHeader(
            title = title,
            actionLabel = "$totalCount titles >",
            onActionClick = onSeeAll
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sortOptions, key = { "cat_sort_$it" }) { option ->
                val isSelected = selectedSort == option
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isSelected) NeliMagenta.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isSelected) NeliMagenta else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        )
                        .clickable { onSelectSort(option) }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("category_sort_chip_${option.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option,
                        color = if (isSelected) Color.White else NeliTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}



