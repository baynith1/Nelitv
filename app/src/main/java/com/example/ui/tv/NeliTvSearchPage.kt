package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.ChannelRepository
import com.example.data.NeliSearchCoordinator
import com.example.data.SearchUiPhase
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliWarmOrange

private enum class TvSearchFocusZone {
    ROOT_INPUT,
    KEYBOARD,
    SUGGESTIONS,
    RESULTS
}

/**
 * PAGE 2 — Dedicated YouTube-TV style Android TV Search Page:
 * - Shares NeliTvGlobalHeader (Search highlighted, zero left sidebar).
 * - Built-in custom on-screen keyboard (A-Z, 0-9 toggle, SPACE, BACKSPACE, CLEAR, SEARCH) — NEVER triggers Android TV IME keyboard.
 * - Live search suggestions column on the left + real-time deduplicated Movies, Series, Shorts & Live TV results below.
 * - Strict 5-step BACK hierarchy (Close keyboard -> Close suggestions -> Return from results to search input -> Return to Home -> Home exit guard).
 */
@Composable
fun NeliTvSearchPage(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    initialQuery: String = "",
    onQueryChange: (String) -> Unit = {},
    onSelectDestination: (TvNavDestination) -> Unit,
    onBack: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectShortTv: (MediaContent, List<MediaContent>) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    // 420ms debounce matches YouTube TV so moving between remote letters (S -> P -> I) never lags
    val coordinator = remember { NeliSearchCoordinator(scope = scope, debounceMs = 420L) }
    val searchState by coordinator.state.collectAsState()

    var query by remember { mutableStateOf(initialQuery) }
    var isNumericMode by remember { mutableStateOf(false) }
    var isKeyboardVisible by remember { mutableStateOf(initialQuery.isBlank()) }
    var showSuggestions by remember { mutableStateOf(true) }
    // Non-state holder so moving D-pad focus across keyboard keys causes ZERO parent recompositions
    val activeFocusZoneRef = remember {
        object {
            var current: TvSearchFocusZone = if (initialQuery.isBlank()) TvSearchFocusZone.KEYBOARD else TvSearchFocusZone.RESULTS
        }
    }

    val firstKeyFocusRequester = remember { FocusRequester() }
    val queryBarFocusRequester = remember { FocusRequester() }
    val firstResultFocusRequester = remember { FocusRequester() }

    // Disable TV Live channel-number interception while typing on Search
    DisposableEffect(Unit) {
        NeliTvRemoteNumberController.isSearchInputActive = true
        onDispose {
            NeliTvRemoteNumberController.isSearchInputActive = false
        }
    }

    LaunchedEffect(mediaCatalog, channels) {
        coordinator.onCatalogUpdated(mediaCatalog, channels)
    }

    LaunchedEffect(query) {
        onQueryChange(query)
        if (query.isBlank()) {
            coordinator.clear()
        } else {
            coordinator.updateQuery(
                rawQuery = query,
                localCatalog = mediaCatalog,
                channels = channels,
                allowMature = true,
                immediate = query == initialQuery && initialQuery.isNotBlank()
            )
        }
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isBlank()) {
            runCatching { firstKeyFocusRequester.requestFocus() }
        } else {
            runCatching { queryBarFocusRequester.requestFocus() }
        }
    }

    val orderedChannels = remember(channels) {
        ChannelRepository.getPrioritizedAllChannels(channels)
    }

    // Precompute idle suggestions once when catalog loads (never scans catalog per keystroke!)
    val idleSuggestions = remember(mediaCatalog, orderedChannels) {
        buildList {
            mediaCatalog
                .filter { it.published && it.cleanDisplayTitle.isNotBlank() }
                .sortedWith(compareByDescending<MediaContent> { it.isTrending }.thenByDescending { it.viewsCount })
                .map { it.cleanDisplayTitle }
                .distinct()
                .take(5)
                .forEach { add(it) }
            orderedChannels.firstOrNull()?.name?.let { if (!contains(it)) add(it) }
        }.take(6)
    }

    // Live suggestions come purely from off-thread NeliSearchCoordinator + fast channel match (0ms UI thread cost)
    val liveSuggestions = remember(query, searchState.suggestions, idleSuggestions) {
        val cleanQ = query.trim()
        if (cleanQ.isBlank()) {
            idleSuggestions
        } else {
            searchState.suggestions
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .take(6)
        }
    }

    // Partition deduplicated search results across Movies/Series, Shorts, and Live TV — always showing playable titles first
    val deduplicatedMedia = remember(searchState.mediaResults) {
        searchState.mediaResults
            .distinctBy { it.id }
            .sortedByDescending { it.hasPlayableStream }
    }
    val matchedShorts = remember(deduplicatedMedia) {
        deduplicatedMedia.filter { it.isVerticalShortDrama || it.isShortDrama }
    }
    val matchedMoviesAndSeries = remember(deduplicatedMedia) {
        deduplicatedMedia.filterNot { it.isVerticalShortDrama || it.isShortDrama }
    }
    val matchedChannels = remember(searchState.channelResults) {
        searchState.channelResults.distinctBy { it.id }
    }

    val fallbackPopularMedia = remember(mediaCatalog) {
        mediaCatalog
            .filter { it.published && !it.isAdultContent && !it.isVerticalShortDrama && !it.isShortDrama }
            .sortedWith(compareByDescending<MediaContent> { it.isTrending }.thenByDescending { it.viewsCount })
            .distinctBy { it.id }
            .take(16)
    }

    val hasAnyResults = matchedMoviesAndSeries.isNotEmpty() || matchedShorts.isNotEmpty() || matchedChannels.isNotEmpty()

    fun commitSearchToResults() {
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            coordinator.updateQuery(
                rawQuery = clean,
                localCatalog = mediaCatalog,
                channels = channels,
                allowMature = true,
                immediate = true
            )
            isKeyboardVisible = false
            runCatching { firstResultFocusRequester.requestFocus() }
        }
    }

    // Strict 5-step BACK hierarchy inside TV Search (never accidentally exits app!)
    BackHandler(enabled = true) {
        when {
            // 1. If custom keyboard is currently focused/open -> close keyboard cleanly
            activeFocusZoneRef.current == TvSearchFocusZone.KEYBOARD && isKeyboardVisible -> {
                isKeyboardVisible = false
                if (hasAnyResults) {
                    activeFocusZoneRef.current = TvSearchFocusZone.RESULTS
                    runCatching { firstResultFocusRequester.requestFocus() }
                } else {
                    activeFocusZoneRef.current = TvSearchFocusZone.ROOT_INPUT
                    runCatching { queryBarFocusRequester.requestFocus() }
                }
            }
            // 2. If suggestions column is focused -> close suggestions focus & return to Search input
            activeFocusZoneRef.current == TvSearchFocusZone.SUGGESTIONS -> {
                showSuggestions = false
                activeFocusZoneRef.current = TvSearchFocusZone.ROOT_INPUT
                runCatching { queryBarFocusRequester.requestFocus() }
            }
            // 3. If browsing search results -> return to Search input (re-open keyboard for quick editing)
            activeFocusZoneRef.current == TvSearchFocusZone.RESULTS -> {
                isKeyboardVisible = true
                showSuggestions = true
                activeFocusZoneRef.current = TvSearchFocusZone.ROOT_INPUT
                runCatching { queryBarFocusRequester.requestFocus() }
            }
            // 4. From Search root -> return cleanly to Home Page
            else -> {
                onBack()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NeliBlackBlueDeep, NeliBlackBlueSurface, NeliBlackBlueDeep)
                )
            )
            .testTag("tv_search_page")
    ) {
        // Consistent Global TV Header with Search selected
        NeliTvGlobalHeader(
            selectedDestination = TvNavDestination.SEARCH,
            onSelectDestination = { dest ->
                if (dest == TvNavDestination.SEARCH) {
                    isKeyboardVisible = true
                    showSuggestions = true
                    runCatching { firstKeyFocusRequester.requestFocus() }
                } else {
                    onSelectDestination(dest)
                }
            }
        )

        // Visual Query Display Bar (NON-IME — NEVER triggers Android TV system keyboard!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            var queryBarFocused by remember { mutableStateOf(false) }
            val barShape = RoundedCornerShape(14.dp)

            Row(
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(queryBarFocusRequester)
                    .onFocusChanged {
                        queryBarFocused = it.isFocused || it.hasFocus
                        if (queryBarFocused) activeFocusZoneRef.current = TvSearchFocusZone.ROOT_INPUT
                    }
                    .focusable()
                    .onKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp &&
                            (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                        ) {
                            isKeyboardVisible = true
                            showSuggestions = true
                            runCatching { firstKeyFocusRequester.requestFocus() }
                            true
                        } else false
                    }
                    .clip(barShape)
                    .background(NeliBlackBlueElevated.copy(alpha = 0.94f))
                    .border(
                        width = if (queryBarFocused) 2.5.dp else 1.dp,
                        color = if (queryBarFocused) Color.White else NeliBlackBlueBorder,
                        shape = barShape
                    )
                    .clickable {
                        isKeyboardVisible = true
                        showSuggestions = true
                        runCatching { firstKeyFocusRequester.requestFocus() }
                    }
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag("tv_search_query_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (query.isBlank()) "Search movies, series, Shorts, Live TV..." else query,
                    color = if (query.isBlank()) Color(0xFF7D8BAE) else Color.White,
                    fontSize = 20.sp,
                    fontWeight = if (query.isBlank()) FontWeight.Medium else FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (searchState.phase == SearchUiPhase.LOADING && query.isNotBlank()) {
                    CircularProgressIndicator(
                        color = NeliPink,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (!isKeyboardVisible) {
                Row(
                    modifier = Modifier
                        .tvButtonGrow(
                            shape = RoundedCornerShape(14.dp),
                            focusScale = 1.06f,
                            onClick = {
                                isKeyboardVisible = true
                                showSuggestions = true
                            }
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeliPinkOrangeBrush)
                        .clickable {
                            isKeyboardVisible = true
                            showSuggestions = true
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .testTag("tv_search_reopen_keyboard"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Keyboard,
                        contentDescription = "Show Keyboard",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Keyboard",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (query.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .tvButtonGrow(
                            shape = RoundedCornerShape(14.dp),
                            focusScale = 1.06f,
                            onClick = {
                                query = ""
                                coordinator.clear()
                                isKeyboardVisible = true
                                showSuggestions = true
                            }
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeliBlackBlueElevated)
                        .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(14.dp))
                        .clickable {
                            query = ""
                            coordinator.clear()
                            isKeyboardVisible = true
                            showSuggestions = true
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("tv_search_clear_top"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear Search",
                        tint = Color(0xFFD5DEF2),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Clear",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Scrollable Search Body: Top Suggestions + Custom Keyboard, Bottom Results
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Built-in Custom Keyboard + Left Live Suggestions (YouTube TV Search layout)
            item(key = "tv_search_input_panel") {
                AnimatedVisibility(
                    visible = isKeyboardVisible,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        // Left Column: Vertical Live Suggestions Pills
                        if (showSuggestions && liveSuggestions.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .weight(0.32f)
                                    .testTag("tv_search_suggestions_col"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (query.isBlank()) "POPULAR SEARCHES" else "SUGGESTIONS",
                                    color = Color(0xFF8FA0C4),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.sp,
                                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)
                                )
                                liveSuggestions.forEachIndexed { idx, suggestion ->
                                    TvSearchSuggestionPill(
                                        text = suggestion,
                                        onFocused = { activeFocusZoneRef.current = TvSearchFocusZone.SUGGESTIONS },
                                        onClick = {
                                            query = suggestion
                                            coordinator.updateQuery(
                                                rawQuery = suggestion,
                                                localCatalog = mediaCatalog,
                                                channels = channels,
                                                allowMature = true,
                                                immediate = true
                                            )
                                            isKeyboardVisible = false
                                            runCatching { firstResultFocusRequester.requestFocus() }
                                        },
                                        modifier = Modifier.testTag("tv_search_suggestion_$idx")
                                    )
                                }
                            }
                        }

                        // Right/Center Area: Built-In Custom On-Screen Keyboard (ZERO IME!)
                        TvCustomOnScreenKeyboard(
                            isNumericMode = isNumericMode,
                            firstKeyFocusRequester = firstKeyFocusRequester,
                            onKeyFocused = { activeFocusZoneRef.current = TvSearchFocusZone.KEYBOARD },
                            onCharacter = { ch ->
                                if (query.length < 64) {
                                    query += ch
                                    showSuggestions = true
                                }
                            },
                            onBackspace = {
                                if (query.isNotEmpty()) {
                                    query = query.dropLast(1)
                                }
                            },
                            onSpace = {
                                if (query.isNotBlank() && !query.endsWith(" ") && query.length < 64) {
                                    query += " "
                                }
                            },
                            onClear = {
                                query = ""
                                coordinator.clear()
                            },
                            onToggleNumeric = { isNumericMode = !isNumericMode },
                            onSearchSubmit = { commitSearchToResults() },
                            modifier = Modifier
                                .weight(if (showSuggestions && liveSuggestions.isNotEmpty()) 0.68f else 1f)
                                .testTag("tv_custom_keyboard")
                        )
                    }
                }
            }

            // Results Section
            if (query.isBlank()) {
                if (fallbackPopularMedia.isNotEmpty()) {
                    item(key = "tv_search_trending_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Trending on NeliPlay",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 40.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier.testTag("tv_search_trending_list")
                            ) {
                                itemsIndexed(fallbackPopularMedia, key = { _, m -> "trend_${m.id}" }) { idx, media ->
                                    TvLandscapeMediaCard(
                                        media = media,
                                        onFocused = { activeFocusZoneRef.current = TvSearchFocusZone.RESULTS },
                                        onClick = { onSelectMedia(media) },
                                        modifier = if (idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (!hasAnyResults && searchState.phase == SearchUiPhase.EMPTY) {
                item(key = "tv_search_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp, vertical = 28.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(NeliBlackBlueElevated.copy(alpha = 0.7f))
                            .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(18.dp))
                            .padding(vertical = 32.dp, horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "No results found for \"$query\"",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try a shorter word, a genre, or a channel name.",
                                color = Color(0xFF9AA8C7),
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            } else {
                var assignedFirstResultFocus = false

                // 1. Movies & Series Matches
                if (matchedMoviesAndSeries.isNotEmpty()) {
                    val useFirstFocus = !assignedFirstResultFocus
                    assignedFirstResultFocus = true
                    item(key = "tv_search_results_media") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Movies & Series (${matchedMoviesAndSeries.size})",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 40.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier.testTag("tv_search_results_media_row")
                            ) {
                                itemsIndexed(matchedMoviesAndSeries.take(30), key = { _, m -> "res_${m.id}" }) { idx, media ->
                                    TvLandscapeMediaCard(
                                        media = media,
                                        onFocused = { activeFocusZoneRef.current = TvSearchFocusZone.RESULTS },
                                        onClick = { onSelectMedia(media) },
                                        modifier = if (useFirstFocus && idx == 0) {
                                            Modifier.focusRequester(firstResultFocusRequester)
                                        } else Modifier
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Shorts Matches
                if (matchedShorts.isNotEmpty()) {
                    val useFirstFocus = !assignedFirstResultFocus
                    assignedFirstResultFocus = true
                    item(key = "tv_search_results_shorts") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Shorts (${matchedShorts.size})",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 40.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.testTag("tv_search_results_shorts_row")
                            ) {
                                itemsIndexed(matchedShorts.take(20), key = { _, m -> "short_res_${m.id}" }) { idx, media ->
                                    TvShortPosterCard(
                                        media = media,
                                        onFocused = { activeFocusZoneRef.current = TvSearchFocusZone.RESULTS },
                                        onClick = { onSelectShortTv(media, matchedShorts) },
                                        modifier = if (useFirstFocus && idx == 0) {
                                            Modifier.focusRequester(firstResultFocusRequester)
                                        } else Modifier
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Live TV Channel Matches
                if (matchedChannels.isNotEmpty()) {
                    val useFirstFocus = !assignedFirstResultFocus
                    item(key = "tv_search_results_live") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Live TV (${matchedChannels.size})",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 40.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier.testTag("tv_search_results_live_row")
                            ) {
                                itemsIndexed(matchedChannels.take(20), key = { _, ch -> "ch_res_${ch.id}" }) { idx, channel ->
                                    val chNum = orderedChannels.indexOfFirst { it.id == channel.id }.let { if (it >= 0) it + 1 else idx + 1 }
                                    TvLiveChannelCard(
                                        channel = channel,
                                        channelNumber = chNum,
                                        onFocused = { activeFocusZoneRef.current = TvSearchFocusZone.RESULTS },
                                        onClick = { onSelectChannel(channel) },
                                        modifier = if (useFirstFocus && idx == 0) {
                                            Modifier.focusRequester(firstResultFocusRequester)
                                        } else Modifier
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
private fun TvSearchSuggestionPill(
    text: String,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val bgColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else NeliBlackBlueElevated.copy(alpha = 0.84f),
        animationSpec = tween(120),
        label = "tv_sugg_bg"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                isFocused = it.isFocused || it.hasFocus
                if (isFocused) onFocused()
            }
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clip(shape)
            .background(bgColor)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) NeliPink else NeliBlackBlueBorder.copy(alpha = 0.7f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = if (isFocused) NeliPink else Color(0xFF93A3C6),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            color = if (isFocused) NeliBlackBlueDeep else Color(0xFFE5ECFA),
            fontSize = 14.sp,
            fontWeight = if (isFocused) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvCustomOnScreenKeyboard(
    isNumericMode: Boolean,
    firstKeyFocusRequester: FocusRequester,
    onKeyFocused: () -> Unit,
    onCharacter: (String) -> Unit,
    onBackspace: () -> Unit,
    onSpace: () -> Unit,
    onClear: () -> Unit,
    onToggleNumeric: () -> Unit,
    onSearchSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember(isNumericMode) {
        if (isNumericMode) {
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7"),
                listOf("8", "9", "0", "-", "'", ":", "&"),
                listOf("!", "?", ".", "/", "+", "#", "(")
            )
        } else {
            listOf(
                listOf("A", "B", "C", "D", "E", "F", "G"),
                listOf("H", "I", "J", "K", "L", "M", "N"),
                listOf("O", "P", "Q", "R", "S", "T", "U"),
                listOf("V", "W", "X", "Y", "Z", "-", "'")
            )
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(NeliBlackBlueElevated.copy(alpha = 0.56f))
            .border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEachIndexed { rowIdx, keys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                keys.forEachIndexed { colIdx, keyLabel ->
                    val keyMod = if (rowIdx == 0 && colIdx == 0) {
                        Modifier.focusRequester(firstKeyFocusRequester)
                    } else Modifier

                    TvKeyboardKeyButton(
                        label = keyLabel,
                        onFocused = onKeyFocused,
                        onClick = { onCharacter(keyLabel.lowercase()) },
                        modifier = keyMod
                            .weight(1f)
                            .testTag("tv_kb_key_$keyLabel")
                    )
                }

                // Right-edge utility column (matching YouTube TV keyboard ergonomics)
                when (rowIdx) {
                    0 -> {
                        TvKeyboardIconKeyButton(
                            contentDescription = "Backspace",
                            onFocused = onKeyFocused,
                            onClick = onBackspace,
                            modifier = Modifier
                                .width(76.dp)
                                .testTag("tv_kb_key_backspace")
                        )
                    }
                    1 -> {
                        TvKeyboardKeyButton(
                            label = if (isNumericMode) "ABC" else "&123",
                            isUtility = true,
                            onFocused = onKeyFocused,
                            onClick = onToggleNumeric,
                            modifier = Modifier
                                .width(76.dp)
                                .testTag("tv_kb_key_mode_toggle")
                        )
                    }
                    else -> {
                        Spacer(modifier = Modifier.width(76.dp))
                    }
                }
            }
        }

        // Bottom Action Row: SPACE • CLEAR • SEARCH
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvKeyboardKeyButton(
                label = "SPACE",
                isUtility = true,
                onFocused = onKeyFocused,
                onClick = onSpace,
                modifier = Modifier
                    .weight(1.3f)
                    .testTag("tv_kb_key_space")
            )
            TvKeyboardKeyButton(
                label = "CLEAR",
                isUtility = true,
                onFocused = onKeyFocused,
                onClick = onClear,
                modifier = Modifier
                    .weight(1f)
                    .testTag("tv_kb_key_clear")
            )
            TvKeyboardKeyButton(
                label = "SEARCH",
                isPrimary = true,
                onFocused = onKeyFocused,
                onClick = onSearchSubmit,
                modifier = Modifier
                    .weight(1.3f)
                    .testTag("tv_kb_key_search")
            )
        }
    }
}

@Composable
private fun TvKeyboardKeyButton(
    label: String,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isUtility: Boolean = false,
    isPrimary: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)

    // Instant crisp highlight (zero per-key scale animation overhead) for YouTube-TV rapid typing speed
    Box(
        modifier = modifier
            .height(44.dp)
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                if (now != isFocused) {
                    isFocused = now
                    if (now) onFocused()
                }
            }
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clip(shape)
            .then(
                when {
                    isFocused -> Modifier.background(Color.White)
                    isPrimary -> Modifier.background(NeliPinkOrangeBrush)
                    isUtility -> Modifier.background(Color(0xFF1A2544))
                    else -> Modifier.background(Color(0xCC111B33))
                }
            )
            .then(
                if (isFocused) Modifier.border(2.5.dp, NeliPinkOrangeBrush, shape)
                else Modifier.border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.55f), shape)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isFocused) NeliBlackBlueDeep else Color.White,
            fontSize = if (label.length == 1) 18.sp else 13.sp,
            fontWeight = if (isFocused || isPrimary) FontWeight.Black else FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun TvKeyboardIconKeyButton(
    contentDescription: String,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .height(44.dp)
            .onFocusChanged {
                val now = it.isFocused || it.hasFocus
                if (now != isFocused) {
                    isFocused = now
                    if (now) onFocused()
                }
            }
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clip(shape)
            .background(if (isFocused) Color.White else Color(0xFF1A2544))
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) NeliPink else NeliBlackBlueBorder.copy(alpha = 0.65f),
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Backspace,
            contentDescription = contentDescription,
            tint = if (isFocused) NeliBlackBlueDeep else Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}
