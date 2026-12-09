package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.MediaContentRepository
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.tv.tvGeminiFocusable

private sealed interface ExploreRowBlock {
    data class MosaicFive(
        val id: String,
        val featured: MediaContent,
        val smallTop: MediaContent,
        val smallBottom: MediaContent,
        val featuredOnRight: Boolean
    ) : ExploreRowBlock

    data class TripleRow(
        val id: String,
        val items: List<MediaContent>
    ) : ExploreRowBlock
}

private data class DiscoveryGenreCardData(
    val title: String,
    val count: Int,
    val previewImageUrl: String,
    val accentStart: Color,
    val accentEnd: Color
)

/**
 * Upgraded Visual Discovery & Search Screen for Neliplay:
 * - Translucent floating search bar with live search across Movies, Series, Genres, Cast, and Live TV.
 * - Browse-by-Genre visual gradient cards that open the dedicated Genre screen directly.
 * - Trending Spotlight horizontal cinema cards.
 * - Quick filter pills + Instagram-style high-craft Explore mosaic grid.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeliplayInstagramDiscoveryScreen(
    mediaCatalog: List<MediaContent>,
    liveChannels: List<LiveChannel>,
    catalogRotationSeed: Long,
    isRefreshing: Boolean,
    isTvDevice: Boolean = false,
    onRefreshDiscovery: () -> Unit,
    onShuffleExplore: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    onChannelSelected: (LiveChannel) -> Unit,
    onOpenGenre: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 6.dp else maxOf(cutoutTop, statusTop, 20.dp) + 8.dp

    var query by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf("For You") }

    val safeCatalog = remember(mediaCatalog) {
        mediaCatalog.filter { !it.isAdult && !it.isSportsCategory && it.published }
    }

    val trendingSpotlight = remember(safeCatalog) {
        safeCatalog
            .sortedByDescending {
                (if (it.featured) 4.0 else 0.0) +
                    (if (it.isTrending) 2.5 else 0.0) +
                    (it.rating.toDoubleOrNull() ?: 6.5)
            }
            .take(8)
    }

    // Visual Browse-by-Genre cards with rich artwork preview + distinct cinema color accents
    val browseGenreCards = remember(safeCatalog) {
        val palettes = listOf(
            Color(0xFFFF1F6E) to Color(0xFF7A0A39),
            Color(0xFF00D2FF) to Color(0xFF064663),
            Color(0xFFFF8C00) to Color(0xFF6B2D00),
            Color(0xFF9B51E0) to Color(0xFF33115E),
            Color(0xFF10B981) to Color(0xFF064E3B),
            Color(0xFFF59E0B) to Color(0xFF78350F),
            Color(0xFFEC4899) to Color(0xFF5B123C),
            Color(0xFF3B82F6) to Color(0xFF1E3A8A)
        )

        val genreNames = linkedSetOf<String>()
        if (safeCatalog.any { it.isSeries }) genreNames.add("Series")
        if (safeCatalog.any { it.isAnime }) genreNames.add("Anime")
        if (safeCatalog.any { it.isShortDrama }) genreNames.add("Short Drama")
        if (safeCatalog.any { it.isDocumentary }) genreNames.add("Documentary")
        if (safeCatalog.any { it.narrated || it.narrationLanguage.contains("swahili", true) }) {
            genreNames.add("Swahili")
        }
        val dynamicGenres = safeCatalog
            .flatMap { listOf(it.primaryGenre) + it.subGenres }
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("All", true) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
        dynamicGenres.forEach { g ->
            if (genreNames.none { it.equals(g, true) }) genreNames.add(g)
        }
        listOf("Action", "Drama", "Thriller", "Comedy", "Crime", "Anime", "Documentary", "Sci-Fi").forEach { fallback ->
            if (genreNames.size < 10 && genreNames.none { it.equals(fallback, true) }) {
                genreNames.add(fallback)
            }
        }

        genreNames.take(12).mapIndexed { index, name ->
            val matching = safeCatalog.filter { item ->
                when {
                    name.equals("Series", true) -> item.isSeries
                    name.equals("Anime", true) -> item.isAnime || item.primaryGenre.equals("Anime", true) || item.genre.contains("Anime", true)
                    name.equals("Short Drama", true) -> item.isShortDrama || item.primaryGenre.contains("Short Drama", true)
                    name.equals("Documentary", true) -> item.isDocumentary || item.primaryGenre.equals("Documentary", true)
                    name.equals("Swahili", true) -> item.narrated || item.narrationLanguage.contains("swahili", true)
                    else -> item.primaryGenre.equals(name, true) ||
                        item.genre.contains(name, true) ||
                        item.subGenres.any { it.equals(name, true) }
                }
            }
            val sample = matching.firstOrNull()
            val preview = sample?.let {
                MediaContentRepository.resolveGuaranteedMediaImageUrl(it.backdropUrl, it.posterUrl, it.streamUrl)
            }.orEmpty()
            val (start, end) = palettes[index % palettes.size]
            DiscoveryGenreCardData(
                title = name,
                count = matching.size,
                previewImageUrl = preview,
                accentStart = start,
                accentEnd = end
            )
        }
    }

    val exploreFilters = remember(safeCatalog) {
        val base = mutableListOf("For You", "Movies", "Series", "Swahili", "Trending")
        val topGenres = safeCatalog
            .map { it.primaryGenre.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(7)
        topGenres.forEach { g ->
            if (base.none { it.equals(g, ignoreCase = true) }) base.add(g)
        }
        base
    }

    val filteredExploreMedia = remember(safeCatalog, selectedFilter, catalogRotationSeed) {
        val baseList = when {
            selectedFilter.equals("For You", true) -> safeCatalog
            selectedFilter.equals("Movies", true) -> safeCatalog.filter { it.isMovie }
            selectedFilter.equals("Series", true) -> safeCatalog.filter { it.isSeries }
            selectedFilter.equals("Swahili", true) -> safeCatalog.filter {
                it.narrated || it.narrationLanguage.contains("swahili", true)
            }
            selectedFilter.equals("Trending", true) -> safeCatalog.filter { it.isTrending || it.featured }
                .ifEmpty { safeCatalog }
            else -> safeCatalog.filter {
                it.primaryGenre.equals(selectedFilter, true) ||
                    it.genre.contains(selectedFilter, true) ||
                    it.subGenres.any { sg -> sg.equals(selectedFilter, true) }
            }
        }
        if (catalogRotationSeed != 0L && baseList.size > 1) {
            MediaContentRepository.rotateMediaListForSeed(baseList, catalogRotationSeed, "explore_$selectedFilter")
        } else {
            baseList
        }
    }

    val trimmedQuery = query.trim()
    val isSearching = trimmedQuery.isNotEmpty()
    var searchContentTypeFilter by rememberSaveable { mutableStateOf("All") }
    var searchYearFilter by rememberSaveable { mutableStateOf("All") }
    var remoteSearchResults by remember { mutableStateOf<List<MediaContent>>(emptyList()) }
    var isRemoteSearching by remember { mutableStateOf(false) }

    // Live debounced backend/provider search across full Hongniu catalog (without downloading entire catalog)
    LaunchedEffect(trimmedQuery) {
        if (trimmedQuery.length < 2) {
            remoteSearchResults = emptyList()
            isRemoteSearching = false
            return@LaunchedEffect
        }
        isRemoteSearching = true
        kotlinx.coroutines.delay(450L)
        val res = MediaContentRepository.searchHongniuRemote(trimmedQuery, page = 1)
        remoteSearchResults = res.items
        isRemoteSearching = false
    }

    val searchMatchedMedia = remember(safeCatalog, remoteSearchResults, trimmedQuery, searchContentTypeFilter, searchYearFilter) {
        if (trimmedQuery.isEmpty()) emptyList()
        else {
            val localMatches = safeCatalog.filter { m ->
                m.title.contains(trimmedQuery, ignoreCase = true) ||
                    m.originalTitle.contains(trimmedQuery, ignoreCase = true) ||
                    m.alternativeTitle.contains(trimmedQuery, ignoreCase = true) ||
                    m.genre.contains(trimmedQuery, ignoreCase = true) ||
                    m.providerCategoryName.contains(trimmedQuery, ignoreCase = true) ||
                    m.synopsis.contains(trimmedQuery, ignoreCase = true) ||
                    m.director.contains(trimmedQuery, ignoreCase = true) ||
                    m.production.contains(trimmedQuery, ignoreCase = true) ||
                    m.originalLanguage.contains(trimmedQuery, ignoreCase = true) ||
                    m.releaseYear.contains(trimmedQuery, ignoreCase = true) ||
                    m.subGenres.any { it.contains(trimmedQuery, ignoreCase = true) } ||
                    m.cast.any { it.name.contains(trimmedQuery, ignoreCase = true) }
            }
            (remoteSearchResults + localMatches)
                .distinctBy { it.id }
                .filter { m ->
                    val typeMatch = when (searchContentTypeFilter) {
                        "Movies" -> m.isMovie && !m.isAnime && !m.isDocumentary
                        "Series" -> m.isSeries && !m.isAnime && !m.isShortDrama
                        "Anime" -> m.isAnime
                        "Short Drama" -> m.isShortDrama
                        "Documentary" -> m.isDocumentary
                        else -> true
                    }
                    val yearMatch = searchYearFilter == "All" || m.releaseYear == searchYearFilter
                    typeMatch && yearMatch
                }
        }
    }

    val searchMatchedChannels = remember(liveChannels, trimmedQuery) {
        if (trimmedQuery.isEmpty()) emptyList()
        else liveChannels.filter { ch ->
            ch.name.contains(trimmedQuery, ignoreCase = true) ||
                ch.categories.any { it.contains(trimmedQuery, ignoreCase = true) }
        }.take(6)
    }

    val mosaicBlocks = remember(filteredExploreMedia) {
        val blocks = mutableListOf<ExploreRowBlock>()
        var idx = 0
        var flip = true
        while (idx < filteredExploreMedia.size) {
            val remaining = filteredExploreMedia.size - idx
            if (remaining >= 3 && (blocks.size % 2 == 0)) {
                val featured = filteredExploreMedia[idx]
                val small1 = filteredExploreMedia[idx + 1]
                val small2 = filteredExploreMedia[idx + 2]
                blocks.add(
                    ExploreRowBlock.MosaicFive(
                        id = "mosaic_${idx}_${featured.id}",
                        featured = featured,
                        smallTop = small1,
                        smallBottom = small2,
                        featuredOnRight = flip
                    )
                )
                flip = !flip
                idx += 3
            } else {
                val rowSlice = filteredExploreMedia.subList(idx, minOf(idx + 3, filteredExploreMedia.size))
                blocks.add(
                    ExploreRowBlock.TripleRow(
                        id = "triple_${idx}_${rowSlice.first().id}",
                        items = rowSlice
                    )
                )
                idx += rowSlice.size
            }
        }
        blocks
    }

    val pullRefreshState = rememberPullToRefreshState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .padding(top = safeTop)
            .testTag("instagram_discovery_screen")
    ) {
        // 1. Clean Editorial Title Row (Mobile) + Translucent Floating Search Pill
        if (!isTvDevice) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Discover",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "Explore movies, series, genres & live channels",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.5.sp
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable { onShuffleExplore() }
                        .testTag("discovery_shuffle_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle Discover",
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Translucent Frosted Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(
                        width = 1.dp,
                        color = if (isSearching) NeliMagenta.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(23.dp)
                    )
                    .padding(horizontal = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = if (isSearching) NeliMagenta else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search movies, series, cast, genres...",
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = NeliTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(NeliMagenta),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discovery_instagram_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                query = ""
                                focusManager.clearFocus()
                            }
                            .testTag("discovery_search_clear_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (isTvDevice) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .tvGeminiFocusable(shape = CircleShape, onClick = onShuffleExplore)
                        .clickable { onShuffleExplore() }
                        .testTag("discovery_shuffle_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle Discover",
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 2. Main Scrollable Discovery Feed or Live Search Results
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefreshDiscovery,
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
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (isSearching) {
                // Live Search Results
                val cols = if (isTvDevice) 5 else 3
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (searchMatchedChannels.isNotEmpty()) {
                        item(key = "search_live_header") {
                            Text(
                                text = "Live TV (${searchMatchedChannels.size})",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        item(key = "search_live_row") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(searchMatchedChannels, key = { "sch_${it.id}" }) { ch ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(14.dp),
                                                onClick = { onChannelSelected(ch) }
                                            )
                                            .clickable { onChannelSelected(ch) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LiveTv,
                                            contentDescription = null,
                                            tint = NeliMagenta,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = ch.name,
                                            color = NeliTextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "search_filter_strip") {
                        val typeChips = listOf("All", "Movies", "Series", "Anime", "Short Drama", "Documentary")
                        val yearChips = listOf("All", "2026", "2025", "2024", "2023")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(typeChips, key = { "st_$it" }) { t ->
                                    val active = searchContentTypeFilter == t
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (active) NeliLogoButtonBrush else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.08f))))
                                            .border(1.dp, if (active) Color.Transparent else Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                            .clickable { searchContentTypeFilter = t }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(t, color = Color.White, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold)
                                    }
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(yearChips, key = { "sy_$it" }) { y ->
                                    val active = searchYearFilter == y
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (active) NeliGenreCyan.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
                                            .border(1.dp, if (active) NeliGenreCyan else Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                            .clickable { searchYearFilter = y }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(if (y == "All") "All Years" else y, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    item(key = "search_movies_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Catalog Results (${searchMatchedMedia.size})",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (isRemoteSearching) {
                                CircularProgressIndicator(
                                    color = NeliGenreCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    if (searchMatchedMedia.isEmpty()) {
                        item(key = "search_empty_state") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 44.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = NeliTextSecondary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "No results for \"$trimmedQuery\"",
                                    color = NeliTextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Try searching another title, actor, or browse a genre below.",
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(browseGenreCards.take(5), key = { "empty_g_${it.title}" }) { card ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(card.accentStart.copy(alpha = 0.22f))
                                                .border(1.dp, card.accentStart.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                                                .clickable { onOpenGenre(card.title) }
                                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = card.title,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val searchRows = searchMatchedMedia.chunked(cols)
                        itemsIndexed(searchRows, key = { idx, _ -> "srow_$idx" }) { _, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { media ->
                                    InstagramExploreTile(
                                        media = media,
                                        isTallFeatured = false,
                                        onClick = { onMediaSelected(media) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }
                                repeat(cols - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                // Full Visual Discovery Experience: Browse Genres + Trending Spotlight + Explore Mosaic
                val gutter = 4.dp
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("instagram_explore_grid"),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(gutter)
                ) {
                    // A. Browse by Genre Visual Cards (Tapping opens dedicated Genre screen!)
                    if (browseGenreCards.isNotEmpty()) {
                        item(key = "discovery_browse_genres_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Browse by Genre",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Tap any genre",
                                    color = Color.White.copy(alpha = 0.55f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        item(key = "discovery_browse_genres_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.testTag("discovery_genre_cards_row")
                            ) {
                                items(browseGenreCards, key = { "genre_card_${it.title}" }) { card ->
                                    DiscoveryGenreVisualCard(
                                        card = card,
                                        onClick = { onOpenGenre(card.title) }
                                    )
                                }
                            }
                        }
                    }

                    // B. Trending Spotlight Wide Cards
                    if (trendingSpotlight.isNotEmpty()) {
                        item(key = "discovery_trending_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 12.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = NeliMagenta,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Trending Now",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onOpenGenre("Trending") }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "See all",
                                        color = NeliGenreCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = NeliGenreCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        item(key = "discovery_trending_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(trendingSpotlight, key = { "spot_${it.id}" }) { item ->
                                    TrendingSpotlightCard(
                                        media = item,
                                        onClick = { onMediaSelected(item) }
                                    )
                                }
                            }
                        }
                    }

                    // C. Explore Filter Pills + Quick "See All" Genre Link
                    item(key = "discovery_explore_header_and_chips") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Explore Feed",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                if (!selectedFilter.equals("For You", true)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .clickable { onOpenGenre(selectedFilter) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("discovery_open_selected_genre_btn")
                                    ) {
                                        Text(
                                            text = "Open $selectedFilter",
                                            color = NeliGenreCyan,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = NeliGenreCyan,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("discovery_filter_chips")
                            ) {
                                items(exploreFilters, key = { "exp_chip_$it" }) { filter ->
                                    val active = selectedFilter.equals(filter, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(
                                                if (active) NeliLogoButtonBrush
                                                else Brush.horizontalGradient(
                                                    listOf(
                                                        Color.White.copy(alpha = 0.08f),
                                                        Color.White.copy(alpha = 0.08f)
                                                    )
                                                )
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (active) Color.Transparent else Color.White.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(18.dp)
                                            )
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(18.dp),
                                                onClick = { selectedFilter = filter }
                                            )
                                            .clickable { selectedFilter = filter }
                                            .padding(horizontal = 14.dp, vertical = 7.dp)
                                            .testTag("discovery_chip_${filter.lowercase()}")
                                    ) {
                                        Text(
                                            text = filter,
                                            color = if (active) Color.White else Color.White.copy(alpha = 0.85f),
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // D. Instagram-Style 3-Column Visual Mosaic Feed
                    items(mosaicBlocks, key = { it.hashCode() }) { block ->
                        when (block) {
                            is ExploreRowBlock.MosaicFive -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp)
                                        .height(if (isTvDevice) 310.dp else 278.dp),
                                    horizontalArrangement = Arrangement.spacedBy(gutter)
                                ) {
                                    if (block.featuredOnRight) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(gutter)
                                        ) {
                                            InstagramExploreTile(
                                                media = block.smallTop,
                                                isTallFeatured = false,
                                                onClick = { onMediaSelected(block.smallTop) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                            InstagramExploreTile(
                                                media = block.smallBottom,
                                                isTallFeatured = false,
                                                onClick = { onMediaSelected(block.smallBottom) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                        InstagramExploreTile(
                                            media = block.featured,
                                            isTallFeatured = true,
                                            onClick = { onMediaSelected(block.featured) },
                                            modifier = Modifier
                                                .weight(2f)
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        InstagramExploreTile(
                                            media = block.featured,
                                            isTallFeatured = true,
                                            onClick = { onMediaSelected(block.featured) },
                                            modifier = Modifier
                                                .weight(2f)
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(gutter)
                                        ) {
                                            InstagramExploreTile(
                                                media = block.smallTop,
                                                isTallFeatured = false,
                                                onClick = { onMediaSelected(block.smallTop) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                            InstagramExploreTile(
                                                media = block.smallBottom,
                                                isTallFeatured = false,
                                                onClick = { onMediaSelected(block.smallBottom) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                    }
                                }
                            }

                            is ExploreRowBlock.TripleRow -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(gutter)
                                ) {
                                    block.items.forEach { item ->
                                        InstagramExploreTile(
                                            media = item,
                                            isTallFeatured = false,
                                            onClick = { onMediaSelected(item) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(0.75f)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    repeat(3 - block.items.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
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
private fun DiscoveryGenreVisualCard(
    card: DiscoveryGenreCardData,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .width(134.dp)
            .height(78.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(listOf(card.accentStart.copy(alpha = 0.85f), card.accentEnd))
            )
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(16.dp), focusScale = 1.07f, onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("discovery_genre_card_${card.title.lowercase()}")
    ) {
        if (card.previewImageUrl.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(card.previewImageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.32f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                card.accentEnd.copy(alpha = 0.86f),
                                card.accentStart.copy(alpha = 0.35f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = card.title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (card.count > 0) "${card.count} titles" else "Explore",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun TrendingSpotlightCard(
    media: MediaContent,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val artUrl = remember(media.id, media.backdropUrl, media.posterUrl) {
        MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.backdropUrl,
            media.posterUrl,
            media.streamUrl
        )
    }

    Box(
        modifier = Modifier
            .width(232.dp)
            .height(132.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NeliSurface)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(16.dp), focusScale = 1.06f, onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("discovery_spotlight_${media.id}")
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(artUrl)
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
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.15f),
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.92f)
                    )
                )
        )

        if (media.rating.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = NeliGold,
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = media.rating,
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = media.title,
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    if (media.isSeries) "Series" else "Movie",
                    media.releaseYear.takeIf { it.isNotBlank() },
                    media.primaryGenre.takeIf { it.isNotBlank() }
                ).joinToString(" • "),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InstagramExploreTile(
    media: MediaContent,
    isTallFeatured: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tileImage = remember(media.id, media.posterUrl, media.backdropUrl) {
        MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.posterUrl,
            media.backdropUrl,
            media.streamUrl
        )
    }

    Box(
        modifier = modifier
            .background(NeliSurface)
            .tvGeminiFocusable(shape = RoundedCornerShape(8.dp), onClick = onClick)
            .clickable { onClick() }
            .testTag("explore_tile_${media.id}")
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(tileImage)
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
                .height(if (isTallFeatured) 104.dp else 54.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                )
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.54f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            if (media.isSeries) {
                Text(
                    text = "SERIES",
                    color = NeliGenreCyan,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Black
                )
            } else if (media.narrated) {
                Text(
                    text = "SW",
                    color = Color(0xFF34D399),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Black
                )
            } else {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = if (isTallFeatured) 10.dp else 6.dp, vertical = if (isTallFeatured) 10.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = media.title,
                color = Color.White,
                fontSize = if (isTallFeatured) 14.5.sp else 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = if (isTallFeatured) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isTallFeatured) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (media.rating.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = NeliGold,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = media.rating,
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = listOfNotNull(
                            media.releaseYear.takeIf { it.isNotBlank() },
                            media.primaryGenre.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
