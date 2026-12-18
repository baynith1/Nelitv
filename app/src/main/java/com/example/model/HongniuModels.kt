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
    val isAuthorized: Boolean = true,
    val providerName: String = "",
    val providerRecordId: String = "",
    val audioLanguage: String = "Unknown Language",
    val subtitleLanguage: String = "",
    val versionLabel: String = "",
    val availabilityStatus: String = "available",
    val lastVerifiedAtMs: Long = 0L
) {
    val resolvedVersionDisplayLabel: String
        get() = versionLabel.ifBlank {
            val lang = audioLanguage.ifBlank { "Unknown Language" }
            val sub = if (subtitleLanguage.isNotBlank()) " • ${subtitleLanguage} Sub" else ""
            val rawSrv = label.ifBlank { sourceName }
            val srv = if (rawSrv.isNotBlank() && !rawSrv.equals(lang, ignoreCase = true)) " ($rawSrv)" else ""
            "$lang$sub$srv"
        }

    /**
     * Strictly true ONLY when this specific playback server delivers Swahili / Kiswahili / DJ-narrated audio.
     * Used so the 5m30s Swahili DJ movie intro skip NEVER runs on English or other-language servers
     * belonging to the same movie (e.g. Minions & Monsters SW vs ENG servers).
     */
    fun isSwahiliAudioSource(): Boolean {
        val combined = "$audioLanguage $versionLabel $label $sourceName".lowercase()
        return audioLanguage.equals("sw", ignoreCase = true) ||
            audioLanguage.equals("swa", ignoreCase = true) ||
            combined.contains("swahili") ||
            combined.contains("kiswahili") ||
            combined.contains("tafsiri") ||
            combined.contains("dj afro") ||
            combined.contains("dj murphy") ||
            combined.contains("dj mark") ||
            combined.contains("dj mack") ||
            combined.contains("dj ")
    }

    /**
     * True when this playback server explicitly identifies a non-Swahili audio language
     * (English, Chinese/Mandarin, Japanese, Korean, Hindi, French, Spanish, Arabic, Thai, etc.).
     */
    fun isExplicitNonSwahiliAudioSource(): Boolean {
        if (isSwahiliAudioSource()) return false
        val lang = audioLanguage.trim().lowercase()
        val combined = "$lang ${versionLabel.lowercase()} ${label.lowercase()}"
        if (lang.isNotBlank() &&
            lang != "unknown language" &&
            lang != "unknown" &&
            lang != "und" &&
            lang != "multi-audio" &&
            lang != "multi"
        ) {
            return true
        }
        return combined.contains("english") ||
            combined.contains(" eng") ||
            combined.startsWith("eng") ||
            combined.contains("chinese") ||
            combined.contains("mandarin") ||
            combined.contains("cantonese") ||
            combined.contains("国语") ||
            combined.contains("普通话") ||
            combined.contains("英语") ||
            combined.contains("英文") ||
            combined.contains("japanese") ||
            combined.contains("korean") ||
            combined.contains("hindi") ||
            combined.contains("french") ||
            combined.contains("spanish") ||
            combined.contains("arabic") ||
            combined.contains("thai")
    }
}

enum class FreshnessCategory(val badgeLabel: String) {
    NEW_RELEASE("New Release"),
    NEWLY_AVAILABLE("Newly Available"),
    NEWLY_ADDED("Added Today"),
    CATALOG("")
}

enum class AvailabilityStatus(val key: String, val badgeLabel: String) {
    AVAILABLE("available", "Available Now"),
    UPCOMING("upcoming", "Upcoming"),
    RELEASED_UNAVAILABLE("released_unavailable", "No Stream Yet")
}

enum class ContentClassification(val key: String) {
    GENERAL("general"),
    MATURE("mature"),
    MIDNIGHT("midnight"),
    REVIEW_REQUIRED("review_required"),
    EXCLUDED("excluded")
}

data class CatalogSyncStatus(
    val isSyncing: Boolean = false,
    val activeProvider: String = "hongniu",
    val totalItems: Int = 0,
    val midnightItemsCount: Int = 0,
    val tmdbDiscoveryCount: Int = 0,
    val lastSyncedAtMs: Long = 0L,
    val activeError: String = ""
)

data class ProviderSyncState(
    val providerKey: String,
    val providerLabel: String,
    val supportsWebhooks: Boolean = false,
    val syncMode: String = "scheduled_polling",
    val pollingIntervalMs: Long = 90_000L,
    val lastSyncAtMs: Long = 0L,
    val lastSuccessAtMs: Long = 0L,
    val lastCursorOrPage: Int = 0,
    val consecutiveFailures: Int = 0,
    val lastError: String = "",
    val isHealthy: Boolean = true,
    val totalSyncedRecords: Int = 0
)

fun inferVerifiedAudioLanguage(
    explicitLanguage: String,
    narrated: Boolean = false,
    narrationLanguage: String = ""
): String {
    if (narrated && narrationLanguage.contains("swahili", ignoreCase = true)) {
        return "Swahili Narrated"
    }
    if (narrated && narrationLanguage.isNotBlank()) {
        return "${narrationLanguage.trim()} Narrated"
    }
    val raw = explicitLanguage.trim()
    if (raw.isBlank()) return "Unknown Language"
    val lower = raw.lowercase()
    return when {
        lower == "en" || lower == "eng" || lower.contains("english") ||
            raw.contains("英语") || raw.contains("英文") -> "English"
        lower == "zh" || lower == "zh-cn" || lower == "zh-tw" || lower.contains("chinese") ||
            lower.contains("mandarin") || lower.contains("cantonese") ||
            raw.contains("国语") || raw.contains("普通话") || raw.contains("中文") || raw.contains("粤语") || raw.contains("华语") -> "Chinese"
        lower == "ja" || lower == "jp" || lower.contains("japanese") || raw.contains("日语") || raw.contains("日韩") -> "Japanese"
        lower == "ko" || lower == "kr" || lower.contains("korean") || raw.contains("韩语") -> "Korean"
        lower == "hi" || lower.contains("hindi") || raw.contains("印地") -> "Hindi"
        lower == "sw" || lower.contains("swahili") || lower.contains("kiswahili") -> "Swahili"
        lower == "fr" || lower.contains("french") || raw.contains("法语") -> "French"
        lower == "es" || lower.contains("spanish") || raw.contains("西班牙") -> "Spanish"
        lower == "th" || lower.contains("thai") || raw.contains("泰语") -> "Thai"
        lower == "ar" || lower.contains("arabic") || raw.contains("阿拉伯") -> "Arabic"
        lower == "multi" || lower.contains("multi-audio") || lower.contains("dual") -> "Multi-Audio"
        lower.contains("unknown") || lower == "und" -> "Unknown Language"
        else -> raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}

/**
 * Deterministic playback server ranking used across ALL movies, series, anime, and episodes:
 * 1. Available direct-playable native streams (HLS/MP4/DASH) over slow embeds.
 * 2. English (and Swahili / non-Chinese original) servers ALWAYS prioritized ahead of
 *    Chinese/Mandarin dubbed servers (which often stall on international networks).
 * 3. Fast reliable CDNs (BunnyCDN / direct .m3u8 / .mp4) preferred within the same language tier.
 */
fun scorePlaybackSourcePriority(source: PlaybackSourceOption): Int {
    if (!source.isAuthorized || source.streamUrl.isBlank()) return -10_000
    var score = 0
    if (!source.availabilityStatus.equals("unavailable", ignoreCase = true)) {
        score += 2_000
    }
    if (source.isDirectPlayable && !source.format.equals("embed", ignoreCase = true)) {
        score += 600
    }
    val combinedLang = "${source.audioLanguage} ${source.versionLabel} ${source.label}".lowercase()
    val isEnglish = combinedLang.contains("english") || combinedLang.contains("英语") || combinedLang.contains("英文")
    val isSwahili = combinedLang.contains("swahili") || combinedLang.contains("kiswahili")
    val isChinese = combinedLang.contains("chinese") || combinedLang.contains("mandarin") ||
        combinedLang.contains("cantonese") || combinedLang.contains("国语") ||
        combinedLang.contains("普通话") || combinedLang.contains("粤语") || combinedLang.contains("中文")
    val isUnknown = source.audioLanguage.isBlank() ||
        source.audioLanguage.equals("Unknown Language", ignoreCase = true) ||
        combinedLang.contains("multi-audio")

    score += when {
        isEnglish && !isChinese -> 420
        isSwahili -> 360
        !isChinese && !isUnknown -> 240
        isUnknown -> 160
        else -> 20 // Chinese/Mandarin kept in switcher but never default when English/other exists
    }

    val urlLower = source.streamUrl.substringBefore("?").lowercase()
    if (urlLower.contains("b-cdn.net")) score += 80
    if (source.format.equals("hls", ignoreCase = true) || urlLower.endsWith(".m3u8")) score += 40
    else if (source.format.equals("mp4", ignoreCase = true) || urlLower.endsWith(".mp4")) score += 35
    if (source.sourceName.equals("hnm3u8", ignoreCase = true)) score += 20
    return score
}

fun rankPlaybackSourcesPreferEnglish(
    sources: List<PlaybackSourceOption>
): List<PlaybackSourceOption> {
    if (sources.size <= 1) return sources
    return sources.sortedByDescending { scorePlaybackSourcePriority(it) }
}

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
