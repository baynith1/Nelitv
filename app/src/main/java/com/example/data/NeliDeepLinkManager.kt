package com.example.data

import android.content.Context
import android.content.Intent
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
        val resumeSeconds: Long? = null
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

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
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
            if (host.isNotBlank() && host != "open" && host != "neliplay.ai.studio") {
                listOf(host) + rawSegments
            } else {
                rawSegments
            }
        } else {
            rawSegments
        }

        val watchQueryToken = query["watch"]?.takeIf { it.isNotBlank() }
            ?: query["id"]?.takeIf { it.isNotBlank() }
            ?: query["contentId"]?.takeIf { it.isNotBlank() }
            ?: query["watchId"]?.takeIf { it.isNotBlank() }
            ?: query["tmdbId"]?.takeIf { it.isNotBlank() }
        val shareId = query["s"]?.takeIf { it.isNotBlank() }
            ?: query["shareId"]?.takeIf { it.isNotBlank() }
        val seasonNum = query["season"]?.toIntOrNull()?.takeIf { it > 0 }
        val epNum = (query["ep"] ?: query["episode"])?.toIntOrNull()?.takeIf { it > 0 }
        val resumeSeconds = (query["t"] ?: query["time"] ?: query["start"])
            ?.let { parseResumeSeconds(it) }

        val first = segments.firstOrNull()?.lowercase(Locale.US).orEmpty()
        val second = segments.getOrNull(1)?.trim().orEmpty()

        return when (first) {
            "watch", "movie", "movies-watch", "play", "title" -> {
                val token = second.ifBlank { watchQueryToken.orEmpty() }
                if (token.isNotBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = token,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds
                    )
                } else {
                    NeliDeepLinkRoute.Home
                }
            }

            "live", "tv", "channel" -> {
                val token = second.ifBlank {
                    query["channel"]?.takeIf { it.isNotBlank() }
                        ?: query["id"]?.takeIf { it.isNotBlank() }
                        ?: ""
                }
                if (token.isNotBlank()) {
                    NeliDeepLinkRoute.Live(token = token, shareId = shareId)
                } else {
                    NeliDeepLinkRoute.CatalogTab("live")
                }
            }

            "movies", "series", "anime", "short-dramas", "short_dramas", "shorts" -> {
                val canonical = when (first) {
                    "short_dramas", "shorts" -> "short-dramas"
                    else -> first
                }
                NeliDeepLinkRoute.CatalogTab(canonical)
            }

            "search" -> {
                val q = query["q"]
                    ?: query["query"]
                    ?: second
                NeliDeepLinkRoute.Search(q.trim())
            }

            "genre", "country", "year" -> {
                val slug = second.ifBlank { query[first].orEmpty() }
                if (slug.isNotBlank()) {
                    NeliDeepLinkRoute.Filter(filterType = first, value = slug)
                } else {
                    NeliDeepLinkRoute.Home
                }
            }

            "" -> {
                if (!watchQueryToken.isNullOrBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = watchQueryToken,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds
                    )
                } else if (!query["live"].isNullOrBlank()) {
                    NeliDeepLinkRoute.Live(token = query["live"]!!, shareId = shareId)
                } else if (!query["q"].isNullOrBlank()) {
                    NeliDeepLinkRoute.Search(query["q"]!!.trim())
                } else {
                    NeliDeepLinkRoute.Home
                }
            }

            else -> {
                if (!watchQueryToken.isNullOrBlank()) {
                    NeliDeepLinkRoute.Watch(
                        token = watchQueryToken,
                        shareId = shareId,
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        resumeSeconds = resumeSeconds
                    )
                } else {
                    NeliDeepLinkRoute.Home
                }
            }
        }
    }

    /**
     * Resolves a `/watch/:token` deep link by calling `GET https://neliplay.ai.studio/api/catalog/item/{token}`
     * with automatic fallback to the local NeliPlay catalog so links work online and offline.
     */
    suspend fun resolveWatchItem(
        token: String,
        preferredWebOrigin: String = WEB_BASE_URL
    ): ResolvedDeepLinkItem? = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) return@withContext null

        // 1. Try NeliPlay Web API contract: GET {WEB_BASE_URL}/api/catalog/item/{encodeURIComponent(token)}
        val apiResolved = fetchCatalogItemFromWebApi(cleanToken, preferredWebOrigin)
        if (apiResolved != null) {
            val registered = MediaContentRepository.ensureMediaInCatalog(apiResolved.media)
            if (apiResolved.episodes.isNotEmpty()) {
                MediaContentRepository.ensureEpisodesInCatalog(apiResolved.episodes)
            }
            return@withContext apiResolved.copy(media = registered)
        }

        // 2. Fallback to already-loaded local catalog (matches id, providerId, tmdbId, or slug)
        val localMatch = findLocalMediaByToken(cleanToken)
        if (localMatch != null) {
            val episodes = MediaContentRepository.getEpisodesForSeries(localMatch.id)
            return@withContext ResolvedDeepLinkItem(
                media = localMatch,
                episodes = episodes,
                fromWebApi = false
            )
        }

        // 3. Final fallback: search Hongniu catalog by token if it looks like a title slug
        val searchTerm = cleanToken.replace("-", " ").replace("_", " ").trim()
        if (searchTerm.length >= 3 && !searchTerm.all { it.isDigit() }) {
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
     * Paginated Android catalog sync contract:
     * `GET {WEB_BASE_URL}/api/v1/android/catalog?page=1&limit=40`
     */
    suspend fun fetchAndroidCatalogPage(
        page: Int = 1,
        limit: Int = 40,
        webBaseUrl: String = WEB_BASE_URL
    ): List<MediaContent> = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 100)
        val base = webBaseUrl.trimEnd('/')
        val url = "$base/api/v1/android/catalog?page=$safePage&limit=$safeLimit"
        val body = executeGetJson(url) ?: return@withContext emptyList()
        parseAndroidCatalogPagePayload(body)
    }

    /**
     * Parses a single item JSON payload from `GET /api/catalog/item/{token}` into [ResolvedDeepLinkItem].
     * Exposed as internal/public for JVM unit testing.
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

            val id = itemObj.optString("id")
                .ifBlank { itemObj.optString("contentId") }
                .ifBlank { itemObj.optString("watchId") }
                .ifBlank { fallbackToken }
                .trim()
            val title = itemObj.optString("title")
                .ifBlank { itemObj.optString("name") }
                .trim()
            if (id.isBlank() || title.isBlank()) return@runCatching null

            val streamUrl = itemObj.optString("streamUrl")
                .ifBlank { itemObj.optString("playbackUrl") }
                .ifBlank { itemObj.optString("videoUrl") }
                .trim()
            val posterUrl = itemObj.optString("posterUrl")
                .ifBlank { itemObj.optString("poster") }
                .ifBlank { itemObj.optString("thumbnailUrl") }
                .trim()
            val backdropUrl = itemObj.optString("backdropUrl")
                .ifBlank { itemObj.optString("backdrop") }
                .ifBlank { posterUrl }
                .trim()
            val videoAspectRatio = itemObj.optString("videoAspectRatio")
                .ifBlank { itemObj.optString("aspectRatio") }
                .trim()
            val rawType = itemObj.optString("type")
                .ifBlank { itemObj.optString("contentType") }
                .ifBlank { itemObj.optString("category") }
                .trim()
                .lowercase(Locale.US)

            val parsedEpisodes = parseEpisodesArray(itemObj.optJSONArray("episodes"), id, posterUrl)
            val isVertical = videoAspectRatio.contains("9:16") ||
                videoAspectRatio.equals("vertical", true) ||
                videoAspectRatio.equals("portrait", true) ||
                rawType.contains("short")
            val isSeries = parsedEpisodes.isNotEmpty() ||
                rawType == "series" ||
                rawType == "tv" ||
                rawType == "tv_show" ||
                rawType.contains("drama") ||
                isVertical

            val contentTypeTag = when {
                isVertical -> "short_drama"
                rawType.contains("anime") -> "anime"
                rawType.contains("doc") -> "documentary"
                isSeries -> "series"
                else -> "movie"
            }

            val genres = parseStringList(itemObj.opt("genres") ?: itemObj.opt("genre"))
            val primaryGenre = genres.firstOrNull().orEmpty()
                .ifBlank { itemObj.optString("genre").ifBlank { if (isVertical) "Short Drama" else if (isSeries) "Drama" else "Action" } }
            val countries = parseStringList(itemObj.opt("productionCountries") ?: itemObj.opt("countries") ?: itemObj.opt("country"))

            val subtitleUrl = itemObj.optString("subtitleUrl").ifBlank {
                val subsArr = itemObj.optJSONArray("subtitles")
                if (subsArr != null && subsArr.length() > 0) {
                    val firstSub = subsArr.opt(0)
                    when (firstSub) {
                        is JSONObject -> firstSub.optString("url").ifBlank { firstSub.optString("src") }
                        is String -> firstSub
                        else -> ""
                    }
                } else ""
            }

            val tmdbId = itemObj.optLong("tmdbId", 0L).takeIf { it > 0L }
                ?: itemObj.optString("tmdbId").toLongOrNull()
                ?: 0L
            val releaseYear = itemObj.optString("releaseYear")
                .ifBlank { itemObj.optString("year") }
                .ifBlank { "2026" }
            val duration = itemObj.optString("duration")
                .ifBlank {
                    val mins = itemObj.optInt("runtimeMinutes", 0)
                    if (mins > 0) "${mins}m" else "HD"
                }
            val rating = itemObj.optString("rating")
                .ifBlank { itemObj.optString("voteAverage") }
                .ifBlank { "8.0" }
            val synopsis = itemObj.optString("synopsis")
                .ifBlank { itemObj.optString("overview") }
                .ifBlank { itemObj.optString("description") }
                .trim()
            val shareId = itemObj.optString("shareId").trim()

            val effectiveStream = streamUrl.ifBlank {
                parsedEpisodes.firstOrNull()?.streamUrl.orEmpty()
            }

            val media = MediaContent(
                id = id,
                title = title,
                type = if (isSeries) "series" else "movie",
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                streamUrl = effectiveStream,
                streamFormat = inferStreamFormat(effectiveStream),
                genre = primaryGenre,
                subGenres = if (genres.isNotEmpty()) genres else listOf(primaryGenre),
                duration = duration,
                rating = rating,
                synopsis = synopsis,
                releaseYear = releaseYear,
                tmdbId = tmdbId,
                productionCountries = countries,
                numberOfEpisodes = parsedEpisodes.size,
                subtitleUrl = subtitleUrl,
                categoryId = contentTypeTag,
                contentTypeTag = contentTypeTag,
                providerName = "neliplay_web",
                providerId = itemObj.optString("watchId").ifBlank { id }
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
     * Parses paginated response from `GET /api/v1/android/catalog?page=1&limit=40`.
     */
    fun parseAndroidCatalogPagePayload(jsonBody: String): List<MediaContent> {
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
                }
                else -> null
            }
            if (arr == null) return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i) ?: continue
                    val parsed = parseCatalogItemPayload(entry.toString())
                    if (parsed != null) add(parsed.media)
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Finds a matching [MediaContent] from the locally loaded catalog by id, watchId/providerId, tmdbId, or slug.
     */
    fun findLocalMediaByToken(
        token: String,
        catalog: List<MediaContent> = MediaContentRepository.mediaCatalog.value
    ): MediaContent? {
        val clean = token.trim()
        if (clean.isBlank()) return null
        val normalizedSlug = slugify(clean)
        val numericToken = clean.toLongOrNull()

        return catalog.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: catalog.firstOrNull {
                it.id.removePrefix("vod_").equals(clean.removePrefix("vod_"), ignoreCase = true)
            }
            ?: catalog.firstOrNull {
                it.providerId.isNotBlank() && it.providerId.equals(clean, ignoreCase = true)
            }
            ?: if (numericToken != null && numericToken > 0L) {
                catalog.firstOrNull { it.tmdbId == numericToken }
            } else {
                null
            }
            ?: catalog.firstOrNull { slugify(it.title) == normalizedSlug }
            ?: catalog.firstOrNull {
                it.originalTitle.isNotBlank() && slugify(it.originalTitle) == normalizedSlug
            }
    }

    /**
     * Matches a `/live/:token` route against available Live TV channels.
     */
    fun resolveLiveChannel(
        token: String,
        channels: List<LiveChannel> = ChannelRepository.liveChannelsFlow.value.ifEmpty {
            ChannelRepository.getPrioritizedAllChannels()
        }
    ): LiveChannel? {
        val clean = token.trim()
        if (clean.isBlank()) return null
        val slug = slugify(clean)
        val spaced = clean.replace("-", " ").replace("_", " ").trim()

        return channels.firstOrNull { it.id.equals(clean, ignoreCase = true) }
            ?: channels.firstOrNull { slugify(it.id) == slug || slugify(it.name) == slug }
            ?: channels.firstOrNull { it.name.equals(spaced, ignoreCase = true) }
            ?: channels.firstOrNull { it.name.contains(spaced, ignoreCase = true) }
    }

    /**
     * Builds the canonical HTTPS web link for sharing a movie or series episode.
     * Always uses `https://neliplay.ai.studio/watch/{watchId}?s={shareId}` (never raw `neliplay://`)
     * so recipients without the app fall back seamlessly to the NeliPlay web player.
     */
    fun buildWatchShareUrl(
        media: MediaContent,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        resumeSeconds: Long? = null
    ): String {
        val watchId = media.id.removePrefix("vod_").trim().ifBlank { slugify(media.title) }
        val shareId = buildStableShareCode(watchId)
        val encodedWatchId = encodePathComponent(watchId)
        val params = buildList {
            add("s=$shareId")
            if (seasonNumber != null && seasonNumber > 0) add("season=$seasonNumber")
            if (episodeNumber != null && episodeNumber > 0) add("ep=$episodeNumber")
            if (resumeSeconds != null && resumeSeconds > 5L) add("t=$resumeSeconds")
        }
        return "$WEB_BASE_URL/watch/$encodedWatchId?${params.joinToString("&")}"
    }

    /**
     * Builds the canonical HTTPS web link for sharing a Live TV channel.
     */
    fun buildLiveShareUrl(channel: LiveChannel): String {
        val channelToken = channel.id.trim().ifBlank { slugify(channel.name) }
        val shareId = buildStableShareCode(channelToken)
        return "$WEB_BASE_URL/live/${encodePathComponent(channelToken)}?s=$shareId"
    }

    /**
     * Opens Android's native Share Sheet with an HTTPS NeliPlay web link for a Movie or Series.
     */
    fun shareMediaContent(
        context: Context,
        media: MediaContent,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        resumeSeconds: Long? = null
    ) {
        val shareUrl = buildWatchShareUrl(
            media = media,
            episodeNumber = episodeNumber,
            seasonNumber = seasonNumber,
            resumeSeconds = resumeSeconds
        )
        val epSuffix = if (episodeNumber != null && episodeNumber > 0) {
            if (seasonNumber != null && seasonNumber > 0) " (S${seasonNumber}E${episodeNumber})" else " (Ep $episodeNumber)"
        } else {
            ""
        }
        val shareText = "Watch \"${media.title}$epSuffix\" on NeliPlay:\n$shareUrl"
        launchShareSheet(context, subject = "${media.title} on NeliPlay", text = shareText)
    }

    /**
     * Opens Android's native Share Sheet with an HTTPS NeliPlay web link for a Live TV channel or playing stream.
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
            val syntheticId = channel.seriesId.ifBlank {
                channel.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
            }
            val shareUrl = "$WEB_BASE_URL/watch/${encodePathComponent(syntheticId)}?s=${buildStableShareCode(syntheticId)}"
            launchShareSheet(
                context = context,
                subject = "${channel.name} on NeliPlay",
                text = "Watch \"${channel.name}\" on NeliPlay:\n$shareUrl"
            )
            return
        }

        val shareUrl = buildLiveShareUrl(channel)
        launchShareSheet(
            context = context,
            subject = "${channel.name} Live on NeliPlay",
            text = "Watch ${channel.name} LIVE on NeliPlay:\n$shareUrl"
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
            "short-dramas", "short_dramas", "shorts" -> "Short Drama"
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
                val stream = epObj.optString("streamUrl")
                    .ifBlank { epObj.optString("playbackUrl") }
                    .ifBlank { epObj.optString("url") }
                    .trim()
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
                        name = epObj.optString("title").ifBlank { epObj.optString("name") }
                            .ifBlank { "Episode $episodeNum" },
                        overview = epObj.optString("overview").ifBlank { epObj.optString("description") },
                        stillPath = epObj.optString("stillPath").ifBlank { epObj.optString("thumbnailUrl") }
                            .ifBlank { fallbackPoster },
                        streamUrl = stream,
                        playbackType = inferStreamFormat(stream),
                        runtime = epObj.optInt("runtime", 45).coerceAtLeast(1),
                        subtitleUrl = epObj.optString("subtitleUrl")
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

    private fun decodeUrlComponent(value: String): String {
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }
}
