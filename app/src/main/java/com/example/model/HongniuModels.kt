package com.example.model

/**
 * Normalized playback source parsed from provider fields (`vod_play_from` / `vod_play_url`).
 * Keeps original source label (e.g. `hnm3u8`, `hnyun`) and stream URL traceable.
 */
data class PlaybackSourceOption(
    val sourceName: String,
    val label: String,
    val streamUrl: String,
    val format: String = "hls", // "hls", "mp4", "dash", "embed"
    val isDirectPlayable: Boolean = true,
    val parserUrl: String = "",
    val backupParserUrl: String = "",
    val isAuthorized: Boolean = true
)

/**
 * TMDB metadata matching confidence state.
 * Uncertain matches are NEVER auto-accepted — they stay in MANUAL_REVIEW.
 */
enum class TmdbMatchStatus(val key: String) {
    MATCHED("matched"),
    MANUAL_REVIEW("manual_review"),
    UNMATCHED("unmatched")
}

/**
 * Category returned dynamically by the Hongniu / Red Bull Resources provider (`class` array).
 */
data class HongniuCategory(
    val typeId: Int,
    val providerName: String,
    val normalizedName: String,
    val contentType: String, // "movie", "series", "anime", "short_drama", "documentary", "variety", "sports_vod", "adult"
    val isAdultExcluded: Boolean = false
)

/**
 * Diagnostic check result for a single provider endpoint.
 */
data class HongniuEndpointHealth(
    val endpointKey: String,
    val label: String,
    val url: String,
    val reachable: Boolean,
    val httpStatus: Int,
    val responseTimeMs: Long,
    val formatDetected: String, // "JSON", "XML", "INVALID", "ERROR"
    val totalCatalogCount: Int = 0,
    val pageCount: Int = 0,
    val returnedItems: Int = 0,
    val categoriesCount: Int = 0,
    val errorMessage: String = "",
    val checkedAtMs: Long = System.currentTimeMillis()
)

/**
 * Stage-by-stage catalogue pipeline funnel metrics (Stages A through I).
 * Tracks every real record without guessing or hiding drops.
 */
data class HongniuPipelineMetrics(
    val apiTotalReported: Int = 0,
    val apiPageCount: Int = 0,
    val apiPagesFetched: Int = 0,
    val lastPageFetched: Int = 0,
    val recordsReceived: Int = 0,
    val recordsParsed: Int = 0,
    val recordsRejected: Int = 0,
    val rejectedReasons: Map<String, Int> = emptyMap(),
    val recordsDuplicates: Int = 0,
    val recordsSavedNew: Int = 0,
    val recordsUpdated: Int = 0,
    val catalogTotalCount: Int = 0,
    val unmatchedTmdbCount: Int = 0,
    val withPlaybackSourcesCount: Int = 0,
    val withoutPlaybackSourcesCount: Int = 0,
    val failedPages: List<Int> = emptyList(),
    val lastSyncMode: String = ""
)

/**
 * Configurable domain health-check and automatic failover state.
 */
data class HongniuFailoverState(
    val activeKey: String = "primary_zy2_josn",
    val activeLabel: String = "Primary (hongniuzy2.com at/josn)",
    val activeUrl: String = "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    val primaryUrl: String = "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    val backupUrl: String = "https://www.hongniuzy3.com/api.php/provide/vod/at/json/",
    val autoFailoverEnabled: Boolean = true,
    val failureThreshold: Int = 3,
    val consecutiveFailures: Int = 0,
    val lastHealthCheckAtMs: Long = 0L,
    val lastSuccessAtMs: Long = 0L,
    val lastSwitchAtMs: Long = 0L,
    val lastError: String = "",
    val failedDomainLogs: List<String> = emptyList()
)

/**
 * Current synchronization & connection state exposed to UI & diagnostics.
 */
data class HongniuSyncStatus(
    val isSyncing: Boolean = false,
    val activeEndpointLabel: String = "Primary (hongniuzy2.com at/josn)",
    val activeEndpointUrl: String = "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/",
    val lastSuccessAtMs: Long = 0L,
    val totalProviderCatalogCount: Int = 0,
    val importedCount: Int = 0,
    val categoriesCount: Int = 0,
    val lastError: String = "",
    val endpointHealth: List<HongniuEndpointHealth> = emptyList()
)

/**
 * Paginated catalog response from Hongniu or NeliPlay Backend REST endpoints.
 */
data class HongniuCatalogPage(
    val items: List<MediaContent>,
    val episodesBySeriesId: Map<String, List<EpisodeItem>> = emptyMap(),
    val categories: List<HongniuCategory> = emptyList(),
    val page: Int = 1,
    val pageCount: Int = 1,
    val pageSize: Int = 20,
    val totalRecords: Int = 0,
    val rawReceivedCount: Int = 0,
    val rejectedCount: Int = 0,
    val rejectedReasons: Map<String, Int> = emptyMap(),
    val sourceEndpoint: String = "",
    val fromCache: Boolean = false,
    val errorMessage: String = ""
) {
    val hasMorePages: Boolean
        get() = page < pageCount && (items.isNotEmpty() || rawReceivedCount > 0)
}

/**
 * Search & discovery filter criteria across imported and remote provider records.
 */
data class CatalogFilterState(
    val contentType: String = "All", // All, Movie, Series, Anime, Short Drama, Documentary
    val categoryId: Int? = null,
    val categoryName: String = "All",
    val genre: String = "All",
    val country: String = "All",
    val language: String = "All",
    val year: String = "All"
)
