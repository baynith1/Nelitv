package com.example.globallink

import android.content.Context
import android.media.AudioManager
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.data.NeliFuzzySearchMatcher
import com.example.data.NeliSubscriptionManager
import com.example.data.NeliWatchProgressManager
import com.example.data.NeliYouTubeApiClient
import com.example.data.OfflineDownloadManager
import com.example.data.TmdbEnrichmentResult
import com.example.data.TmdbRepository
import com.example.data.TmdbSearchBridgeResult
import com.example.data.YouTubeVideoMetadata
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.LivePlayerController
import com.example.ui.components.BottomNavTab
import org.json.JSONArray
import org.json.JSONObject

/**
 * Modular Progressive Migration Services for NeliPlay <-> GLOBAL LINK AI DRIVER.
 *
 * Each service checks GLOBAL LINK dynamic capability discovery (`GET /api/v1/discovery`) first.
 * ONLY when GLOBAL LINK explicitly advertises an authorized, active integration action does it
 * route through `POST /api/v1/tools/execute`. Otherwise it cleanly uses NeliPlay's existing
 * verified provider as an authorized migration fallback — NEVER inventing endpoints, NEVER
 * faking results, and NEVER breaking existing Firebase, TMDB, Cloudflare Catalog, or YouTube flows.
 */

// ── 1. MovieService ───────────────────────────────────────────────────────────────────

class MovieService(
    private val globalLinkClient: GlobalLinkApiClient = GlobalLinkApiClient.defaultInstance
) {
    @Volatile
    var lastRouteStatus: ProviderRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        private set

    suspend fun searchMovies(
        query: String,
        page: Int = 1
    ): TmdbSearchBridgeResult {
        val clean = query.trim()
        if (clean.length < 2) return TmdbSearchBridgeResult()

        // Try GLOBAL LINK only if authenticated AND dynamic discovery advertises a TMDB movie search action
        if (globalLinkClient.hasValidClientToken()) {
            val cap = globalLinkClient.discoverCapabilities()
            val tmdbTool = (cap as? GlobalLinkResult.Success)?.data?.findIntegrationAction(
                integrationCandidates = listOf("tmdb", "themoviedb"),
                actionCandidates = listOf("search_movie", "search_movies", "search_multi", "movie_search")
            )
            if (tmdbTool != null) {
                val exec = globalLinkClient.executeTool(
                    kind = tmdbTool.kind,
                    integrationId = tmdbTool.integrationId,
                    actionId = tmdbTool.actionId,
                    toolName = tmdbTool.toolName,
                    params = JSONObject().apply {
                        put("query", clean)
                        put("page", page.coerceIn(1, 20))
                        put("media_type", "movie")
                    },
                    approved = true
                )
                if (exec is GlobalLinkResult.Success) {
                    val mapped = mapGlobalLinkTmdbSearchPayload(exec.data, defaultType = "movie", page = page)
                    if (mapped != null) {
                        lastRouteStatus = ProviderRouteStatus.GLOBAL_LINK_PRIMARY
                        return mapped
                    }
                }
            }
        }

        // Authorized migration fallback: existing direct TmdbRepository (preserves pagination, posters, caching)
        lastRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        return TmdbRepository.searchTmdbFastEn(clean, page = page)
    }

    suspend fun getMovieDetails(media: MediaContent): TmdbEnrichmentResult? {
        if (globalLinkClient.hasValidClientToken() && media.tmdbId > 0L) {
            val cap = globalLinkClient.discoverCapabilities()
            val detailTool = (cap as? GlobalLinkResult.Success)?.data?.findIntegrationAction(
                integrationCandidates = listOf("tmdb", "themoviedb"),
                actionCandidates = listOf("movie_details", "get_movie", "details")
            )
            if (detailTool != null) {
                val exec = globalLinkClient.executeTool(
                    kind = detailTool.kind,
                    integrationId = detailTool.integrationId,
                    actionId = detailTool.actionId,
                    toolName = detailTool.toolName,
                    params = JSONObject().apply { put("movie_id", media.tmdbId); put("id", media.tmdbId) },
                    approved = true
                )
                if (exec is GlobalLinkResult.Success) {
                    val parsed = mapGlobalLinkTmdbDetailPayload(exec.data, fallbackId = media.tmdbId.toInt())
                    if (parsed != null) {
                        lastRouteStatus = ProviderRouteStatus.GLOBAL_LINK_PRIMARY
                        return parsed
                    }
                }
            }
        }
        lastRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        return TmdbRepository.enrichMediaWithTmdb(media)
    }
}

// ── 2. SeriesService ──────────────────────────────────────────────────────────────────

class SeriesService(
    private val globalLinkClient: GlobalLinkApiClient = GlobalLinkApiClient.defaultInstance
) {
    @Volatile
    var lastRouteStatus: ProviderRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        private set

    suspend fun searchSeries(
        query: String,
        page: Int = 1
    ): TmdbSearchBridgeResult {
        val clean = query.trim()
        if (clean.length < 2) return TmdbSearchBridgeResult()

        if (globalLinkClient.hasValidClientToken()) {
            val cap = globalLinkClient.discoverCapabilities()
            val tmdbTool = (cap as? GlobalLinkResult.Success)?.data?.findIntegrationAction(
                integrationCandidates = listOf("tmdb", "themoviedb"),
                actionCandidates = listOf("search_tv", "search_series", "tv_search", "search_multi")
            )
            if (tmdbTool != null) {
                val exec = globalLinkClient.executeTool(
                    kind = tmdbTool.kind,
                    integrationId = tmdbTool.integrationId,
                    actionId = tmdbTool.actionId,
                    toolName = tmdbTool.toolName,
                    params = JSONObject().apply {
                        put("query", clean)
                        put("page", page.coerceIn(1, 20))
                        put("media_type", "tv")
                    },
                    approved = true
                )
                if (exec is GlobalLinkResult.Success) {
                    val mapped = mapGlobalLinkTmdbSearchPayload(exec.data, defaultType = "series", page = page)
                    if (mapped != null) {
                        lastRouteStatus = ProviderRouteStatus.GLOBAL_LINK_PRIMARY
                        return mapped
                    }
                }
            }
        }

        lastRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        return TmdbRepository.searchTmdbFastEn(clean, page = page)
    }

    suspend fun getSeriesDetails(media: MediaContent): TmdbEnrichmentResult? {
        lastRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        return TmdbRepository.enrichMediaWithTmdb(media)
    }

    fun searchEpisodesInCatalog(query: String, catalog: List<MediaContent> = MediaContentRepository.mediaCatalog.value): List<Pair<MediaContent, String>> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        val seriesById = catalog.filter { it.isSeries }.associateBy { it.id }
        val matches = mutableListOf<Pair<MediaContent, String>>()
        MediaContentRepository.episodesCatalog.value.forEach { ep ->
            val parent = seriesById[ep.seriesId] ?: return@forEach
            val seriesMatch = parent.title.lowercase().contains(q)
            if (seriesMatch || ep.title.lowercase().contains(q) || "episode ${ep.episodeNumber}".contains(q)) {
                matches.add(parent to "S${ep.seasonNumber}E${ep.episodeNumber}: ${ep.title}")
            }
        }
        return matches.take(12)
    }
}

// ── 3. CatalogService (Cloudflare catalog.json preserved) ─────────────────────────────

class CatalogService(
    private val globalLinkClient: GlobalLinkApiClient = GlobalLinkApiClient.defaultInstance
) {
    @Volatile
    var lastRouteStatus: ProviderRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        private set

    fun getCurrentCatalog(): List<MediaContent> = MediaContentRepository.mediaCatalog.value

    suspend fun searchCatalog(query: String, limit: Int = 15): List<MediaContent> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()

        // Only route through GLOBAL LINK if an explicit catalog integration action is advertised
        if (globalLinkClient.hasValidClientToken()) {
            val cap = globalLinkClient.discoverCapabilities()
            val catTool = (cap as? GlobalLinkResult.Success)?.data?.findIntegrationAction(
                integrationCandidates = listOf("catalog", "cloudflare_catalog", "neliplay_catalog"),
                actionCandidates = listOf("search", "query", "get_catalog")
            )
            if (catTool != null) {
                val exec = globalLinkClient.executeTool(
                    kind = catTool.kind,
                    integrationId = catTool.integrationId,
                    actionId = catTool.actionId,
                    toolName = catTool.toolName,
                    params = JSONObject().apply { put("query", clean); put("limit", limit) },
                    approved = true
                )
                if (exec is GlobalLinkResult.Success) {
                    val ids = extractCatalogIdsFromPayload(exec.data)
                    if (ids.isNotEmpty()) {
                        val byId = MediaContentRepository.mediaCatalog.value.associateBy { it.id }
                        val matched = ids.mapNotNull { byId[it] }
                        if (matched.isNotEmpty()) {
                            lastRouteStatus = ProviderRouteStatus.GLOBAL_LINK_PRIMARY
                            return matched.distinctBy { it.id }.take(limit)
                        }
                    }
                }
            }
        }

        // Authorized fallback: Cloudflare catalog.json synced into MediaContentRepository (zero duplicates, real playback URLs)
        lastRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        val pq = NeliFuzzySearchMatcher.prepareQuery(clean) ?: return emptyList()
        return MediaContentRepository.mediaCatalog.value
            .mapNotNull { item ->
                val score = NeliFuzzySearchMatcher.scoreMediaPrepared(item, pq)
                if (score > 0) item to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.id }
            .take(limit)
    }

    private fun extractCatalogIdsFromPayload(root: JSONObject): List<String> {
        val arr = root.optJSONArray("items")
            ?: root.optJSONObject("result")?.optJSONArray("items")
            ?: root.optJSONArray("results")
            ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optString("id", "").orEmpty().trim()
                if (id.isNotBlank()) add(id)
            }
        }
    }
}

// ── 4. YouTubeService ─────────────────────────────────────────────────────────────────

class YouTubeService(
    private val globalLinkClient: GlobalLinkApiClient = GlobalLinkApiClient.defaultInstance
) {
    @Volatile
    var lastRouteStatus: ProviderRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        private set

    suspend fun getVideoDetails(videoIdOrUrl: String): YouTubeVideoMetadata? {
        if (globalLinkClient.hasValidClientToken()) {
            val cap = globalLinkClient.discoverCapabilities()
            val ytTool = (cap as? GlobalLinkResult.Success)?.data?.findIntegrationAction(
                integrationCandidates = listOf("youtube"),
                actionCandidates = listOf("video_details", "get_video", "videos")
            )
            if (ytTool != null) {
                val exec = globalLinkClient.executeTool(
                    kind = ytTool.kind,
                    integrationId = ytTool.integrationId,
                    actionId = ytTool.actionId,
                    toolName = ytTool.toolName,
                    params = JSONObject().apply { put("id", videoIdOrUrl); put("video_id", videoIdOrUrl) },
                    approved = true
                )
                if (exec is GlobalLinkResult.Success) {
                    val payload = exec.data.optJSONObject("result") ?: exec.data
                    val parsed = NeliYouTubeApiClient.parseProxyVideoResponse(videoIdOrUrl, payload)
                    if (parsed != null) {
                        lastRouteStatus = ProviderRouteStatus.GLOBAL_LINK_PRIMARY
                        return parsed
                    }
                }
            }
        }
        lastRouteStatus = ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK
        return NeliYouTubeApiClient.fetchVideoDetails(videoIdOrUrl)
    }
}

// ── 5. FirebaseService (Preservation & Ownership Map) ─────────────────────────────────

object FirebaseService {
    /**
     * Explicit Service Ownership Map documenting every existing NeliPlay integration,
     * what Firebase retains untouched, and what GLOBAL LINK owns or progressively migrates.
     */
    val SERVICE_OWNERSHIP_MAP: List<GlobalLinkServiceOwnershipEntry> = listOf(
        GlobalLinkServiceOwnershipEntry(
            domain = "User Authentication & Profiles",
            currentOwner = "Firebase Authentication + Firestore + Room (`AuthenticationRepository`, `UserManager`)",
            globalLinkRole = "None (Preserved on Firebase)",
            migrationStatus = "RETAINED_UNCHANGED",
            notes = "Email/Password, Google Sign-In, user profiles, and active session persistence stay on Firebase + Room."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "Subscriptions & HarakaPay Payments",
            currentOwner = "HarakaPay API + Firebase RTDB/Firestore + Room (`NeliSubscriptionManager`, `PaymentService`)",
            globalLinkRole = "None (Preserved on Firebase & HarakaPay)",
            migrationStatus = "RETAINED_UNCHANGED",
            notes = "VIP status, payment verification, and device subscription records are untouched; zero duplicated transactions."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "Offline Downloads & Watch History",
            currentOwner = "Local Storage + Room + Firebase Sync (`OfflineDownloadManager`, `NeliWatchProgressManager`)",
            globalLinkRole = "Read-only status reporting via authorized NeliPlay tools",
            migrationStatus = "RETAINED_UNCHANGED",
            notes = "Local MP4/HLS files, Room records, and resume timestamps stay intact."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "Neli AI Brain & Shared Memory",
            currentOwner = "GLOBAL LINK AI DRIVER (`/api/v1/ai/command`, `/api/v1/conversations`, `/api/v1/memory`)",
            globalLinkRole = "Primary & Exclusive AI Brain (Old local AI removed)",
            migrationStatus = "MIGRATED_TO_GLOBAL_LINK",
            notes = "All 3 personality modes, provider failover, shared conversations, and persistent memory run on GLOBAL LINK."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "Device Pairing & Android TV Remote Control",
            currentOwner = "GLOBAL LINK GLP v1.0 (`/api/v1/devices/*`, `/api/v1/commands/*`, `wss:///ws`)",
            globalLinkRole = "Primary Device & FRIDAY Command Gateway",
            migrationStatus = "MIGRATED_TO_GLOBAL_LINK",
            notes = "Device registration, QR pairing, heartbeat, WebSocket command receiver, and real TV acknowledgements."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "Movie & Series Metadata (TMDB)",
            currentOwner = "Direct TMDB v3 (`TmdbRepository`) with `MovieService` / `SeriesService` gateway adapter",
            globalLinkRole = "Progressive primary via `POST /api/v1/tools/execute` once TMDB integration is enabled in GLOBAL LINK",
            migrationStatus = "PROGRESSIVE_DUAL_READY",
            notes = "Auto-routes through GLOBAL LINK when advertised in `/api/v1/discovery`; falls back to verified `TmdbRepository`."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "Cloudflare Catalog (`catalog.json`)",
            currentOwner = "Cloudflare Worker CDN (`MediaContentRepository`, `CatalogService`)",
            globalLinkRole = "Progressive gateway via `CatalogService` when catalog integration is enabled on GLOBAL LINK",
            migrationStatus = "PROGRESSIVE_DUAL_READY",
            notes = "Preserves exact movie/series IDs, deduplication, and real playback URLs."
        ),
        GlobalLinkServiceOwnershipEntry(
            domain = "YouTube Video Resolution & Embeds",
            currentOwner = "`NeliYouTubeApiClient` wrapped by `YouTubeService`",
            globalLinkRole = "Progressive gateway via `YouTubeService` when YouTube integration is enabled on GLOBAL LINK",
            migrationStatus = "PROGRESSIVE_DUAL_READY",
            notes = "Existing YouTube playback and trailer previews remain 100% functional."
        )
    )
}

// ── 6. PlaybackService (Real NeliPlay Execution Bridge for Neli AI & Android TV Remote) ──

data class NeliPlayActionResult(
    val ok: Boolean,
    val summary: String,
    val data: JSONObject = JSONObject(),
    val error: String? = null
)

interface NeliPlayAppActionHost {
    fun getActivePlayerController(): LivePlayerController?
    fun getActiveChannel(): LiveChannel?
    fun getLiveChannels(): List<LiveChannel>
    fun getMediaCatalog(): List<MediaContent>
    fun playChannel(channel: LiveChannel)
    fun openMediaDetails(mediaId: String)
    fun playMedia(media: MediaContent, episodeIndex: Int? = null): Boolean
    fun closePlayer()
    fun navigateToTab(tab: BottomNavTab)
}

class PlaybackService(
    private val context: Context,
    private val catalogService: CatalogService = CatalogService()
) {
    @Volatile
    var actionHost: NeliPlayAppActionHost? = null

    /**
     * Executes an authorized NeliPlay command against REAL player, catalog, and navigation state.
     * NEVER pretends success when the host, media, channel, or player is unavailable.
     */
    suspend fun executeAuthorizedCommand(
        rawCommand: String,
        params: JSONObject = JSONObject()
    ): NeliPlayActionResult {
        val host = actionHost ?: return NeliPlayActionResult(
            ok = false,
            summary = "NeliPlay player host is not currently attached.",
            error = "app_host_unavailable"
        )
        val cmd = rawCommand.trim().lowercase()
        val controller = host.getActivePlayerController()
        val player = controller?.getPlayer()

        return when (cmd) {
            "play", "resume" -> {
                if (player == null) {
                    NeliPlayActionResult(false, "No active playback session to resume.", error = "no_active_player")
                } else {
                    controller.play()
                    NeliPlayActionResult(
                        ok = true,
                        summary = "Resumed playback.",
                        data = buildPlaybackStatusJson(host)
                    )
                }
            }

            "pause" -> {
                if (player == null) {
                    NeliPlayActionResult(false, "No active playback session to pause.", error = "no_active_player")
                } else {
                    controller.pause()
                    NeliPlayActionResult(
                        ok = true,
                        summary = "Paused playback.",
                        data = buildPlaybackStatusJson(host)
                    )
                }
            }

            "stop" -> {
                if (host.getActiveChannel() == null && player == null) {
                    NeliPlayActionResult(false, "Playback is already stopped.", error = "already_stopped")
                } else {
                    host.closePlayer()
                    NeliPlayActionResult(
                        ok = true,
                        summary = "Stopped playback.",
                        data = JSONObject().put("status", "stopped")
                    )
                }
            }

            "seek_forward", "forward" -> {
                if (player == null) {
                    NeliPlayActionResult(false, "No active video to seek forward.", error = "no_active_player")
                } else {
                    val secs = params.optInt("seconds", 15).coerceIn(5, 600)
                    val targetMs = (player.currentPosition + secs * 1000L).coerceAtLeast(0L)
                    player.seekTo(targetMs)
                    NeliPlayActionResult(
                        ok = true,
                        summary = "Seeked forward ${secs}s.",
                        data = buildPlaybackStatusJson(host)
                    )
                }
            }

            "seek_backward", "rewind", "backward" -> {
                if (player == null) {
                    NeliPlayActionResult(false, "No active video to seek backward.", error = "no_active_player")
                } else {
                    val secs = params.optInt("seconds", 15).coerceIn(5, 600)
                    val targetMs = (player.currentPosition - secs * 1000L).coerceAtLeast(0L)
                    player.seekTo(targetMs)
                    NeliPlayActionResult(
                        ok = true,
                        summary = "Seeked backward ${secs}s.",
                        data = buildPlaybackStatusJson(host)
                    )
                }
            }

            "volume_up", "volume_down", "volume_set", "mute", "unmute" -> {
                executeVolumeCommand(cmd, params)
            }

            "open_live_tv", "live_tv" -> {
                host.navigateToTab(BottomNavTab.LIVE_TV)
                NeliPlayActionResult(
                    ok = true,
                    summary = "Opened Live TV.",
                    data = JSONObject().put("screen", "live_tv").put("channels_count", host.getLiveChannels().size)
                )
            }

            "change_channel", "play_channel" -> {
                val query = params.optString("channel", params.optString("name", params.optString("query", ""))).trim()
                if (query.isBlank()) {
                    return NeliPlayActionResult(false, "Missing channel name.", error = "missing_channel_param")
                }
                val match = findBestChannel(query, host.getLiveChannels())
                    ?: return NeliPlayActionResult(false, "Channel '$query' was not found in NeliPlay Live TV.", error = "channel_not_found")
                host.playChannel(match)
                NeliPlayActionResult(
                    ok = true,
                    summary = "Switched to ${match.name}.",
                    data = JSONObject()
                        .put("channel_id", match.id)
                        .put("channel_name", match.name)
                        .put("status", "playing")
                )
            }

            "search_movie", "search_series", "search" -> {
                val query = params.optString("query", params.optString("title", "")).trim()
                if (query.isBlank()) {
                    return NeliPlayActionResult(false, "Missing search query.", error = "missing_query")
                }
                val matches = catalogService.searchCatalog(query, limit = 10)
                val itemsArr = JSONArray()
                matches.forEach { m ->
                    itemsArr.put(
                        JSONObject()
                            .put("id", m.id)
                            .put("title", m.title)
                            .put("type", if (m.isSeries) "series" else "movie")
                            .put("year", m.releaseYear)
                            .put("rating", m.rating)
                    )
                }
                NeliPlayActionResult(
                    ok = true,
                    summary = if (matches.isEmpty()) "No titles matched '$query'." else "Found ${matches.size} titles for '$query'.",
                    data = JSONObject().put("query", query).put("count", matches.size).put("items", itemsArr)
                )
            }

            "play_movie", "change_movie", "open_series", "play_episode" -> {
                val query = params.optString("title", params.optString("query", params.optString("media_id", ""))).trim()
                if (query.isBlank()) {
                    return NeliPlayActionResult(false, "Missing movie or series title.", error = "missing_title")
                }
                val catalog = host.getMediaCatalog()
                val match = catalog.firstOrNull { it.id.equals(query, ignoreCase = true) }
                    ?: catalogService.searchCatalog(query, limit = 5).firstOrNull { item ->
                        if (cmd == "open_series" || cmd == "play_episode") item.isSeries else true
                    }
                    ?: return NeliPlayActionResult(false, "Could not find '$query' in NeliPlay catalog.", error = "media_not_found")

                if (cmd == "open_series") {
                    host.openMediaDetails(match.id)
                    return NeliPlayActionResult(
                        ok = true,
                        summary = "Opened ${match.title}.",
                        data = JSONObject().put("media_id", match.id).put("title", match.title).put("status", "details_opened")
                    )
                }
                val epNum = params.optInt("episode", -1).takeIf { it > 0 }?.minus(1)
                val started = host.playMedia(match, epNum)
                if (!started) {
                    NeliPlayActionResult(false, "Unable to start playback for '${match.title}' (no playable stream).", error = "playback_failed")
                } else {
                    NeliPlayActionResult(
                        ok = true,
                        summary = "Playing ${match.title}.",
                        data = JSONObject()
                            .put("media_id", match.id)
                            .put("title", match.title)
                            .put("status", "playing")
                    )
                }
            }

            "navigate", "open_home", "open_movies", "open_discovery", "open_library", "open_search" -> {
                val target = params.optString("screen", cmd.removePrefix("open_")).lowercase()
                val tab = when {
                    target.contains("live") -> BottomNavTab.LIVE_TV
                    target.contains("discover") || target.contains("search") -> BottomNavTab.DISCOVERY
                    target.contains("library") || target.contains("download") -> BottomNavTab.LIBRARY
                    target.contains("me") || target.contains("account") -> BottomNavTab.ACCOUNT
                    else -> BottomNavTab.HOME
                }
                host.navigateToTab(tab)
                NeliPlayActionResult(
                    ok = true,
                    summary = "Opened ${tab.label}.",
                    data = JSONObject().put("tab", tab.name)
                )
            }

            "get_playback_status", "playback_status", "status" -> {
                NeliPlayActionResult(
                    ok = true,
                    summary = "Reported current playback status.",
                    data = buildPlaybackStatusJson(host)
                )
            }

            "get_downloads_status", "downloads_status" -> {
                val activeDownloads = OfflineDownloadManager.activeDownloadTitles.value.size
                val isSubActive = NeliSubscriptionManager.subscriptionState.value.isActiveNow
                NeliPlayActionResult(
                    ok = true,
                    summary = "Downloads status fetched ($activeDownloads active).",
                    data = JSONObject()
                        .put("active_downloads", activeDownloads)
                        .put("subscription_active", isSubActive)
                )
            }

            "get_watch_history", "watch_history" -> {
                val recent = NeliWatchProgressManager.continueWatching.value.take(8)
                val arr = JSONArray()
                recent.forEach { item ->
                    arr.put(
                        JSONObject()
                            .put("media_id", item.id)
                            .put("title", item.title)
                            .put("progress_percent", item.progressPercent)
                            .put("last_position_label", item.lastLineLabel)
                    )
                }
                NeliPlayActionResult(
                    ok = true,
                    summary = "Found ${recent.size} watch history entries.",
                    data = JSONObject().put("count", recent.size).put("items", arr)
                )
            }

            else -> NeliPlayActionResult(
                ok = false,
                summary = "Unsupported command: '$rawCommand'.",
                error = "unsupported_command"
            )
        }
    }

    fun buildPlaybackStatusJson(host: NeliPlayAppActionHost): JSONObject {
        val activeCh = host.getActiveChannel()
        val controller = host.getActivePlayerController()
        val player = controller?.getPlayer()
        val info = controller?.playbackInfo?.value
        return JSONObject().apply {
            put("has_active_playback", activeCh != null && player != null)
            put("title", activeCh?.name.orEmpty())
            put("media_id", activeCh?.id.orEmpty())
            put("is_live", activeCh?.isLiveBroadcast == true)
            put("is_playing", player?.isPlaying == true)
            put("position_seconds", ((player?.currentPosition ?: 0L) / 1000L).coerceAtLeast(0L))
            put("duration_seconds", ((player?.duration ?: 0L).coerceAtLeast(0L) / 1000L))
            put("quality", info?.activeVideoResolutionLabel.orEmpty())
        }
    }

    private fun executeVolumeCommand(cmd: String, params: JSONObject): NeliPlayActionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return NeliPlayActionResult(false, "Audio service unavailable.", error = "audio_unavailable")
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val newVol = when (cmd) {
            "volume_up" -> (curVol + maxOf(1, maxVol / 10)).coerceAtMost(maxVol)
            "volume_down" -> (curVol - maxOf(1, maxVol / 10)).coerceAtLeast(0)
            "mute" -> 0
            "unmute" -> if (curVol == 0) (maxVol / 2).coerceAtLeast(1) else curVol
            "volume_set" -> {
                val pct = params.optInt("percent", params.optInt("level", 50)).coerceIn(0, 100)
                ((pct * maxVol) / 100f).toInt().coerceIn(0, maxVol)
            }
            else -> curVol
        }
        return runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
            val pct = ((newVol * 100f) / maxVol).toInt().coerceIn(0, 100)
            NeliPlayActionResult(
                ok = true,
                summary = "Volume updated to $pct%.",
                data = JSONObject().put("volume_percent", pct)
            )
        }.getOrElse {
            NeliPlayActionResult(false, "Failed to update system volume.", error = it.message ?: "volume_error")
        }
    }

    private fun findBestChannel(query: String, channels: List<LiveChannel>): LiveChannel? {
        val q = query.trim().lowercase()
        channels.firstOrNull { it.id.equals(q, true) || it.name.equals(q, true) }?.let { return it }
        channels.firstOrNull { it.name.lowercase().contains(q) }?.let { return it }
        val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return null
        return channels.maxByOrNull { ch ->
            val hay = "${ch.name} ${ch.category}".lowercase()
            tokens.count { hay.contains(it) }
        }?.takeIf { ch ->
            val hay = "${ch.name} ${ch.category}".lowercase()
            tokens.any { hay.contains(it) }
        }
    }

    companion object {
        val SUPPORTED_CAPABILITIES: List<String> = listOf(
            "play", "pause", "resume", "stop",
            "seek_forward", "seek_backward",
            "volume_up", "volume_down", "volume_set", "mute", "unmute",
            "open_live_tv", "change_channel",
            "search_movie", "play_movie", "change_movie",
            "open_series", "play_episode",
            "navigate", "get_playback_status",
            "get_downloads_status", "get_watch_history"
        )
    }
}

// ── Shared TMDB Payload Mappers for GLOBAL LINK Tool Execution ────────────────────────

private fun mapGlobalLinkTmdbSearchPayload(
    root: JSONObject,
    defaultType: String,
    page: Int
): TmdbSearchBridgeResult? {
    val payload = root.optJSONObject("result") ?: root.optJSONObject("data") ?: root
    val arr = payload.optJSONArray("results") ?: return null
    val items = mutableListOf<MediaContent>()
    val ids = linkedSetOf<Long>()
    val idMap = linkedMapOf<Long, MediaContent>()

    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val tmdbId = o.optLong("id", 0L)
        val title = o.optString("title", o.optString("name", "")).trim()
        if (tmdbId <= 0L || title.isBlank()) continue
        val mediaType = o.optString("media_type", defaultType).lowercase()
        val isSeries = mediaType == "tv" || mediaType == "series"
        val posterPath = o.optString("poster_path", "").trim()
        val backdropPath = o.optString("backdrop_path", "").trim()
        val posterUrl = if (posterPath.startsWith("/")) "${TmdbRepository.TMDB_IMAGE_W500}$posterPath" else posterPath
        val backdropUrl = if (backdropPath.startsWith("/")) "${TmdbRepository.TMDB_IMAGE_W780}$backdropPath" else backdropPath
        val releaseDate = o.optString("release_date", o.optString("first_air_date", "")).trim()
        val year = releaseDate.take(4)
        val rating = o.optDouble("vote_average", 0.0).let { if (it > 0) String.format(java.util.Locale.US, "%.1f", it) else "" }

        val media = MediaContent(
            id = "gl_tmdb_${if (isSeries) "tv" else "movie"}_$tmdbId",
            title = title,
            type = if (isSeries) "series" else "movie",
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            streamUrl = "",
            genre = if (isSeries) "Series" else "Movie",
            duration = "",
            rating = rating,
            synopsis = o.optString("overview", "").trim(),
            releaseYear = year,
            tmdbId = tmdbId
        )
        items.add(media)
        ids.add(tmdbId)
        idMap[tmdbId] = media
    }
    return TmdbSearchBridgeResult(
        tmdbIds = ids,
        discoveryItems = items,
        tmdbIdToItem = idMap,
        page = payload.optInt("page", page),
        totalPages = payload.optInt("total_pages", 1),
        sourceUsed = "global_link_tmdb"
    )
}

private fun mapGlobalLinkTmdbDetailPayload(root: JSONObject, fallbackId: Int): TmdbEnrichmentResult? {
    val o = root.optJSONObject("result") ?: root.optJSONObject("data") ?: root
    val id = o.optInt("id", fallbackId)
    val title = o.optString("title", o.optString("name", "")).trim()
    if (id <= 0 || title.isBlank()) return null
    val pPath = o.optString("poster_path", "").trim()
    val bPath = o.optString("backdrop_path", "").trim()
    val genresArr = o.optJSONArray("genres")
    val genres = buildList {
        if (genresArr != null) {
            for (i in 0 until genresArr.length()) {
                val g = genresArr.optJSONObject(i)?.optString("name", "").orEmpty().trim()
                if (g.isNotBlank()) add(g)
            }
        }
    }
    val creditsObj = o.optJSONObject("credits")
    val cast = if (creditsObj != null) TmdbRepository.parseTmdbCreditsJson(creditsObj.toString()) else emptyList()
    val releaseDate = o.optString("release_date", o.optString("first_air_date", "")).trim()
    val rating = o.optDouble("vote_average", 0.0).let { if (it > 0) String.format(java.util.Locale.US, "%.1f", it) else "" }
    return TmdbEnrichmentResult(
        tmdbId = id,
        englishTitle = title,
        originalTitle = o.optString("original_title", o.optString("original_name", title)),
        posterUrl = if (pPath.startsWith("/")) "${TmdbRepository.TMDB_IMAGE_W500}$pPath" else pPath,
        backdropUrl = if (bPath.startsWith("/")) "${TmdbRepository.TMDB_IMAGE_W780}$bPath" else bPath,
        cast = cast,
        overview = o.optString("overview", "").trim(),
        rating = rating,
        voteCount = o.optLong("vote_count", 0L),
        releaseYear = releaseDate.take(4),
        releaseDate = releaseDate,
        primaryGenre = genres.firstOrNull().orEmpty(),
        genres = genres
    )
}
