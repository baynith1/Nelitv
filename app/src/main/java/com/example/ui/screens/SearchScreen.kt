package com.example.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ads.NeliAdManager
import com.example.ads.NeliUnityBannerAd
import com.example.data.NeliSearchCoordinator
import com.example.data.SearchUiPhase
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager

import android.content.Context
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.data.NeliUserTasteEngine

private const val SEARCH_HISTORY_PREFS = "neli_search_history_v1"
private const val KEY_RECENT_SEARCHES = "recent_queries_pipe"

private fun loadNeliSearchHistory(context: Context): List<String> {
    return runCatching {
        val raw = context.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_SEARCHES, "")
            .orEmpty()
        raw.split("|||").map { it.trim() }.filter { it.length >= 2 }.distinct().take(8)
    }.getOrDefault(emptyList())
}

private fun saveNeliSearchHistory(context: Context, query: String): List<String> {
    val clean = query.trim()
    if (clean.length < 2) return loadNeliSearchHistory(context)
    val updated = (listOf(clean) + loadNeliSearchHistory(context).filterNot { it.equals(clean, ignoreCase = true) }).take(8)
    runCatching {
        context.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_SEARCHES, updated.joinToString("|||"))
            .apply()
    }
    return updated
}

private fun clearNeliSearchHistory(context: Context) {
    runCatching {
        context.getSharedPreferences(SEARCH_HISTORY_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RECENT_SEARCHES)
            .apply()
    }
}

private enum class SearchCategoryFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
    SHORT_TV("Short TV"),
    SWAHILI_DJ("Swahili"),
    ANIME("Anime"),
    LIVE_TV("Live TV"),
    KIDS("Kids"),
    SPORTS("Sports")
}

private enum class SearchSortOption(val label: String) {
    RELEVANCE("Best Match"),
    NEWEST("Newest"),
    TOP_RATED("Top Rated")
}

@Composable
fun SearchScreen(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    onChannelSelected: (LiveChannel) -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val isLightMode = NeliThemeManager.isLightMode
    var query by rememberSaveable { mutableStateOf("") }
    var isQueryCommitted by rememberSaveable { mutableStateOf(false) }
    var selectedFilter by rememberSaveable { mutableStateOf(SearchCategoryFilter.ALL) }
    var selectedSort by rememberSaveable { mutableStateOf(SearchSortOption.RELEVANCE) }
    var recentSearches by remember { mutableStateOf(loadNeliSearchHistory(context)) }
    val trendingChips = remember {
        listOf("Spider-Man", "Swahili", "Action", "K-Drama", "Anime", "Series", "2026", "Comedy")
    }
    val resultsGridState = rememberLazyGridState()
    val idleListState = rememberLazyListState()

    val coroutineScope = rememberCoroutineScope()
    val searchCoordinator = remember(coroutineScope) {
        NeliSearchCoordinator(scope = coroutineScope)
    }
    val searchUiState by searchCoordinator.state.collectAsState()
    val cleanQuery = query.trim().lowercase()

    val commitSearchQuery: (String) -> Unit = { chosen ->
        val trimmed = chosen.trim()
        query = trimmed
        isQueryCommitted = trimmed.isNotEmpty()
        if (trimmed.length >= 2) {
            recentSearches = saveNeliSearchHistory(context, trimmed)
            NeliUserTasteEngine.recordSearchInterest(context, trimmed)
        }
        focusManager.clearFocus()
    }

    val allowMatureInSearch = !NeliThemeManager.isFamilyModeEnabled

    LaunchedEffect(query, allowMatureInSearch) {
        searchCoordinator.updateQuery(
            rawQuery = query,
            localCatalog = mediaCatalog,
            channels = channels,
            allowMature = allowMatureInSearch
        )
    }

    LaunchedEffect(mediaCatalog, channels) {
        searchCoordinator.onCatalogUpdated(localCatalog = mediaCatalog, channels = channels)
    }

    LaunchedEffect(cleanQuery, selectedFilter) {
        if (cleanQuery.isNotEmpty()) {
            resultsGridState.scrollToItem(0)
        } else {
            idleListState.scrollToItem(0)
        }
    }

    // Filtered Live Channels from Coordinator
    val filteredChannels by remember(searchUiState.channelResults, selectedFilter) {
        derivedStateOf {
            if (selectedFilter == SearchCategoryFilter.MOVIES ||
                selectedFilter == SearchCategoryFilter.SERIES ||
                selectedFilter == SearchCategoryFilter.SHORT_TV ||
                selectedFilter == SearchCategoryFilter.ANIME
            ) {
                emptyList()
            } else {
                searchUiState.channelResults.filter { ch ->
                    when (selectedFilter) {
                        SearchCategoryFilter.ALL -> true
                        SearchCategoryFilter.LIVE_TV -> true
                        SearchCategoryFilter.SPORTS -> ch.categories.any { it.contains("sport", ignoreCase = true) }
                        SearchCategoryFilter.KIDS -> ch.categories.any { it.contains("kid", ignoreCase = true) }
                        SearchCategoryFilter.SWAHILI_DJ -> ch.language.equals("sw", ignoreCase = true)
                        else -> false
                    }
                }
            }
        }
    }

    // Filtered Movies, Series & Short TV from Coordinator (incremental pagination + user sort)
    val filteredMedia by remember(searchUiState.visibleMedia, selectedFilter, selectedSort) {
        derivedStateOf {
            if (selectedFilter == SearchCategoryFilter.LIVE_TV || selectedFilter == SearchCategoryFilter.SPORTS) {
                emptyList()
            } else {
                val base = searchUiState.visibleMedia.filter { media ->
                    when (selectedFilter) {
                        SearchCategoryFilter.ALL -> true
                        SearchCategoryFilter.MOVIES -> !media.isSeries && !media.isVerticalShortDrama && !media.isShortDrama
                        SearchCategoryFilter.SERIES -> media.isSeries && !media.isVerticalShortDrama && !media.isShortDrama
                        SearchCategoryFilter.SHORT_TV -> media.isVerticalShortDrama || media.isShortDrama
                        SearchCategoryFilter.SWAHILI_DJ -> media.hasSwahiliBadge
                        SearchCategoryFilter.ANIME -> media.isAnime
                        SearchCategoryFilter.KIDS -> media.isKids ||
                            media.genre.contains("Animation", ignoreCase = true) ||
                            media.genre.contains("Family", ignoreCase = true)
                        else -> false
                    }
                }
                when (selectedSort) {
                    SearchSortOption.RELEVANCE -> base
                    SearchSortOption.NEWEST -> base.sortedByDescending { media ->
                        media.releaseYear.filter { it.isDigit() }.take(4).toIntOrNull() ?: 0
                    }
                    SearchSortOption.TOP_RATED -> base.sortedByDescending { media ->
                        media.rating.trim().toDoubleOrNull() ?: 0.0
                    }
                }
            }
        }
    }

    val isSearchActive = searchUiState.phase != SearchUiPhase.IDLE && cleanQuery.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("search_screen")
    ) {
        // Top Search Input Glass Card
        Surface(
            color = if (isLightMode) Color(0xF7FFFFFF) else Color(0xF00A0F26),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (isLightMode) Color(0x33FF2E7E) else Color(0x3300E5FF)
            )
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    isQueryCommitted = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_text_input"),
                placeholder = {
                    Text(
                        text = "Search movies, live TV, series, DJ Swahili...",
                        color = NeliTextSecondary.copy(alpha = 0.7f),
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = if (cleanQuery.isNotEmpty()) NeliGenreCyan else NeliTextSecondary
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                query = ""
                                isQueryCommitted = false
                                focusManager.clearFocus()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = NeliTextSecondary
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { commitSearchQuery(query) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = NeliTextPrimary,
                    unfocusedTextColor = NeliTextPrimary,
                    cursorColor = NeliGenreCyan
                )
            )
        }

        // Category Filter Chips Row (48.dp minimum touch target)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SearchCategoryFilter.entries) { filter ->
                val isSelected = selectedFilter == filter
                val chipBg = if (isSelected) {
                    Brush.horizontalGradient(listOf(Color(0xFFFF2E7E), Color(0xFFFF6B00)))
                } else {
                    Brush.horizontalGradient(
                        if (isLightMode) listOf(Color(0xFFF1F5F9), Color(0xFFE2E8F0))
                        else listOf(Color(0x221E293B), Color(0x33334155))
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(chipBg)
                        .border(
                            1.dp,
                            if (isSelected) Color(0xFFFF2E7E) else Color(0x22FFFFFF),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { selectedFilter = filter }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("filter_chip_${filter.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = filter.label,
                        color = if (isSelected) Color.White else NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        val liveWordSuggestions = remember(
            cleanQuery,
            searchUiState.suggestions,
            filteredChannels,
            filteredMedia,
            recentSearches
        ) {
            if (cleanQuery.isEmpty()) emptyList()
            else buildList {
                addAll(recentSearches.filter { it.contains(cleanQuery, ignoreCase = true) }.take(3))
                addAll(searchUiState.suggestions)
                addAll(filteredChannels.take(4).map { it.name })
                addAll(filteredMedia.take(8).map { it.title })
            }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .take(12)
        }

        // YouTube-Style Live Word Suggestions FIRST while typing (before committing Search)
        if (isSearchActive && !isQueryCommitted) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("search_youtube_word_suggestions_list"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                if (liveWordSuggestions.isEmpty()) {
                    item(key = "sug_search_exact") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .clickable { commitSearchQuery(query) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = NeliGenreCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Search \"$query\"",
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    items(liveWordSuggestions, key = { "yt_sug_$it" }) { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .clickable { commitSearchQuery(suggestion) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("search_suggestion_${suggestion.lowercase().replace(" ", "_")}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = NeliTextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = suggestion,
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    query = suggestion
                                    isQueryCommitted = false
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NorthWest,
                                    contentDescription = "Fill search",
                                    tint = NeliGenreCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else if (isSearchActive) {
            // Committed Live Search Results
            val totalResults = filteredChannels.size + filteredMedia.size
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Results ($totalResults)",
                    color = NeliTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "for \"$query\"",
                    color = NeliGenreCyan,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Sort pills row when multiple media titles match
            if (filteredMedia.size > 1) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .testTag("search_sort_row"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SearchSortOption.entries) { option ->
                        val isSortSelected = selectedSort == option
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSortSelected) NeliGenreCyan.copy(alpha = 0.2f)
                                    else if (isLightMode) Color(0xFFF1F5F9)
                                    else Color(0x221E293B)
                                )
                                .border(
                                    1.dp,
                                    if (isSortSelected) NeliGenreCyan else Color(0x22FFFFFF),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedSort = option }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("search_sort_${option.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = option.label,
                                color = if (isSortSelected) NeliGenreCyan else NeliTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSortSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            if (searchUiState.phase == SearchUiPhase.LOADING && totalResults == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                        .testTag("search_loading_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = NeliGenreCyan)
                        Text(
                            text = "Searching catalog...",
                            color = NeliTextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
            } else if (searchUiState.phase == SearchUiPhase.ERROR && totalResults == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                        .testTag("search_error_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = searchUiState.errorMessage.ifBlank { "Search temporarily unavailable." },
                            color = NeliTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        OutlinedButton(
                            onClick = {
                                searchCoordinator.updateQuery(query, mediaCatalog, channels, allowMature = allowMatureInSearch)
                            },
                            modifier = Modifier.testTag("search_retry_button")
                        ) {
                            Text("Retry", color = NeliGenreCyan)
                        }
                    }
                }
            } else if (totalResults == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                        .testTag("search_empty_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = NeliTextSecondary.copy(alpha = 0.4f)
                        )
                        Text(
                            text = "No results found for \"$query\"",
                            color = NeliTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Try searching by movie title, actor, genre, release year, or Live TV channel.",
                            color = NeliTextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.widthIn(max = 280.dp),
                            lineHeight = 18.sp
                        )
                    }
                }
            } else {
                if (searchUiState.phase == SearchUiPhase.PARTIAL) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = NeliGenreCyan
                        )
                        Text(
                            text = "Loading more results...",
                            color = NeliTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                LazyVerticalGrid(
                    state = resultsGridState,
                    columns = GridCells.Adaptive(minSize = 140.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("search_results_grid"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (filteredChannels.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.LiveTv, contentDescription = null, tint = Color(0xFFFF2E7E), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Live TV Channels (${filteredChannels.size})", color = NeliTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        items(filteredChannels, key = { "ch_${it.id}" }) { channel ->
                            SearchChannelCard(
                                channel = channel,
                                onClick = { onChannelSelected(channel) }
                            )
                        }
                    }

                    if (filteredMedia.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Icon(Icons.Default.Movie, contentDescription = null, tint = NeliGenreCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Movies & Series (${filteredMedia.size})", color = NeliTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        val adInterval = NeliAdManager.placementConfig.value.searchNativeInterval.coerceAtLeast(5)
                        val mediaChunks = filteredMedia.chunked(adInterval)
                        mediaChunks.forEachIndexed { chunkIdx, chunk ->
                            items(chunk, key = { "media_${it.id}" }) { media ->
                                SearchMediaCard(
                                    media = media,
                                    onClick = {
                                        if (query.trim().length >= 2) {
                                            recentSearches = saveNeliSearchHistory(context, query)
                                            NeliUserTasteEngine.recordSearchInterest(context, query)
                                        }
                                        onMediaSelected(media)
                                    }
                                )
                            }
                            if (chunkIdx < mediaChunks.lastIndex || filteredMedia.size >= adInterval) {
                                item(
                                    span = { GridItemSpan(maxLineSpan) },
                                    key = "search_banner_slot_$chunkIdx"
                                ) {
                                    NeliUnityBannerAd(
                                        adTag = "search_results_$chunkIdx",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (searchUiState.hasMore) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "search_load_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedButton(
                                        onClick = { searchCoordinator.loadMore() },
                                        modifier = Modifier.testTag("search_load_more_button")
                                    ) {
                                        Text("Load More", color = NeliGenreCyan, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Default: Trending, Recommendations & Genres
            LazyColumn(
                state = idleListState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("search_recommendations_list"),
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 0. Recent Searches (Persisted with 1-tap search & clear)
                if (recentSearches.isNotEmpty()) {
                    item(key = "recent_searches_block") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_recent_section"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.History,
                                        contentDescription = null,
                                        tint = NeliGenreCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Recent Searches",
                                        color = NeliTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            clearNeliSearchHistory(context)
                                            recentSearches = emptyList()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("search_clear_recent_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Clear",
                                        color = NeliMagenta,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(recentSearches, key = { "recent_$it" }) { item ->
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isLightMode) Color(0xFFF1F5F9) else Color(0xFF141D36))
                                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                                            .clickable { commitSearchQuery(item) }
                                            .padding(horizontal = 14.dp, vertical = 9.dp)
                                            .testTag("recent_chip_${item.lowercase().replace(" ", "_")}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = item,
                                            color = NeliTextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 0B. Trending Quick Searches (English & Swahili)
                item(key = "trending_chips_block") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_trending_chips_section"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TrendingUp,
                                contentDescription = null,
                                tint = NeliMagenta,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Popular Searches",
                                color = NeliTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(trendingChips, key = { "trend_$it" }) { chip ->
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(if (isLightMode) Color(0xFFFFF1F6) else Color(0xFF1B122B))
                                        .border(1.dp, NeliMagenta.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                        .clickable { commitSearchQuery(chip) }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                        .testTag("trending_chip_${chip.lowercase().replace(" ", "_")}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = chip,
                                        color = if (isLightMode) Color(0xFFBE123C) else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // 1. Recommended Live TV Channels
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🔥 Trending Live TV",
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(channels.take(10), key = { "rec_ch_${it.id}" }) { channel ->
                                SearchChannelCard(
                                    channel = channel,
                                    modifier = Modifier.width(140.dp),
                                    onClick = { onChannelSelected(channel) }
                                )
                            }
                        }
                    }
                }

                // 3. Recommended Movies & Series
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🎬 Recommended Cinema",
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(mediaCatalog.take(10), key = { "rec_media_${it.id}" }) { media ->
                                SearchMediaCard(
                                    media = media,
                                    modifier = Modifier.width(130.dp),
                                    onClick = { onMediaSelected(media) }
                                )
                            }
                        }
                    }
                }

                // 4. Unity Ads Banner in Search (collapses to 0dp on no-fill / TV / VIP)
                item {
                    NeliUnityBannerAd(
                        adTag = "search_default",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchChannelCard(
    channel: LiveChannel,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("search_channel_card_${channel.id}"),
        colors = CardDefaults.cardColors(containerColor = Color(0xF0101935)),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x33263560))
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f),
                contentAlignment = Alignment.Center
            ) {
                com.example.ui.components.LuminousChannelLogoStage(
                    channel = channel,
                    modifier = Modifier.fillMaxSize(),
                    stageCornerRadius = 12.dp,
                    plaqueCornerRadius = 9.dp,
                    outerPadding = 6.dp,
                    logoPadding = 6.dp,
                    compact = true,
                    decodeWidthPx = 420,
                    decodeHeightPx = 260,
                    tagPrefix = "search_channel_logo"
                )

                // Live Badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFE50914))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text("LIVE", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = channel.name,
                color = NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "Watch Free • Ads",
                color = Color(0xFF00E5FF),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SearchMediaCard(
    media: MediaContent,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("search_media_card_${media.id}"),
        colors = CardDefaults.cardColors(containerColor = Color(0xF0101935)),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x33263560))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(Color(0xFF1E293B))
            ) {
                NeliCinemaArtworkImage(
                    mediaId = media.id,
                    primaryUrl = media.posterUrl,
                    secondaryUrl = media.backdropUrl,
                    isBackdrop = false,
                    contentDescription = media.title,
                    widthPx = 220,
                    heightPx = 330,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-right badge: SWAHILI / ANIME / SERIES
                val topBadgeText = when {
                    media.hasSwahiliBadge -> "SWAHILI"
                    media.isAnime -> "ANIME"
                    media.isSeries -> "SERIES"
                    else -> ""
                }
                if (topBadgeText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when (topBadgeText) {
                                    "SWAHILI" -> Color(0xFFFF2E7E)
                                    "ANIME" -> Color(0xFF7C3AED)
                                    else -> Color(0xCC0A1128)
                                }
                            )
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(topBadgeText, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            Column(modifier = Modifier.padding(7.dp)) {
                Text(
                    text = media.cleanDisplayTitle,
                    color = NeliTextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = listOfNotNull(
                        media.releaseYear.takeIf { it.isNotBlank() },
                        if (media.isSeries) "Series" else "Movie",
                        media.primaryGenre.takeIf { it.isNotBlank() }
                    ).take(2).joinToString(" • "),
                    color = NeliTextSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
