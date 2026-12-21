package com.example.ui.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.NeliSearchCoordinator
import com.example.data.SearchUiPhase
import com.example.data.TmdbRepository
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta

import androidx.compose.ui.platform.LocalContext
import com.example.data.NeliUserTasteEngine

private enum class TvSearchFilterTab(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
    SWAHILI("Swahili"),
    ANIME("Anime"),
    LIVE_TV("Live TV")
}

@Composable
fun NeliTvSearchPage(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    initialQuery: String = "",
    onBack: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val searchFieldFocusRequester = remember { FocusRequester() }
    val coordinator = remember(scope) { NeliSearchCoordinator(scope = scope, debounceMs = 110L) }
    val uiState by coordinator.state.collectAsState()
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    var activeFilter by rememberSaveable { mutableStateOf(TvSearchFilterTab.ALL) }
    val gridState = rememberLazyGridState()

    // Sync external voice-triggered initialQuery into the input immediately
    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && query != initialQuery) {
            query = initialQuery
        }
    }

    // Pre-warm TMDB HTTP/2 search socket the instant TV Search opens
    LaunchedEffect(Unit) {
        TmdbRepository.prewarmSearchConnection()
        if (initialQuery.isBlank()) {
            runCatching { searchFieldFocusRequester.requestFocus() }
        }
    }

    // Decoupled query effect so background catalog updates NEVER cancel an active TV search
    LaunchedEffect(query) {
        coordinator.updateQuery(
            rawQuery = query,
            localCatalog = mediaCatalog,
            channels = channels,
            allowMature = false,
            immediate = query.isNotBlank() && query == initialQuery
        )
    }

    LaunchedEffect(mediaCatalog, channels) {
        coordinator.onCatalogUpdated(localCatalog = mediaCatalog, channels = channels)
    }

    LaunchedEffect(query, activeFilter) {
        if (query.isNotBlank()) {
            runCatching { gridState.scrollToItem(0) }
        }
    }

    val filteredChannels = remember(uiState.channelResults, activeFilter) {
        when (activeFilter) {
            TvSearchFilterTab.ALL, TvSearchFilterTab.LIVE_TV -> uiState.channelResults
            TvSearchFilterTab.SWAHILI -> uiState.channelResults.filter { it.language.equals("sw", ignoreCase = true) }
            else -> emptyList()
        }
    }
    val filteredMedia = remember(uiState.visibleMedia, activeFilter) {
        when (activeFilter) {
            TvSearchFilterTab.ALL -> uiState.visibleMedia
            TvSearchFilterTab.MOVIES -> uiState.visibleMedia.filter { !it.isSeries }
            TvSearchFilterTab.SERIES -> uiState.visibleMedia.filter { it.isSeries }
            TvSearchFilterTab.SWAHILI -> uiState.visibleMedia.filter { it.hasSwahiliBadge }
            TvSearchFilterTab.ANIME -> uiState.visibleMedia.filter { it.isAnime }
            TvSearchFilterTab.LIVE_TV -> emptyList()
        }
    }

    val quickChips = remember {
        listOf(
            "Spider-Man: Brand New Day",
            "Minions",
            "Action",
            "Swahili",
            "Series",
            "2026",
            "Azam"
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06070B))
            .padding(horizontal = 40.dp, vertical = 22.dp)
            .testTag("tv_search_page"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top D-pad friendly Back + Search Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .tvButtonGrow(shape = RoundedCornerShape(14.dp), focusScale = 1.07f, onClick = onBack)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF171A26))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .testTag("tv_search_back_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                Text("Back", color = Color.White, fontWeight = FontWeight.Bold)
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search movies, series, cast, or Live TV...", color = Color(0xFF94A3B8)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeliGenreCyan) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                query = ""
                                coordinator.clear()
                            },
                            modifier = Modifier.testTag("tv_search_clear_button")
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = Color.White)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        coordinator.updateQuery(
                            rawQuery = query,
                            localCatalog = mediaCatalog,
                            channels = channels,
                            allowMature = false,
                            immediate = true
                        )
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(searchFieldFocusRequester)
                    .testTag("tv_search_input"),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeliMagenta,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedContainerColor = Color(0xFF0E1220),
                    unfocusedContainerColor = Color(0xFF0E1220),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = NeliGenreCyan
                )
            )

            // Explicit D-Pad Search Submit Button for TV Remotes
            Row(
                modifier = Modifier
                    .tvButtonGrow(
                        shape = RoundedCornerShape(14.dp),
                        focusScale = 1.07f,
                        onClick = {
                            focusManager.clearFocus()
                            coordinator.updateQuery(
                                rawQuery = query,
                                localCatalog = mediaCatalog,
                                channels = channels,
                                allowMature = false,
                                immediate = true
                            )
                        }
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF14213A))
                    .border(1.2.dp, NeliGenreCyan.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .clickable {
                        focusManager.clearFocus()
                        coordinator.updateQuery(
                            rawQuery = query,
                            localCatalog = mediaCatalog,
                            channels = channels,
                            allowMature = false,
                            immediate = true
                        )
                    }
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag("tv_search_submit_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search", tint = NeliGenreCyan)
                Text("Search", color = Color.White, fontWeight = FontWeight.ExtraBold)
            }
        }

        // Filter Pills when query is active, OR Quick-Search D-Pad Chips when idle
        if (query.isNotBlank()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(TvSearchFilterTab.entries) { tab ->
                    val isSelected = activeFilter == tab
                    var isChipFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    isSelected -> NeliMagenta
                                    isChipFocused -> Color(0xFF23293E)
                                    else -> Color(0xFF141826)
                                }
                            )
                            .border(
                                width = if (isChipFocused) 2.dp else 1.dp,
                                color = if (isChipFocused) Color.White else Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .onFocusChanged { isChipFocused = it.isFocused }
                            .focusable()
                            .clickable { activeFilter = tab }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("tv_search_filter_${tab.name.lowercase()}")
                    ) {
                        Text(
                            text = tab.label,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (uiState.suggestions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("tv_search_suggestions_row")
                ) {
                    items(uiState.suggestions.take(6), key = { "tv_sug_$it" }) { suggestion ->
                        var sugFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (sugFocused) NeliGenreCyan.copy(alpha = 0.28f) else Color(0xFF101626))
                                .border(
                                    width = if (sugFocused) 2.dp else 1.dp,
                                    color = if (sugFocused) NeliGenreCyan else NeliGenreCyan.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .onFocusChanged { sugFocused = it.isFocused }
                                .focusable()
                                .clickable {
                                    query = suggestion
                                    NeliUserTasteEngine.recordSearchInterest(context, suggestion)
                                    coordinator.updateQuery(
                                        rawQuery = suggestion,
                                        localCatalog = mediaCatalog,
                                        channels = channels,
                                        allowMature = false,
                                        immediate = true
                                    )
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("tv_sug_chip_${suggestion.lowercase().replace(" ", "_")}")
                        ) {
                            Text(
                                text = suggestion,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        when (uiState.phase) {
            SearchUiPhase.IDLE -> {
                val idlePopularPicks = remember(mediaCatalog) {
                    mediaCatalog
                        .filter { it.published && !it.isAdultContent && !it.isVerticalShortDrama }
                        .sortedWith(
                            compareByDescending<MediaContent> { !it.isSwahiliNarratedMovie }
                                .thenByDescending { it.hasPlayableStream }
                                .thenByDescending { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                        )
                        .take(16)
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_idle_state")
                ) {
                    Text(
                        text = "Quick Search (1-Click Remote OK)",
                        color = NeliGenreCyan,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(quickChips) { chip ->
                            var chipFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(if (chipFocused) NeliMagenta else Color(0xFF161B2B))
                                    .border(
                                        width = if (chipFocused) 2.dp else 1.dp,
                                        color = if (chipFocused) Color.White else Color.White.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(22.dp)
                                    )
                                    .onFocusChanged { chipFocused = it.isFocused }
                                    .focusable()
                                    .clickable {
                                        query = chip
                                        coordinator.updateQuery(
                                            rawQuery = chip,
                                            localCatalog = mediaCatalog,
                                            channels = channels,
                                            allowMature = false,
                                            immediate = true
                                        )
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                                    .testTag("tv_quick_chip_${chip.lowercase().replace(" ", "_")}")
                            ) {
                                Text(
                                    text = chip,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (idlePopularPicks.isNotEmpty()) {
                        Text(
                            text = "Popular on NeliPlay",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 248.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            items(idlePopularPicks, key = { "tv_idle_pick_${it.id}" }) { media ->
                                val cardBadge = when {
                                    media.hasSwahiliBadge -> "SWAHILI"
                                    media.isAnime -> "ANIME"
                                    media.isSeries -> "SERIES"
                                    else -> ""
                                }
                                TvLandscapeCard(
                                    title = media.cleanDisplayTitle,
                                    subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                                    imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                                    badgeText = cardBadge,
                                    badgeColor = if (cardBadge == "SWAHILI") NeliMagenta else Color(0xCC0A0D16),
                                    testTag = "tv_search_idle_card_${media.id}",
                                    onClick = { onSelectMedia(media) }
                                )
                            }
                        }
                    }
                }
            }
            SearchUiPhase.LOADING -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_loading_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            color = NeliGenreCyan,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Searching \"$query\"...",
                            color = Color(0xFFE2E8F0),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            SearchUiPhase.ERROR -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_error_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = uiState.errorMessage.ifBlank { "Search failed." },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = {
                                coordinator.updateQuery(
                                    rawQuery = query,
                                    localCatalog = mediaCatalog,
                                    channels = channels,
                                    allowMature = false,
                                    immediate = true
                                )
                            }
                        ) {
                            Text("Retry", color = NeliGenreCyan)
                        }
                    }
                }
            }
            SearchUiPhase.EMPTY -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_empty_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No results found for \"$query\"",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            SearchUiPhase.PARTIAL, SearchUiPhase.COMPLETED -> {
                if (filteredChannels.isEmpty() && filteredMedia.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("tv_search_empty_tab_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No ${activeFilter.label.lowercase()} matched \"$query\"",
                            color = Color(0xFFCBD5E1),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 256.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("tv_search_results_grid"),
                        contentPadding = PaddingValues(bottom = 36.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        items(filteredChannels, key = { "tv_s_ch_${it.id}" }) { channel ->
                            TvLandscapeCard(
                                title = channel.name,
                                subtitle = "LIVE TV",
                                imageUrl = channel.thumbnailUrl,
                                testTag = "tv_search_channel_${channel.id}",
                                onClick = { onSelectChannel(channel) }
                            )
                        }
                        items(filteredMedia, key = { "tv_s_media_${it.id}" }) { media ->
                            val cardBadge = when {
                                media.hasSwahiliBadge -> "SWAHILI"
                                media.isAnime -> "ANIME"
                                media.isSeries -> "SERIES"
                                else -> ""
                            }
                            TvLandscapeCard(
                                title = media.cleanDisplayTitle,
                                subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                                imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                                badgeText = cardBadge,
                                badgeColor = if (cardBadge == "SWAHILI") NeliMagenta else Color(0xCC0A0D16),
                                testTag = "tv_search_media_${media.id}",
                                onClick = {
                                    if (query.trim().length >= 2) {
                                        NeliUserTasteEngine.recordSearchInterest(context, query)
                                    }
                                    onSelectMedia(media)
                                }
                            )
                        }
                        if (uiState.hasMore && activeFilter != TvSearchFilterTab.LIVE_TV) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "tv_search_load_more") {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    OutlinedButton(onClick = { coordinator.loadMore() }) {
                                        Text("Load More", color = NeliGenreCyan, fontWeight = FontWeight.Bold)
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
