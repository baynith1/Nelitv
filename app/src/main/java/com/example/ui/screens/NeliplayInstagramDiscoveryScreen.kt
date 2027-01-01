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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import com.example.ai.NeliVoiceActionType
import com.example.ui.tv.NeliVoiceMicPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.example.data.FootballUniversalSearchResult
import com.example.data.LiveMatchScheduleItem
import com.example.data.MediaContentRepository
import com.example.data.NeliFreeSportsLiveEngine
import com.example.data.PlayerProfileRequest
import com.example.data.TeamProfileRequest
import com.example.data.TmdbRepository
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.components.NeliCastFilmographyDialog
import com.example.ui.components.NeliCategoryCastShowcaseSection
import com.example.ui.components.SelectedCastTarget
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.tv.tvGeminiFocusable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign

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

private data class DiscoveryIdleSnapshot(
    val nonMidnightCatalog: List<MediaContent> = emptyList(),
    val trendingKeywords: List<String> = emptyList(),
    val idleRankedItems: List<MediaContent> = emptyList(),
    val recommendedFallback: List<MediaContent> = emptyList()
)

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
    onOpenStandaloneMatch: (LiveMatchScheduleItem) -> Unit = {},
    onOpenTeamProfile: (TeamProfileRequest) -> Unit = {},
    onOpenPlayerProfile: (PlayerProfileRequest) -> Unit = {},
    networkRestoredTick: Long = 0L,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()
    val isFamilyMode = NeliThemeManager.isFamilyModeEnabled
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 22.dp) + 6.dp

    // Decouple raw keystroke input (draftQuery) from debounced activeQuery so typing "spiderman"
    // NEVER triggers ViewModel emissions, HomeScreen recompositions, or synchronous catalog scans!
    var draftQuery by rememberSaveable { mutableStateOf(externalQuery.orEmpty()) }
    var activeQuery by rememberSaveable { mutableStateOf(externalQuery.orEmpty()) }
    var lastSyncedExternal by remember { mutableStateOf(externalQuery.orEmpty()) }

    LaunchedEffect(externalQuery) {
        val ext = externalQuery ?: return@LaunchedEffect
        if (ext != lastSyncedExternal) {
            lastSyncedExternal = ext
            if (ext != draftQuery) draftQuery = ext
            if (ext != activeQuery) activeQuery = ext
        }
    }

    // Pre-warm search DNS + HTTP/2 sockets whenever Discovery mounts (re-warms automatically after 90s idle)
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            TmdbRepository.prewarmSearchConnection()
        }
    }

    LaunchedEffect(draftQuery) {
        if (draftQuery.isBlank()) {
            if (activeQuery.isNotBlank()) activeQuery = ""
            if (lastSyncedExternal.isNotBlank()) {
                lastSyncedExternal = ""
                onExternalQueryChange?.invoke("")
            }
        } else if (draftQuery != activeQuery) {
            // Single lightweight 50ms typing settle (no second delay downstream!)
            kotlinx.coroutines.delay(50L)
            activeQuery = draftQuery
            if (draftQuery != lastSyncedExternal) {
                lastSyncedExternal = draftQuery
                onExternalQueryChange?.invoke(draftQuery)
            }
        }
    }

    val setQueryImmediate: (String) -> Unit = { updated ->
        draftQuery = updated
        activeQuery = updated
        if (updated != lastSyncedExternal) {
            lastSyncedExternal = updated
            onExternalQueryChange?.invoke(updated)
        }
    }

    var recentSearches by remember { mutableStateOf(loadRecentSearches(context)) }
    var idleRankTab by rememberSaveable { mutableStateOf("Movie") }
    var resultFilterTab by rememberSaveable { mutableStateOf("All") }
    val discoveryScrollScope = rememberCoroutineScope()

    LaunchedEffect(activeQuery) {
        if (activeQuery.isEmpty()) {
            recentSearches = loadRecentSearches(context)
        }
    }

    val safeCatalog = remember(mediaCatalog, isFamilyMode) {
        mediaCatalog.filter {
            it.published && !it.isSportsCategory &&
                (!isFamilyMode || (!it.isAdult && it.contentTypeTag != "mature_romance" && !it.rating.equals("18+", true)))
        }
    }

    var selectedCastTarget by remember { mutableStateOf<SelectedCastTarget?>(null) }

    val cleanQuery = activeQuery.trim().trimStart('#').trim()
    val queryLower = cleanQuery.lowercase()
    val queryTokens = remember(cleanQuery) {
        com.example.data.NeliFuzzySearchMatcher.tokenize(cleanQuery).filter { it.length >= 2 }
    }

    var searchTriggerTick by remember { mutableStateOf(0) }
    var isQueryCommitted by remember { mutableStateOf(false) }
    var isSearchingRemote by remember { mutableStateOf(false) }
    var completedRemoteQuery by remember { mutableStateOf("") }
    var remoteResultsState by remember { mutableStateOf("" to emptyList<MediaContent>()) }
    var tmdbBridgeState by remember { mutableStateOf("" to com.example.data.TmdbSearchBridgeResult()) }
    var sportsSearchState by remember { mutableStateOf("" to FootballUniversalSearchResult()) }
    var isSearchingSports by remember { mutableStateOf(false) }
    var remoteUpdateTick by remember { mutableStateOf(0) }
    var bridgeUpdateTick by remember { mutableStateOf(0) }

    LaunchedEffect(cleanQuery, searchTriggerTick, networkRestoredTick) {
        val targetKey = cleanQuery.lowercase()
        if (cleanQuery.length >= 2) {
            isSearchingSports = true
            try {
                val res = NeliFreeSportsLiveEngine.searchSports(cleanQuery)
                sportsSearchState = targetKey to res
            } catch (_: Exception) {
                sportsSearchState = targetKey to FootballUniversalSearchResult()
            } finally {
                isSearchingSports = false
            }
        } else {
            isSearchingSports = false
            sportsSearchState = "" to FootballUniversalSearchResult()
        }
    }
    val sportsSearchResult = if (sportsSearchState.first == queryLower) sportsSearchState.second else FootballUniversalSearchResult()

    val cachedBridgeSync = remember(cleanQuery) {
        if (cleanQuery.length >= 2) TmdbRepository.getCachedFastSearchSync(cleanQuery) else null
    }
    val remoteSearchResults = if (remoteResultsState.first == queryLower) remoteResultsState.second else emptyList()
    val tmdbSearchBridge = when {
        tmdbBridgeState.first == queryLower &&
            (tmdbBridgeState.second.discoveryItems.isNotEmpty() || tmdbBridgeState.second.tmdbIds.isNotEmpty() || tmdbBridgeState.second.chineseTitles.isNotEmpty()) ->
            tmdbBridgeState.second
        cachedBridgeSync != null -> cachedBridgeSync
        else -> com.example.data.TmdbSearchBridgeResult()
    }

    // Web-Speed Single-Shot Search Pipeline (strict <= 1.35s hard ceiling):
    // 1. Local catalog hits filter off-thread immediately (<5ms).
    // 2. NO second debounce, NO Chinese translation waterfall, and NO Stage-2 Hongniu chain during typing
    //    (playable streams resolve automatically on-demand when the user opens a movie in MediaDetailScreen).
    // 3. Fire fast TMDB/IMDb discovery AND Cloudflare Edge `/api/search` IN PARALLEL at T=0ms;
    //    whichever returns first immediately displays results & clears the spinner.
    LaunchedEffect(cleanQuery, searchTriggerTick, networkRestoredTick) {
        val targetKey = cleanQuery.lowercase()
        if (cleanQuery.length >= 2) {
            val instantCached = TmdbRepository.getCachedFastSearchSync(cleanQuery)
            if (instantCached != null) {
                tmdbBridgeState = targetKey to instantCached
                bridgeUpdateTick++
                completedRemoteQuery = cleanQuery
                isSearchingRemote = false
            } else {
                isSearchingRemote = true
                if (tmdbBridgeState.first != targetKey) {
                    tmdbBridgeState = targetKey to com.example.data.TmdbSearchBridgeResult()
                    bridgeUpdateTick++
                }
            }
            if (remoteResultsState.first != targetKey) {
                remoteResultsState = targetKey to emptyList()
                remoteUpdateTick++
            }

            fun filterSafeRemote(items: List<MediaContent>): List<MediaContent> {
                return items.filter {
                    !it.isSportsCategory &&
                        (!isFamilyMode || !MediaContentRepository.isMidnightMedia(it))
                }
            }

            TmdbRepository.isInteractiveSearchActive.set(true)
            val raceChannel = kotlinx.coroutines.channels.Channel<Pair<String, Any?>>(
                capacity = kotlinx.coroutines.channels.Channel.UNLIMITED
            )
            try {
                // Job A: Cloudflare Edge `/api/search` (real playable streams from shards + live server)
                // Runs up to 4.8s without being canceled when TMDB finishes first, so cards receive
                // their real streamUrl in the background before the user even taps a card!
                val edgeFastJob = launch {
                    val edgeItems = kotlinx.coroutines.withTimeoutOrNull(4_800L) {
                        runCatching {
                            MediaContentRepository.searchCloudflareEdgeCatalog(
                                keyword = cleanQuery,
                                page = 1
                            ).first
                        }.getOrNull()
                    }.orEmpty()
                    val safeEdge = filterSafeRemote(edgeItems)
                    if (safeEdge.isNotEmpty()) {
                        com.example.data.NeliTmdbCatalogLinker.registerPlayableBatch(safeEdge)
                    }
                    raceChannel.trySend("edge" to safeEdge)
                }

                // Job B: Production TMDB (direct key OR Cloudflare Edge proxy) / IMDb discovery (<= 4.8s)
                val fastTmdbJob = launch {
                    val fetched = if (instantCached != null) {
                        instantCached
                    } else {
                        kotlinx.coroutines.withTimeoutOrNull(4_800L) {
                            try {
                                TmdbRepository.searchTmdbFastEn(cleanQuery)
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                android.util.Log.w("DiscoverySearch", "TMDB search failed: ${e.message}")
                                com.example.data.TmdbSearchBridgeResult(errorMessage = e.message)
                            }
                        } ?: com.example.data.TmdbSearchBridgeResult(errorMessage = "Search timed out")
                    }
                    raceChannel.trySend("tmdb" to fetched)
                }

                val deadlineMs = System.currentTimeMillis() + 5_200L
                var received = 0
                while (received < 2) {
                    val remaining = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(1L)
                    val ev = kotlinx.coroutines.withTimeoutOrNull(remaining) {
                        raceChannel.receive()
                    } ?: break
                    received++
                    when (ev.first) {
                        "edge" -> {
                            @Suppress("UNCHECKED_CAST")
                            val items = ev.second as? List<MediaContent>
                            if (!items.isNullOrEmpty()) {
                                remoteResultsState = targetKey to items
                                remoteUpdateTick++
                                completedRemoteQuery = cleanQuery
                                isSearchingRemote = false
                            }
                        }
                        "tmdb" -> {
                            val fetched = ev.second as? com.example.data.TmdbSearchBridgeResult
                            if (fetched != null && (fetched.discoveryItems.isNotEmpty() || fetched.tmdbIds.isNotEmpty())) {
                                tmdbBridgeState = targetKey to fetched
                                bridgeUpdateTick++
                                completedRemoteQuery = cleanQuery
                                // Stop spinner immediately once TMDB paints results, while keeping edgeFastJob
                                // alive to attach real playable streams seamlessly as soon as Cloudflare returns!
                                isSearchingRemote = false
                            }
                        }
                    }
                }
                edgeFastJob.cancel()
                fastTmdbJob.cancel()
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } finally {
                raceChannel.close()
                completedRemoteQuery = cleanQuery
                isSearchingRemote = false
                TmdbRepository.isInteractiveSearchActive.set(false)
            }
        } else {
            TmdbRepository.isInteractiveSearchActive.set(false)
            isSearchingRemote = false
            completedRemoteQuery = cleanQuery
            remoteResultsState = "" to emptyList()
            tmdbBridgeState = "" to com.example.data.TmdbSearchBridgeResult()
            remoteUpdateTick++
            bridgeUpdateTick++
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            TmdbRepository.isInteractiveSearchActive.set(false)
        }
    }

    val remoteDirectHitIds = remember(remoteSearchResults) {
        remoteSearchResults.map { it.id }.toSet()
    }

    // Scroll search results back to the top whenever the user enters/updates a query or switches filter tabs
    LaunchedEffect(cleanQuery, resultFilterTab) {
        if (cleanQuery.isNotBlank()) {
            searchListState.scrollToItem(0)
        }
    }

    // Midnight content is searchable by title, partial title, keywords, tags, genre, or release year
    // whenever Family Mode is OFF; tapping any Midnight item still enforces NeliMidnightSecurityManager!
    val allowMatureSearch = !isFamilyMode

    // Track the exact (query, filterTab, remote/bridge version ticks) that produceState actually finished computing
    // so updates with identical list sizes ALWAYS trigger re-scoring and we NEVER flash stale "No exact match"!
    val searchInputsSignature = remember(
        cleanQuery,
        resultFilterTab,
        safeCatalog.size,
        remoteUpdateTick,
        bridgeUpdateTick,
        allowMatureSearch,
        isFamilyMode
    ) {
        "$cleanQuery|$resultFilterTab|${safeCatalog.size}|$remoteUpdateTick|$bridgeUpdateTick|$allowMatureSearch|$isFamilyMode"
    }

    // Ultra-fast Filter-First off-thread search scoring (<5ms across 3,000+ items):
    // 1. Score raw candidates FIRST with zero-allocation prefix checks (eliminating 15,000+ Regex calls on non-matching titles!).
    // 2. Run alias deduplication & playable-stream merging ONLY on the <= 80 matched items.
    val searchResultsSnapshot by produceState(
        initialValue = Pair("", emptyList<MediaContent>()),
        key1 = searchInputsSignature
    ) {
        if (cleanQuery.isBlank()) {
            value = searchInputsSignature to emptyList()
            return@produceState
        }
        val computed = withContext(Dispatchers.Default) {
            val preparedMain = com.example.data.NeliFuzzySearchMatcher.prepareQuery(cleanQuery)
                ?: return@withContext emptyList()
            val discoveryItems = tmdbSearchBridge.discoveryItems

            val expandedNormalized = com.example.data.NeliFuzzySearchMatcher.buildRemoteQueryVariants(cleanQuery)
                .filter { it.length >= 4 && !it.equals(cleanQuery, ignoreCase = true) }
                .take(2)
            val preparedAliases = (tmdbSearchBridge.chineseTitles + expandedNormalized)
                .filter { it.length >= 2 && !it.equals(cleanQuery, ignoreCase = true) }
                .distinct()
                .take(6)
                .mapNotNull { com.example.data.NeliFuzzySearchMatcher.prepareQuery(it) }

            val tmdbRankById = HashMap<Long, Int>(discoveryItems.size * 2)
            val discoveryRankByMediaId = HashMap<String, Int>(discoveryItems.size * 2)
            discoveryItems.forEachIndexed { idx, item ->
                if (item.tmdbId > 0L && !tmdbRankById.containsKey(item.tmdbId)) {
                    tmdbRankById[item.tmdbId] = idx
                }
                if (!discoveryRankByMediaId.containsKey(item.id)) {
                    discoveryRankByMediaId[item.id] = idx
                }
            }

            val compactLowerQuery = preparedMain.compactQ

            fun isPlayableSearchCandidate(media: MediaContent): Boolean {
                if (media.isTmdbDiscoveryOnly) return false
                if (media.hasPlayableStream) return true
                return media.isSeries || media.isShortDrama || media.isVerticalShortDrama
            }

            fun scoreCandidate(media: MediaContent, isDiscoveryStub: Boolean = false): Int {
                val isMatureItem = MediaContentRepository.isMidnightMedia(media)
                if (isFamilyMode && isMatureItem) return 0
                val matchesTab = when (resultFilterTab) {
                    "Movie" -> media.isMovie && !media.isSeries
                    "Series" -> media.isSeries
                    "Midnight 18+" -> isMatureItem
                    "Live TV", "Matches & Teams" -> false
                    else -> true
                }
                if (!matchesTab) return 0

                var directScore = com.example.data.NeliFuzzySearchMatcher.scoreMediaPrepared(media, preparedMain)
                if (directScore == 0 && compactLowerQuery.length >= 3 &&
                    (media.title.contains(compactLowerQuery.substring(0, 2), ignoreCase = true) ||
                        media.alternativeTitle.contains(compactLowerQuery.substring(0, 2), ignoreCase = true))
                ) {
                    val titleCompact = com.example.data.NeliFuzzySearchMatcher.compact(media.title)
                    val altCompact = com.example.data.NeliFuzzySearchMatcher.compact(media.alternativeTitle)
                    if (titleCompact == compactLowerQuery || altCompact == compactLowerQuery) {
                        directScore = 1080
                    } else if (titleCompact.contains(compactLowerQuery) || altCompact.contains(compactLowerQuery)) {
                        directScore = 760
                    }
                }
                val tmdbIdScore = if (media.tmdbId > 0L && media.tmdbId in tmdbSearchBridge.tmdbIds) {
                    val rankIdx = tmdbRankById[media.tmdbId] ?: -1
                    val rankBonus = if (rankIdx in 0..19) (20 - rankIdx) * 8 else 0
                    980 + rankBonus
                } else 0
                val discoveryDirectScore = discoveryRankByMediaId[media.id]?.let { rankIdx ->
                    920 + ((20 - rankIdx).coerceAtLeast(0)) * 6
                } ?: 0
                val aliasScore = if (directScore < 700 && tmdbIdScore == 0 && discoveryDirectScore == 0 && preparedAliases.isNotEmpty()) {
                    val bestAlias = preparedAliases.maxOfOrNull { aliasPq ->
                        com.example.data.NeliFuzzySearchMatcher.scoreMediaPrepared(media, aliasPq)
                    } ?: 0
                    (bestAlias * 9) / 10
                } else 0
                val remoteDirectFallbackScore = if (
                    directScore == 0 &&
                    tmdbIdScore == 0 &&
                    discoveryDirectScore == 0 &&
                    aliasScore == 0 &&
                    media.id in remoteDirectHitIds &&
                    (!isMatureItem || allowMatureSearch)
                ) {
                    480
                } else 0

                val baseScore = maxOf(directScore, tmdbIdScore, discoveryDirectScore, aliasScore, remoteDirectFallbackScore)
                if (baseScore <= 0) return 0
                if (isMatureItem && !allowMatureSearch && directScore < 900) return 0
                val playableBonus = if (!isDiscoveryStub && isPlayableSearchCandidate(media)) 260 else 0
                return baseScore + playableBonus
            }

            // Step 1: Fast filter-first pass across playable items AND TMDB discovery items
            // (Playable matches always sort above TMDB stubs via +260 bonus, and TMDB titles like "Spider-Man" or "Hexed" ALWAYS appear!)
            val rawHits = ArrayList<Triple<MediaContent, Int, Boolean>>(112)
            val seenRawIds = HashSet<String>(140)
            remoteSearchResults.forEach { rawItem ->
                val item = com.example.data.NeliPosterExemptions.applyPosterExemption(rawItem)
                if (seenRawIds.add(item.id)) {
                    val sc = scoreCandidate(item, isDiscoveryStub = false)
                    if (sc > 0) rawHits.add(Triple(item, sc, false))
                }
            }
            safeCatalog.forEach { rawItem ->
                val item = com.example.data.NeliPosterExemptions.applyPosterExemption(rawItem)
                if (seenRawIds.add(item.id)) {
                    val sc = scoreCandidate(item, isDiscoveryStub = item.isTmdbDiscoveryOnly)
                    if (sc > 0) rawHits.add(Triple(item, sc, item.isTmdbDiscoveryOnly))
                }
            }
            discoveryItems.forEach { rawDisc ->
                val disc = com.example.data.NeliPosterExemptions.applyPosterExemption(rawDisc)
                val instantPlayable = com.example.data.NeliTmdbCatalogLinker.findInstantPlayableMatch(disc)
                val resolvedCandidate = if (instantPlayable != null) {
                    com.example.data.NeliPosterExemptions.applyPosterExemption(
                        MediaContentRepository.mergeDiscoveryIntoPlayable(instantPlayable, disc)
                    )
                } else disc
                val isStillStub = !resolvedCandidate.hasPlayableStream
                if (seenRawIds.add(resolvedCandidate.id)) {
                    val sc = scoreCandidate(resolvedCandidate, isDiscoveryStub = isStillStub)
                    if (sc > 0) rawHits.add(Triple(resolvedCandidate, sc, isStillStub))
                }
            }

            if (rawHits.isEmpty()) return@withContext emptyList()

            // Step 2: Alias-dedup & playable-merge ONLY the top matched hits (takes <1ms!)
            val topRaw = rawHits.sortedByDescending { it.second }.take(80)
            val merged = LinkedHashMap<String, Pair<MediaContent, Int>>(topRaw.size)
            val idByTmdbId = HashMap<Long, String>()
            val idByAliasKey = HashMap<String, String>()

            fun aliasKeyFor(item: MediaContent): String {
                val base = MediaContentRepository.canonicalAliasDedupKey(item.title)
                if (base.length < 4) return ""
                return "${if (item.isSeries) "s" else "m"}:${if (item.isAdult) "a" else "g"}:$base"
            }

            for ((item, sc, isDiscoveryStub) in topRaw) {
                val aKey = aliasKeyFor(item)
                val matchedId = when {
                    merged.containsKey(item.id) -> item.id
                    item.tmdbId > 0L && idByTmdbId.containsKey(item.tmdbId) -> idByTmdbId[item.tmdbId]
                    aKey.isNotEmpty() && idByAliasKey.containsKey(aKey) -> idByAliasKey[aKey]
                    else -> null
                }
                if (matchedId != null) {
                    val existingPair = merged[matchedId]
                    if (existingPair != null) {
                        val existing = existingPair.first
                        val combined = when {
                            existing.hasPlayableStream && !item.hasPlayableStream ->
                                MediaContentRepository.mergeDiscoveryIntoPlayable(existing, item)
                            !existing.hasPlayableStream && item.hasPlayableStream ->
                                MediaContentRepository.mergeDiscoveryIntoPlayable(item, existing)
                            isDiscoveryStub -> existing
                            else -> existing
                        }
                        val bestScore = maxOf(existingPair.second, sc) + if (combined.hasPlayableStream && !existing.hasPlayableStream) 180 else 0
                        if (combined.id != matchedId) merged.remove(matchedId)
                        merged[combined.id] = combined to bestScore
                        if (combined.tmdbId > 0L) idByTmdbId[combined.tmdbId] = combined.id
                        val combinedKey = aliasKeyFor(combined)
                        if (combinedKey.isNotEmpty()) idByAliasKey[combinedKey] = combined.id
                        if (aKey.isNotEmpty()) idByAliasKey[aKey] = combined.id
                    }
                } else {
                    merged[item.id] = item to sc
                    if (item.tmdbId > 0L) idByTmdbId[item.tmdbId] = item.id
                    if (aKey.isNotEmpty()) idByAliasKey[aKey] = item.id
                }
            }

            merged.values
                .sortedByDescending { it.second }
                .take(40)
                .map { it.first }
        }
        value = searchInputsSignature to computed
    }
    val searchResultsMedia = searchResultsSnapshot.second
    val isLocalScoringPending = cleanQuery.isNotBlank() && searchResultsSnapshot.first != searchInputsSignature
    val isTypingDebouncePending = draftQuery.trim().trimStart('#').trim() != cleanQuery
    val isSearchPending = cleanQuery.length >= 2 && (
        isLocalScoringPending ||
            isTypingDebouncePending ||
            (searchResultsMedia.isEmpty() && (isSearchingRemote || completedRemoteQuery != cleanQuery))
        )

    // Only quietly repair up to 3 top visible items that genuinely lack a poster, AFTER posters finish loading (1.2s delay)
    val unenrichedSearchKey = remember(searchResultsMedia) {
        searchResultsMedia
            .take(3)
            .filter {
                !it.isAdult && !it.isTmdbDiscoveryOnly && !it.id.startsWith("tmdb_") &&
                    it.posterUrl.isBlank()
            }
            .joinToString("|") { it.id }
    }
    LaunchedEffect(unenrichedSearchKey, isSearchingRemote) {
        if (isSearchingRemote || unenrichedSearchKey.isBlank() || !TmdbRepository.isTmdbAvailable()) return@LaunchedEffect
        kotlinx.coroutines.delay(1_200L)
        val toEnrich = searchResultsMedia
            .take(3)
            .filter {
                !it.isAdult && !it.isTmdbDiscoveryOnly && !it.id.startsWith("tmdb_") &&
                    it.posterUrl.isBlank()
            }
        if (toEnrich.isEmpty()) return@LaunchedEffect

        val enrichedBatch = kotlinx.coroutines.coroutineScope {
            toEnrich.map { item ->
                async(Dispatchers.IO) {
                    val enriched = runCatching {
                        TmdbRepository.enrichMediaContent(item, translateSynopsis = false)
                    }.getOrNull() ?: return@async null
                    if (enriched.tmdbId > 0L ||
                        enriched.title != item.title ||
                        enriched.posterUrl != item.posterUrl
                    ) {
                        enriched
                    } else null
                }
            }.awaitAll().filterNotNull()
        }
        if (enrichedBatch.isNotEmpty()) {
            MediaContentRepository.updateEnrichedMediaBatch(enrichedBatch)
            val byId = enrichedBatch.associateBy { it.id }
            if (remoteResultsState.first == queryLower && remoteResultsState.second.any { it.id in byId }) {
                remoteResultsState = queryLower to remoteResultsState.second.map { byId[it.id] ?: it }
                remoteUpdateTick++
            }
        }
    }

    // Poster-first search experience: text-only autocomplete rows removed so users see movie/series posters directly.

    // Cache top cast profiles ONCE per catalog size (avoid re-scanning 3,500 items on every keystroke!)
    val cachedAllStars by produceState(
        initialValue = emptyList<MediaContentRepository.CategoryCastProfile>(),
        key1 = safeCatalog.size
    ) {
        value = withContext(Dispatchers.Default) {
            MediaContentRepository.getCategoryCastProfiles(
                categoryKey = "All Stars",
                catalog = safeCatalog,
                limit = 48
            )
        }
    }

    val matchingCastProfiles = remember(queryLower, queryTokens, cachedAllStars) {
        if (queryLower.length < 2 || cachedAllStars.isEmpty()) {
            emptyList()
        } else {
            cachedAllStars.filter { actor ->
                val nameLower = actor.name.lowercase()
                nameLower.contains(queryLower) ||
                    (queryTokens.isNotEmpty() && queryTokens.any { tok -> nameLower.contains(tok) })
            }.take(10)
        }
    }

    val allSearchableLiveChannels = remember(liveChannels, regionInfo.countryCode, regionInfo.isTanzania) {
        val merged = LinkedHashMap<String, LiveChannel>()
        liveChannels.forEach { ch ->
            if (!com.example.data.ChannelRepository.isExcludedChannel(ch.name, ch.id) &&
                com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(ch)
            ) {
                val key = com.example.data.ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id.lowercase() }
                merged[key] = ch
            }
        }
        com.example.data.GlobalCountryChannelCatalog.curatedWorldChannels.forEach { entry ->
            val ch = entry.toLiveChannel()
            if (!com.example.data.ChannelRepository.isExcludedChannel(ch.name, ch.id) &&
                com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(ch)
            ) {
                val key = com.example.data.ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id.lowercase() }
                if (!merged.containsKey(key)) merged[key] = ch
            }
        }
        merged.values.toList()
    }

    val searchResultsLive = remember(allSearchableLiveChannels, queryLower, resultFilterTab, regionInfo.countryCode, regionInfo.isTanzania) {
        if (queryLower.isBlank() || resultFilterTab == "Movie" || resultFilterTab == "Series" || resultFilterTab == "Matches & Teams" || resultFilterTab == "Midnight 18+") {
            emptyList()
        } else {
            allSearchableLiveChannels.filter { ch ->
                ch.name.contains(queryLower, ignoreCase = true) ||
                    ch.country.contains(queryLower, ignoreCase = true) ||
                    ch.countryCode.equals(queryLower, ignoreCase = true) ||
                    ch.description.contains(queryLower, ignoreCase = true) ||
                    ch.categories.any { it.contains(queryLower, ignoreCase = true) } ||
                    ((queryLower == "kenya" || queryLower == "ke") &&
                        com.example.data.ChannelRepository.isAzamBouquetChannel(ch))
            }
        }
    }

    val discoveryCatalogKey = remember(safeCatalog.size, safeCatalog.firstOrNull()?.id) {
        "${safeCatalog.size}_${safeCatalog.firstOrNull()?.id.orEmpty()}"
    }

    // Compute Discovery idle projections off the Main Thread so switching to Discovery never stutters or ANRs
    val discoveryIdleSnapshot by produceState(
        initialValue = DiscoveryIdleSnapshot(),
        key1 = discoveryCatalogKey,
        key2 = idleRankTab
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val nonMidnight = safeCatalog.filter { !MediaContentRepository.isMidnightMedia(it) }
            val trending = nonMidnight
                .filter { it.title.length in 3..26 }
                .sortedByDescending { (if (it.releaseYear.startsWith("2026")) 20 else 0) + (it.rating.toDoubleOrNull()?.toInt() ?: 5) }
                .map { it.title }
                .distinct()
                .take(8)
            val rankPool = when (idleRankTab) {
                "Series" -> nonMidnight.filter { it.isSeries && !it.isVerticalShortDrama }
                "Short TV" -> nonMidnight.filter { it.isVerticalShortDrama || it.isShortDrama }
                else -> nonMidnight.filter { it.isMovie && !it.isSeries }
            }
            val ranked = rankPool.sortedByDescending {
                (if (it.releaseYear.startsWith("2026")) 30 else if (it.releaseYear.startsWith("2025")) 20 else 0) +
                    (it.rating.toDoubleOrNull()?.times(3)?.toInt() ?: 15)
            }.take(15)
            val fallback = nonMidnight
                .filter { it.isMovie && it.hasPlayableStream }
                .ifEmpty { nonMidnight.filter { it.isMovie } }
                .sortedByDescending { (if (it.releaseYear.startsWith("2026")) 20 else 0) + (it.rating.toDoubleOrNull()?.toInt() ?: 6) }
                .take(12)
            DiscoveryIdleSnapshot(
                nonMidnightCatalog = nonMidnight,
                trendingKeywords = trending,
                idleRankedItems = ranked,
                recommendedFallback = fallback
            )
        }
    }
    val nonMidnightCatalog = discoveryIdleSnapshot.nonMidnightCatalog
    val trendingKeywords = discoveryIdleSnapshot.trendingKeywords
    val idleRankedItems = discoveryIdleSnapshot.idleRankedItems
    val recommendedFallback = discoveryIdleSnapshot.recommendedFallback

    // Related fallback ONLY when truly 0 search results matched after search completes
    val relatedMediaItems = remember(
        nonMidnightCatalog,
        searchResultsMedia,
        queryLower,
        queryTokens,
        resultFilterTab,
        recommendedFallback,
        isSearchPending
    ) {
        if (queryLower.isBlank() || resultFilterTab == "Live TV" || isSearchPending || searchResultsMedia.isNotEmpty()) {
            emptyList()
        } else {
            val scoredRelated = nonMidnightCatalog.mapNotNull { media ->
                val hasPlayable = !media.isTmdbDiscoveryOnly && (
                    media.hasPlayableStream ||
                        (media.isSeries && MediaContentRepository.getEpisodesForSeries(media.id).any { it.streamUrl.isNotBlank() })
                    )
                if (!hasPlayable) return@mapNotNull null
                val tabOk = when (resultFilterTab) {
                    "Movie" -> media.isMovie && !media.isSeries
                    "Series" -> media.isSeries
                    else -> true
                }
                if (!tabOk) return@mapNotNull null

                var score = 0
                queryTokens.forEach { tok ->
                    if (tok.length >= 2 && (
                            media.title.contains(tok, ignoreCase = true) ||
                                media.originalTitle.contains(tok, ignoreCase = true) ||
                                media.alternativeTitle.contains(tok, ignoreCase = true) ||
                                media.genre.contains(tok, ignoreCase = true) ||
                                media.primaryGenre.contains(tok, ignoreCase = true) ||
                                media.subGenres.any { it.contains(tok, ignoreCase = true) } ||
                                media.cast.any { it.name.contains(tok, ignoreCase = true) }
                            )
                    ) {
                        score += 30
                    }
                }
                if (queryLower.length == 4 && queryLower.all { it.isDigit() }) {
                    val targetYr = queryLower.toIntOrNull() ?: 0
                    val itemYr = media.releaseYear.take(4).toIntOrNull() ?: 0
                    if (targetYr in 1980..2030 && itemYr in (targetYr - 2)..(targetYr + 2)) {
                        score += 20
                    }
                }
                if (score <= 0) return@mapNotNull null
                if (media.hasPlayableStream) score += 15
                media to score
            }
                .sortedByDescending { it.second }
                .map { it.first }
                .take(4)

            if (scoredRelated.isNotEmpty()) scoredRelated else recommendedFallback.take(4)
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
    }

    val commitSearch: (String) -> Unit = { term ->
        val clean = term.trim()
        resultFilterTab = "All"
        isQueryCommitted = true
        setQueryImmediate(clean)
        searchTriggerTick++
        if (clean.length >= 2) {
            recentSearches = saveRecentSearch(context, clean)
            com.example.data.NeliUserTasteEngine.recordSearchInterest(context, clean)
        }
        discoveryScrollScope.launch {
            searchListState.scrollToItem(0)
        }
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    val pullRefreshState = rememberPullToRefreshState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("discovery_search_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 920.dp)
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
                    if (draftQuery.isEmpty()) {
                        Text(
                            text = "Search Movie, Series, Teams, Matches, Players, 18+...",
                            color = NeliTextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = draftQuery,
                        onValueChange = { typed ->
                            isQueryCommitted = false
                            draftQuery = typed
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = NeliTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(NeliMagenta),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { commitSearch(draftQuery) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discovery_search_input")
                    )
                }
                if (draftQuery.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            setQueryImmediate("")
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.testTag("discovery_clear_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = NeliTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = "Search",
                    color = NeliMagenta,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { commitSearch(draftQuery) }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .testTag("discovery_submit_search_button")
                )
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
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 104.dp),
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

                    // Category-Grouped Stars & Cast Explorer (Western, Chinese, K-Drama, All Stars)
                    item(key = "search_idle_cast_showcase") {
                        NeliCategoryCastShowcaseSection(
                            catalog = nonMidnightCatalog,
                            activeHomeTab = "Trending",
                            onSelectCast = { target -> selectedCastTarget = target }
                        )
                    }

                    // Single lightweight Ad Banner below "Stars & Cast" (avoids stacked WebViews that cause ANR)
                    if (!isTvDevice) {
                        item(key = "search_below_stars_cast_banner") {
                            com.example.ads.NeliUnityBannerAd(
                                adTag = "search_below_stars_cast",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Movie / Series / Short TV / Live TV Ranking Tabs
                    item(key = "idle_ranking_tabs") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf("Movie", "Series", "Short TV", "Live TV").forEach { tab ->
                                    val selected = idleRankTab == tab
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .tvGeminiFocusable(
                                                shape = RoundedCornerShape(8.dp),
                                                onClick = { idleRankTab = tab }
                                            )
                                            .clickable { idleRankTab = tab }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                            .testTag("search_idle_tab_${tab.lowercase().replace(" ", "_")}"),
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
                                                .width(if (selected) 36.dp else 0.dp)
                                                .height(2.5.dp)
                                                .clip(CircleShape)
                                                .background(NeliLogoButtonBrush)
                                        )
                                    }
                                }
                            }

                            // Rounded Dark Ranking Container Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF13131A))
                                    .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (idleRankTab == "Live TV") {
                                    allSearchableLiveChannels.take(18).forEachIndexed { idx, channel ->
                                        val flag = com.example.model.WorldCountriesDirectory.findByCodeOrName(
                                            channel.countryCode.ifBlank { channel.country }
                                        )?.flag ?: if (channel.isTanzaniaChannel) "🇹🇿" else "🌍"
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF1A1D29))
                                                .clickable { onChannelSelected(channel) }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                                .testTag("search_idle_live_channel_${channel.id}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                color = if (idx < 3) NeliWarmOrange else NeliTextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Black,
                                                modifier = Modifier.width(20.dp)
                                            )
                                            AsyncImage(
                                                model = channel.thumbnailUrl.ifBlank {
                                                    com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
                                                },
                                                contentDescription = channel.name,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .size(width = 56.dp, height = 36.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF0E1322))
                                                    .padding(3.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = channel.name,
                                                    color = NeliTextPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "$flag ${channel.country.ifBlank { if (channel.isTanzaniaChannel) "Tanzania" else "Global" }} • ${channel.category}",
                                                    color = NeliTextSecondary,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Watch ${channel.name}",
                                                tint = NeliGenreCyan,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                } else {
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
                    }
                    if (!isTvDevice) {
                        item(key = "search_idle_unity_banner") {
                            com.example.ads.NeliUnityBannerAd(
                                adTag = "search_idle_bottom_banner",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            } else if (!isQueryCommitted) {
                // ── YOUTUBE / MOVIEBOX-STYLE LIVE TEXT AUTOCOMPLETE SUGGESTIONS (Tap any row -> Load Posters!) ──
                val suggestionItems = remember(
                    cleanQuery,
                    searchResultsMedia,
                    searchResultsLive,
                    tmdbSearchBridge
                ) {
                    val seenNorm = LinkedHashSet<String>()
                    val out = ArrayList<String>(14)
                    fun addSuggestion(raw: String) {
                        val cleaned = raw.trim()
                        if (cleaned.length < 2) return
                        val key = cleaned.lowercase(java.util.Locale.US)
                        if (seenNorm.add(key) && out.size < 12) {
                            out.add(cleaned)
                        }
                    }
                    // 1. Top matched movie/series/TMDB titles
                    searchResultsMedia.take(6).forEach { addSuggestion(it.title) }
                    tmdbSearchBridge.discoveryItems.take(5).forEach { addSuggestion(it.title) }
                    // 2. Top matched Live TV channel names
                    searchResultsLive.take(3).forEach { addSuggestion(it.name) }
                    // 3. Smart MovieBox/YouTube query completions matching user's typed text
                    addSuggestion(cleanQuery)
                    if (!cleanQuery.contains("full movie", ignoreCase = true)) {
                        addSuggestion("$cleanQuery full movie")
                    }
                    if (!cleanQuery.contains("2026") && !cleanQuery.contains("2025")) {
                        addSuggestion("$cleanQuery 2026")
                    }
                    if (!cleanQuery.contains("series", ignoreCase = true)) {
                        addSuggestion("$cleanQuery series")
                    }
                    out
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("discovery_autocomplete_list"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = suggestionItems,
                        key = { idx, term -> "ac_${idx}_${term.lowercase()}" }
                    ) { idx, suggestion ->
                        val matchStart = suggestion.indexOf(cleanQuery, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { commitSearch(suggestion) }
                                .padding(horizontal = 6.dp, vertical = 12.dp)
                                .testTag("search_suggestion_row_$idx"),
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
                                text = androidx.compose.ui.text.buildAnnotatedString {
                                    if (matchStart >= 0) {
                                        val matchEnd = (matchStart + cleanQuery.length).coerceAtMost(suggestion.length)
                                        if (matchStart > 0) {
                                            append(suggestion.substring(0, matchStart))
                                        }
                                        pushStyle(
                                            androidx.compose.ui.text.SpanStyle(
                                                color = NeliNeonCyan,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                        append(suggestion.substring(matchStart, matchEnd))
                                        pop()
                                        if (matchEnd < suggestion.length) {
                                            append(suggestion.substring(matchEnd))
                                        }
                                    } else {
                                        append(suggestion)
                                    }
                                },
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                    }
                }
            } else {
                // ── ACTIVE SEARCH POSTER, SPORTS & LIVE TV RESULTS VIEW ──
                val showSportsResults = resultFilterTab == "All" || resultFilterTab == "Matches & Teams"
                val hasVisibleSportsResults = showSportsResults && !sportsSearchResult.isEmpty
                val availableFilterTabs = remember(isFamilyMode) {
                    buildList {
                        add("All")
                        add("Movie")
                        add("Series")
                        add("Matches & Teams")
                        add("Live TV")
                        if (!isFamilyMode) add("Midnight 18+")
                    }
                }
                Column(modifier = Modifier.fillMaxSize()) {
                    // Horizontally Scrollable Underlined Filter Tabs
                    androidx.compose.foundation.lazy.LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(availableFilterTabs, key = { "search_tab_$it" }) { tab ->
                            val selected = resultFilterTab == tab
                            Column(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(8.dp),
                                        onClick = { resultFilterTab = tab }
                                    )
                                    .clickable { resultFilterTab = tab }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                                    .testTag("search_filter_tab_${tab.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = tab,
                                    color = if (selected) NeliTextPrimary else NeliTextSecondary,
                                    fontSize = 14.5.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                    maxLines = 1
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
                        // Matching Football Matches (Live, Upcoming & Ended — tapping opens Live/Final Analytics Player)
                        if (showSportsResults && sportsSearchResult.matches.isNotEmpty()) {
                            item(key = "search_sports_matches_header") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SportsSoccer,
                                        contentDescription = null,
                                        tint = NeliWarmOrange,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Matches (${sportsSearchResult.matches.size})",
                                        color = NeliGenreCyan,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            items(sportsSearchResult.matches, key = { "sports_match_${it.leagueSlug}_${it.eventId}" }) { m ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 64.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF151722))
                                        .border(
                                            1.dp,
                                            if (m.isLive) NeliPink.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .tvGeminiFocusable(
                                            shape = RoundedCornerShape(12.dp),
                                            onClick = {
                                                recentSearches = saveRecentSearch(context, cleanQuery)
                                                onOpenStandaloneMatch(m.toScheduleItem())
                                            }
                                        )
                                        .clickable {
                                            recentSearches = saveRecentSearch(context, cleanQuery)
                                            onOpenStandaloneMatch(m.toScheduleItem())
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("search_sports_match_${m.eventId}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = m.leagueName,
                                            color = NeliTextSecondary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (m.homeLogo.isNotBlank()) {
                                                AsyncImage(
                                                    model = m.homeLogo,
                                                    contentDescription = m.homeTeam,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Text(
                                                text = m.homeTeam,
                                                color = NeliTextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Text(
                                                text = "vs",
                                                color = NeliTextSecondary,
                                                fontSize = 11.sp
                                            )
                                            Text(
                                                text = m.awayTeam,
                                                color = NeliTextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (m.awayLogo.isNotBlank()) {
                                                AsyncImage(
                                                    model = m.awayLogo,
                                                    contentDescription = m.awayTeam,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = if (m.homeScore != null && m.awayScore != null) "${m.homeScore} - ${m.awayScore}" else "VS",
                                            color = NeliTextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                        Text(
                                            text = when {
                                                m.isLive -> "LIVE ${m.statusClock}"
                                                m.isEnded -> "FT • Stats"
                                                else -> m.statusClock.ifBlank { "Upcoming" }
                                            },
                                            color = when {
                                                m.isLive -> NeliLiveRed
                                                m.isEnded -> NeliGenreCyan
                                                else -> NeliWarmOrange
                                            },
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }

                        // Matching Football Teams & Clubs
                        if (showSportsResults && sportsSearchResult.teams.isNotEmpty()) {
                            item(key = "search_sports_teams_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Groups,
                                            contentDescription = null,
                                            tint = NeliMagenta,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Football Teams (${sportsSearchResult.teams.size})",
                                            color = NeliGenreCyan,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    androidx.compose.foundation.lazy.LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(sportsSearchResult.teams, key = { "sports_team_${it.teamId}_${it.name}" }) { team ->
                                            Row(
                                                modifier = Modifier
                                                    .heightIn(min = 52.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color(0xFF1A1B27))
                                                    .border(0.9.dp, NeliMagenta.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        recentSearches = saveRecentSearch(context, cleanQuery)
                                                        onOpenTeamProfile(team.toTeamProfileRequest())
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                                    .testTag("search_sports_team_${team.teamId.ifBlank { team.shortName }}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (team.logoUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = team.logoUrl,
                                                        contentDescription = team.name,
                                                        modifier = Modifier.size(28.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.SportsSoccer,
                                                        contentDescription = team.name,
                                                        tint = NeliWarmOrange,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                                Column {
                                                    Text(
                                                        text = team.name,
                                                        color = NeliTextPrimary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                    Text(
                                                        text = team.leagueName,
                                                        color = NeliTextSecondary,
                                                        fontSize = 10.5.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Matching Football Players
                        if (showSportsResults && sportsSearchResult.players.isNotEmpty()) {
                            item(key = "search_sports_players_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            tint = NeliGold,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Football Players (${sportsSearchResult.players.size})",
                                            color = NeliGenreCyan,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    androidx.compose.foundation.lazy.LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(sportsSearchResult.players, key = { "sports_player_${it.athleteId}_${it.name}" }) { player ->
                                            Row(
                                                modifier = Modifier
                                                    .heightIn(min = 52.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color(0xFF1A1B27))
                                                    .border(0.9.dp, NeliWarmOrange.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        recentSearches = saveRecentSearch(context, cleanQuery)
                                                        onOpenPlayerProfile(player.toPlayerProfileRequest())
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                                    .testTag("search_sports_player_${player.athleteId.ifBlank { player.name }}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (player.headshotUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = player.headshotUrl,
                                                        contentDescription = player.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(CircleShape)
                                                    )
                                                } else {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(CircleShape)
                                                            .background(NeliLogoButtonBrush),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Person,
                                                            contentDescription = player.name,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                                Column {
                                                    Text(
                                                        text = player.name,
                                                        color = NeliTextPrimary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                    val sub = listOf(player.position, player.clubName).filter { it.isNotBlank() }.joinToString(" • ")
                                                    if (sub.isNotBlank()) {
                                                        Text(
                                                            text = sub,
                                                            color = NeliTextSecondary,
                                                            fontSize = 10.5.sp,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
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

                        // Matching Stars & Cast chips when query matches actor/director names
                        if (matchingCastProfiles.isNotEmpty()) {
                            item(key = "search_matching_cast_row") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Matching Stars & Cast",
                                        color = NeliGenreCyan,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    androidx.compose.foundation.lazy.LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(matchingCastProfiles, key = { "search_star_${it.id}" }) { star ->
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(22.dp))
                                                    .background(Color(0xFF1A1A24))
                                                    .border(0.9.dp, NeliMagenta.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                                                    .clickable {
                                                        selectedCastTarget = SelectedCastTarget(
                                                            name = star.name,
                                                            tmdbPersonId = star.tmdbPersonId,
                                                            avatarUrl = star.avatarUrl
                                                        )
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = star.name,
                                                    color = NeliTextPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (star.inAppPlayableCount > 0) {
                                                    Text(
                                                        text = "${star.inAppPlayableCount} in app",
                                                        color = NeliNeonCyan,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Matching Movies & Series (Instant Results) + Inline Native Ad after 5th result
                        itemsIndexed(searchResultsMedia, key = { _, m -> "media_res_${m.id}" }) { idx, media ->
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                MovieBoxSearchResultRow(
                                    media = media,
                                    onClick = {
                                        recentSearches = saveRecentSearch(context, cleanQuery)
                                        val resolvedMedia = if (media.isTmdbDiscoveryOnly || media.id.startsWith("tmdb_") || media.id in remoteDirectHitIds) {
                                            MediaContentRepository.ensureMediaInCatalog(media)
                                        } else {
                                            media
                                        }
                                        onMediaSelected(resolvedMedia)
                                    }
                                )
                                if (!isTvDevice && idx == 4) {
                                    com.example.ads.NeliUnityBannerAd(
                                        adTag = "search_results_banner_5",
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        if ((isSearchPending || isSearchingSports) && searchResultsMedia.isEmpty() && searchResultsLive.isEmpty() && !hasVisibleSportsResults) {
                            item(key = "search_remote_loading") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 26.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    androidx.compose.material3.CircularProgressIndicator(
                                        color = NeliMagenta,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Searching for \"$cleanQuery\"...",
                                        color = NeliTextSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Show compact fallback suggestions ONLY when both local scoring AND remote/sports search completely finished with 0 results
                        if (!isSearchPending && !isSearchingRemote && !isSearchingSports && completedRemoteQuery == cleanQuery && searchResultsMedia.isEmpty() && searchResultsLive.isEmpty() && !hasVisibleSportsResults) {
                            if (relatedMediaItems.isNotEmpty()) {
                                item(key = "search_related_notice") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp, bottom = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Related to \"$cleanQuery\":",
                                            color = NeliGenreCyan,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                items(relatedMediaItems, key = { "related_fb_${it.id}" }) { media ->
                                    MovieBoxSearchResultRow(
                                        media = media,
                                        onClick = { onMediaSelected(media) }
                                    )
                                }
                            } else {
                                item(key = "search_empty_retry") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 32.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "No results found for \"$cleanQuery\"",
                                            color = NeliTextSecondary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Retry Search",
                                            color = NeliMagenta,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { searchTriggerTick++ }
                                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                                .testTag("search_retry_button")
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
    }

    val activeCastTarget = selectedCastTarget
    if (activeCastTarget != null) {
        NeliCastFilmographyDialog(
            target = activeCastTarget,
            catalog = safeCatalog,
            onPlayOrOpenMedia = { targetMedia ->
                selectedCastTarget = null
                onMediaSelected(targetMedia)
            },
            onDismiss = { selectedCastTarget = null }
        )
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
    val fallbackCinemaUrl = MediaContentRepository.resolveFallbackCinemaArtUrl(media.id)
    var activePosterUrl by remember(media.id, posterUrl) { mutableStateOf(posterUrl) }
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
            NeliCinemaArtworkImage(
                mediaId = media.id,
                primaryUrl = posterUrl,
                secondaryUrl = media.backdropUrl,
                isBackdrop = false,
                contentDescription = media.title,
                widthPx = 180,
                heightPx = 270,
                useAppLogoFallback = true,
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
    val isMidnightItem = MediaContentRepository.isMidnightMedia(media)
    val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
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
            NeliCinemaArtworkImage(
                mediaId = media.id,
                primaryUrl = posterUrl,
                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                isBackdrop = false,
                contentDescription = media.title,
                widthPx = 180,
                heightPx = 270,
                useAppLogoFallback = isMidnightItem,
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
