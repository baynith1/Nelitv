package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.tv.tvGeminiFocusable

private const val PREFS_RECENT_SEARCHES = "neli_recent_searches_prefs"
private const val KEY_RECENT_SEARCH_LIST = "recent_search_queries"

internal fun loadRecentSearches(context: Context): List<String> {
    return try {
        val raw = context.getSharedPreferences(PREFS_RECENT_SEARCHES, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_SEARCH_LIST, "")
            .orEmpty()
        raw.split("||").map { it.trim() }.filter { it.isNotBlank() }.distinct().take(10)
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun saveRecentSearch(context: Context, query: String): List<String> {
    val clean = query.trim()
    if (clean.length < 2) return loadRecentSearches(context)
    val updated = (listOf(clean) + loadRecentSearches(context).filterNot { it.equals(clean, true) }).take(10)
    runCatching {
        context.getSharedPreferences(PREFS_RECENT_SEARCHES, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_SEARCH_LIST, updated.joinToString("||"))
            .apply()
    }
    return updated
}

internal fun clearRecentSearches(context: Context) {
    runCatching {
        context.getSharedPreferences(PREFS_RECENT_SEARCHES, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RECENT_SEARCH_LIST)
            .apply()
    }
}

/**
 * MovieBox-Style Search & Discovery Screen in NeliPlay's Signature OLED & Magenta/Cyan/Gold Palette:
 * - Clean top search pill with instant keyword, title, English/original title, genre & cast matching.
 * - Idle state: Recent search chips (with Clear), "Everyone is searching" trending chips,
 *   and Movie / Series / Short TV numbered ranking card.
 * - Active search state: All / Movie / Series / Live TV filter tabs with crisp MovieBox list rows,
 *   plus graceful "not found" message with recommended titles.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NeliplayInstagramDiscoveryScreen(
    mediaCatalog: List<MediaContent>,
    liveChannels: List<LiveChannel>,
    catalogRotationSeed: Long,
    isRefreshing: Boolean,
    isTvDevice: Boolean = false,
    exploreListState: LazyListState = rememberLazyListState(),
    searchListState: LazyListState = rememberLazyListState(),
    externalQuery: String? = null,
    onExternalQueryChange: ((String) -> Unit)? = null,
    onRefreshDiscovery: () -> Unit,
    onShuffleExplore: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    onChannelSelected: (LiveChannel) -> Unit,
    onOpenGenre: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val isFamilyMode = NeliThemeManager.isFamilyModeEnabled
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 22.dp) + 6.dp

    var internalQuery by rememberSaveable { mutableStateOf("") }
    val query = externalQuery ?: internalQuery
    val setQuery: (String) -> Unit = { updated ->
        if (onExternalQueryChange != null) onExternalQueryChange(updated) else internalQuery = updated
    }

    var recentSearches by remember { mutableStateOf(loadRecentSearches(context)) }
    var idleRankTab by rememberSaveable { mutableStateOf("Movie") }
    var resultFilterTab by rememberSaveable { mutableStateOf("All") }
    val discoveryScrollScope = rememberCoroutineScope()

    LaunchedEffect(query) {
        if (query.isEmpty()) {
            recentSearches = loadRecentSearches(context)
        }
    }

    val safeCatalog = remember(mediaCatalog, isFamilyMode) {
        mediaCatalog.filter {
            it.published && !it.isSportsCategory &&
                (!isFamilyMode || (!it.isAdult && it.contentTypeTag != "mature_romance" && !it.rating.equals("18+", true)))
        }
    }

    val indexedMedia by produceState<List<Pair<MediaContent, String>>>(
        initialValue = emptyList(),
        key1 = safeCatalog
    ) {
        value = withContext(Dispatchers.Default) {
            safeCatalog.map { media ->
                val searchable = buildString(192) {
                    append(media.title).append(' ')
                    append(media.originalTitle).append(' ')
                    append(media.alternativeTitle).append(' ')
                    append(media.genre).append(' ')
                    append(media.primaryGenre).append(' ')
                    media.subGenres.forEach { append(it).append(' ') }
                    append(media.synopsis).append(' ')
                    append(media.releaseYear).append(' ')
                    append(media.production).append(' ')
                    media.productionCountries.forEach { append(it).append(' ') }
                    media.cast.forEach { append(it.name).append(' ') }
                }.lowercase()
                media to searchable
            }
        }
    }

    val cleanQuery = query.trim()
    val queryLower = cleanQuery.lowercase()
    val queryTokens = remember(queryLower) {
        queryLower.split(Regex("\\s+")).filter { it.length >= 2 }
    }

    // Scroll search results back to the top whenever the user enters/updates a query or switches filter tabs
    LaunchedEffect(cleanQuery, resultFilterTab) {
        if (cleanQuery.isNotBlank()) {
            searchListState.scrollToItem(0)
        }
    }

    // Trigger remote Hongniu search sync when query changes so missing English/keyword titles pull live quickly
    LaunchedEffect(cleanQuery) {
        if (cleanQuery.length >= 2) {
            kotlinx.coroutines.delay(150L)
            MediaContentRepository.searchHongniuRemote(cleanQuery)
        }
    }

    val searchResultsMedia = remember(safeCatalog, indexedMedia, queryLower, queryTokens, resultFilterTab) {
        if (queryLower.isBlank()) {
            emptyList()
        } else {
            val matched = if (indexedMedia.isNotEmpty()) {
                indexedMedia.mapNotNull { (media, searchable) ->
                    val directMatch = searchable.contains(queryLower)
                    val tokenMatch = queryTokens.isNotEmpty() && queryTokens.all { searchable.contains(it) }
                    if (!directMatch && !tokenMatch) return@mapNotNull null

                    val matchesTab = when (resultFilterTab) {
                        "Movie" -> media.isMovie && !media.isSeries
                        "Series" -> media.isSeries
                        "Live TV" -> false
                        else -> true
                    }
                    if (matchesTab) media else null
                }
            } else {
                safeCatalog.filter { media ->
                    val searchable = buildString {
                        append(media.title).append(' ')
                        append(media.originalTitle).append(' ')
                        append(media.alternativeTitle).append(' ')
                        append(media.genre).append(' ')
                        append(media.primaryGenre).append(' ')
                        append(media.subGenres.joinToString(" ")).append(' ')
                        append(media.synopsis).append(' ')
                        append(media.releaseYear).append(' ')
                        append(media.production).append(' ')
                        append(media.productionCountries.joinToString(" ")).append(' ')
                        append(media.cast.joinToString(" ") { it.name })
                    }.lowercase()

                    val directMatch = searchable.contains(queryLower)
                    val tokenMatch = queryTokens.isNotEmpty() && queryTokens.all { searchable.contains(it) }
                    if (!directMatch && !tokenMatch) return@filter false

                    when (resultFilterTab) {
                        "Movie" -> media.isMovie && !media.isSeries
                        "Series" -> media.isSeries
                        "Live TV" -> false
                        else -> true
                    }
                }
            }
            matched.sortedByDescending { m ->
                var score = 0
                if (m.title.equals(cleanQuery, ignoreCase = true)) score += 100
                else if (m.title.startsWith(cleanQuery, ignoreCase = true)) score += 60
                else if (m.title.contains(cleanQuery, ignoreCase = true)) score += 35
                if (m.releaseYear.startsWith("2026")) score += 15
                else if (m.releaseYear.startsWith("2025")) score += 10
                score + (m.rating.toDoubleOrNull()?.toInt() ?: 5)
            }
        }
    }

    val searchResultsLive = remember(liveChannels, queryLower, resultFilterTab) {
        if (queryLower.isBlank() || resultFilterTab == "Movie" || resultFilterTab == "Series") {
            emptyList()
        } else {
            liveChannels.filter { ch ->
                ch.name.contains(queryLower, ignoreCase = true) ||
                    ch.description.contains(queryLower, ignoreCase = true) ||
                    ch.categories.any { it.contains(queryLower, ignoreCase = true) }
            }
        }
    }

    val trendingKeywords = remember(safeCatalog) {
        safeCatalog
            .filter { it.title.length in 3..26 }
            .sortedByDescending { (if (it.releaseYear.startsWith("2026")) 20 else 0) + (it.rating.toDoubleOrNull()?.toInt() ?: 5) }
            .map { it.title }
            .distinct()
            .take(8)
    }

    val idleRankedItems = remember(safeCatalog, idleRankTab) {
        val pool = when (idleRankTab) {
            "Series" -> safeCatalog.filter { it.isSeries && !it.isVerticalShortDrama }
            "Short TV" -> safeCatalog.filter { it.isVerticalShortDrama || it.isShortDrama }
            else -> safeCatalog.filter { it.isMovie && !it.isSeries }
        }
        pool.sortedByDescending {
            (if (it.releaseYear.startsWith("2026")) 30 else if (it.releaseYear.startsWith("2025")) 20 else 0) +
                (it.rating.toDoubleOrNull()?.times(3)?.toInt() ?: 15)
        }.take(15)
    }

    val recommendedFallback = remember(safeCatalog) {
        safeCatalog
            .filter { it.isMovie }
            .sortedByDescending { (if (it.releaseYear.startsWith("2026")) 20 else 0) + (it.rating.toDoubleOrNull()?.toInt() ?: 6) }
            .take(10)
    }

    val commitSearch: (String) -> Unit = { term ->
        val clean = term.trim()
        setQuery(clean)
        if (clean.length >= 2) {
            recentSearches = saveRecentSearch(context, clean)
        }
        discoveryScrollScope.launch {
            searchListState.scrollToItem(0)
        }
        focusManager.clearFocus()
    }

    val pullRefreshState = rememberPullToRefreshState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("discovery_search_screen")
    ) {
        // ── MovieBox Top Search Bar ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = safeTop, bottom = 10.dp, start = 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1E1E25))
                    .border(0.7.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = NeliTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search Movie / Series / Genre / Cast",
                            color = NeliTextSecondary,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { setQuery(it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = NeliTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(NeliMagenta),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { commitSearch(query) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discovery_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            setQuery("")
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = NeliTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Search",
                        color = NeliMagenta,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { commitSearch(query) }
                    )
                }
            }
        }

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
            if (cleanQuery.isBlank()) {
                // ── IDLE SEARCH VIEW (Screenshots 1 & 2: Recent + Everyone is searching + Ranked List) ──
                LazyColumn(
                    state = exploreListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (recentSearches.isNotEmpty()) {
                        item(key = "recent_searches_block") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Recent",
                                        color = NeliTextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(8.dp),
                                                onClick = {
                                                    clearRecentSearches(context)
                                                    recentSearches = emptyList()
                                                }
                                            )
                                            .clickable {
                                                clearRecentSearches(context)
                                                recentSearches = emptyList()
                                            }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Clear recent searches",
                                            tint = NeliTextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Clear",
                                            color = NeliTextSecondary,
                                            fontSize = 13.sp
                                        )
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    recentSearches.forEach { term ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(Color(0xFF1E1E25))
                                                .tvGeminiFocusable(
                                                    shape = RoundedCornerShape(7.dp),
                                                    onClick = { commitSearch(term) }
                                                )
                                                .clickable { commitSearch(term) }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = term,
                                                color = NeliTextPrimary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (trendingKeywords.isNotEmpty()) {
                        item(key = "trending_searches_block") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = NeliWarmOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Everyone is searching",
                                        color = NeliTextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    trendingKeywords.forEach { term ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(Color(0xFF1E1E25))
                                                .tvGeminiFocusable(
                                                    shape = RoundedCornerShape(7.dp),
                                                    onClick = { commitSearch(term) }
                                                )
                                                .clickable { commitSearch(term) }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = term,
                                                color = NeliTextPrimary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Start.io Production MREC (300x250 Rich/Video Ad) between Trending Searches & Ranking List (0 ads on TV)
                    if (!isTvDevice) {
                        item(key = "search_idle_startio_mrec") {
                            com.example.ads.StartIoMrecAd(
                                adTag = "search_idle_mrec",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Movie / Series / Short TV Ranking Tabs (ONLY real categories!)
                    item(key = "idle_ranking_tabs") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(22.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf("Movie", "Series", "Short TV").forEach { tab ->
                                    val selected = idleRankTab == tab
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(8.dp),
                                                onClick = { idleRankTab = tab }
                                            )
                                            .clickable { idleRankTab = tab }
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = tab,
                                            color = if (selected) NeliTextPrimary else NeliTextSecondary,
                                            fontSize = 15.5.sp,
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                        )
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(if (selected) 36.dp else 0.dp)
                                                .height(2.5.dp)
                                                .clip(CircleShape)
                                                .background(NeliLogoButtonBrush)
                                        )
                                    }
                                }
                            }

                            // Rounded Dark Ranking Container Card (MovieBox Screenshot 1)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF13131A))
                                    .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                idleRankedItems.forEachIndexed { idx, media ->
                                    MovieBoxSearchRankedRow(
                                        rank = idx + 1,
                                        media = media,
                                        onClick = { onMediaSelected(media) }
                                    )
                                }
                            }
                        }
                    }
                    if (!isTvDevice) {
                        item(key = "search_idle_startio_banner") {
                            com.example.ads.StartIoBannerAd(
                                adTag = "search_idle_bottom_banner",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else {
                // ── ACTIVE SEARCH RESULTS VIEW (Screenshot 3) ──
                Column(modifier = Modifier.fillMaxSize()) {
                    // Underlined Filter Tabs: All / Movie / Series / Live TV
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        listOf("All", "Movie", "Series", "Live TV").forEach { tab ->
                            val selected = resultFilterTab == tab
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(8.dp),
                                        onClick = { resultFilterTab = tab }
                                    )
                                    .clickable { resultFilterTab = tab }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = tab,
                                    color = if (selected) NeliTextPrimary else NeliTextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 28.dp else 0.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(NeliLogoButtonBrush)
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                    LazyColumn(
                        state = searchListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Start.io Production Banner inside Active Search Results (0 ads on TV)
                        if (!isTvDevice) {
                            item(key = "search_active_startio_banner") {
                                com.example.ads.StartIoBannerAd(
                                    adTag = "search_active_results_banner",
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        // Matching Live TV channels
                        if (searchResultsLive.isNotEmpty()) {
                            items(searchResultsLive, key = { "live_res_${it.id}" }) { ch ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF15151C))
                                        .tvGeminiFocusable(
                                            shape = RoundedCornerShape(10.dp),
                                            onClick = { onChannelSelected(ch) }
                                        )
                                        .clickable { onChannelSelected(ch) }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF20202A)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (ch.thumbnailUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = ch.thumbnailUrl,
                                                contentDescription = ch.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.LiveTv, contentDescription = null, tint = NeliMagenta)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = ch.name,
                                            color = NeliTextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "LIVE TV • ${ch.categories.firstOrNull() ?: "Broadcast"}",
                                            color = NeliMagenta,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(NeliLogoButtonBrush),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Watch Live", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        // Matching Movies & Series (MovieBox Result Rows)
                        items(searchResultsMedia, key = { "media_res_${it.id}" }) { media ->
                            MovieBoxSearchResultRow(
                                media = media,
                                onClick = {
                                    recentSearches = saveRecentSearch(context, cleanQuery)
                                    onMediaSelected(media)
                                }
                            )
                        }

                        // Graceful Empty State + Recommended Titles
                        if (searchResultsMedia.isEmpty() && searchResultsLive.isEmpty()) {
                            item(key = "search_not_found_notice") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "\"$cleanQuery\" is not currently available",
                                        color = NeliTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Check out these recommended titles instead:",
                                        color = NeliTextSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                            items(recommendedFallback, key = { "rec_fb_${it.id}" }) { media ->
                                MovieBoxSearchResultRow(
                                    media = media,
                                    onClick = { onMediaSelected(media) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieBoxSearchRankedRow(
    rank: Int,
    media: MediaContent,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val posterUrl = MediaContentRepository.resolveGuaranteedMediaImageUrl(
        media.posterUrl,
        media.backdropUrl,
        media.streamUrl
    )
    val badgeBg = when (rank) {
        1 -> NeliMagenta
        2 -> NeliWarmOrange
        3 -> NeliGold
        else -> Color(0xCC2A2A35)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("search_ranked_item_${media.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(58.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1D1D25))
        ) {
            AsyncImage(
                model = remember(posterUrl) {
                    ImageRequest.Builder(context)
                        .data(posterUrl)
                        .size(180, 270)
                        .crossfade(false)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build()
                },
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(topStart = 8.dp, bottomEnd = 6.dp))
                    .background(badgeBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$rank",
                    color = if (rank == 3) Color.Black else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = media.title,
                color = NeliTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            MovieBoxCompactMetaRow(media = media)
        }
    }
}

@Composable
private fun MovieBoxSearchResultRow(
    media: MediaContent,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val posterUrl = MediaContentRepository.resolveGuaranteedMediaImageUrl(
        media.posterUrl,
        media.backdropUrl,
        media.streamUrl
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("search_result_item_${media.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(62.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1A22))
        ) {
            AsyncImage(
                model = remember(posterUrl) {
                    ImageRequest.Builder(context)
                        .data(posterUrl)
                        .size(180, 270)
                        .crossfade(false)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build()
                },
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = media.title,
                color = NeliTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            MovieBoxCompactMetaRow(media = media)
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0xFF1F1F28))
                .border(0.8.dp, NeliMagenta.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Open ${media.title}",
                tint = NeliMagenta,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun MovieBoxCompactMetaRow(media: MediaContent) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = if (media.isSeries) Icons.Default.Tv else Icons.Default.Movie,
            contentDescription = null,
            tint = NeliTextSecondary,
            modifier = Modifier.size(13.dp)
        )
        val rating = media.rating.toDoubleOrNull()
        if (rating != null && rating > 0.0) {
            Text("|", color = NeliTextSecondary.copy(alpha = 0.45f), fontSize = 11.sp)
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = NeliGold,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "%.1f".format(rating),
                color = NeliGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        val extra = buildList {
            media.releaseYear.take(4).takeIf { it.isNotBlank() }?.let { add(it) }
            val country = media.productionCountries.firstOrNull()?.takeIf { it.isNotBlank() }
                ?: media.production.takeIf { it.isNotBlank() && !it.equals("International", true) }
            if (!country.isNullOrBlank()) add(country)
            media.primaryGenre.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        if (extra.isNotEmpty()) {
            Text(
                text = "| " + extra.joinToString(" | "),
                color = NeliTextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
