package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.model.ContentClassification
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Typed deep link destinations supported bi-directionally across:
 * - Android App Links: `https://neliplay.ai.studio/...`
 * - Custom URI Scheme: `neliplay://...`
 */
sealed class NeliDeepLinkRoute {
    data class Watch(
        val token: String,
        val shareId: String? = null,
        val seasonNumber: Int? = null,
        val episodeNumber: Int? = null,
        val resumeSeconds: Long? = null,
        val fallbackTitle: String? = null
    ) : NeliDeepLinkRoute()

    data class Live(
        val token: String,
        val shareId: String? = null
    ) : NeliDeepLinkRoute()

    data class CatalogTab(
        val tabSlug: String // "movies", "series", "anime", "short-dramas"
    ) : NeliDeepLinkRoute()

    data class Search(
        val query: String
    ) : NeliDeepLinkRoute()

    data class Filter(
        val filterType: String, // "genre", "country", "year"
        val value: String
    ) : NeliDeepLinkRoute()

    data class Section(
        val sectionSlug: String // "home", "movies", "series", "short-tv", "live-tv", "midnight", "library", "downloads", "watch-history", "my-list", "account", "settings", "coming-soon"
    ) : NeliDeepLinkRoute()

    data class AiAction(
        val actionName: String,
        val query: String = "",
        val contentId: String = "",
        val section: String = ""
    ) : NeliDeepLinkRoute()

    data object Home : NeliDeepLinkRoute()
}

data class ResolvedDeepLinkItem(
    val media: MediaContent,
    val episodes: List<EpisodeItem> = emptyList(),
    val videoAspectRatio: String = "",
    val shareId: String = "",
    val fromWebApi: Boolean = false
)

/**
 * Production Bi-Directional Deep Link Router, Web Catalog API Client, and HTTPS Share Link Generator
 * for NeliPlay (`https://neliplay.ai.studio/` & `neliplay://`).
 *
 * Digital Asset Links verification metadata for `https://neliplay.ai.studio/.well-known/assetlinks.json`:
 * - `ANDROID_APP_PACKAGE`: `com.nelitv.app`
 * - `ANDROID_SHA256_FINGERPRINT`: `EE:19:DC:24:4F:42:EA:40:6F:AE:75:CE:B1:56:51:21:7F:B2:A6:38:6B:04:F1:E6:4D:F2:C3:B3:38:E3:9A:C3`
 */
object NeliDeepLinkManager {

    const val WEB_BASE_URL = "https://neliplay.ai.studio"
    const val CUSTOM_SCHEME = "neliplay"
    const val ANDROID_PACKAGE_NAME = "com.nelitv.app"
    const val RELEASE_SHA256_FINGERPRINT =
        "EE:19:DC:24:4F:42:EA:40:6F:AE:75:CE:B1:56:51:21:7F:B2:A6:38:6B:04:F1:E6:4D:F2:C3:B3:38:E3:9A:C3"

    private val SUPPORTED_WEB_HOSTS = setOf(
        "neliplay.ai.studio",
        "www.neliplay.ai.studio",
        "nelitv.web.app",
        "nelitv.firebaseapp.com"
    )

    @Volatile
    private var cachedWebLiveChannels: List<LiveChannel> = emptyList()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Checks whether a raw URI string is a NeliPlay deep link (HTTPS App Link or `neliplay://` scheme).
     * Never matches local `content://` or `file://` video intents.
     */
    fun isNeliPlayDeepLinkUri(rawUri: String?): Boolean {
        if (rawUri.isNullOrBlank()) return false
        val uri = runCatching { URI(rawUri.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme == CUSTOM_SCHEME) return true
        if (scheme == "https" || scheme == "http") {
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            return host in SUPPORTED_WEB_HOSTS ||
                (host.endsWith(".run.app") && (host.contains("neliplay") || host.startsWith("ais-")))
        }
        return false
    }

    /**
     * Pure JVM-safe parser for all NeliPlay App Links and `neliplay://` URIs.
     * Supports `/watch/{token}`, `/live/{token}`, `/movie/{token}`, `/series/{token}`,
     * `/anime/{token}`, `/short-drama/{token}`, and query params
     * (`watch`, `id`, `s`, `v`, `movie`, `contentId`, `sourceId`, `watchId`, `tmdbId`).
     */
    fun parseUri(rawUri: String?): NeliDeepLinkRoute? {
        if (!isNeliPlayDeepLinkUri(rawUri)) return null
        val uri = runCatching { URI(rawUri!!.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        val query = parseQueryParams(uri.rawQuery)

        val rawSegments = uri.rawPath
            .orEmpty()
            .split('/')
            .filter { it.isNotBlank() }
            .map { decodeUrlComponent(it) }

        // Normalize `neliplay://<route>/<token>` into path segments `[<route>, <token>]`
        val segments = if (scheme == CUSTOM_SCHEME) {
            if (host.isNotBlank() && host != "open" && host != "neliplay.ai.studio" && host != "www.neliplay.ai.studio") {
                listOf(host) + rawSegments
            } else {
                rawSegments
            }
        } else {
            rawSegments
        }

        val shareId = optQuery(query, "s", "shareId")
        val fallbackTitle = optQuery(query, "title", "t_name", "name")
        val watchQueryToken = optQuery(
            query,
            "watch",
            "id",
            "v",
            "movie",
            "contentId",
            "sourceId",
            "watchId",
            "tmdbId"
        )
        val seasonNum = optQuery(query, "season")?.toIntOrNull()?.takeIf { it > 0 }
        val epNum = optQuery(query, "ep", "episode")?.toIntOrNull()?.takeIf { it > 0 }
        val resumeSeconds = optQuery(query, "t", "time", "start")
            ?.let { parseResumeSeconds(it) }

        val first = segments.firstOrNull()?.lowercase(Locale.US).orEmpty()
        val second = segments.getOrNull(1)?.trim().orEmpty()

        return when (first) {
            "watch", "movie", "movies-watch", "play", "title", "share" -> {
                val token = second.ifBlank { watchQueryToken.orEmpty() }.ifBlank { shareId.orEmpty() }
                if (token.isNotBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = token,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds,
                        fallbackTitle = fallbackTitle
                    )
                } else {
                    NeliDeepLinkRoute.Home
                }
            }

            "live", "tv", "channel" -> {
                val token = second.ifBlank {
                    optQuery(
                        query,
                        "channel",
                        "live",
                        "watch",
                        "id",
                        "v",
                        "movie",
                        "contentId",
                        "sourceId",
                        "watchId"
                    ).orEmpty()
                }.ifBlank { shareId.orEmpty() }
                if (token.isNotBlank()) {
                    NeliDeepLinkRoute.Live(token = token, shareId = shareId)
                } else {
                    NeliDeepLinkRoute.CatalogTab("live")
                }
            }

            "home" -> NeliDeepLinkRoute.Home

            "live-tv", "livetv" -> {
                val token = second.ifBlank {
                    optQuery(query, "channel", "live", "id").orEmpty()
                }
                if (token.isNotBlank()) {
                    NeliDeepLinkRoute.Live(token = token, shareId = shareId)
                } else {
                    NeliDeepLinkRoute.Section("live-tv")
                }
            }

            "short-tv", "shorttv" -> {
                val itemToken = second.ifBlank { watchQueryToken.orEmpty() }
                if (itemToken.isNotBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = itemToken,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds,
                        fallbackTitle = fallbackTitle
                    )
                } else {
                    NeliDeepLinkRoute.Section("short-tv")
                }
            }

            "midnight", "library", "downloads", "watch-history", "history",
            "my-list", "mylist", "watchlist", "account", "me", "profile",
            "settings", "coming-soon", "comingsoon" -> {
                val canonical = when (first) {
                    "history" -> "watch-history"
                    "mylist", "watchlist" -> "my-list"
                    "me", "profile" -> "account"
                    "comingsoon" -> "coming-soon"
                    else -> first
                }
                NeliDeepLinkRoute.Section(canonical)
            }

            "action", "ai", "command", "assistant", "gemini", "bixby", "siri", "alexa",
            "chatgpt", "claude", "copilot", "perplexity" -> {
                val actionName = second.ifBlank {
                    optQuery(query, "action", "cmd", "command").orEmpty()
                }
                val q = optQuery(query, "q", "query", "title", "name", "language", "utterance", "email").orEmpty()
                val cid = optQuery(query, "id", "contentId", "movie", "watch").orEmpty()
                val sec = optQuery(query, "section", "tab", "feature").orEmpty()
                if (actionName.isNotBlank()) {
                    NeliDeepLinkRoute.AiAction(
                        actionName = actionName,
                        query = q,
                        contentId = cid,
                        section = sec
                    )
                } else if (q.isNotBlank()) {
                    NeliDeepLinkRoute.AiAction(
                        actionName = "NATURAL_COMMAND",
                        query = q,
                        contentId = cid,
                        section = sec
                    )
                } else {
                    NeliDeepLinkRoute.Home
                }
            }

            "signin", "sign-in", "login", "log-in", "auth" -> {
                val provider = (optQuery(query, "provider", "method") ?: second).lowercase(Locale.US)
                val emailHint = optQuery(query, "email", "hint", "account").orEmpty()
                val actionName = when {
                    provider.contains("google") -> "SIGN_IN_GOOGLE"
                    provider.contains("signup") || provider.contains("register") -> "SIGN_UP"
                    else -> "SIGN_IN"
                }
                NeliDeepLinkRoute.AiAction(
                    actionName = actionName,
                    query = emailHint,
                    section = "sign-in"
                )
            }

            "google-signin" -> {
                NeliDeepLinkRoute.AiAction(
                    actionName = "SIGN_IN_GOOGLE",
                    section = "sign-in"
                )
            }

            "signup", "sign-up", "register" -> {
                val emailHint = optQuery(query, "email", "hint").orEmpty()
                NeliDeepLinkRoute.AiAction(
                    actionName = "SIGN_UP",
                    query = emailHint,
                    section = "sign-in"
                )
            }

            "signout", "sign-out", "logout" -> {
                NeliDeepLinkRoute.AiAction(actionName = "SIGN_OUT")
            }

            "premium", "subscribe", "subscription", "vip" -> {
                NeliDeepLinkRoute.AiAction(
                    actionName = "OPEN_PREMIUM",
                    section = "premium"
                )
            }

            "pause" -> NeliDeepLinkRoute.AiAction(actionName = "PAUSE_PLAYBACK")
            "resume" -> NeliDeepLinkRoute.AiAction(actionName = "RESUME_PLAYBACK")
            "stop" -> NeliDeepLinkRoute.AiAction(actionName = "STOP_PLAYBACK")
            "next" -> NeliDeepLinkRoute.AiAction(actionName = "NEXT_EPISODE")
            "previous" -> NeliDeepLinkRoute.AiAction(actionName = "PREVIOUS_EPISODE")
            "seek" -> {
                val dir = (optQuery(query, "dir", "direction") ?: second).lowercase(Locale.US)
                val amount = optQuery(query, "seconds", "sec", "s", "q").orEmpty()
                val act = if (dir.contains("back") || dir.contains("rew") || dir == "-") "SEEK_BACKWARD" else "SEEK_FORWARD"
                NeliDeepLinkRoute.AiAction(actionName = act, query = amount)
            }
            "back" -> NeliDeepLinkRoute.AiAction(actionName = "GO_BACK")

            "delete-download", "remove-download", "delete-downloads" -> {
                val q = optQuery(query, "q", "query", "title", "name") ?: second
                val cid = optQuery(query, "id", "contentId").orEmpty()
                NeliDeepLinkRoute.AiAction(
                    actionName = "DELETE_DOWNLOAD",
                    query = q.trim(),
                    contentId = cid
                )
            }

            "delete-all-downloads", "clear-downloads" -> {
                NeliDeepLinkRoute.AiAction(actionName = "DELETE_ALL_DOWNLOADS")
            }

            "download" -> {
                val q = optQuery(query, "q", "query", "title", "name") ?: second
                val cid = optQuery(query, "id", "contentId").orEmpty()
                if (q.isBlank() && cid.isBlank()) {
                    NeliDeepLinkRoute.Section("downloads")
                } else {
                    NeliDeepLinkRoute.AiAction(
                        actionName = "DOWNLOAD_CONTENT",
                        query = q.trim(),
                        contentId = cid
                    )
                }
            }

            "play-downloaded", "play-offline" -> {
                val q = optQuery(query, "q", "query", "title", "name") ?: second
                val cid = optQuery(query, "id", "contentId").orEmpty()
                NeliDeepLinkRoute.AiAction(
                    actionName = "PLAY_DOWNLOADED",
                    query = q.trim(),
                    contentId = cid
                )
            }

            "remind", "reminder" -> {
                val q = optQuery(query, "q", "query", "title", "name") ?: second
                val cid = optQuery(query, "id", "contentId").orEmpty()
                NeliDeepLinkRoute.AiAction(
                    actionName = "SET_REMINDER",
                    query = q.trim(),
                    contentId = cid
                )
            }

            "clear-history", "clear-watch-history" -> {
                NeliDeepLinkRoute.AiAction(actionName = "CLEAR_WATCH_HISTORY")
            }

            "mute" -> NeliDeepLinkRoute.AiAction(actionName = "MUTE_AUDIO")
            "unmute" -> NeliDeepLinkRoute.AiAction(actionName = "UNMUTE_AUDIO")
            "volume" -> {
                val dir = (optQuery(query, "dir", "direction", "level") ?: second).lowercase(Locale.US)
                val act = when {
                    dir.contains("down") || dir == "lower" || dir == "-" -> "VOLUME_DOWN"
                    dir.contains("mute") -> "MUTE_AUDIO"
                    else -> "VOLUME_UP"
                }
                NeliDeepLinkRoute.AiAction(actionName = act)
            }

            "movies", "series", "anime", "short-drama", "short-dramas", "short_dramas", "shorts" -> {
                val itemToken = second.ifBlank { watchQueryToken.orEmpty() }
                if (itemToken.isNotBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = itemToken,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds,
                        fallbackTitle = fallbackTitle
                    )
                } else {
                    val canonical = when (first) {
                        "short-drama", "short_dramas", "shorts" -> "short-dramas"
                        else -> first
                    }
                    NeliDeepLinkRoute.CatalogTab(canonical)
                }
            }

            "search" -> {
                val q = optQuery(query, "q", "query") ?: second
                NeliDeepLinkRoute.Search(q.trim())
            }

            "genre", "country", "year" -> {
                val slug = second.ifBlank { optQuery(query, first).orEmpty() }
                if (slug.isNotBlank()) {
                    NeliDeepLinkRoute.Filter(filterType = first, value = slug)
                } else {
                    NeliDeepLinkRoute.Home
                }
            }

            "" -> {
                val liveQueryToken = optQuery(query, "live", "channel")
                val searchQueryToken = optQuery(query, "q", "query")
                when {
                    !watchQueryToken.isNullOrBlank() -> NeliDeepLinkRoute.Watch(
                        token = watchQueryToken,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds,
                        fallbackTitle = fallbackTitle
                    )
                    !liveQueryToken.isNullOrBlank() -> NeliDeepLinkRoute.Live(
                        token = liveQueryToken,
                        shareId = shareId
                    )
                    !searchQueryToken.isNullOrBlank() -> NeliDeepLinkRoute.Search(searchQueryToken.trim())
                    !shareId.isNullOrBlank() -> NeliDeepLinkRoute.Watch(
                        token = shareId,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds,
                        fallbackTitle = fallbackTitle
                    )
                    else -> NeliDeepLinkRoute.Home
                }
            }

            else -> {
                val effectiveToken = watchQueryToken?.takeIf { it.isNotBlank() } ?: shareId
                if (!effectiveToken.isNullOrBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = effectiveToken,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds,
                        fallbackTitle = fallbackTitle
                    )
                } else {
                    NeliDeepLinkRoute.Home
                }
            }
        }
    }

    /**
     * Resolves a `/watch/:token` (or `/movie/:token`, query param) deep link:
     * 1. Searches the paginated catalog cache first case-insensitively across
     *    `watchId`, `shareId`, `id`, `contentId`, `sourceId`, `tmdbId`, and title slug.
     * 2. If not found in the paginated cache (or cached entry lacks playable stream),
     *    fetches `GET https://neliplay.ai.studio/api/catalog/item/{token}` before opening details.
     * 3. Falls back cleanly to offline cached match or Hongniu catalog lookup.
     */
    suspend fun resolveWatchItem(
        token: String,
        preferredWebOrigin: String = WEB_BASE_URL,
        shareId: String? = null,
        fallbackTitle: String? = null
    ): ResolvedDeepLinkItem? = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanTitle = fallbackTitle?.trim()?.takeIf { it.isNotBlank() }
        if (cleanToken.isBlank() && cleanTitle == null) return@withContext null
        val cleanShare = shareId?.trim()?.takeIf { it.isNotBlank() }

        // 1. Check paginated local catalog cache first (case-insensitive across watchId, shareId, id, contentId, sourceId, tmdbId, and fallbackTitle)
        val localMatch = findLocalMediaByToken(cleanToken)
            ?: cleanShare?.let { findLocalMediaByToken(it) }
            ?: cleanTitle?.let { titleHint ->
                findLocalMediaByToken(titleHint)
                    ?: MediaContentRepository.mediaCatalog.value
                        .mapNotNull { candidate ->
                            val score = NeliFuzzySearchMatcher.scoreMedia(candidate, titleHint)
                            if (score >= 180) candidate to score else null
                        }
                        .maxByOrNull { it.second }
                        ?.first
            }
        if (localMatch != null) {
            val localEpisodes = MediaContentRepository.getEpisodesForSeries(localMatch.id)
            val hasPlayableSource = localMatch.streamUrl.isNotBlank() ||
                localMatch.youtubeVideoId.isNotBlank() ||
                localMatch.youtubeUrl.isNotBlank() ||
                localEpisodes.isNotEmpty()
            if (hasPlayableSource) {
                return@withContext ResolvedDeepLinkItem(
                    media = localMatch,
                    episodes = localEpisodes,
                    shareId = localMatch.shareId,
                    fromWebApi = false
                )
            }
        }

        // 2. If not found in the paginated cache (or needs hydration), fetch GET {WEB_BASE_URL}/api/catalog/item/{token}
        val apiResolved = if (cleanToken.isNotBlank()) {
            fetchCatalogItemFromWebApi(cleanToken, preferredWebOrigin)
                ?: if (cleanShare != null && !cleanShare.equals(cleanToken, ignoreCase = true)) {
                    fetchCatalogItemFromWebApi(cleanShare, preferredWebOrigin)
                } else {
                    null
                }
        } else {
            null
        }
        if (apiResolved != null) {
            val registered = MediaContentRepository.ensureMediaInCatalog(apiResolved.media)
            if (apiResolved.episodes.isNotEmpty()) {
                MediaContentRepository.ensureEpisodesInCatalog(apiResolved.episodes)
            }
            return@withContext apiResolved.copy(media = registered)
        }

        // 3. Return cached local match even if stream URL is empty so DetailScreen can still hydrate/display
        if (localMatch != null) {
            val episodes = MediaContentRepository.getEpisodesForSeries(localMatch.id)
            return@withContext ResolvedDeepLinkItem(
                media = localMatch,
                episodes = episodes,
                shareId = localMatch.shareId,
                fromWebApi = false
            )
        }

        // 4. Final fallback: search Hongniu + Web catalog using fallbackTitle or readable token slug
        val searchTerm = cleanTitle
            ?: cleanToken.replace("-", " ").replace("_", " ").trim()
        if (searchTerm.length >= 2 && !searchTerm.all { it.isDigit() }) {
            val remoteHit = runCatching {
                MediaContentRepository.searchHongniuRemote(searchTerm).items.firstOrNull()
            }.getOrNull()
            if (remoteHit != null) {
                val registered = MediaContentRepository.ensureMediaInCatalog(remoteHit)
                val hydrated = runCatching {
                    MediaContentRepository.hydrateHongniuDetailIfNeeded(registered)
                }.getOrNull()
                val finalMedia = hydrated?.first ?: registered
                val finalEpisodes = hydrated?.second ?: MediaContentRepository.getEpisodesForSeries(finalMedia.id)
                return@withContext ResolvedDeepLinkItem(
                    media = finalMedia,
                    episodes = finalEpisodes,
                    fromWebApi = false
                )
            }
        }

        null
    }

    /**
     * Calls `GET {WEB_BASE_URL}/api/catalog/item/{encodeURIComponent(token)}` and parses the returned JSON.
     */
    suspend fun fetchCatalogItemFromWebApi(
        token: String,
        webBaseUrl: String = WEB_BASE_URL
    ): ResolvedDeepLinkItem? = withContext(Dispatchers.IO) {
        val encoded = encodePathComponent(token)
        val base = webBaseUrl.trimEnd('/')
        val url = "$base/api/catalog/item/$encoded"
        val body = executeGetJson(url) ?: return@withContext null
        parseCatalogItemPayload(body, fallbackToken = token)
    }

    /**
     * Searches the NeliPlay web catalog API by keyword so titles available on the server
     * (e.g., "Spider-Man: Brand New Day") are always discoverable from Android Search and Recent chips.
     */
    suspend fun searchWebCatalog(
        query: String,
        webBaseUrl: String = WEB_BASE_URL
    ): List<ResolvedDeepLinkItem> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        val encoded = encodeQueryComponent(clean)
        val base = webBaseUrl.trimEnd('/')
        val endpoints = listOf(
            "$base/api/v1/android/catalog?q=$encoded&limit=25",
            "$base/api/catalog/search?q=$encoded&limit=25"
        )
        for (url in endpoints) {
            val body = executeGetJson(url) ?: continue
            val parsed = parseAndroidCatalogResolvedItems(body)
            if (parsed.isNotEmpty()) return@withContext parsed
        }
        emptyList()
    }

    /**
     * Paginated Android catalog sync contract:
     * `GET {WEB_BASE_URL}/api/v1/android/catalog`
     */
    suspend fun fetchAndroidCatalogPage(
        page: Int = 1,
        limit: Int = 40,
        webBaseUrl: String = WEB_BASE_URL
    ): List<MediaContent> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 100)
        val base = webBaseUrl.trimEnd('/')
        val paginatedUrl = "$base/api/v1/android/catalog?page=$safePage&limit=$safeLimit"
        val body = executeGetJson(paginatedUrl)
            ?: (if (safePage == 1) executeGetJson("$base/api/v1/android/catalog") else null)
            ?: return@withContext emptyList()
        val liveChannels = parseAndroidCatalogChannelsPayload(body)
        if (liveChannels.isNotEmpty()) {
            cacheWebLiveChannels(liveChannels)
        }
        parseAndroidCatalogPagePayload(body)
    }

    /**
     * Fetches paginated catalog pages from `GET https://neliplay.ai.studio/api/v1/android/catalog`
     * and merges items, episodes, and Live TV channels into the local repositories.
     */
    suspend fun syncWebAndroidCatalog(
        maxPages: Int = 10,
        limit: Int = 50,
        webBaseUrl: String = WEB_BASE_URL
    ): Int = withContext(Dispatchers.IO) {
        var totalImported = 0
        val base = webBaseUrl.trimEnd('/')
        val safeLimit = limit.coerceIn(1, 100)
        for (page in 1..maxPages.coerceIn(1, 15)) {
            val urlWithAdult = "$base/api/v1/android/catalog?page=$page&limit=$safeLimit&includeAdult=true"
            val urlStandard = "$base/api/v1/android/catalog?page=$page&limit=$safeLimit"
            val body = executeGetJson(urlWithAdult)
                ?: executeGetJson(urlStandard)
                ?: (if (page == 1) executeGetJson("$base/api/v1/android/catalog") else null)
                ?: break

            val resolvedItems = parseAndroidCatalogResolvedItems(body)
            val liveChannels = parseAndroidCatalogChannelsPayload(body)
            if (liveChannels.isNotEmpty()) {
                cacheWebLiveChannels(liveChannels)
            }
            if (resolvedItems.isEmpty() && liveChannels.isEmpty()) break

            resolvedItems.forEach { resolved ->
                MediaContentRepository.ensureMediaInCatalog(resolved.media)
                if (resolved.episodes.isNotEmpty()) {
                    MediaContentRepository.ensureEpisodesInCatalog(resolved.episodes)
                }
            }
            totalImported += resolvedItems.size

            val hasNextPage = runCatching {
                if (!body.trim().startsWith("{")) return@runCatching false
                val obj = JSONObject(body)
                val explicitMore = obj.optBoolean("hasMore", false) || obj.optBoolean("hasNext", false)
                val totalPages = obj.optInt("totalPages", 0)
                explicitMore || (totalPages > page)
            }.getOrDefault(false)
            if (!hasNextPage) break
        }
        totalImported
    }

    /**
     * Parses a single item JSON payload from `GET /api/catalog/item/{token}` or `/api/v1/android/catalog`
     * into [ResolvedDeepLinkItem].
     */
    fun parseCatalogItemPayload(
        jsonBody: String,
        fallbackToken: String = ""
    ): ResolvedDeepLinkItem? {
        val trimmed = jsonBody.trim()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return null
        return runCatching {
            val root = JSONObject(trimmed)
            val itemObj = root.optJSONObject("item")
                ?: root.optJSONObject("data")
                ?: root.optJSONObject("content")
                ?: root

            val rawId = optStringAny(itemObj, "id", "contentId", "content_id", "watchId", "watch_id")
                .ifBlank { fallbackToken }
            val watchId = optStringAny(itemObj, "watchId", "watch_id")
            val shareId = optStringAny(itemObj, "shareId", "share_id", "s")
            val contentId = optStringAny(itemObj, "contentId", "content_id")
            val sourceId = optStringAny(itemObj, "sourceId", "source_id")
            val watchUrl = normalizeHttpsShareUrl(optStringAny(itemObj, "watchUrl", "watch_url"))
            val shareUrl = normalizeHttpsShareUrl(optStringAny(itemObj, "shareUrl", "share_url"))

            val id = rawId.trim()
            val title = optStringAny(itemObj, "title", "name")
            if (id.isBlank() || title.isBlank()) return@runCatching null

            val streamUrl = optStringAny(itemObj, "streamUrl", "stream_url", "playbackUrl", "playback_url", "videoUrl", "video_url")
            val posterUrl = optStringAny(itemObj, "posterUrl", "poster_url", "poster", "thumbnailUrl", "thumbnail_url")
            val backdropUrl = optStringAny(itemObj, "backdropUrl", "backdrop_url", "backdrop")
                .ifBlank { posterUrl }
            val videoAspectRatio = optStringAny(itemObj, "videoAspectRatio", "video_aspect_ratio", "aspectRatio", "aspect_ratio")
            val rawType = optStringAny(itemObj, "type", "contentType", "content_type", "category")
                .lowercase(Locale.US)
            if (rawType == "live" || rawType == "channel" || rawType == "live_tv") {
                return@runCatching null
            }

            val rawClassification = optStringAny(itemObj, "classification", "tier", "section", "audience").lowercase(Locale.US)
            val rawGenres = parseStringList(itemObj.opt("genres") ?: itemObj.opt("genre") ?: itemObj.opt("tags"))
            val rawRating = optStringAny(itemObj, "rating", "voteAverage", "vote_average")
            val isAdultContentFlag = itemObj.optBoolean("adult", false) ||
                itemObj.optBoolean("isAdult", false) ||
                itemObj.optBoolean("is_adult", false) ||
                itemObj.optBoolean("isMature", false) ||
                itemObj.optBoolean("is_mature", false) ||
                rawClassification == "midnight" ||
                rawClassification == "adult" ||
                rawRating.equals("18+", ignoreCase = true) ||
                MediaContentRepository.isAdultKeywordOrQuery(rawType) ||
                MediaContentRepository.isAdultKeywordOrQuery(rawClassification) ||
                rawGenres.any { MediaContentRepository.isAdultKeywordOrQuery(it) || it.contains("mature", true) || it.contains("midnight", true) }

            val parsedEpisodes = parseEpisodesArray(itemObj.optJSONArray("episodes"), id, posterUrl)
            val isVertical = !isAdultContentFlag && (
                videoAspectRatio.contains("9:16") ||
                    videoAspectRatio.equals("vertical", true) ||
                    videoAspectRatio.equals("portrait", true) ||
                    rawType.contains("short")
                )
            val isSeries = parsedEpisodes.isNotEmpty() ||
                rawType == "series" ||
                rawType == "tv" ||
                rawType == "tv_show" ||
                (rawType.contains("drama") && !isAdultContentFlag) ||
                isVertical

            val contentTypeTag = when {
                isAdultContentFlag -> "mature_romance"
                isVertical -> "short_drama"
                rawType.contains("anime") -> "anime"
                rawType.contains("doc") -> "documentary"
                isSeries -> "series"
                else -> "movie"
            }

            val genres = rawGenres.ifEmpty {
                listOf(
                    when {
                        isAdultContentFlag -> "Mature Drama"
                        isVertical -> "Short Drama"
                        isSeries -> "Drama"
                        else -> "Action"
                    }
                )
            }
            val primaryGenre = genres.firstOrNull().orEmpty()
                .ifBlank {
                    optStringAny(itemObj, "genre")
                        .ifBlank { if (isAdultContentFlag) "Mature Drama" else if (isVertical) "Short Drama" else if (isSeries) "Drama" else "Action" }
                }
            val countries = parseStringList(
                itemObj.opt("productionCountries") ?: itemObj.opt("countries") ?: itemObj.opt("country")
            )

            val subtitleUrl = optStringAny(itemObj, "subtitleUrl", "subtitle_url").ifBlank {
                val subsArr = itemObj.optJSONArray("subtitles")
                if (subsArr != null && subsArr.length() > 0) {
                    val firstSub = subsArr.opt(0)
                    when (firstSub) {
                        is JSONObject -> optStringAny(firstSub, "url", "src")
                        is String -> firstSub
                        else -> ""
                    }
                } else ""
            }

            val tmdbId = itemObj.optLong("tmdbId", 0L).takeIf { it > 0L }
                ?: itemObj.optLong("tmdb_id", 0L).takeIf { it > 0L }
                ?: optStringAny(itemObj, "tmdbId", "tmdb_id").toLongOrNull()
                ?: 0L
            val releaseYear = optStringAny(itemObj, "releaseYear", "release_year", "year")
                .ifBlank { "2026" }
            val duration = optStringAny(itemObj, "duration")
                .ifBlank {
                    val mins = itemObj.optInt("runtimeMinutes", itemObj.optInt("runtime_minutes", 0))
                    if (mins > 0) "${mins}m" else "HD"
                }
            val rating = if (isAdultContentFlag) "18+" else rawRating.ifBlank { "8.0" }
            val synopsis = optStringAny(itemObj, "synopsis", "overview", "description")

            val effectiveStream = streamUrl.ifBlank {
                parsedEpisodes.firstOrNull()?.streamUrl.orEmpty()
            }

            val rawLang = optStringAny(
                itemObj,
                "originalLanguage",
                "original_language",
                "language",
                "audioLanguage",
                "audio_language",
                "lang"
            )
            val isNarratedFlag = itemObj.optBoolean("narrated", false) ||
                itemObj.optBoolean("isNarrated", false) ||
                itemObj.optBoolean("is_narrated", false)
            val narrationLang = optStringAny(itemObj, "narrationLanguage", "narration_language")
                .ifBlank { if (isNarratedFlag) "Swahili" else "" }
            val resolvedOriginalLanguage = rawLang.ifBlank {
                if (isNarratedFlag || narrationLang.contains("swahili", ignoreCase = true)) "sw" else "en"
            }

            val finalSubGenres = buildList {
                addAll(genres)
                if (isAdultContentFlag) {
                    add("Mature Drama")
                    add("Erotic Romance")
                    add("18+")
                }
            }.distinct()

            val media = MediaContent(
                id = id,
                title = title,
                type = when {
                    isAdultContentFlag -> "adult"
                    isSeries -> "series"
                    else -> "movie"
                },
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                streamUrl = effectiveStream,
                streamFormat = inferStreamFormat(effectiveStream),
                genre = primaryGenre,
                subGenres = finalSubGenres,
                duration = duration,
                rating = rating,
                synopsis = synopsis,
                releaseYear = releaseYear,
                originalLanguage = resolvedOriginalLanguage,
                narrated = isNarratedFlag,
                narrationLanguage = narrationLang,
                tmdbId = tmdbId,
                productionCountries = countries,
                numberOfEpisodes = parsedEpisodes.size,
                subtitleUrl = subtitleUrl,
                categoryId = contentTypeTag,
                contentTypeTag = contentTypeTag,
                classification = if (isAdultContentFlag) ContentClassification.MIDNIGHT else ContentClassification.GENERAL,
                providerName = "neliplay_web",
                providerId = watchId.ifBlank { contentId }.ifBlank { id },
                watchId = watchId,
                shareId = shareId,
                contentId = contentId,
                sourceId = sourceId,
                watchUrl = watchUrl,
                shareUrl = shareUrl
            )

            ResolvedDeepLinkItem(
                media = media,
                episodes = parsedEpisodes,
                videoAspectRatio = videoAspectRatio,
                shareId = shareId,
                fromWebApi = true
            )
        }.getOrNull()
    }

    /**
     * Parses paginated response from `GET /api/v1/android/catalog` into [MediaContent] items.
     */
    fun parseAndroidCatalogPagePayload(jsonBody: String): List<MediaContent> {
        return parseAndroidCatalogResolvedItems(jsonBody).map { it.media }
    }

    /**
     * Parses paginated response from `GET /api/v1/android/catalog` including attached episodes.
     */
    fun parseAndroidCatalogResolvedItems(jsonBody: String): List<ResolvedDeepLinkItem> {
        val trimmed = jsonBody.trim()
        if (trimmed.isBlank()) return emptyList()
        return runCatching {
            val arr: JSONArray? = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("items")
                        ?: obj.optJSONArray("data")
                        ?: obj.optJSONArray("catalog")
                        ?: obj.optJSONArray("results")
                        ?: obj.optJSONArray("movies")
                }
                else -> null
            }
            if (arr == null) return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i) ?: continue
                    val parsed = parseCatalogItemPayload(entry.toString())
                    if (parsed != null) add(parsed)
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Parses any Live TV channel entries from `GET /api/v1/android/catalog`.
     */
    fun parseAndroidCatalogChannelsPayload(jsonBody: String): List<LiveChannel> {
        val trimmed = jsonBody.trim()
        if (trimmed.isBlank()) return emptyList()
        return runCatching {
            val candidateArrays = mutableListOf<JSONArray>()
            if (trimmed.startsWith("[")) {
                candidateArrays.add(JSONArray(trimmed))
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                listOf("channels", "liveChannels", "live", "items", "data", "catalog").forEach { key ->
                    obj.optJSONArray(key)?.let { candidateArrays.add(it) }
                }
            }
            buildList {
                candidateArrays.forEach { arr ->
                    for (i in 0 until arr.length()) {
                        val chObj = arr.optJSONObject(i) ?: continue
                        val rawType = optStringAny(chObj, "type", "contentType", "content_type", "category")
                            .lowercase(Locale.US)
                        val isChannelArrayEntry = chObj.has("streamUrl") || chObj.has("stream_url")
                        val looksLikeLive = rawType == "live" || rawType == "channel" || rawType == "live_tv" ||
                            chObj.optBoolean("isLive", false) || chObj.optBoolean("is_live", false)
                        if (!looksLikeLive || !isChannelArrayEntry) continue

                        val watchId = optStringAny(chObj, "watchId", "watch_id")
                        val shareId = optStringAny(chObj, "shareId", "share_id", "s")
                        val contentId = optStringAny(chObj, "contentId", "content_id")
                        val sourceId = optStringAny(chObj, "sourceId", "source_id")
                        val watchUrl = normalizeHttpsShareUrl(optStringAny(chObj, "watchUrl", "watch_url"))
                        val shareUrl = normalizeHttpsShareUrl(optStringAny(chObj, "shareUrl", "share_url"))
                        val id = optStringAny(chObj, "id", "channelId", "watchId", "watch_id", "contentId")
                        val name = optStringAny(chObj, "name", "title")
                        val streamUrl = optStringAny(chObj, "streamUrl", "stream_url", "playbackUrl", "playback_url")
                        if (id.isBlank() || name.isBlank()) continue

                        add(
                            LiveChannel(
                                id = id,
                                name = name,
                                description = optStringAny(chObj, "description", "overview").ifBlank { "Live TV" },
                                streamUrl = streamUrl,
                                streamFormat = optStringAny(chObj, "streamFormat", "stream_format")
                                    .ifBlank { inferStreamFormat(streamUrl) },
                                thumbnailUrl = optStringAny(chObj, "thumbnailUrl", "thumbnail_url", "posterUrl", "logoUrl"),
                                categories = parseStringList(chObj.opt("categories") ?: chObj.opt("category"))
                                    .ifEmpty { listOf("Live TV") },
                                isLiveBroadcast = true,
                                slug = optStringAny(chObj, "slug"),
                                watchId = watchId,
                                shareId = shareId,
                                contentId = contentId,
                                sourceId = sourceId,
                                watchUrl = watchUrl,
                                shareUrl = shareUrl
                            )
                        )
                    }
                }
            }.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private fun cacheWebLiveChannels(channels: List<LiveChannel>) {
        if (channels.isEmpty()) return
        val merged = (channels + cachedWebLiveChannels).distinctBy { it.id.lowercase(Locale.US) }
        cachedWebLiveChannels = merged
    }

    /**
     * Matches a token case-insensitively against `watchId`, `shareId`, `id`,
     * `contentId`, `sourceId`, `tmdbId`, `providerId`, and normalized title slug.
     */
    fun findLocalMediaByToken(
        token: String,
        catalog: List<MediaContent> = MediaContentRepository.mediaCatalog.value
    ): MediaContent? {
        val clean = token.trim()
        if (clean.isBlank()) return null
        val cleanNoVod = clean.removePrefix("vod_")
        val normalizedSlug = slugify(clean)
        val numericToken = clean
            .removePrefix("tmdb-")
            .removePrefix("tmdb_")
            .toLongOrNull()

        return catalog.firstOrNull { it.watchId.isNotBlank() && it.watchId.equals(clean, ignoreCase = true) }
            ?: catalog.firstOrNull { it.shareId.isNotBlank() && it.shareId.equals(clean, ignoreCase = true) }
            ?: catalog.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: catalog.firstOrNull {
                it.id.removePrefix("vod_").equals(cleanNoVod, ignoreCase = true)
            }
            ?: catalog.firstOrNull { it.contentId.isNotBlank() && it.contentId.equals(clean, ignoreCase = true) }
            ?: catalog.firstOrNull { it.sourceId.isNotBlank() && it.sourceId.equals(clean, ignoreCase = true) }
            ?: if (numericToken != null && numericToken > 0L) {
                catalog.firstOrNull { it.tmdbId == numericToken }
            } else {
                null
            }
            ?: catalog.firstOrNull { it.providerId.isNotBlank() && it.providerId.equals(clean, ignoreCase = true) }
            ?: catalog.firstOrNull { slugify(it.title) == normalizedSlug }
            ?: catalog.firstOrNull {
                it.originalTitle.isNotBlank() && slugify(it.originalTitle) == normalizedSlug
            }
    }

    /**
     * Matches a `/live/:token` route case-insensitively across `watchId`, `shareId`,
     * `id`, `contentId`, `sourceId`, `slug`, and normalized channel name.
     */
    fun resolveLiveChannel(
        token: String,
        channels: List<LiveChannel> = (ChannelRepository.liveChannelsFlow.value.ifEmpty {
            ChannelRepository.getPrioritizedAllChannels()
        } + cachedWebLiveChannels).distinctBy { it.id }
    ): LiveChannel? {
        val clean = token.trim()
        if (clean.isBlank()) return null
        val slug = slugify(clean)
        val spaced = clean.replace("-", " ").replace("_", " ").trim()

        return channels.firstOrNull { it.watchId.isNotBlank() && it.watchId.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { it.shareId.isNotBlank() && it.shareId.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { it.contentId.isNotBlank() && it.contentId.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { it.sourceId.isNotBlank() && it.sourceId.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { it.slug.isNotBlank() && it.slug.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { slugify(it.id) == slug || slugify(it.name) == slug }
            ?: channels.firstOrNull { it.name.equals(spaced, ignoreCase = true) }
            ?: channels.firstOrNull { it.name.contains(spaced, ignoreCase = true) }
    }

    /**
     * Builds the canonical HTTPS web link for sharing a movie, series, anime, or short drama.
     * Prefers API-returned `watchUrl` / `shareUrl` when present; otherwise uses
     * `https://neliplay.ai.studio/watch/${item.watchId}?s=${item.shareId}`
     * (falling back to `${item.id}` or `${item.contentId}` if `watchId` is missing).
     */
    fun buildWatchShareUrl(
        media: MediaContent,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        resumeSeconds: Long? = null
    ): String {
        val safeTitleHint = media.title.trim().take(60)
        val apiUrl = normalizeHttpsShareUrl(media.watchUrl)
            .ifBlank { normalizeHttpsShareUrl(media.shareUrl) }
        if (apiUrl.isNotBlank()) {
            val withPlayback = appendPlaybackQueryParamsIfNeeded(
                baseUrl = apiUrl,
                episodeNumber = episodeNumber,
                seasonNumber = seasonNumber,
                resumeSeconds = resumeSeconds
            )
            return if (safeTitleHint.isNotBlank() && !withPlayback.contains("title=")) {
                val sep = if (withPlayback.contains("?")) "&" else "?"
                "$withPlayback${sep}title=${encodeQueryComponent(safeTitleHint)}"
            } else {
                withPlayback
            }
        }

        val watchId = media.watchId.trim()
            .ifBlank { media.id.removePrefix("vod_").trim() }
            .ifBlank { media.contentId.trim() }
            .ifBlank { media.providerId.trim() }
            .ifBlank { slugify(media.title) }
        val shareId = media.shareId.trim()
            .ifBlank { buildStableShareCode(watchId) }
        val encodedWatchId = encodePathComponent(watchId)
        val params = buildList {
            add("s=${encodeQueryComponent(shareId)}")
            if (safeTitleHint.isNotBlank()) add("title=${encodeQueryComponent(safeTitleHint)}")
            if (seasonNumber != null && seasonNumber > 0) add("season=$seasonNumber")
            if (episodeNumber != null && episodeNumber > 0) add("ep=$episodeNumber")
            if (resumeSeconds != null && resumeSeconds > 5L) add("t=$resumeSeconds")
        }
        return "$WEB_BASE_URL/watch/$encodedWatchId?${params.joinToString("&")}"
    }

    /**
     * Direct `neliplay://` URI that ALWAYS launches directly inside the installed NeliPlay Android app
     * (even on Android 12+ side-loaded APKs where HTTPS App Links default to browser unless enabled).
     */
    fun buildAppDirectWatchUrl(
        media: MediaContent,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        resumeSeconds: Long? = null
    ): String {
        val watchId = media.watchId.trim()
            .ifBlank { media.id.removePrefix("vod_").trim() }
            .ifBlank { media.contentId.trim() }
            .ifBlank { media.providerId.trim() }
            .ifBlank { slugify(media.title) }
        val shareId = media.shareId.trim().ifBlank { buildStableShareCode(watchId) }
        val safeTitleHint = media.title.trim().take(60)
        val params = buildList {
            add("s=${encodeQueryComponent(shareId)}")
            if (safeTitleHint.isNotBlank()) add("title=${encodeQueryComponent(safeTitleHint)}")
            if (seasonNumber != null && seasonNumber > 0) add("season=$seasonNumber")
            if (episodeNumber != null && episodeNumber > 0) add("ep=$episodeNumber")
            if (resumeSeconds != null && resumeSeconds > 5L) add("t=$resumeSeconds")
        }
        return "$CUSTOM_SCHEME://watch/${encodePathComponent(watchId)}?${params.joinToString("&")}"
    }

    /**
     * Builds the canonical HTTPS web link for sharing a Live TV channel.
     */
    fun buildLiveShareUrl(channel: LiveChannel): String {
        val apiUrl = normalizeHttpsShareUrl(channel.watchUrl)
            .ifBlank { normalizeHttpsShareUrl(channel.shareUrl) }
        if (apiUrl.isNotBlank()) return apiUrl

        val channelToken = channel.watchId.trim()
            .ifBlank { channel.id.trim() }
            .ifBlank { channel.contentId.trim() }
            .ifBlank { slugify(channel.name) }
        val shareId = channel.shareId.trim()
            .ifBlank { buildStableShareCode(channelToken) }
        return "$WEB_BASE_URL/live/${encodePathComponent(channelToken)}?s=${encodeQueryComponent(shareId)}"
    }

    fun buildAppDirectLiveUrl(channel: LiveChannel): String {
        val channelToken = channel.watchId.trim()
            .ifBlank { channel.id.trim() }
            .ifBlank { channel.contentId.trim() }
            .ifBlank { slugify(channel.name) }
        val shareId = channel.shareId.trim().ifBlank { buildStableShareCode(channelToken) }
        return "$CUSTOM_SCHEME://live/${encodePathComponent(channelToken)}?s=${encodeQueryComponent(shareId)}"
    }

    /**
     * Opens Android's "Open by default / Supported links" settings screen for NeliPlay so
     * side-loaded APK users on Android 12+ can allow WhatsApp HTTPS links to open directly inside NeliPlay.
     */
    fun openAppLinksDefaultSettings(context: Context) {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(
                    Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            } else {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            }
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                val fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    /**
     * Returns the canonical `https://` web URL for a Movie, Series, or Episode.
     */
    fun buildShareSheetTextForMedia(
        media: MediaContent,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        resumeSeconds: Long? = null
    ): String {
        return buildWatchShareUrl(
            media = media,
            episodeNumber = episodeNumber,
            seasonNumber = seasonNumber,
            resumeSeconds = resumeSeconds
        )
    }

    /**
     * Returns the canonical `https://` web URL for Live TV or VOD channels.
     */
    fun buildShareSheetTextForLiveChannel(channel: LiveChannel): String {
        if (!channel.isLiveBroadcast) {
            val resolvedMedia = MediaContentRepository.resolveMediaForPlaybackChannel(channel)
            if (resolvedMedia != null) {
                return buildShareSheetTextForMedia(
                    media = resolvedMedia,
                    episodeNumber = channel.episodeNumber.takeIf { it > 0 },
                    seasonNumber = channel.seasonNumber.takeIf { it > 0 }
                )
            }
            val apiUrl = normalizeHttpsShareUrl(channel.watchUrl)
                .ifBlank { normalizeHttpsShareUrl(channel.shareUrl) }
            if (apiUrl.isNotBlank()) return apiUrl

            val watchToken = channel.watchId.trim()
                .ifBlank { channel.seriesId.trim() }
                .ifBlank { channel.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_").trim() }
                .ifBlank { channel.contentId.trim() }
            val shareCode = channel.shareId.trim().ifBlank { buildStableShareCode(watchToken) }
            val safeTitle = channel.name.trim().take(60)
            return "$WEB_BASE_URL/watch/${encodePathComponent(watchToken)}?s=${encodeQueryComponent(shareCode)}&title=${encodeQueryComponent(safeTitle)}"
        }
        return buildLiveShareUrl(channel)
    }

    /**
     * Opens Android's native Share Sheet with a WhatsApp-friendly NeliPlay deep link message:
     * includes the verified HTTPS App Link (opens directly in NeliPlay when installed),
     * the direct `neliplay://` instant-open link, and the official APK download link.
     */
    fun shareMediaContent(
        context: Context,
        media: MediaContent,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        resumeSeconds: Long? = null
    ) {
        val httpsUrl = buildWatchShareUrl(
            media = media,
            episodeNumber = episodeNumber,
            seasonNumber = seasonNumber,
            resumeSeconds = resumeSeconds
        )
        val appDirectUrl = buildAppDirectWatchUrl(
            media = media,
            episodeNumber = episodeNumber,
            seasonNumber = seasonNumber,
            resumeSeconds = resumeSeconds
        )
        val apkUrl = NeliAppUpdateManager.releaseInfo.value.apkDownloadUrl
            .ifBlank { NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL }
        val epLabel = if (episodeNumber != null && episodeNumber > 0) " (Ep $episodeNumber)" else ""
        val message = buildString {
            appendLine("Watch \"${media.title}$epLabel\" on NeliPlay")
            appendLine(httpsUrl)
            appendLine()
            appendLine("Open directly in NeliPlay app:")
            appendLine(appDirectUrl)
            appendLine()
            append("Don't have NeliPlay yet? Download APK: $apkUrl")
        }
        launchShareSheet(context, subject = "${media.title} on NeliPlay", text = message)
    }

    /**
     * Opens Android's native Share Sheet for a Live TV channel or playing VOD stream.
     */
    fun shareLiveChannel(context: Context, channel: LiveChannel) {
        if (!channel.isLiveBroadcast) {
            val resolvedMedia = MediaContentRepository.resolveMediaForPlaybackChannel(channel)
            if (resolvedMedia != null) {
                shareMediaContent(
                    context = context,
                    media = resolvedMedia,
                    episodeNumber = channel.episodeNumber.takeIf { it > 0 },
                    seasonNumber = channel.seasonNumber.takeIf { it > 0 }
                )
                return
            }
        }
        val httpsUrl = buildShareSheetTextForLiveChannel(channel)
        val appDirectUrl = if (channel.isLiveBroadcast) {
            buildAppDirectLiveUrl(channel)
        } else {
            val watchToken = channel.watchId.trim()
                .ifBlank { channel.seriesId.trim() }
                .ifBlank { channel.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_").trim() }
            val shareCode = channel.shareId.trim().ifBlank { buildStableShareCode(watchToken) }
            "$CUSTOM_SCHEME://watch/${encodePathComponent(watchToken)}?s=${encodeQueryComponent(shareCode)}&title=${encodeQueryComponent(channel.name.take(60))}"
        }
        val apkUrl = NeliAppUpdateManager.releaseInfo.value.apkDownloadUrl
            .ifBlank { NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL }
        val subject = if (channel.isLiveBroadcast) {
            "${channel.name} Live on NeliPlay"
        } else {
            "${channel.name} on NeliPlay"
        }
        val message = buildString {
            appendLine("Watch \"${channel.name}\" on NeliPlay")
            appendLine(httpsUrl)
            appendLine()
            appendLine("Open directly in NeliPlay app:")
            appendLine(appDirectUrl)
            appendLine()
            append("Get NeliPlay APK: $apkUrl")
        }
        launchShareSheet(
            context = context,
            subject = subject,
            text = message
        )
    }

    /**
     * Converts a `/genre/:slug`, `/country/:slug`, `/year/:year`, or `/movies` route into a human-readable
     * `NeliplayGenreScreen` title key.
     */
    fun mapCatalogTabToGenreTitle(tabSlug: String): String {
        return when (tabSlug.lowercase(Locale.US)) {
            "movies" -> "Movies"
            "series" -> "Series"
            "anime" -> "Anime"
            "short-drama", "short-dramas", "short_dramas", "shorts" -> "Short Drama"
            else -> "Movies"
        }
    }

    fun mapFilterToGenreTitle(filterType: String, value: String): String {
        val clean = value.replace("-", " ").replace("_", " ").trim()
        val titled = clean.split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString() }
            }
        return when (filterType.lowercase(Locale.US)) {
            "country" -> "Country: ${clean.uppercase(Locale.US)}"
            "year" -> "Year: $clean"
            else -> titled.ifBlank { "Movies" }
        }
    }

    private fun launchShareSheet(context: Context, subject: String, text: String) {
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, "Share via").apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
        }
    }

    private fun executeGetJson(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "NeliPlay-Android/2.6")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body?.string()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun parseEpisodesArray(
        arr: JSONArray?,
        seriesId: String,
        fallbackPoster: String
    ): List<EpisodeItem> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val epObj = arr.optJSONObject(i) ?: continue
                val stream = optStringAny(epObj, "streamUrl", "stream_url", "playbackUrl", "playback_url", "url")
                if (stream.isBlank()) continue
                val seasonNum = epObj.optInt("seasonNumber", epObj.optInt("season", 1)).coerceAtLeast(1)
                val episodeNum = epObj.optInt("episodeNumber", epObj.optInt("episode", i + 1)).coerceAtLeast(1)
                val epId = epObj.optString("id").ifBlank { "${seriesId}_s${seasonNum}_e${episodeNum}" }
                add(
                    EpisodeItem(
                        id = epId,
                        seriesId = seriesId,
                        seasonNumber = seasonNum,
                        episodeNumber = episodeNum,
                        name = optStringAny(epObj, "title", "name")
                            .ifBlank { "Episode $episodeNum" },
                        overview = optStringAny(epObj, "overview", "description"),
                        stillPath = optStringAny(epObj, "stillPath", "still_path", "thumbnailUrl", "thumbnail_url")
                            .ifBlank { fallbackPoster },
                        streamUrl = stream,
                        playbackType = inferStreamFormat(stream),
                        runtime = epObj.optInt("runtime", 45).coerceAtLeast(1),
                        subtitleUrl = optStringAny(epObj, "subtitleUrl", "subtitle_url")
                    )
                )
            }
        }.sortedWith(compareBy<EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
    }

    private fun parseStringList(raw: Any?): List<String> {
        return when (raw) {
            is JSONArray -> buildList {
                for (i in 0 until raw.length()) {
                    val v = raw.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
            is String -> raw.split(",", "|", "/").map { it.trim() }.filter { it.isNotBlank() }
            else -> emptyList()
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val k = decodeUrlComponent(pair.substring(0, eqIdx))
                val v = decodeUrlComponent(pair.substring(eqIdx + 1))
                if (k.isNotBlank()) out[k] = v
            }
        }
        return out
    }

    private fun optQuery(query: Map<String, String>, vararg keys: String): String? {
        for (key in keys) {
            val exact = query[key]?.trim()
            if (!exact.isNullOrBlank()) return exact
            val ci = query.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.trim()
            if (!ci.isNullOrBlank()) return ci
        }
        return null
    }

    private fun optStringAny(obj: JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.optString(key, "").trim()
            if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        return ""
    }

    private fun normalizeHttpsShareUrl(rawUrl: String): String {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return ""
        if (clean.startsWith("$CUSTOM_SCHEME://", ignoreCase = true)) return ""
        return when {
            clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("http://", ignoreCase = true) -> "https://" + clean.removePrefix("http://")
            clean.startsWith("/") -> "$WEB_BASE_URL$clean"
            else -> ""
        }
    }

    private fun appendPlaybackQueryParamsIfNeeded(
        baseUrl: String,
        episodeNumber: Int?,
        seasonNumber: Int?,
        resumeSeconds: Long?
    ): String {
        val extras = buildList {
            if (seasonNumber != null && seasonNumber > 0 && !baseUrl.contains("season=")) add("season=$seasonNumber")
            if (episodeNumber != null && episodeNumber > 0 && !baseUrl.contains("ep=") && !baseUrl.contains("episode=")) {
                add("ep=$episodeNumber")
            }
            if (resumeSeconds != null && resumeSeconds > 5L && !baseUrl.contains("t=")) add("t=$resumeSeconds")
        }
        if (extras.isEmpty()) return baseUrl
        val sep = if (baseUrl.contains("?")) "&" else "?"
        return "$baseUrl$sep${extras.joinToString("&")}"
    }

    private fun parseResumeSeconds(raw: String): Long? {
        val clean = raw.trim().lowercase(Locale.US)
        if (clean.isBlank()) return null
        clean.toLongOrNull()?.let { return it.takeIf { sec -> sec >= 0L } }
        // Support YouTube-style "1m30s" or "90s"
        val match = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?").matchEntire(clean) ?: return null
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toLongOrNull() ?: 0L
        val total = h * 3600L + m * 60L + s
        return total.takeIf { it > 0L }
    }

    private fun inferStreamFormat(url: String): String {
        val path = url.substringBefore("?").lowercase(Locale.US)
        return when {
            path.endsWith(".mp4") -> "mp4"
            path.endsWith(".mpd") -> "dash"
            else -> "hls"
        }
    }

    private fun buildStableShareCode(token: String): String {
        val hash = token.hashCode().toUInt().toString(36)
        return "np$hash"
    }

    private fun slugify(value: String): String {
        return value.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
    }

    private fun encodePathComponent(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }

    private fun encodeQueryComponent(value: String): String {
        return URLEncoder.encode(value, "UTF-8")
    }

    private fun decodeUrlComponent(value: String): String {
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }
}
