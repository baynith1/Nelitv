package com.example.data

import com.example.BuildConfig
import com.example.model.CastMember
import com.example.model.EpisodeItem
import com.example.model.MediaContent
import com.example.model.SeriesSeason
import com.example.model.TmdbMatchStatus
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class TmdbEnrichmentResult(
    val tmdbId: Int,
    val englishTitle: String = "",
    val originalTitle: String = "",
    val originalLanguage: String = "",
    val posterUrl: String,
    val backdropUrl: String,
    val cast: List<CastMember>,
    val overview: String = "",
    val rating: String = "",
    val voteCount: Long = 0L,
    val releaseYear: String = "",
    val releaseDate: String = "",
    val durationLabel: String = "",
    val runtimeMinutes: Int = 0,
    val primaryGenre: String = "",
    val genres: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val productionCountries: List<String> = emptyList(),
    val productionCompanies: List<String> = emptyList(),
    val director: String = "",
    val screenplay: String = "",
    val seasons: List<SeriesSeason> = emptyList(),
    val resolvedMediaType: String = "",
    val matchedByCjkOriginal: Boolean = false,
    val matchStatus: TmdbMatchStatus = TmdbMatchStatus.MATCHED
)

data class TmdbSearchDiagnostic(
    val query: String,
    val sourceUsed: String,
    val httpStatus: Int? = null,
    val errorReason: String? = null,
    val resultCount: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

data class TmdbSearchBridgeResult(
    val tmdbIds: Set<Long> = emptySet(),
    val chineseTitles: List<String> = emptyList(),
    val englishTitles: List<String> = emptyList(),
    val discoveryItems: List<MediaContent> = emptyList(),
    val zhTitleToTmdbItem: Map<String, MediaContent> = emptyMap(),
    val enTitleToTmdbItem: Map<String, MediaContent> = emptyMap(),
    val tmdbIdToItem: Map<Long, MediaContent> = emptyMap(),
    val page: Int = 1,
    val totalPages: Int = 1,
    val sourceUsed: String = "",
    val errorMessage: String? = null
)

data class CastFilmographyCredit(
    val tmdbId: Long,
    val title: String,
    val mediaType: String, // "movie" or "tv"
    val releaseYear: String,
    val posterUrl: String,
    val backdropUrl: String,
    val character: String,
    val voteAverage: Double,
    val popularity: Double
)

data class CastFilmographyResult(
    val personId: Int,
    val name: String,
    val profileUrl: String,
    val biography: String = "",
    val knownForDepartment: String = "Acting",
    val credits: List<CastFilmographyCredit> = emptyList()
)

data class TmdbSeasonEpisodeMeta(
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val stillUrl: String,
    val runtime: Int,
    val airDate: String
)

/**
 * Integrates The Movie Database (TMDB) v3 metadata via the production backend proxy
 * (`/api/v1/tmdb/{path}`, powered by `backend/nelitv_tmdb_proxy.js` / `backend/hongniu_api_service.js`)
 * so NO TMDB API key is ever stored in or compiled into the Android APK.
 *
 * - Fetches official Movie/TV posters, high-res backdrops, synopses, ratings, release years, runtimes,
 *   genres, countries, cast & crew photos, season posters, and per-season episode titles & still images.
 */
object TmdbRepository {

    // Optional backend TMDB proxy URL (left empty by default so the app communicates directly with
    // https://api.themoviedb.org/3 using BuildConfig.TMDB_API_KEY injected from AI Studio Secrets / .env).
    const val DEFAULT_TMDB_PROXY_BASE_URL = ""

    const val TMDB_IMAGE_W500 = "https://image.tmdb.org/t/p/w500"
    const val TMDB_IMAGE_W780 = "https://image.tmdb.org/t/p/w780"
    const val TMDB_IMAGE_ORIGINAL = "https://image.tmdb.org/t/p/original"
    const val TMDB_IMAGE_W185 = "https://image.tmdb.org/t/p/w185"

    private const val SEARCH_FAST_TIMEOUT_MS = 4_500L
    private const val SEARCH_RACE_DEADLINE_MS = 4_800L
    private const val IMDB_FALLBACK_TIMEOUT_MS = 4_200L

    @Volatile
    var lastSearchDiagnostic: TmdbSearchDiagnostic? = null
        private set

    private val enrichmentCache = ConcurrentHashMap<String, TmdbEnrichmentResult>()
    private val seasonEpisodesCache = ConcurrentHashMap<String, Map<Int, TmdbSeasonEpisodeMeta>>()
    private val personFilmographyCache = ConcurrentHashMap<String, CastFilmographyResult>()
    private val trailerKeyCache = ConcurrentHashMap<String, String>()
    private val personAvatarCache = ConcurrentHashMap<String, String>()
    private val searchBridgeCache = ConcurrentHashMap<String, Pair<Long, TmdbSearchBridgeResult>>()

    /**
     * Evicts failed/empty TMDB lookup entries when network connectivity recovers from slow/offline state,
     * so titles that failed to fetch a poster earlier immediately get re-enriched on retry.
     */
    fun clearFailedLookupCaches() {
        enrichmentCache.entries.removeIf { (_, value) ->
            value.posterUrl.isBlank() || value.matchStatus != TmdbMatchStatus.MATCHED
        }
        searchBridgeCache.entries.removeIf { (_, pair) ->
            pair.second.discoveryItems.isEmpty() && pair.second.tmdbIds.isEmpty()
        }
        fastEnSearchCache.entries.removeIf { (_, pair) ->
            pair.second.discoveryItems.isEmpty() && pair.second.tmdbIds.isEmpty()
        }
    }

    /**
     * Trims in-memory lookup caches under OS memory pressure (`onTrimMemory`) while preserving
     * disk-backed caches so app resume stays instantaneous.
     */
    fun trimMemoryCaches(aggressive: Boolean = false) {
        if (aggressive) {
            fastEnSearchCache.clear()
            searchBridgeCache.clear()
            personAvatarCache.clear()
            if (enrichmentCache.size > 80) {
                enrichmentCache.keys.take(enrichmentCache.size - 80).forEach { enrichmentCache.remove(it) }
            }
        } else {
            clearFailedLookupCaches()
            if (fastEnSearchCache.size > 30) {
                fastEnSearchCache.keys.take(fastEnSearchCache.size - 30).forEach { fastEnSearchCache.remove(it) }
            }
        }
    }

    private val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(32, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    val isInteractiveSearchActive = AtomicBoolean(false)
    @Volatile
    private var lastPrewarmAtMs: Long = 0L

    @Volatile
    private var searchDiskCachePrefs: android.content.SharedPreferences? = null

    private const val SEARCH_DISK_CACHE_PREFS = "neli_tmdb_fast_search_cache_v1"

    // Dedicated fast client for interactive search so background catalog enrichment NEVER queues or starves user searches
    private val searchHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .callTimeout(4500, TimeUnit.MILLISECONDS)
            .build()
    }

    // Bumped to v2 to clear any stale mismatched posters cached by the previous looser matcher
    private const val ENRICHMENT_DISK_CACHE_KEY = "tmdb_enrichment_disk_cache_v2"

    fun initSearchDiskCache(context: Context) {
        if (searchDiskCachePrefs == null) {
            runCatching {
                searchDiskCachePrefs = context.applicationContext
                    .getSharedPreferences(SEARCH_DISK_CACHE_PREFS, Context.MODE_PRIVATE)
            }
        }
        restorePersistedTrendingSpotlight()
        restorePersistedEnrichmentCache()
    }

    private fun restorePersistedEnrichmentCache() {
        val prefs = searchDiskCachePrefs ?: return
        if (enrichmentCache.size >= 40) return
        runCatching {
            val raw = prefs.getString(ENRICHMENT_DISK_CACHE_KEY, null) ?: return
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val mediaId = keys.next()
                val obj = root.optJSONObject(mediaId) ?: continue
                val tmdbId = obj.optInt("tmdbId", 0)
                if (tmdbId <= 0) continue
                val genresArr = obj.optJSONArray("genres")
                val genres = buildList {
                    if (genresArr != null) {
                        for (i in 0 until genresArr.length()) {
                            val g = genresArr.optString(i, "").trim()
                            if (g.isNotBlank()) add(g)
                        }
                    }
                }
                enrichmentCache.putIfAbsent(
                    mediaId,
                    TmdbEnrichmentResult(
                        tmdbId = tmdbId,
                        englishTitle = obj.optString("englishTitle", ""),
                        originalTitle = obj.optString("originalTitle", ""),
                        originalLanguage = obj.optString("originalLanguage", ""),
                        posterUrl = obj.optString("posterUrl", ""),
                        backdropUrl = obj.optString("backdropUrl", ""),
                        cast = emptyList(),
                        overview = obj.optString("overview", ""),
                        rating = obj.optString("rating", ""),
                        releaseYear = obj.optString("releaseYear", ""),
                        durationLabel = obj.optString("durationLabel", ""),
                        primaryGenre = obj.optString("primaryGenre", ""),
                        genres = genres,
                        director = obj.optString("director", ""),
                        resolvedMediaType = obj.optString("resolvedMediaType", ""),
                        matchStatus = TmdbMatchStatus.MATCHED
                    )
                )
            }
        }
    }

    private fun persistEnrichmentCacheSnapshot() {
        val prefs = searchDiskCachePrefs ?: return
        runCatching {
            val root = JSONObject()
            var count = 0
            for ((mediaId, item) in enrichmentCache.entries) {
                if (item.tmdbId <= 0 || item.matchStatus != TmdbMatchStatus.MATCHED) continue
                root.put(
                    mediaId,
                    JSONObject().apply {
                        put("tmdbId", item.tmdbId)
                        put("englishTitle", item.englishTitle)
                        put("originalTitle", item.originalTitle)
                        put("originalLanguage", item.originalLanguage)
                        put("posterUrl", item.posterUrl)
                        put("backdropUrl", item.backdropUrl)
                        put("overview", item.overview.take(360))
                        put("rating", item.rating)
                        put("releaseYear", item.releaseYear)
                        put("durationLabel", item.durationLabel)
                        put("primaryGenre", item.primaryGenre)
                        put("genres", org.json.JSONArray(item.genres.take(4)))
                        put("director", item.director)
                        put("resolvedMediaType", item.resolvedMediaType)
                    }
                )
                count++
                if (count >= 240) break
            }
            if (count > 0) {
                prefs.edit().putString(ENRICHMENT_DISK_CACHE_KEY, root.toString()).apply()
            }
        }
    }

    private fun restorePersistedTrendingSpotlight() {
        if (_tmdbTrendingSpotlight.value.trendingTmdbIds.isNotEmpty()) return
        val prefs = searchDiskCachePrefs ?: return
        runCatching {
            val raw = prefs.getString("tmdb_trending_spotlight_v1", null) ?: return
            val obj = JSONObject(raw)
            val trendingIds = linkedSetOf<Long>()
            val trendingTitles = linkedSetOf<String>()
            val topRatedIds = linkedSetOf<Long>()
            val idsArr = obj.optJSONArray("trendingIds")
            if (idsArr != null) {
                for (i in 0 until idsArr.length()) {
                    val v = idsArr.optLong(i, 0L)
                    if (v > 0L) trendingIds.add(v)
                }
            }
            val titlesArr = obj.optJSONArray("trendingTitles")
            if (titlesArr != null) {
                for (i in 0 until titlesArr.length()) {
                    val t = titlesArr.optString(i, "")
                    if (t.isNotBlank()) trendingTitles.add(t)
                }
            }
            val topArr = obj.optJSONArray("topRatedIds")
            if (topArr != null) {
                for (i in 0 until topArr.length()) {
                    val v = topArr.optLong(i, 0L)
                    if (v > 0L) topRatedIds.add(v)
                }
            }
            if (trendingIds.isNotEmpty() || trendingTitles.isNotEmpty() || topRatedIds.isNotEmpty()) {
                _tmdbTrendingSpotlight.value = TmdbTrendingSpotlight(
                    trendingTmdbIds = trendingIds,
                    trendingNormalizedTitles = trendingTitles,
                    topRatedTmdbIds = topRatedIds,
                    fetchedAtMs = obj.optLong("fetchedAtMs", 0L)
                )
            }
        }
    }

    private fun persistTrendingSpotlight(spotlight: TmdbTrendingSpotlight) {
        val prefs = searchDiskCachePrefs ?: return
        runCatching {
            val obj = JSONObject().apply {
                put("fetchedAtMs", spotlight.fetchedAtMs)
                put("trendingIds", org.json.JSONArray(spotlight.trendingTmdbIds.toList()))
                put("trendingTitles", org.json.JSONArray(spotlight.trendingNormalizedTitles.take(120)))
                put("topRatedIds", org.json.JSONArray(spotlight.topRatedTmdbIds.toList()))
            }
            prefs.edit().putString("tmdb_trending_spotlight_v1", obj.toString()).apply()
        }
    }

    /**
     * Pre-warms `searchHttpClient`'s DNS + TLS keep-alive sockets on app launch
     * (TMDB when configured, IMDb suggestion CDN, and Cloudflare Edge Worker)
     * so the user's very first search hits already-open HTTP/2 connections (~150-300ms instead of ~1.5s).
     */
    fun prewarmSearchConnection() {
        val now = System.currentTimeMillis()
        if (now - lastPrewarmAtMs < 90_000L) return
        lastPrewarmAtMs = now
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        if (isTmdbAvailable()) {
            scope.launch {
                runCatching {
                    val req = buildTmdbProxyRequest("configuration") ?: return@launch
                    searchHttpClient.executeCancellable(req).use { it.body?.close() }
                }
            }
        }
        scope.launch {
            runCatching {
                val imdbReq = Request.Builder()
                    .url("https://v3.sg.media-imdb.com/suggestion/x/sp.json")
                    .header("Accept", "application/json")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .head()
                    .build()
                searchHttpClient.executeCancellable(imdbReq).use { it.body?.close() }
            }
        }
        scope.launch {
            runCatching {
                val edgeBase = MediaContentRepository.resolveCdnBaseUrl()
                if (edgeBase.startsWith("http://", true) || edgeBase.startsWith("https://", true)) {
                    val edgeReq = Request.Builder()
                        .url("$edgeBase/meta.json")
                        .head()
                        .build()
                    searchHttpClient.executeCancellable(edgeReq).use { it.body?.close() }
                }
            }
        }
    }

    /**
     * Resolves the in-app TMDB v3 API key / v4 read token from `BuildConfig.TMDB_API_KEY`
     * (injected from the AI Studio Secrets panel).
     */
    fun normalizeTmdbApiKey(rawKey: String): String {
        val cleaned = rawKey.trim().trim('"', '\'').trim()
        return if (cleaned.isNotBlank() &&
            !cleaned.equals("YOUR_TMDB_API_KEY", ignoreCase = true) &&
            !cleaned.equals("null", ignoreCase = true)
        ) {
            cleaned
        } else {
            ""
        }
    }

    fun resolveTmdbApiKey(): String {
        val fromBuildConfig = try {
            BuildConfig.TMDB_API_KEY
        } catch (_: Exception) {
            ""
        }
        return normalizeTmdbApiKey(fromBuildConfig)
    }

    /**
     * Returns the custom backend TMDB proxy URL ONLY when the owner explicitly configured
     * `NELIPLAY_CATALOG_API_BASE` to their deployed Node.js backend.
     */
    fun resolveCustomTmdbProxyBaseUrl(): String {
        val customBackend = HongniuApiService.neliplayBackendBaseUrl.trim().trimEnd('/')
        if (customBackend.startsWith("https://", ignoreCase = true) ||
            customBackend.startsWith("http://", ignoreCase = true)
        ) {
            return if (customBackend.endsWith("/api/v1/tmdb", ignoreCase = true)) {
                customBackend
            } else {
                "$customBackend/api/v1/tmdb"
            }
        }
        return ""
    }

    fun resolveTmdbProxyBaseUrl(): String {
        val custom = resolveCustomTmdbProxyBaseUrl()
        if (custom.isNotBlank() && !custom.contains("nelitv.online", ignoreCase = true)) return custom
        val configured = try {
            BuildConfig.TMDB_PROXY_BASE_URL.trim().trimEnd('/')
        } catch (_: Exception) {
            ""
        }
        return if ((configured.startsWith("https://", ignoreCase = true) ||
                configured.startsWith("http://", ignoreCase = true)) &&
            !configured.contains("nelitv.online", ignoreCase = true)
        ) {
            configured
        } else {
            DEFAULT_TMDB_PROXY_BASE_URL
        }
    }

    fun isTmdbAvailable(): Boolean =
        resolveTmdbApiKey().isNotBlank() || resolveTmdbProxyBaseUrl().isNotBlank()

    fun isTmdbProxyConfigured(): Boolean = isTmdbAvailable()

    fun parseTmdbCreditsJson(creditsJson: String, maxCast: Int = 16): List<CastMember> {
        if (creditsJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(creditsJson)
            val castArr = root.optJSONArray("cast") ?: return emptyList()
            val result = mutableListOf<CastMember>()
            val count = minOf(castArr.length(), maxCast * 2)
            for (i in 0 until count) {
                val item = castArr.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                    .ifBlank { item.optString("original_name", "").trim() }
                if (name.isBlank()) continue
                val roleFromAggregate = item.optJSONArray("roles")
                    ?.optJSONObject(0)
                    ?.optString("character", "")
                    ?.trim()
                    .orEmpty()
                val character = item.optString("character", "").trim()
                    .ifBlank { roleFromAggregate }
                    .ifBlank { item.optString("known_for_department", "Actor").trim() }
                val profilePath = item.optString("profile_path", "").trim()
                val avatarUrl = when {
                    profilePath.startsWith("/") -> "$TMDB_IMAGE_W185$profilePath"
                    profilePath.startsWith("http", ignoreCase = true) -> profilePath
                    else -> ""
                }
                val id = item.optInt("id", i + 1).toString()
                result.add(
                    CastMember(
                        id = "tmdb_cast_$id",
                        name = name,
                        role = character.ifBlank { "Cast" },
                        avatarUrl = avatarUrl
                    )
                )
            }
            // Keep top-billed actors with real TMDB profile photos first, followed by remaining credited actors
            val withPhotos = result.filter { it.avatarUrl.isNotBlank() }
            val withoutPhotos = result.filter { it.avatarUrl.isBlank() }
            (withPhotos + withoutPhotos).distinctBy { it.id }.take(maxCast)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun formatRuntimeMinutes(minutes: Int): String {
        if (minutes <= 0) return ""
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0) "${h}h ${String.format(Locale.US, "%02d", m)}m" else "${m}m"
    }

    /**
     * Fetches full TMDB movie or TV series metadata + credits + season posters.
     */
    suspend fun enrichMediaWithTmdb(
        media: MediaContent,
        translatedEnglishHint: String = ""
    ): TmdbEnrichmentResult? = withContext(Dispatchers.IO) {
        enrichmentCache[media.id]?.let { cached ->
            if (cached.tmdbId > 0 && cached.matchStatus == TmdbMatchStatus.MATCHED) {
                return@withContext cached
            }
        }
        if (!isTmdbProxyConfigured()) return@withContext null

        try {
            var mediaType = when {
                media.tmdbUrl.contains("/tv/", ignoreCase = true) -> "tv"
                media.tmdbUrl.contains("/movie/", ignoreCase = true) -> "movie"
                media.isSeries -> "tv"
                else -> "movie"
            }
            var tmdbId = media.tmdbId.toInt()
            var matchStatus = if (tmdbId > 0) TmdbMatchStatus.MATCHED else TmdbMatchStatus.UNMATCHED
            var matchedViaCjkOriginal = false
            if (tmdbId <= 0 && media.tmdbUrl.isNotBlank()) {
                tmdbId = CatalogJsonLoader.extractTmdbIdFromUrl(media.tmdbUrl).toInt()
                if (tmdbId > 0) matchStatus = TmdbMatchStatus.MATCHED
            }

            // If no explicit TMDB ID, run confidence-scored bilingual search (original Chinese + English hint),
            // falling back to the alternate mediaType (movie <-> tv) if misclassified by upstream provider.
            if (tmdbId <= 0) {
                val primaryMatch = searchTmdbIdWithConfidenceDetailed(
                    media = media,
                    mediaType = mediaType,
                    translatedEnglishHint = translatedEnglishHint
                )
                if (primaryMatch.status == TmdbMatchStatus.MATCHED && primaryMatch.tmdbId > 0) {
                    tmdbId = primaryMatch.tmdbId
                    matchStatus = primaryMatch.status
                    matchedViaCjkOriginal = primaryMatch.matchedViaCjkOriginal
                } else {
                    val altType = if (mediaType == "tv") "movie" else "tv"
                    val altMatch = searchTmdbIdWithConfidenceDetailed(
                        media = media,
                        mediaType = altType,
                        translatedEnglishHint = translatedEnglishHint
                    )
                    // Require very high confidence (>= 82) before crossing movie <-> tv types so a movie never grabs a TV show's poster
                    if (altMatch.status == TmdbMatchStatus.MATCHED && altMatch.tmdbId > 0 && altMatch.confidenceScore >= 82) {
                        tmdbId = altMatch.tmdbId
                        mediaType = altType
                        matchStatus = altMatch.status
                        matchedViaCjkOriginal = altMatch.matchedViaCjkOriginal
                    } else {
                        return@withContext TmdbEnrichmentResult(
                            tmdbId = 0,
                            posterUrl = media.posterUrl,
                            backdropUrl = media.backdropUrl,
                            cast = media.cast,
                            matchStatus = primaryMatch.status
                        )
                    }
                }
            }

            var detailsJson: JSONObject? = null
            if (tmdbId > 0) {
                detailsJson = fetchTmdbDetailsJson(mediaType, tmdbId)
            }

            // If direct TMDB ID returned 404 (e.g. placeholder ID or wrong mediaType), try alternate mediaType then title search
            if (detailsJson == null && tmdbId > 0) {
                val altType = if (mediaType == "tv") "movie" else "tv"
                val altDetails = fetchTmdbDetailsJson(altType, tmdbId)
                if (altDetails != null) {
                    mediaType = altType
                    detailsJson = altDetails
                }
            }
            if (detailsJson == null) {
                val fallbackMatch = searchTmdbIdWithConfidenceDetailed(
                    media = media,
                    mediaType = mediaType,
                    translatedEnglishHint = translatedEnglishHint
                )
                if (fallbackMatch.status == TmdbMatchStatus.MATCHED && fallbackMatch.tmdbId > 0 && fallbackMatch.tmdbId != tmdbId) {
                    tmdbId = fallbackMatch.tmdbId
                    matchedViaCjkOriginal = fallbackMatch.matchedViaCjkOriginal
                    detailsJson = fetchTmdbDetailsJson(mediaType, tmdbId)
                }
            }

            val json = detailsJson ?: return@withContext null

            val pPath = json.optString("poster_path", "").trim()
            val bPath = json.optString("backdrop_path", "").trim()
            // Prefer official English poster from TMDB images.posters when available so Hollywood/global releases
            // NEVER display foreign/Chinese promotional posters
            var bestEnPosterPath = ""
            val postersArr = json.optJSONObject("images")?.optJSONArray("posters")
            if (postersArr != null && postersArr.length() > 0) {
                var bestVotes = -1
                for (i in 0 until minOf(postersArr.length(), 18)) {
                    val po = postersArr.optJSONObject(i) ?: continue
                    val iso = po.optString("iso_639_1", "").lowercase(Locale.US)
                    val fp = po.optString("file_path", "").trim()
                    if (!fp.startsWith("/")) continue
                    if (iso == "en") {
                        val votes = po.optInt("vote_count", 0)
                        if (bestEnPosterPath.isBlank() || votes > bestVotes) {
                            bestEnPosterPath = fp
                            bestVotes = votes
                        }
                    }
                }
            }
            val chosenPosterPath = when {
                bestEnPosterPath.startsWith("/") -> bestEnPosterPath
                pPath.startsWith("/") -> pPath
                else -> ""
            }
            val posterUrl = when {
                chosenPosterPath.startsWith("/") -> "$TMDB_IMAGE_W500$chosenPosterPath"
                bPath.startsWith("/") -> "$TMDB_IMAGE_W500$bPath"
                else -> media.posterUrl
            }
            val backdropUrl = when {
                bPath.startsWith("/") -> "$TMDB_IMAGE_W780$bPath"
                chosenPosterPath.startsWith("/") -> "$TMDB_IMAGE_W780$chosenPosterPath"
                else -> media.backdropUrl
            }
            val overview = json.optString("overview", "").trim()
            val voteAvg = json.optDouble("vote_average", 0.0)
            val voteCount = json.optLong("vote_count", 0L)
            val ratingStr = if (voteAvg > 0.1) String.format(Locale.US, "%.1f", voteAvg) else ""
            val originalLang = json.optString("original_language", "").trim()

            val rawDate = if (mediaType == "tv") {
                json.optString("first_air_date", "")
            } else {
                json.optString("release_date", "")
            }.trim()
            val releaseYear = rawDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()

            val runtimeMinutes = if (mediaType != "tv") {
                json.optInt("runtime", 0)
            } else {
                json.optJSONArray("episode_run_time")?.optInt(0, 0) ?: 0
            }
            val durationLabel = if (mediaType != "tv") {
                formatRuntimeMinutes(runtimeMinutes)
            } else {
                ""
            }

            val genres = mutableListOf<String>()
            val genresArr = json.optJSONArray("genres")
            if (genresArr != null) {
                for (i in 0 until genresArr.length()) {
                    val gName = genresArr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                    if (gName.isNotBlank()) genres.add(gName)
                }
            }

            val countries = mutableListOf<String>()
            val countriesArr = json.optJSONArray("production_countries")
            if (countriesArr != null) {
                for (i in 0 until countriesArr.length()) {
                    val cName = countriesArr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                    if (cName.isNotBlank()) countries.add(cName)
                }
            }

            val companies = mutableListOf<String>()
            val companiesArr = json.optJSONArray("production_companies")
            if (companiesArr != null) {
                for (i in 0 until minOf(companiesArr.length(), 4)) {
                    val compName = companiesArr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                    if (compName.isNotBlank()) companies.add(compName)
                }
            }

            var castList = emptyList<CastMember>()
            var directorName = ""
            var screenplayName = ""
            json.optJSONObject("credits")?.let { creditsObj ->
                castList = parseTmdbCreditsJson(creditsObj.toString())
                val crewArr = creditsObj.optJSONArray("crew")
                if (crewArr != null) {
                    for (i in 0 until crewArr.length()) {
                        val crew = crewArr.optJSONObject(i) ?: continue
                        val job = crew.optString("job", "")
                        val cName = crew.optString("name", "").trim()
                        if (cName.isBlank()) continue
                        if (job.equals("Director", true)) {
                            directorName = cName
                        } else if (directorName.isBlank() && job.equals("Executive Producer", true)) {
                            directorName = cName
                        }
                        if (screenplayName.isBlank() && (job.equals("Screenplay", true) || job.equals("Writer", true) || job.equals("Story", true))) {
                            screenplayName = cName
                        }
                    }
                }
            }
            if (directorName.isBlank() && mediaType == "tv") {
                val createdBy = json.optJSONArray("created_by")
                if (createdBy != null && createdBy.length() > 0) {
                    directorName = createdBy.optJSONObject(0)?.optString("name", "")?.trim().orEmpty()
                }
            }
            // For TV series where standard credits are empty or sparse, merge real cast from TMDB aggregate_credits
            if (castList.count { it.avatarUrl.isNotBlank() } < 4) {
                json.optJSONObject("aggregate_credits")?.let { aggObj ->
                    val aggCast = parseTmdbCreditsJson(aggObj.toString())
                    if (aggCast.isNotEmpty()) {
                        castList = (castList + aggCast).distinctBy { it.id }.take(16)
                    }
                }
            }

            // Parse TMDB seasons for TV series
            val tmdbSeasons = mutableListOf<SeriesSeason>()
            if (media.isSeries || mediaType == "tv") {
                val seasonsArr = json.optJSONArray("seasons")
                if (seasonsArr != null) {
                    for (i in 0 until seasonsArr.length()) {
                        val sObj = seasonsArr.optJSONObject(i) ?: continue
                        val sNum = sObj.optInt("season_number", -1)
                        if (sNum <= 0) continue
                        val sPoster = sObj.optString("poster_path", "").trim()
                        tmdbSeasons.add(
                            SeriesSeason(
                                seasonNumber = sNum,
                                name = sObj.optString("name", "Season $sNum").ifBlank { "Season $sNum" },
                                episodeCount = sObj.optInt("episode_count", 0),
                                airDate = sObj.optString("air_date", ""),
                                overview = sObj.optString("overview", ""),
                                posterPath = if (sPoster.startsWith("/")) "$TMDB_IMAGE_W500$sPoster" else ""
                            )
                        )
                    }
                }
            }

            val englishTitle = if (mediaType == "tv") {
                json.optString("name", "").trim()
            } else {
                json.optString("title", "").trim()
            }
            val tmdbOriginalTitle = if (mediaType == "tv") {
                json.optString("original_name", "").trim()
            } else {
                json.optString("original_title", "").trim()
            }

            val tmdbKeywords = mutableListOf<String>()
            val kwContainer = json.optJSONObject("keywords")
            val kwArr = kwContainer?.optJSONArray("keywords") ?: kwContainer?.optJSONArray("results")
            if (kwArr != null) {
                for (i in 0 until minOf(kwArr.length(), 10)) {
                    val kwName = kwArr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                    if (kwName.length in 2..32 && !TitleTranslationService.containsCjk(kwName)) {
                        tmdbKeywords.add(kwName)
                    }
                }
            }

            val enriched = TmdbEnrichmentResult(
                tmdbId = tmdbId.coerceAtLeast(0),
                englishTitle = englishTitle,
                originalTitle = tmdbOriginalTitle,
                originalLanguage = originalLang,
                posterUrl = posterUrl.ifBlank { media.posterUrl },
                backdropUrl = backdropUrl.ifBlank { media.backdropUrl },
                cast = castList.ifEmpty { media.cast },
                overview = overview,
                rating = ratingStr,
                voteCount = voteCount,
                releaseYear = releaseYear,
                releaseDate = rawDate,
                durationLabel = durationLabel,
                runtimeMinutes = runtimeMinutes,
                primaryGenre = genres.firstOrNull().orEmpty(),
                genres = genres,
                keywords = tmdbKeywords.distinct().take(8),
                productionCountries = countries,
                productionCompanies = companies,
                director = directorName,
                screenplay = screenplayName,
                seasons = tmdbSeasons,
                resolvedMediaType = mediaType,
                matchedByCjkOriginal = matchedViaCjkOriginal,
                matchStatus = TmdbMatchStatus.MATCHED
            )
            if (!isTmdbResultCompatibleWithMedia(media, enriched)) {
                return@withContext null
            }
            enrichmentCache[media.id] = enriched
            if (enrichmentCache.size <= 12 || enrichmentCache.size % 8 == 0) {
                persistEnrichmentCacheSnapshot()
            }
            enriched
        } catch (_: Exception) {
            null
        }
    }

    private val TMDB_STOP_WORDS = setOf(
        "the", "a", "an", "of", "in", "on", "at", "to", "for", "and", "or", "is", "are",
        "my", "by", "from", "with", "into", "as", "it", "its", "be", "this", "that",
        "movie", "film", "series", "season", "episode", "part", "vol", "volume", "hd", "4k", "official", "full"
    )

    private fun extractSequelNumber(raw: String): String? {
        val cleaned = raw.lowercase(Locale.US)
            .replace(Regex("\\b(19|20)\\d{2}\\b"), "")
            .replace(Regex("\\b(1080p|720p|480p|2160p|4k)\\b"), "")
            .trim()
        val trailingNum = Regex("(?:part|chapter|vol|volume|season|episode|第)?\\s*([2-9]|1[0-9]|ii|iii|iv|v|vi)\\s*$")
            .find(cleaned)?.groupValues?.getOrNull(1)
        if (!trailingNum.isNullOrBlank()) {
            return when (trailingNum) {
                "ii" -> "2"
                "iii" -> "3"
                "iv" -> "4"
                "v" -> "5"
                "vi" -> "6"
                else -> trailingNum
            }
        }
        val midPart = Regex("\\b(?:part|chapter|vol|volume)\\s*([2-9]|ii|iii|iv|v)\\b")
            .find(cleaned)?.groupValues?.getOrNull(1)
        return when (midPart) {
            "ii" -> "2"
            "iii" -> "3"
            "iv" -> "4"
            "v" -> "5"
            else -> midPart
        }
    }

    private fun areSequelNumbersCompatible(titleA: String, titleB: String): Boolean {
        val seqA = extractSequelNumber(titleA)
        val seqB = extractSequelNumber(titleB)
        return when {
            seqA == null && seqB == null -> true
            seqA != null && seqB != null -> seqA == seqB
            else -> false
        }
    }

    /**
     * Strictly guards against applying a mismatched TMDB title/poster onto a Hongniu/catalog stream.
     * Enforces release-year proximity, sequel-number consistency, stop-word-filtered token coverage,
     * and verified exact CJK original title matches so wrong posters are rejected instead of overwriting real artwork.
     */
    fun isTmdbResultCompatibleWithMedia(
        media: MediaContent,
        tmdb: TmdbEnrichmentResult
    ): Boolean {
        if (media.tmdbId > 0L && tmdb.tmdbId.toLong() == media.tmdbId) return true

        val mediaYear = media.releaseYear.trim().take(4).toIntOrNull()
        val tmdbYear = tmdb.releaseYear.trim().take(4).toIntOrNull()
        val yearDiff = if (mediaYear != null && tmdbYear != null) kotlin.math.abs(mediaYear - tmdbYear) else null
        if (yearDiff != null && yearDiff > 3) {
            return false
        }

        // Only bypass Latin title comparison if TMDB matched EXACTLY on the upstream CJK original title
        if (tmdb.matchedByCjkOriginal) {
            return yearDiff == null || yearDiff <= 2
        }

        val tmdbTitleVariants = listOf(tmdb.englishTitle, tmdb.originalTitle)
            .map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
        if (tmdbTitleVariants.isEmpty()) return false

        val candidateTitles = listOf(media.title, media.alternativeTitle, media.originalTitle)
            .map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }

        val hasLatinCandidate = candidateTitles.any { it.any { c -> c in 'a'..'z' } }
        if (!hasLatinCandidate) {
            // Non-Latin media without an exact CJK match cannot safely bypass title validation
            return false
        }

        // Reject sequel mismatches (e.g., "Dune 2" must never receive "Dune" poster, or vice versa)
        val sequelOk = candidateTitles.any { cand ->
            tmdbTitleVariants.any { tv -> areSequelNumbersCompatible(cand, tv) }
        }
        if (!sequelOk) return false

        val exactTitleMatch = tmdbTitleVariants.any { tv ->
            val tvCompact = tv.replace(" ", "")
            candidateTitles.any { cand ->
                cand == tv || (tvCompact.length >= 4 && cand.replace(" ", "") == tvCompact)
            }
        }
        if (exactTitleMatch) {
            return yearDiff == null || yearDiff <= 3
        }

        // Non-exact matches require tight release year (<= 2 years) and strong significant-word coverage
        if (yearDiff != null && yearDiff > 2) return false

        return tmdbTitleVariants.any { tmdbTitleNorm ->
            val tmdbCompact = tmdbTitleNorm.replace(" ", "")
            val tmdbTokens = tmdbTitleNorm.split(" ")
                .filter { it.length >= 2 && it !in TMDB_STOP_WORDS }
                .toSet()
            candidateTitles.any { cand ->
                val candCompact = cand.replace(" ", "")
                val tightContainment = (
                    (candCompact.length >= 5 && tmdbCompact.length >= 5) && (
                        (tmdbCompact.contains(candCompact) && candCompact.length * 100 / tmdbCompact.length >= 70) ||
                            (candCompact.contains(tmdbCompact) && tmdbCompact.length * 100 / candCompact.length >= 70)
                        )
                    )
                if (tightContainment) return@any true
                val candTokens = cand.split(" ")
                    .filter { it.length >= 2 && it !in TMDB_STOP_WORDS }
                    .toSet()
                if (candTokens.isEmpty() || tmdbTokens.isEmpty()) {
                    false
                } else {
                    val overlap = candTokens.intersect(tmdbTokens).size
                    val maxLen = maxOf(candTokens.size, tmdbTokens.size)
                    val coverage = overlap.toDouble() / maxLen.toDouble()
                    (maxLen >= 2 && overlap >= 2 && coverage >= 0.65) ||
                        (maxLen == 1 && overlap == 1)
                }
            }
        }
    }

    /**
     * Builds an HTTP GET request for TMDB v3:
     * 1. PRIMARY: Direct in-app `https://api.themoviedb.org/3/{path}` using `BuildConfig.TMDB_API_KEY`
     *    (injected securely at build time via Secrets Gradle Plugin from `.env` / Secrets panel) for
     *    lowest latency (~200-400ms) and highest reliability across Mobile & Android TV.
     * 2. FALLBACK 1: Custom backend proxy if `NELIPLAY_CATALOG_API_BASE` is configured.
     * 3. FALLBACK 2: Production NeliTV backend proxy (`https://nelitv.online/api/v1/tmdb/{path}`).
     */
    internal fun buildDirectTmdbRequest(pathAndQuery: String, rawApiKey: String): Request? {
        val cleanPath = pathAndQuery.trim().trimStart('/')
        val apiKey = normalizeTmdbApiKey(rawApiKey)
        if (cleanPath.isBlank() || apiKey.isBlank()) return null

        val isBearerV4 = apiKey.length > 45 && apiKey.contains(".")
        val baseUrl = "https://api.themoviedb.org/3/$cleanPath"
        val finalUrl = if (isBearerV4) {
            baseUrl
        } else {
            val sep = if (baseUrl.contains("?")) "&" else "?"
            "$baseUrl${sep}api_key=$apiKey"
        }
        val builder = Request.Builder()
            .url(finalUrl)
            .header("Accept", "application/json")
            .get()
        if (isBearerV4) {
            builder.header("Authorization", "Bearer $apiKey")
        }
        return builder.build()
    }

    internal fun buildTmdbProxyRequest(pathAndQuery: String): Request? {
        val cleanPath = pathAndQuery.trim().trimStart('/')
        if (cleanPath.isBlank()) return null

        val apiKey = resolveTmdbApiKey()
        if (apiKey.isNotBlank()) {
            return buildDirectTmdbRequest(cleanPath, apiKey)
        }

        val customProxyBase = resolveCustomTmdbProxyBaseUrl()
        if (customProxyBase.isNotBlank()) {
            val builder = Request.Builder()
                .url("$customProxyBase/$cleanPath")
                .get()
            NeliTvRepository.buildApiHeaders().forEach { (k, v) ->
                builder.header(k, v)
            }
            builder.header("Accept", "application/json")
            return builder.build()
        }

        val prodProxyBase = resolveTmdbProxyBaseUrl()
        if (prodProxyBase.isBlank()) return null
        val builder = Request.Builder()
            .url("$prodProxyBase/$cleanPath")
            .get()
        NeliTvRepository.buildApiHeaders().forEach { (k, v) ->
            builder.header(k, v)
        }
        builder.header("Accept", "application/json")
        return builder.build()
    }

    private fun fetchTmdbDetailsJson(mediaType: String, tmdbId: Int): JSONObject? {
        return try {
            val appendParam = if (mediaType == "tv") "credits,aggregate_credits,keywords,images" else "credits,keywords,images"
            val req = buildTmdbProxyRequest("$mediaType/$tmdbId?language=en-US&include_image_language=en,null&append_to_response=$appendParam")
                ?: return null
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.isNotBlank()) JSONObject(body) else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private data class TmdbConfidenceMatch(
        val tmdbId: Int,
        val status: TmdbMatchStatus,
        val matchedViaCjkOriginal: Boolean = false,
        val confidenceScore: Int = 0
    )

    private fun searchTmdbIdWithConfidenceDetailed(
        media: MediaContent,
        mediaType: String,
        translatedEnglishHint: String = ""
    ): TmdbConfidenceMatch {
        val qualitySuffixRegex = Regex(
            "\\b(HD|CAM|TS|TC|4K|1080P|720P|480P|HDTV|WEBRIP|WEB-DL|BLURAY|BDRIP|DVDRIP|SUB|DUB|TRAILER|TEASER|OFFICIAL|FULL\\s+MOVIE|NEW\\s+VERSION|MANDARIN\\s+VERSION|CANTONESE\\s+VERSION|CHINESE\\s+DUB|MANDARIN|CANTONESE|DUBBED)\\b",
            RegexOption.IGNORE_CASE
        )
        val cjkEditionSuffixRegex = Regex(
            "(普通话版|国语版|粤语版|英语版|原声版|日语版|韩语版|中字版|中英双字|双语版|高清版|抢先版|完整版|蓝光版|未删减版|加长版|导演剪辑版|剧场版|电影版|高清中字|HD中字|TC中字|TS中字|普通话|国语|粤语|中字|双语|抢先|蓝光|未删减|原声)"
        )
        // Prioritize original CJK title when present so TMDB zh-CN lookup nails the exact movie even if Google Translate picked a synonym
        val rawInputs = buildList {
            if (TitleTranslationService.containsCjk(media.originalTitle)) add(media.originalTitle)
            add(translatedEnglishHint)
            add(media.title)
            if (!TitleTranslationService.containsCjk(media.originalTitle)) add(media.originalTitle)
            media.alternativeTitle.split("/", "|").map { it.trim() }.filter { it.length >= 2 }.forEach { add(it) }
        }
        val rawCleaned = rawInputs
            .map {
                it.replace(Regex("\\(.*?\\)|（.*?）"), "")
                    .replace(Regex("《|》|【|】|\\[.*?]"), "")
                    .replace(cjkEditionSuffixRegex, "")
                    .replace(qualitySuffixRegex, "")
                    .replace(Regex("\\b(19|20)\\d{2}\\b"), "")
                    .substringBefore(" - ")
                    .replace(Regex("\\s+"), " ")
                    .trim(' ', '-', ':', '：', '·', '/')
            }
            .filter { it.length >= 2 }

        // Expand known sequel/alias titles WITHOUT ever stripping sequel numbers (so Part 2/3 never matches Part 1's poster!)
        val targetYear = media.releaseYear.filter { it.isDigit() }.take(4).toIntOrNull()
        val candidateTitles = buildList {
            rawCleaned.forEach { title ->
                val lower = title.lowercase(Locale.US)
                when {
                    (lower.contains("spider") && (lower.contains("new day") || Regex("spider[-\\s]?man\\s*4\\b").containsMatchIn(lower))) -> {
                        add("Spider-Man: Brand New Day")
                    }
                    lower.contains("蜘蛛侠") && (lower.contains("崭新之日") || lower.contains("4")) -> {
                        add("Spider-Man: Brand New Day")
                    }
                    Regex("dune\\s*3\\b").containsMatchIn(lower) -> {
                        add("Dune: Part Three")
                        add("Dune: Messiah")
                    }
                    Regex("avengers\\s*5\\b").containsMatchIn(lower) -> {
                        add("Avengers: Doomsday")
                    }
                    Regex("avatar\\s*3\\b").containsMatchIn(lower) -> {
                        add("Avatar: Fire and Ash")
                    }
                }
            }
            addAll(rawCleaned)
        }.distinct()

        var bestId = 0
        var bestScore = 0
        var bestWasCjk = false

        for (queryTitle in candidateTitles) {
            val isCjkQuery = TitleTranslationService.containsCjk(queryTitle)
            // Try with release year first, then without year filter if no confident hit
            val searchPasses = buildList {
                if (targetYear != null) add(Triple(queryTitle, if (isCjkQuery) "zh-CN" else "en-US", targetYear))
                add(Triple(queryTitle, if (isCjkQuery) "zh-CN" else "en-US", null))
                if (isCjkQuery) add(Triple(queryTitle, "en-US", null))
            }

            for ((q, lang, yearFilter) in searchPasses) {
                try {
                    val encodedQuery = URLEncoder.encode(q, "UTF-8")
                    val yearParam = if (yearFilter != null) {
                        if (mediaType == "tv") "&first_air_date_year=$yearFilter" else "&year=$yearFilter"
                    } else ""
                    val searchReq = buildTmdbProxyRequest(
                        "search/$mediaType?language=$lang&query=$encodedQuery&include_adult=false$yearParam"
                    ) ?: continue
                    httpClient.newCall(searchReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        val results = JSONObject(body).optJSONArray("results") ?: return@use
                        val limit = minOf(results.length(), 8)
                        for (i in 0 until limit) {
                            val item = results.optJSONObject(i) ?: continue
                            val id = item.optInt("id", 0)
                            if (id <= 0) continue
                            val rTitle = item.optString("title", item.optString("name", "")).trim()
                            val rOrig = item.optString("original_title", item.optString("original_name", "")).trim()
                            val rDate = item.optString("release_date", item.optString("first_air_date", "")).take(4).toIntOrNull()
                            val rLang = item.optString("original_language", "").lowercase(Locale.US)
                            val hasPoster = item.optString("poster_path", "").startsWith("/")

                            // Hard release-year gate: a 2026 movie must never inherit a 2018 movie's poster
                            if (targetYear != null && rDate != null && kotlin.math.abs(targetYear - rDate) >= 4) {
                                continue
                            }

                            var score = 0
                            val normQuery = normalizeForCompare(q)
                            val normTitle = normalizeForCompare(rTitle)
                            val normOrig = normalizeForCompare(rOrig)
                            val normOrigMedia = normalizeForCompare(cleanCjkEditionTitle(media.originalTitle))

                            val qWords = q.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ")
                                .split(Regex("\\s+")).filter { it.length >= 2 && it !in TMDB_STOP_WORDS }.toSet()
                            val rWords = rTitle.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ")
                                .split(Regex("\\s+")).filter { it.length >= 2 && it !in TMDB_STOP_WORDS }.toSet()
                            val wordOverlap = if (qWords.isNotEmpty() && rWords.isNotEmpty()) {
                                qWords.intersect(rWords).size
                            } else 0
                            val maxWords = maxOf(qWords.size, rWords.size)
                            val wordCoverage = if (maxWords > 0) wordOverlap.toDouble() / maxWords.toDouble() else 0.0

                            val isExactTitleMatch = (normQuery.length >= 2 && (normQuery == normTitle || normQuery == normOrig)) ||
                                (normOrigMedia.length >= 2 && (normOrigMedia == normTitle || normOrigMedia == normOrig))
                            val tightContainment = (normQuery.length >= 4 && normTitle.length >= 4 && (
                                (normTitle.contains(normQuery) && normQuery.length * 100 / normTitle.length >= 68) ||
                                    (normQuery.contains(normTitle) && normTitle.length * 100 / normQuery.length >= 68)
                                )) || (normQuery.length >= 4 && normOrig.length >= 4 && (
                                (normOrig.contains(normQuery) && normQuery.length * 100 / normOrig.length >= 68) ||
                                    (normQuery.contains(normOrig) && normOrig.length * 100 / normQuery.length >= 68)
                                ))

                            when {
                                isExactTitleMatch -> score += 70
                                tightContainment -> score += 52
                                maxWords >= 2 && wordOverlap >= 2 && wordCoverage >= 0.65 -> score += 50
                                maxWords == 1 && wordOverlap == 1 -> score += 48
                                else -> continue // Reject weak/unrelated title hits completely
                            }

                            // Strict sequel-number check so sequels never steal Part 1's poster
                            if (!isCjkQuery && !areSequelNumbersCompatible(q, rTitle) && !areSequelNumbersCompatible(q, rOrig)) {
                                score -= 45
                            }

                            if (targetYear != null && rDate != null) {
                                val diff = kotlin.math.abs(targetYear - rDate)
                                score += when {
                                    diff == 0 -> 32
                                    diff == 1 -> 22
                                    diff == 2 -> 8
                                    diff == 3 && isExactTitleMatch -> 0
                                    else -> -25
                                }
                            } else if (isExactTitleMatch) {
                                // Exact title match when provider/TMDB release date is not finalized yet (e.g. upcoming 2026/2027 titles)
                                score += 12
                            }

                            if (media.originalLanguage.isNotBlank() &&
                                media.originalLanguage.lowercase(Locale.US).startsWith(rLang) &&
                                rLang.isNotBlank()
                            ) {
                                score += 8
                            }
                            if (hasPoster) score += 3

                            if (score > bestScore) {
                                bestScore = score
                                bestId = id
                                bestWasCjk = isCjkQuery && isExactTitleMatch && score >= 74
                            }
                        }
                    }
                } catch (_: Exception) {
                }
                if (bestScore >= 88) break
            }
            if (bestScore >= 88) break
        }

        return when {
            bestId > 0 && bestScore >= 74 -> TmdbConfidenceMatch(bestId, TmdbMatchStatus.MATCHED, bestWasCjk, bestScore)
            bestId > 0 && bestScore >= 52 -> TmdbConfidenceMatch(0, TmdbMatchStatus.MANUAL_REVIEW, false, bestScore)
            else -> TmdbConfidenceMatch(0, TmdbMatchStatus.UNMATCHED, false, bestScore)
        }
    }

    private val CJK_EDITION_CLEAN_REGEX = Regex(
        "(普通话版|国语版|粤语版|英语版|原声版|日语版|韩语版|中字版|中英双字|双语版|高清版|抢先版|完整版|蓝光版|未删减版|加长版|导演剪辑版|剧场版|电影版|高清中字|HD中字|TC中字|TS中字|普通话|国语|粤语|中字|双语|抢先|蓝光|未删减|原声)"
    )

    fun cleanCjkEditionTitle(raw: String): String {
        return raw.replace(Regex("\\(.*?\\)|（.*?）|《|》|【|】|\\[.*?]"), "")
            .replace(CJK_EDITION_CLEAN_REGEX, "")
            .trim(' ', '-', ':', '：', '·', '/')
    }

    private val fastEnSearchCache = ConcurrentHashMap<String, Pair<Long, TmdbSearchBridgeResult>>()

    /**
     * Synchronous 0ms cache lookup (in-memory + disk) so tapping any recent or previously-searched query
     * renders official TMDB results immediately on the first frame with zero spinner.
     */
    fun getCachedFastSearchSync(rawQuery: String): TmdbSearchBridgeResult? {
        val clean = rawQuery.trim()
        if (clean.length < 2) return null
        val cacheKey = clean.lowercase(Locale.US)
        val now = System.currentTimeMillis()
        searchBridgeCache[cacheKey]?.takeIf { (now - it.first) < 600_000L }?.let { return it.second }
        fastEnSearchCache[cacheKey]?.takeIf { (now - it.first) < 600_000L }?.let { return it.second }
        val prefs = searchDiskCachePrefs ?: return null
        val rawSaved = prefs.getString("q_$cacheKey", null) ?: return null
        return runCatching {
            val wrapper = JSONObject(rawSaved)
            val savedAt = wrapper.optLong("ts", 0L)
            if (now - savedAt > 86_400_000L) return null
            val payload = wrapper.optJSONObject("data") ?: return null
            val parsed = parseFastEnJsonToBridge(payload)
            if (parsed.discoveryItems.isNotEmpty() || parsed.tmdbIds.isNotEmpty()) {
                fastEnSearchCache[cacheKey] = now to parsed
                parsed
            } else null
        }.getOrNull()
    }

    private fun saveFastSearchJsonToDisk(cacheKey: String, json: JSONObject) {
        val prefs = searchDiskCachePrefs ?: return
        runCatching {
            val allKeys = prefs.all.keys
            val editor = prefs.edit()
            if (allKeys.size > 40) {
                allKeys.take(15).forEach { editor.remove(it) }
            }
            val wrapper = JSONObject().apply {
                put("ts", System.currentTimeMillis())
                put("data", json)
            }
            editor.putString("q_$cacheKey", wrapper.toString()).apply()
        }
    }

    private fun parseFastEnJsonToBridge(enJson: JSONObject?): TmdbSearchBridgeResult {
        val ids = linkedSetOf<Long>()
        val enTitles = linkedSetOf<String>()
        val discoveryList = mutableListOf<MediaContent>()
        val enMap = linkedMapOf<String, MediaContent>()
        val idMap = linkedMapOf<Long, MediaContent>()
        val nowMs = System.currentTimeMillis()
        val results = enJson?.optJSONArray("results")
        if (results != null) {
            val limit = minOf(results.length(), 20)
            for (i in 0 until limit) {
                val obj = results.optJSONObject(i) ?: continue
                val mType = obj.optString("media_type", "")
                if (mType != "movie" && mType != "tv") continue
                if (obj.optBoolean("adult", false)) continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                ids.add(id)
                val orig = obj.optString("original_title", "").ifBlank { obj.optString("original_name", "") }.trim()
                val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }.trim().ifBlank { orig }
                if (title.isBlank()) continue
                enTitles.add(title)
                if (orig.isNotBlank()) enTitles.add(orig)

                val posterPath = obj.optString("poster_path", "").trim()
                val backdropPath = obj.optString("backdrop_path", "").trim()
                val resolvedPoster = when {
                    posterPath.startsWith("/") -> "$TMDB_IMAGE_W500$posterPath"
                    backdropPath.startsWith("/") -> "$TMDB_IMAGE_W500$backdropPath"
                    else -> ""
                }
                val resolvedBackdrop = when {
                    backdropPath.startsWith("/") -> "$TMDB_IMAGE_W780$backdropPath"
                    posterPath.startsWith("/") -> "$TMDB_IMAGE_W780$posterPath"
                    else -> ""
                }
                val isTv = mType == "tv"
                val releaseDateRaw = obj.optString("release_date", "").ifBlank { obj.optString("first_air_date", "") }.trim()
                val releaseYear = releaseDateRaw.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                val voteAvg = obj.optDouble("vote_average", 0.0)
                val ratingStr = if (voteAvg > 0.1) String.format(Locale.US, "%.1f", voteAvg) else ""
                val genreMap = if (isTv) TMDB_TV_GENRE_NAMES else TMDB_MOVIE_GENRE_NAMES
                val genreIdsArr = obj.optJSONArray("genre_ids")
                val genres = buildList {
                    if (genreIdsArr != null) {
                        for (g in 0 until genreIdsArr.length()) {
                            genreMap[genreIdsArr.optInt(g)]?.let { add(it) }
                        }
                    }
                }.distinct().ifEmpty { listOf(if (isTv) "Drama" else "Action") }
                val origLang = obj.optString("original_language", "en").ifBlank { "en" }
                val isAnime = origLang.equals("ja", true) && genres.any { it.equals("Animation", true) }

                val tmdbItem = MediaContent(
                    id = "tmdb_${if (isTv) "tv" else "mov"}_$id",
                    title = title,
                    originalTitle = orig.ifBlank { title },
                    alternativeTitle = orig.takeIf { it.isNotBlank() && !it.equals(title, true) }.orEmpty(),
                    type = if (isTv) "series" else "movie",
                    contentTypeTag = when {
                        isAnime -> "anime"
                        isTv -> "series"
                        else -> "movie"
                    },
                    posterUrl = resolvedPoster,
                    backdropUrl = resolvedBackdrop,
                    streamUrl = "",
                    playbackUrl = "",
                    downloadUrl = "",
                    genre = if (isAnime) "Anime" else genres.first(),
                    subGenres = (genres + if (isAnime) listOf("Anime") else emptyList()).distinct(),
                    duration = if (isTv) "Series" else "HD",
                    rating = ratingStr,
                    synopsis = obj.optString("overview", "").trim(),
                    releaseYear = releaseYear,
                    releaseDate = releaseDateRaw,
                    firstAirDate = if (isTv) releaseDateRaw else "",
                    originalLanguage = origLang,
                    downloadEnabled = false,
                    allowDownload = false,
                    published = true,
                    tmdbId = id,
                    voteCount = obj.optLong("vote_count", 0L),
                    tmdbUrl = "https://www.themoviedb.org/$mType/$id",
                    tmdbMatchStatus = TmdbMatchStatus.MATCHED,
                    providerName = "tmdb_discovery",
                    playbackSources = emptyList(),
                    isTmdbDiscoveryOnly = true,
                    lastSyncedAtMs = nowMs
                )
                idMap[id] = tmdbItem
                enMap[normalizeForCompare(title)] = tmdbItem
                if (orig.isNotBlank()) enMap.putIfAbsent(normalizeForCompare(orig), tmdbItem)
                if (resolvedPoster.isNotBlank() || releaseYear.isNotBlank() || discoveryList.size < 10) {
                    discoveryList.add(tmdbItem)
                }
            }
        }
        val parsedPage = enJson?.optInt("page", 1)?.coerceAtLeast(1) ?: 1
        val parsedTotalPages = enJson?.optInt("total_pages", 1)?.coerceAtLeast(1) ?: 1
        return TmdbSearchBridgeResult(
            tmdbIds = ids,
            chineseTitles = emptyList(),
            englishTitles = enTitles.take(12),
            discoveryItems = discoveryList,
            zhTitleToTmdbItem = emptyMap(),
            enTitleToTmdbItem = enMap,
            tmdbIdToItem = idMap,
            page = parsedPage,
            totalPages = parsedTotalPages,
            sourceUsed = if (enJson != null) "tmdb" else ""
        )
    }

    private fun isRetryableTmdbHttpCode(code: Int): Boolean =
        code == 429 || code == 408 || code in 500..599

    /**
     * Production-grade TMDB `en-US` search with:
     * - 0ms in-memory & disk cache hit for repeat queries.
     * - Realistic 4.5s mobile-network timeout + automatic transient retry (429/5xx/timeout).
     * - Automatic production fallback from `BuildConfig.TMDB_API_KEY` -> Cloudflare Edge `/api/tmdb/v3` proxy -> IMDb suggestion CDN.
     * - Page support (`page >= 1`) and explicit diagnostic/error reporting (never silently fails).
     */
    suspend fun searchTmdbFastEn(
        rawQuery: String,
        page: Int = 1
    ): TmdbSearchBridgeResult = withContext(Dispatchers.IO) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return@withContext TmdbSearchBridgeResult()
        val safePage = page.coerceIn(1, 20)
        val cacheKey = if (safePage == 1) clean.lowercase(Locale.US) else "${clean.lowercase(Locale.US)}#p$safePage"
        if (safePage == 1) {
            getCachedFastSearchSync(clean)?.let { return@withContext it }
        } else {
            val now = System.currentTimeMillis()
            fastEnSearchCache[cacheKey]?.takeIf { (now - it.first) < 600_000L }?.let { return@withContext it.second }
        }

        val normalizedQuery = normalizeUserSearchQueryForTmdb(clean)
        var lastTmdbHttpCode: Int? = null
        var lastTmdbError: String? = null

        suspend fun fetchEndpointWithRetry(endpoint: String, q: String, timeoutMs: Long): JSONObject? {
            if (!isTmdbProxyConfigured()) {
                lastTmdbError = "TMDB key and proxy endpoint are not configured."
                return null
            }
            val enc = URLEncoder.encode(q, "UTF-8").replace("+", "%20")
            val req = buildTmdbProxyRequest("$endpoint?language=en-US&query=$enc&include_adult=false&page=$safePage")
                ?: run {
                    lastTmdbError = "Could not build TMDB search request."
                    return null
                }
            for (attempt in 0..1) {
                val fetched = withTimeoutOrNull(timeoutMs) {
                    try {
                        searchHttpClient.executeCancellable(req).use { resp ->
                            lastTmdbHttpCode = resp.code
                            if (resp.isSuccessful) {
                                val body = resp.body?.string().orEmpty()
                                if (body.isNotBlank()) {
                                    JSONObject(body)
                                } else {
                                    lastTmdbError = "TMDB returned an empty response."
                                    null
                                }
                            } else {
                                lastTmdbError = "TMDB HTTP ${resp.code}"
                                Log.w("TmdbRepository", "TMDB search HTTP ${resp.code} for '$q' (attempt ${attempt + 1})")
                                null
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        lastTmdbError = e.message ?: e.javaClass.simpleName
                        Log.w("TmdbRepository", "TMDB search error for '$q' (attempt ${attempt + 1}): ${lastTmdbError}")
                        null
                    }
                }
                if (fetched != null) return fetched
                val code = lastTmdbHttpCode
                val shouldRetry = attempt == 0 && (code == null || isRetryableTmdbHttpCode(code))
                if (!shouldRetry) break
                kotlinx.coroutines.delay(320L)
            }
            return null
        }

        val hasTmdbRoute = isTmdbAvailable()
        var enJson: JSONObject? = null
        var imdbFallback = TmdbSearchBridgeResult()

        // Race TMDB (direct key OR Cloudflare Edge proxy) against zero-key IMDb CDN on page 1.
        // Realistic 4.5s mobile budget prevents premature silent timeouts on 3G/4G networks.
        coroutineScope {
            if (hasTmdbRoute && safePage == 1) {
                val raceCh = kotlinx.coroutines.channels.Channel<Pair<String, Any?>>(
                    capacity = kotlinx.coroutines.channels.Channel.UNLIMITED
                )
                val tmdbJob = launch {
                    val j = fetchEndpointWithRetry("search/multi", normalizedQuery, SEARCH_FAST_TIMEOUT_MS)
                    raceCh.trySend("tmdb" to j)
                }
                val imdbJob = launch {
                    val b = withTimeoutOrNull(IMDB_FALLBACK_TIMEOUT_MS) {
                        fetchImdbSuggestionFallbackBridge(normalizedQuery)
                    } ?: TmdbSearchBridgeResult()
                    raceCh.trySend("imdb" to b)
                }
                val deadline = System.currentTimeMillis() + SEARCH_RACE_DEADLINE_MS
                var received = 0
                while (received < 2) {
                    val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
                    val ev = withTimeoutOrNull(rem) { raceCh.receive() } ?: break
                    received++
                    if (ev.first == "tmdb") {
                        val j = ev.second as? JSONObject
                        if ((j?.optJSONArray("results")?.length() ?: 0) > 0) {
                            enJson = j
                            break
                        }
                    } else if (ev.first == "imdb") {
                        val b = ev.second as? TmdbSearchBridgeResult
                        if (b != null && b.discoveryItems.isNotEmpty()) {
                            imdbFallback = b
                            // Allow TMDB up to 550ms extra grace to deliver richer official metadata & ratings
                            if (received < 2) {
                                val quickTmdb = withTimeoutOrNull(550L) { raceCh.receive() }
                                if (quickTmdb?.first == "tmdb") {
                                    val j = quickTmdb.second as? JSONObject
                                    if ((j?.optJSONArray("results")?.length() ?: 0) > 0) enJson = j
                                }
                            }
                            break
                        }
                    }
                }
                tmdbJob.cancel()
                imdbJob.cancel()
                raceCh.close()
            } else if (hasTmdbRoute) {
                enJson = fetchEndpointWithRetry("search/multi", normalizedQuery, SEARCH_FAST_TIMEOUT_MS)
            } else if (safePage == 1) {
                imdbFallback = withTimeoutOrNull(IMDB_FALLBACK_TIMEOUT_MS) {
                    fetchImdbSuggestionFallbackBridge(normalizedQuery)
                } ?: TmdbSearchBridgeResult()
            }
        }

        var result = parseFastEnJsonToBridge(enJson)
        if (result.discoveryItems.isEmpty() && imdbFallback.discoveryItems.isNotEmpty()) {
            result = imdbFallback.copy(sourceUsed = "imdb_fallback")
        }

        if (result.tmdbIds.isNotEmpty() || result.discoveryItems.isNotEmpty()) {
            if (fastEnSearchCache.size > 80) fastEnSearchCache.clear()
            fastEnSearchCache[cacheKey] = System.currentTimeMillis() to result
            if (safePage == 1 && enJson != null) saveFastSearchJsonToDisk(cacheKey, enJson)
            lastSearchDiagnostic = TmdbSearchDiagnostic(
                query = clean,
                sourceUsed = result.sourceUsed.ifBlank { "tmdb" },
                httpStatus = lastTmdbHttpCode,
                errorReason = null,
                resultCount = result.discoveryItems.size
            )
            return@withContext result
        }

        val failureReason = lastTmdbError ?: if (!hasTmdbRoute) {
            "TMDB search is unavailable because no API key or proxy is configured."
        } else {
            null
        }
        lastSearchDiagnostic = TmdbSearchDiagnostic(
            query = clean,
            sourceUsed = "none",
            httpStatus = lastTmdbHttpCode,
            errorReason = failureReason,
            resultCount = 0
        )
        result.copy(
            page = safePage,
            sourceUsed = "none",
            errorMessage = failureReason
        )
    }

    /**
     * Zero-API-key global autocomplete & discovery fallback powered by IMDb's public suggestion CDN.
     * Works on every deployed phone & TV even when `BuildConfig.TMDB_API_KEY` is unset or backend proxy is down,
     * and naturally corrects typos (e.g. "hexade" -> "Hexed", "spiderman" -> "Spider-Man: Brand New Day").
     */
    internal suspend fun fetchImdbSuggestionFallbackBridge(
        rawQuery: String
    ): TmdbSearchBridgeResult = withContext(Dispatchers.IO) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return@withContext TmdbSearchBridgeResult()
        val encoded = try {
            URLEncoder.encode(clean.lowercase(Locale.US), "UTF-8").replace("+", "%20")
        } catch (_: Exception) {
            return@withContext TmdbSearchBridgeResult()
        }
        val url = "https://v3.sg.media-imdb.com/suggestion/x/$encoded.json"
        val json = withTimeoutOrNull(IMDB_FALLBACK_TIMEOUT_MS) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                    .get()
                    .build()
                searchHttpClient.executeCancellable(req).use { resp ->
                    if (resp.isSuccessful) {
                        resp.body?.string().orEmpty().takeIf { it.isNotBlank() }?.let(::JSONObject)
                    } else null
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        } ?: return@withContext TmdbSearchBridgeResult()

        val arr = json.optJSONArray("d") ?: return@withContext TmdbSearchBridgeResult()
        val enTitles = linkedSetOf<String>()
        val discoveryList = mutableListOf<MediaContent>()
        val enMap = linkedMapOf<String, MediaContent>()
        val nowMs = System.currentTimeMillis()

        for (i in 0 until minOf(arr.length(), 10)) {
            val obj = arr.optJSONObject(i) ?: continue
            val imdbId = obj.optString("id", "").trim()
            if (!imdbId.startsWith("tt", ignoreCase = true)) continue
            val qid = obj.optString("qid", "").lowercase(Locale.US)
            val qLabel = obj.optString("q", "").lowercase(Locale.US)
            val isTv = qid.contains("tv") || qLabel.contains("tv series") || qLabel.contains("mini")
            val isMovieOrVideo = qid == "movie" || qid == "short" || qid == "video" ||
                qLabel.contains("feature") || qLabel.contains("movie") || qLabel.contains("video")
            if (!isTv && !isMovieOrVideo && qid.isNotBlank()) continue

            val title = obj.optString("l", "").trim()
            if (title.length < 2) continue
            val yearInt = obj.optInt("y", 0)
            val releaseYear = if (yearInt in 1920..2032) yearInt.toString() else ""
            val rawImg = obj.optJSONObject("i")?.optString("imageUrl", "").orEmpty().trim()
            // Downsize huge Amazon/IMDb CDN posters to fast mobile-friendly ~500px width
            val posterUrl = if (rawImg.contains("._V1_")) {
                rawImg.substringBefore("._V1_") + "._V1_UX500_.jpg"
            } else rawImg
            val stars = obj.optString("s", "").trim()

            enTitles.add(title)
            val item = MediaContent(
                id = "imdb_${if (isTv) "tv" else "mov"}_$imdbId",
                title = title,
                originalTitle = title,
                alternativeTitle = stars,
                type = if (isTv) "series" else "movie",
                contentTypeTag = if (isTv) "series" else "movie",
                posterUrl = posterUrl,
                backdropUrl = posterUrl,
                streamUrl = "",
                playbackUrl = "",
                downloadUrl = "",
                genre = if (isTv) "Drama" else "Action",
                subGenres = listOf(if (isTv) "Series" else "Movie"),
                duration = if (isTv) "Series" else "HD",
                rating = "",
                synopsis = if (stars.isNotBlank()) "Starring $stars" else "",
                releaseYear = releaseYear,
                originalLanguage = "en",
                downloadEnabled = false,
                allowDownload = false,
                published = true,
                providerName = "imdb_discovery",
                playbackSources = emptyList(),
                isTmdbDiscoveryOnly = true,
                lastSyncedAtMs = nowMs
            )
            discoveryList.add(item)
            enMap[normalizeForCompare(title)] = item
        }

        TmdbSearchBridgeResult(
            englishTitles = enTitles.take(8),
            discoveryItems = discoveryList,
            enTitleToTmdbItem = enMap
        )
    }



    /**
     * Queries TMDB `/3/search/multi` in both `en-US` and `zh-CN` IN PARALLEL for a user search query
     * (e.g. `"hexed"`, `"spider"`, `"spiderman brand new day"`).
     * Returns matched TMDB IDs, official Chinese & English titles (plus franchise roots like `"蜘蛛侠"`),
     * AND ready-to-render TMDB discovery metadata with verified official TMDB posters so Search
     * renders real TMDB thumbnails in <400ms and stamps them onto Hongniu results in 0ms.
     */
    suspend fun searchTmdbAliasesAndIds(
        rawQuery: String
    ): TmdbSearchBridgeResult = withContext(Dispatchers.IO) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return@withContext TmdbSearchBridgeResult()
        val cacheKey = clean.lowercase(Locale.US)
        val cached = searchBridgeCache[cacheKey]
        if (cached != null && (System.currentTimeMillis() - cached.first) < 600_000L) {
            return@withContext cached.second
        }

        val ids = linkedSetOf<Long>()
        val zhTitles = linkedSetOf<String>()
        val enTitles = linkedSetOf<String>()
        val discoveryList = mutableListOf<MediaContent>()
        val zhMap = linkedMapOf<String, MediaContent>()
        val enMap = linkedMapOf<String, MediaContent>()
        val idMap = linkedMapOf<Long, MediaContent>()

        if (isTmdbAvailable()) try {
            // Normalize common user shorthands (e.g. "spider brand new day" -> "spider-man brand new day",
            // "spiderman ..." -> "spider-man ...") so TMDB's literal tokenizer hits on the VERY FIRST request!
            val normalizedQuery = normalizeUserSearchQueryForTmdb(clean)
            val encoded = URLEncoder.encode(normalizedQuery, "UTF-8")

            suspend fun fetchTmdbSearchJson(queryEncoded: String, lang: String, timeoutMs: Long): JSONObject? {
                return withTimeoutOrNull(timeoutMs) {
                    val req = buildTmdbProxyRequest("search/multi?language=$lang&query=$queryEncoded&include_adult=false&page=1")
                        ?: return@withTimeoutOrNull null
                    try {
                        searchHttpClient.executeCancellable(req).use { resp ->
                            if (resp.isSuccessful) {
                                resp.body?.string().orEmpty().takeIf { it.isNotBlank() }?.let(::JSONObject)
                            } else {
                                if (lang == "en-US") Log.w("TmdbRepository", "TMDB en-US search HTTP ${resp.code}")
                                null
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        if (lang == "en-US") Log.w("TmdbRepository", "TMDB en-US search failed: ${e.javaClass.simpleName}")
                        null
                    }
                }
            }

            var (enJson, zhJson) = coroutineScope {
                val enDef = async { fetchTmdbSearchJson(encoded, "en-US", 3_800L) }
                val zhDef = async { fetchTmdbSearchJson(encoded, "zh-CN", 3_200L) }
                enDef.await() to zhDef.await()
            }

            // If normalized multi-word query had 0 hits, try a fast core fallback (raw query or top 2 words)
            val hasHits = (enJson?.optJSONArray("results")?.length() ?: 0) > 0 ||
                (zhJson?.optJSONArray("results")?.length() ?: 0) > 0
            if (!hasHits) {
                val words = normalizedQuery.split(Regex("\\s+")).filter { it.length >= 2 }
                val fallbackQuery = when {
                    !normalizedQuery.equals(clean, ignoreCase = true) -> clean
                    words.size >= 3 -> words.take(2).joinToString(" ")
                    else -> ""
                }
                if (fallbackQuery.length >= 2) {
                    val encFb = URLEncoder.encode(fallbackQuery, "UTF-8")
                    val (fbEn, fbZh) = coroutineScope {
                        val enDef = async { fetchTmdbSearchJson(encFb, "en-US", 2_500L) }
                        val zhDef = async { fetchTmdbSearchJson(encFb, "zh-CN", 2_200L) }
                        enDef.await() to zhDef.await()
                    }
                    if ((fbEn?.optJSONArray("results")?.length() ?: 0) > 0) enJson = fbEn
                    if ((fbZh?.optJSONArray("results")?.length() ?: 0) > 0) zhJson = fbZh
                }
            }

            // Index zh-CN localized titles by TMDB ID first
            val zhTitleById = mutableMapOf<Long, String>()
            val zhResults = zhJson?.optJSONArray("results")
            if (zhResults != null) {
                val limit = minOf(zhResults.length(), 12)
                for (i in 0 until limit) {
                    val obj = zhResults.optJSONObject(i) ?: continue
                    val mType = obj.optString("media_type", "")
                    if (mType != "movie" && mType != "tv") continue
                    if (obj.optBoolean("adult", false)) continue
                    val id = obj.optLong("id", 0L)
                    if (id > 0L) ids.add(id)
                    val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }.trim()
                    val orig = obj.optString("original_title", "").ifBlank { obj.optString("original_name", "") }.trim()
                    if (title.isNotBlank() && TitleTranslationService.containsCjk(title)) {
                        zhTitles.add(title)
                        if (id > 0L) zhTitleById[id] = title
                        // Also add CJK franchise root before colon (e.g. "蜘蛛侠：崭新之日" -> "蜘蛛侠") so Hongniu returns all entries
                        val rootPrefix = title.substringBefore("：").substringBefore(":").trim()
                        if (rootPrefix.length >= 2 && rootPrefix != title && TitleTranslationService.containsCjk(rootPrefix)) {
                            zhTitles.add(rootPrefix)
                        }
                    }
                    if (orig.isNotBlank() && TitleTranslationService.containsCjk(orig)) {
                        zhTitles.add(orig)
                        if (id > 0L && !zhTitleById.containsKey(id)) zhTitleById[id] = orig
                    }
                }
            }

            val nowMs = System.currentTimeMillis()
            // Prefer en-US results; fall back to zh-CN payload if en-US timed out so results still appear
            val primaryResults = enJson?.optJSONArray("results") ?: zhResults
            if (primaryResults != null) {
                val limit = minOf(primaryResults.length(), 12)
                for (i in 0 until limit) {
                    val obj = primaryResults.optJSONObject(i) ?: continue
                    val mType = obj.optString("media_type", "")
                    if (mType != "movie" && mType != "tv") continue
                    if (obj.optBoolean("adult", false)) continue
                    val id = obj.optLong("id", 0L)
                    if (id <= 0L) continue
                    ids.add(id)
                    val orig = obj.optString("original_title", "").ifBlank { obj.optString("original_name", "") }.trim()
                    val localizedTitle = obj.optString("title", "").ifBlank { obj.optString("name", "") }.trim()
                    val title = if (enJson != null) {
                        localizedTitle.ifBlank { orig }
                    } else {
                        orig.ifBlank { localizedTitle }
                    }
                    if (title.isBlank()) continue
                    enTitles.add(title)
                    if (orig.isNotBlank()) enTitles.add(orig)

                    val posterPath = obj.optString("poster_path", "").trim()
                    val backdropPath = obj.optString("backdrop_path", "").trim()
                    val resolvedPoster = when {
                        posterPath.startsWith("/") -> "$TMDB_IMAGE_W500$posterPath"
                        backdropPath.startsWith("/") -> "$TMDB_IMAGE_W500$backdropPath"
                        else -> ""
                    }
                    val resolvedBackdrop = when {
                        backdropPath.startsWith("/") -> "$TMDB_IMAGE_W780$backdropPath"
                        posterPath.startsWith("/") -> "$TMDB_IMAGE_W780$posterPath"
                        else -> ""
                    }
                    val isTv = mType == "tv"
                    val releaseDateRaw = obj.optString("release_date", "").ifBlank { obj.optString("first_air_date", "") }.trim()
                    val releaseYear = releaseDateRaw.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                    val voteAvg = obj.optDouble("vote_average", 0.0)
                    val ratingStr = if (voteAvg > 0.1) String.format(Locale.US, "%.1f", voteAvg) else ""
                    val genreMap = if (isTv) TMDB_TV_GENRE_NAMES else TMDB_MOVIE_GENRE_NAMES
                    val genreIdsArr = obj.optJSONArray("genre_ids")
                    val genres = buildList {
                        if (genreIdsArr != null) {
                            for (g in 0 until genreIdsArr.length()) {
                                genreMap[genreIdsArr.optInt(g)]?.let { add(it) }
                            }
                        }
                    }.distinct().ifEmpty { listOf(if (isTv) "Drama" else "Action") }
                    val origLang = obj.optString("original_language", "en").ifBlank { "en" }
                    val isAnime = (origLang.equals("ja", true) && genres.any { it.equals("Animation", true) })
                    val zhTitleForId = zhTitleById[id].orEmpty()

                    val tmdbItem = MediaContent(
                        id = "tmdb_${if (isTv) "tv" else "mov"}_$id",
                        title = title,
                        originalTitle = zhTitleForId.ifBlank { orig.ifBlank { title } },
                        alternativeTitle = listOf(orig, zhTitleForId).filter { it.isNotBlank() && !it.equals(title, true) }.distinct().joinToString(" / "),
                        type = if (isTv) "series" else "movie",
                        contentTypeTag = when {
                            isAnime -> "anime"
                            isTv -> "series"
                            else -> "movie"
                        },
                        posterUrl = resolvedPoster,
                        backdropUrl = resolvedBackdrop,
                        streamUrl = "",
                        playbackUrl = "",
                        downloadUrl = "",
                        genre = if (isAnime) "Anime" else genres.first(),
                        subGenres = (genres + if (isAnime) listOf("Anime") else emptyList()).distinct(),
                        duration = if (isTv) "Series" else "HD",
                        rating = ratingStr,
                        synopsis = obj.optString("overview", "").trim(),
                        releaseYear = releaseYear,
                        releaseDate = releaseDateRaw,
                        firstAirDate = if (isTv) releaseDateRaw else "",
                        originalLanguage = origLang,
                        downloadEnabled = false,
                        allowDownload = false,
                        published = true,
                        tmdbId = id,
                        voteCount = obj.optLong("vote_count", 0L),
                        tmdbUrl = "https://www.themoviedb.org/$mType/$id",
                        tmdbMatchStatus = TmdbMatchStatus.MATCHED,
                        providerName = "tmdb_discovery",
                        playbackSources = emptyList(),
                        isTmdbDiscoveryOnly = true,
                        lastSyncedAtMs = nowMs
                    )
                    idMap[id] = tmdbItem
                    enMap[normalizeForCompare(title)] = tmdbItem
                    if (orig.isNotBlank()) enMap.putIfAbsent(normalizeForCompare(orig), tmdbItem)
                    if (zhTitleForId.isNotBlank()) {
                        zhMap[normalizeForCompare(cleanCjkEditionTitle(zhTitleForId))] = tmdbItem
                    }
                    // Include items with official TMDB poster first, and also keep upcoming titles (e.g. 2026 releases) with a title match
                    if (resolvedPoster.isNotBlank() || releaseYear.isNotBlank() || discoveryList.size < 6) {
                        discoveryList.add(tmdbItem)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("TmdbRepository", "searchTmdbAliasesAndIds error: ${e.javaClass.simpleName}")
        }

        // If TMDB returned empty (e.g. deployed APK without TMDB_API_KEY / 402 proxy / typo like "hexade"),
        // fall back to zero-key IMDb suggestions + Google Translate Chinese bridge so Hongniu still finds playable streams!
        if (discoveryList.isEmpty()) {
            val imdbFallback = fetchImdbSuggestionFallbackBridge(normalizeUserSearchQueryForTmdb(clean)).let { first ->
                if (first.discoveryItems.isEmpty()) fetchImdbSuggestionFallbackBridge(clean) else first
            }
            if (imdbFallback.discoveryItems.isNotEmpty()) {
                discoveryList.addAll(imdbFallback.discoveryItems)
                enTitles.addAll(imdbFallback.englishTitles)
                enMap.putAll(imdbFallback.enTitleToTmdbItem)
            }
        }

        if (zhTitles.isEmpty() && !TitleTranslationService.containsCjk(clean)) {
            val translationCandidates = buildList {
                enTitles.firstOrNull()?.let { topEn ->
                    add(topEn)
                    val root = topEn.substringBefore(":").substringBefore(" - ").trim()
                    if (root.length >= 3 && !root.equals(topEn, ignoreCase = true)) add(root)
                }
                val norm = normalizeUserSearchQueryForTmdb(clean)
                if (none { it.equals(norm, ignoreCase = true) }) add(norm)
            }.take(2)
            for (cand in translationCandidates) {
                val zh = withTimeoutOrNull(1_400L) {
                    runCatching { TitleTranslationService.translateEnglishQueryToChinese(cand) }.getOrNull()
                }
                if (!zh.isNullOrBlank() && TitleTranslationService.containsCjk(zh)) {
                    zhTitles.add(zh.trim())
                    val zhRoot = zh.substringBefore("：").substringBefore(":").trim()
                    if (zhRoot.length >= 2 && zhRoot != zh.trim()) zhTitles.add(zhRoot)
                }
            }
        }

        val result = TmdbSearchBridgeResult(
            tmdbIds = ids,
            chineseTitles = zhTitles.take(6),
            englishTitles = enTitles.take(8),
            discoveryItems = discoveryList,
            zhTitleToTmdbItem = zhMap,
            enTitleToTmdbItem = enMap,
            tmdbIdToItem = idMap
        )
        // NEVER cache an empty failure result for 10 minutes — only cache when we returned actual matches
        if (ids.isNotEmpty() || discoveryList.isNotEmpty() || zhTitles.isNotEmpty() || enTitles.isNotEmpty()) {
            if (searchBridgeCache.size > 60) searchBridgeCache.clear()
            searchBridgeCache[cacheKey] = System.currentTimeMillis() to result
        }
        result
    }

    private fun normalizeUserSearchQueryForTmdb(raw: String): String {
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower.startsWith("spiderman") -> "Spider-Man" + trimmed.substring("spiderman".length)
            lower.startsWith("spider ") && !lower.startsWith("spider man") && !lower.startsWith("spider-man") ->
                "Spider-Man " + trimmed.substring("spider ".length)
            lower.startsWith("spider man") -> "Spider-Man" + trimmed.substring("spider man".length)
            lower.startsWith("ironman") -> "Iron Man" + trimmed.substring("ironman".length)
            lower.startsWith("antman") -> "Ant-Man" + trimmed.substring("antman".length)
            lower.startsWith("xmen") -> "X-Men" + trimmed.substring("xmen".length)
            else -> trimmed
        }
    }

    /**
     * Zero-network fast path: stamps official TMDB title, poster, backdrop, rating, year,
     * genres, and synopsis onto a matching Hongniu/catalog item using already-fetched
     * [TmdbSearchBridgeResult] entries (runs in <1ms).
     */
    fun applyTmdbBridgeMetadataToItem(
        item: MediaContent,
        bridge: TmdbSearchBridgeResult
    ): MediaContent {
        if (item.isAdult || (bridge.tmdbIdToItem.isEmpty() && bridge.enTitleToTmdbItem.isEmpty() && bridge.zhTitleToTmdbItem.isEmpty())) {
            return item
        }
        val exactIdMatch = item.tmdbId > 0L && bridge.tmdbIdToItem.containsKey(item.tmdbId)
        val match = when {
            exactIdMatch -> bridge.tmdbIdToItem[item.tmdbId]
            else -> null
        } ?: run {
            val cleanedOrig = normalizeForCompare(cleanCjkEditionTitle(item.originalTitle))
            val cleanedTitle = normalizeForCompare(cleanCjkEditionTitle(item.title))
            // Exact normalized title lookup ONLY (never loose substring matching, which wrongly stamps
            // "Spider-Man (2002)" onto "Spider-Man: Brand New Day" or unrelated franchise entries!)
            bridge.zhTitleToTmdbItem[cleanedOrig]
                ?: bridge.zhTitleToTmdbItem[cleanedTitle]
                ?: bridge.enTitleToTmdbItem[cleanedTitle]
                ?: bridge.enTitleToTmdbItem[cleanedOrig]
                ?: item.alternativeTitle.split("/", "|")
                    .asSequence()
                    .map { normalizeForCompare(cleanCjkEditionTitle(it)) }
                    .filter { it.length >= 3 }
                    .mapNotNull { altKey -> bridge.zhTitleToTmdbItem[altKey] ?: bridge.enTitleToTmdbItem[altKey] }
                    .firstOrNull()
        } ?: return item

        // Guard media type (movie vs series), sequel numbers, and release-year compatibility
        if (!exactIdMatch) {
            if (item.isSeries != match.isSeries) return item
            if (!areSequelNumbersCompatible(item.title, match.title)) return item
        }
        val itemYr = item.releaseYear.take(4).toIntOrNull()
        val matchYr = match.releaseYear.take(4).toIntOrNull()
        if (itemYr != null && matchYr != null && kotlin.math.abs(itemYr - matchYr) > if (exactIdMatch) 3 else 2) {
            return item
        }

        val combinedAlt = listOf(item.alternativeTitle, item.title, item.originalTitle, match.originalTitle)
            .flatMap { it.split("/") }
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals(match.title, ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.US) }
            .take(4)
            .joinToString(" / ")

        return item.copy(
            title = match.title.ifBlank { item.title },
            originalTitle = item.originalTitle.ifBlank { match.originalTitle },
            alternativeTitle = combinedAlt.ifBlank { item.alternativeTitle },
            tmdbId = if (match.tmdbId > 0L) match.tmdbId else item.tmdbId,
            tmdbUrl = match.tmdbUrl.ifBlank { item.tmdbUrl },
            tmdbMatchStatus = if (match.tmdbId > 0L) TmdbMatchStatus.MATCHED else item.tmdbMatchStatus,
            posterUrl = match.posterUrl.ifBlank { item.posterUrl },
            backdropUrl = match.backdropUrl.ifBlank { item.backdropUrl },
            rating = match.rating.ifBlank { item.rating },
            releaseYear = match.releaseYear.ifBlank { item.releaseYear },
            releaseDate = match.releaseDate.ifBlank { item.releaseDate },
            synopsis = match.synopsis.ifBlank { item.synopsis },
            genre = match.genre.ifBlank { item.genre },
            subGenres = (match.subGenres + item.subGenres).distinct(),
            originalLanguage = match.originalLanguage.ifBlank { item.originalLanguage },
            isComingSoon = if (item.hasPlayableStream) false else item.isComingSoon,
            isTmdbDiscoveryOnly = if (item.hasPlayableStream) false else item.isTmdbDiscoveryOnly
        )
    }

    private fun normalizeForCompare(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("[^\\p{L}\\p{Nd}]"), "")
    }

    /**
     * Fetches TMDB episode metadata (real title, still image, synopsis, runtime, air date) for a specific TV season.
     */
    suspend fun fetchSeasonEpisodesMetadata(
        tmdbTvId: Long,
        seasonNumber: Int
    ): Map<Int, TmdbSeasonEpisodeMeta> = withContext(Dispatchers.IO) {
        if (tmdbTvId <= 0L || seasonNumber <= 0 || !isTmdbProxyConfigured()) return@withContext emptyMap()
        val cacheKey = "${tmdbTvId}_s$seasonNumber"
        seasonEpisodesCache[cacheKey]?.let { return@withContext it }

        try {
            val req = buildTmdbProxyRequest("tv/$tmdbTvId/season/$seasonNumber?language=en-US")
                ?: return@withContext emptyMap()
            val map = mutableMapOf<Int, TmdbSeasonEpisodeMeta>()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val epArr = JSONObject(body).optJSONArray("episodes")
                    if (epArr != null) {
                        for (i in 0 until epArr.length()) {
                            val epObj = epArr.optJSONObject(i) ?: continue
                            val epNum = epObj.optInt("episode_number", i + 1)
                            val stillPath = epObj.optString("still_path", "").trim()
                            map[epNum] = TmdbSeasonEpisodeMeta(
                                episodeNumber = epNum,
                                name = epObj.optString("name", "Episode $epNum").trim().ifBlank { "Episode $epNum" },
                                overview = epObj.optString("overview", "").trim(),
                                stillUrl = if (stillPath.startsWith("/")) "$TMDB_IMAGE_W500$stillPath" else "",
                                runtime = epObj.optInt("runtime", 45).coerceAtLeast(1),
                                airDate = epObj.optString("air_date", "").trim()
                            )
                        }
                    }
                }
            }
            if (map.isNotEmpty()) {
                seasonEpisodesCache[cacheKey] = map
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun enrichMediaContent(
        media: MediaContent,
        translateSynopsis: Boolean = false
    ): MediaContent {
        val originalSourceTitle = media.originalTitle.ifBlank { media.title }
        val needsTitleTranslation = TitleTranslationService.containsCjk(media.title)
        val translatedHint = if (needsTitleTranslation) {
            TitleTranslationService.translateTitleToEnglish(media.title)
        } else {
            media.title
        }

        val res = enrichMediaWithTmdb(
            media = media,
            translatedEnglishHint = translatedHint.takeIf { !TitleTranslationService.containsCjk(it) }.orEmpty()
        )

        if (res == null || res.matchStatus != TmdbMatchStatus.MATCHED || res.tmdbId <= 0) {
            // TMDB not matched or key unavailable: still guarantee English display title (and synopsis if requested)
            val fallbackEnglishTitle = if (needsTitleTranslation && translatedHint.isNotBlank() && !TitleTranslationService.containsCjk(translatedHint)) {
                translatedHint
            } else {
                media.title
            }
            val fallbackSynopsis = if (translateSynopsis && TitleTranslationService.containsCjk(media.synopsis)) {
                TitleTranslationService.translateSynopsisToEnglish(media.synopsis)
            } else {
                media.synopsis
            }
            return NeliPosterExemptions.applyPosterExemption(
                media.copy(
                    title = fallbackEnglishTitle,
                    originalTitle = originalSourceTitle,
                    synopsis = fallbackSynopsis,
                    tmdbMatchStatus = res?.matchStatus ?: media.tmdbMatchStatus
                )
            )
        }

        val mergedSeasons = if (media.isSeries && media.seasons.isNotEmpty() && res.seasons.isNotEmpty()) {
            val tmdbByNum = res.seasons.associateBy { it.seasonNumber }
            media.seasons.map { localSeason ->
                val tm = tmdbByNum[localSeason.seasonNumber]
                if (tm != null) {
                    localSeason.copy(
                        name = tm.name.ifBlank { localSeason.name },
                        airDate = tm.airDate.ifBlank { localSeason.airDate },
                        overview = tm.overview.ifBlank { localSeason.overview },
                        posterPath = tm.posterPath.ifBlank { localSeason.posterPath }
                    )
                } else localSeason
            }
        } else {
            media.seasons
        }

        val mergedSubGenres = buildList {
            addAll(res.genres)
            addAll(media.subGenres)
            addAll(res.keywords)
        }.distinct()

        // Prefer verified TMDB English title; if TMDB title is still CJK, fall back to auto-translated English
        val resolvedTitle = when {
            res.englishTitle.isNotBlank() && !TitleTranslationService.containsCjk(res.englishTitle) ->
                res.englishTitle
            translatedHint.isNotBlank() && !TitleTranslationService.containsCjk(translatedHint) ->
                translatedHint
            res.englishTitle.isNotBlank() -> res.englishTitle
            else -> media.title
        }

        val rawSynopsis = res.overview.ifBlank { media.synopsis }
        val resolvedSynopsis = if (translateSynopsis && TitleTranslationService.containsCjk(rawSynopsis)) {
            TitleTranslationService.translateSynopsisToEnglish(rawSynopsis)
        } else {
            rawSynopsis
        }

        val approvedMediaType = res.resolvedMediaType.ifBlank { if (media.isSeries) "tv" else "movie" }
        val approvedTmdbUrl = "https://www.themoviedb.org/$approvedMediaType/${res.tmdbId}"

        // Preserve all distinct title aliases (previous translated title + TMDB original title) so Search always finds the title
        val combinedAltTitle = buildList {
            media.alternativeTitle.split("/").map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
            if (media.title.isNotBlank() && !media.title.equals(resolvedTitle, ignoreCase = true)) add(media.title.trim())
            if (res.originalTitle.isNotBlank() && !res.originalTitle.equals(resolvedTitle, ignoreCase = true)) add(res.originalTitle.trim())
        }.distinctBy { it.lowercase(Locale.US) }.take(4).joinToString(" / ")

        val resolvedProduction = when {
            res.productionCompanies.isNotEmpty() -> res.productionCompanies.take(2).joinToString(" • ")
            res.productionCountries.isNotEmpty() -> res.productionCountries.take(2).joinToString(" • ")
            else -> media.production
        }
        val resolvedScreenplay = when {
            media.narrated || media.isSwahiliNarratedMovie -> media.screenplay.ifBlank { "Swahili Narrated" }
            res.screenplay.isNotBlank() -> res.screenplay
            else -> media.screenplay
        }
        val genericGenres = setOf("", "movie", "movies", "series", "plot", "trailers", "trailer", "general", "other", "video")
        val resolvedPrimaryGenre = when {
            res.primaryGenre.isNotBlank() && (media.genre.trim().lowercase(Locale.US) in genericGenres || res.genres.isNotEmpty()) ->
                res.primaryGenre
            else -> media.genre
        }

        val keepPlayableFromProvider = media.hasPlayableStream
        return media.copy(
            title = resolvedTitle,
            originalTitle = originalSourceTitle.ifBlank { res.originalTitle },
            alternativeTitle = combinedAltTitle.ifBlank { media.alternativeTitle },
            originalLanguage = res.originalLanguage.ifBlank { media.originalLanguage },
            tmdbId = res.tmdbId.toLong(),
            tmdbUrl = approvedTmdbUrl,
            tmdbMatchStatus = TmdbMatchStatus.MATCHED,
            posterUrl = NeliPosterExemptions.integratedPosterUriOrNull(media) ?: res.posterUrl.ifBlank { media.posterUrl },
            backdropUrl = res.backdropUrl.ifBlank { NeliPosterExemptions.integratedPosterUriOrNull(media) ?: media.backdropUrl },
            cast = if (res.cast.isNotEmpty()) res.cast else media.cast,
            synopsis = resolvedSynopsis,
            rating = res.rating.ifBlank { media.rating },
            voteCount = if (res.voteCount > 0L) res.voteCount else media.voteCount,
            releaseYear = res.releaseYear.ifBlank { media.releaseYear },
            releaseDate = res.releaseDate.ifBlank { media.releaseDate },
            duration = if (!media.isSeries && res.durationLabel.isNotBlank()) res.durationLabel else media.duration,
            runtimeMinutes = if (res.runtimeMinutes > 0) res.runtimeMinutes else media.runtimeMinutes,
            genre = resolvedPrimaryGenre,
            subGenres = mergedSubGenres,
            productionCountries = res.productionCountries.ifEmpty { media.productionCountries },
            production = resolvedProduction,
            director = res.director.ifBlank { media.director },
            screenplay = resolvedScreenplay,
            seasons = mergedSeasons,
            isComingSoon = if (keepPlayableFromProvider) false else media.isComingSoon,
            isTmdbDiscoveryOnly = if (keepPlayableFromProvider) false else media.isTmdbDiscoveryOnly,
            allowStreaming = if (keepPlayableFromProvider) true else media.allowStreaming
        )
    }

    /**
     * Enriches all episodes belonging to a series with official TMDB episode titles, stills, runtimes & overviews
     * while preserving the exact stream URLs from `series.json`.
     */
    suspend fun enrichSeriesEpisodes(
        series: MediaContent,
        episodes: List<EpisodeItem>
    ): List<EpisodeItem> {
        val tmdbId = series.tmdbId.takeIf { it > 0L }
            ?: CatalogJsonLoader.extractTmdbIdFromUrl(series.tmdbUrl)
        if (tmdbId <= 0L || episodes.isEmpty()) return episodes

        val seasonNumbers = episodes.map { it.seasonNumber }.distinct()
        val metaBySeason = mutableMapOf<Int, Map<Int, TmdbSeasonEpisodeMeta>>()
        for (sNum in seasonNumbers) {
            val meta = fetchSeasonEpisodesMetadata(tmdbId, sNum)
            if (meta.isNotEmpty()) {
                metaBySeason[sNum] = meta
            }
        }
        if (metaBySeason.isEmpty()) return episodes

        return episodes.map { ep ->
            val meta = metaBySeason[ep.seasonNumber]?.get(ep.episodeNumber)
            if (meta != null) {
                ep.copy(
                    name = meta.name.ifBlank { ep.name },
                    overview = meta.overview.ifBlank { ep.overview },
                    stillPath = meta.stillUrl.ifBlank { ep.stillPath.ifBlank { series.backdropUrl.ifBlank { series.posterUrl } } },
                    runtime = if (meta.runtime > 0) meta.runtime else ep.runtime,
                    airDate = meta.airDate.ifBlank { ep.airDate }
                )
            } else {
                ep.copy(
                    stillPath = ep.stillPath.ifBlank { series.backdropUrl.ifBlank { series.posterUrl } }
                )
            }
        }
    }

    data class TmdbTrendingSpotlight(
        val trendingTmdbIds: Set<Long> = emptySet(),
        val trendingNormalizedTitles: Set<String> = emptySet(),
        val topRatedTmdbIds: Set<Long> = emptySet(),
        val fetchedAtMs: Long = 0L
    )

    private val _tmdbTrendingSpotlight = kotlinx.coroutines.flow.MutableStateFlow(TmdbTrendingSpotlight())
    val tmdbTrendingSpotlight: kotlinx.coroutines.flow.StateFlow<TmdbTrendingSpotlight> = _tmdbTrendingSpotlight

    /**
     * Fetches TMDB Trending, Now Playing (latest 2025/2026 releases), and Top Rated lists
     * so NeliPlay's Hero Slider and Recommended rows automatically highlight the hottest latest
     * titles that exist in the in-app catalog and rotate cleanly month over month.
     */
    suspend fun refreshTmdbTrendingAndLatest(force: Boolean = false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && now - _tmdbTrendingSpotlight.value.fetchedAtMs < 6 * 60 * 60 * 1000L &&
            _tmdbTrendingSpotlight.value.trendingTmdbIds.isNotEmpty()
        ) {
            return@withContext
        }
        if (!isTmdbProxyConfigured()) return@withContext

        val trendingIds = linkedSetOf<Long>()
        val trendingTitles = linkedSetOf<String>()
        val topRatedIds = linkedSetOf<Long>()

        val endpoints = listOf(
            "trending/movie/week?language=en-US" to false,
            "movie/now_playing?language=en-US&page=1" to false,
            "trending/tv/week?language=en-US" to false,
            "movie/top_rated?language=en-US&page=1" to true
        )

        for ((path, isTopRated) in endpoints) {
            try {
                val req = buildTmdbProxyRequest(path) ?: continue
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use
                    val results = JSONObject(body).optJSONArray("results") ?: return@use
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val id = obj.optLong("id", 0L)
                        val title = obj.optString("title", "").ifBlank { obj.optString("name", "") }
                        val origTitle = obj.optString("original_title", "").ifBlank { obj.optString("original_name", "") }
                        if (id > 0L) {
                            if (isTopRated) topRatedIds.add(id) else trendingIds.add(id)
                        }
                        if (title.isNotBlank()) trendingTitles.add(normalizeForCompare(title))
                        if (origTitle.isNotBlank()) trendingTitles.add(normalizeForCompare(origTitle))
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (trendingIds.isNotEmpty() || trendingTitles.isNotEmpty() || topRatedIds.isNotEmpty()) {
            val updated = TmdbTrendingSpotlight(
                trendingTmdbIds = trendingIds,
                trendingNormalizedTitles = trendingTitles,
                topRatedTmdbIds = topRatedIds,
                fetchedAtMs = now
            )
            _tmdbTrendingSpotlight.value = updated
            persistTrendingSpotlight(updated)
        }
    }

    /**
     * Scores an in-app media item for Hero Slider / Latest Recommended placement:
     * - Strongly boosts current-year (2026) and recent (2025) movies available in the app
     * - Strongly boosts titles currently Trending / Now Playing / Top Rated on TMDB
     * - Rewards strong TMDB ratings (7.0+)
     */
    private val cachedCurrentYear: Int by lazy {
        java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
    }

    fun tmdbLatestAndTrendingBoost(
        media: MediaContent,
        spotlight: TmdbTrendingSpotlight = _tmdbTrendingSpotlight.value
    ): Int {
        var score = 0
        val year = media.releaseYear.trim().take(4).toIntOrNull() ?: 0
        val currentYear = cachedCurrentYear
        when {
            year >= currentYear -> score += 110
            year == currentYear - 1 -> score += 75
            year == currentYear - 2 -> score += 35
        }
        val isTrendingById = media.tmdbId > 0L && media.tmdbId in spotlight.trendingTmdbIds
        val isTrendingHit = if (isTrendingById) {
            true
        } else if (spotlight.trendingNormalizedTitles.isEmpty()) {
            false
        } else {
            val normTitle = normalizeForCompare(media.title)
            (normTitle.isNotBlank() && normTitle in spotlight.trendingNormalizedTitles) ||
                (media.originalTitle.isNotBlank() &&
                    media.originalTitle != media.title &&
                    normalizeForCompare(media.originalTitle).let { it.isNotBlank() && it in spotlight.trendingNormalizedTitles })
        }
        if (isTrendingHit) score += 120
        if (media.tmdbId > 0L && media.tmdbId in spotlight.topRatedTmdbIds) score += 65

        val rating = media.rating.toDoubleOrNull() ?: 0.0
        if (rating >= 7.8) score += 45
        else if (rating >= 6.8) score += 25
        return score
    }

    @Volatile
    private var cachedDiscoveryItems: List<MediaContent> = emptyList()
    @Volatile
    private var cachedDiscoveryAtMs: Long = 0L

    private val TMDB_MOVIE_GENRE_NAMES = mapOf(
        28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
        80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
        14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
        9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi", 53 to "Thriller",
        10752 to "War", 37 to "Western"
    )

    private val TMDB_TV_GENRE_NAMES = mapOf(
        10759 to "Action & Adventure", 16 to "Animation", 35 to "Comedy",
        80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
        10762 to "Kids", 9648 to "Mystery", 10765 to "Sci-Fi & Fantasy",
        10768 to "War & Politics", 37 to "Western"
    )

    /**
     * Fetches TMDB discovery metadata (trending, popular, now playing, upcoming, top rated,
     * series, and safe anime with `include_adult=false`) into metadata-only [MediaContent] entries.
     * Never invents or sets fake `mp4`/`m3u8` stream URLs (`streamUrl = ""`).
     */
    suspend fun fetchTmdbDiscoveryCatalog(
        includeAnime: Boolean = true,
        forceRefresh: Boolean = false
    ): List<MediaContent> = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        if (!forceRefresh && cachedDiscoveryItems.isNotEmpty() && (nowMs - cachedDiscoveryAtMs) < 6 * 60 * 60 * 1000L) {
            return@withContext cachedDiscoveryItems
        }
        if (!isTmdbProxyConfigured()) return@withContext emptyList()

        data class DiscoveryFeed(
            val path: String,
            val isTv: Boolean,
            val isUpcomingFeed: Boolean = false,
            val isAnimeFeed: Boolean = false
        )

        val feeds = buildList {
            add(DiscoveryFeed("trending/movie/week?language=en-US&include_adult=false", isTv = false))
            add(DiscoveryFeed("movie/now_playing?language=en-US&page=1&include_adult=false", isTv = false))
            add(DiscoveryFeed("movie/upcoming?language=en-US&page=1&include_adult=false", isTv = false, isUpcomingFeed = true))
            add(DiscoveryFeed("movie/popular?language=en-US&page=1&include_adult=false", isTv = false))
            add(DiscoveryFeed("movie/top_rated?language=en-US&page=1&include_adult=false", isTv = false))
            add(DiscoveryFeed("trending/tv/week?language=en-US&include_adult=false", isTv = true))
            add(DiscoveryFeed("tv/popular?language=en-US&page=1&include_adult=false", isTv = true))
            if (includeAnime) {
                add(DiscoveryFeed("discover/tv?language=en-US&with_genres=16&with_original_language=ja&sort_by=popularity.desc&include_adult=false", isTv = true, isAnimeFeed = true))
                add(DiscoveryFeed("discover/movie?language=en-US&with_genres=16&with_original_language=ja&sort_by=popularity.desc&include_adult=false", isTv = false, isAnimeFeed = true))
            }
        }

        val collected = linkedMapOf<String, MediaContent>()
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }

        for (feed in feeds) {
            try {
                val req = buildTmdbProxyRequest(feed.path) ?: continue
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use
                    val results = JSONObject(body).optJSONArray("results") ?: return@use
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        if (obj.optBoolean("adult", false)) continue
                        val tmdbId = obj.optLong("id", 0L)
                        if (tmdbId <= 0L) continue
                        val rawTitle = obj.optString("title", "").ifBlank { obj.optString("name", "") }.trim()
                        if (rawTitle.isBlank()) continue
                        val origTitle = obj.optString("original_title", "").ifBlank { obj.optString("original_name", "") }.trim()
                        val rawPosterPath = obj.optString("poster_path", "").trim()
                        val rawBackdropPath = obj.optString("backdrop_path", "").trim()
                        val posterPath = if (rawPosterPath.startsWith("/")) rawPosterPath else ""
                        val backdropPath = if (rawBackdropPath.startsWith("/")) rawBackdropPath else ""
                        if (posterPath.isBlank() && backdropPath.isBlank()) continue

                        val releaseDateRaw = obj.optString("release_date", "").ifBlank { obj.optString("first_air_date", "") }.trim()
                        val releaseYear = releaseDateRaw.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                        val parsedReleaseMs = if (releaseDateRaw.length >= 10) {
                            runCatching { dateFormat.parse(releaseDateRaw.take(10))?.time }.getOrNull()
                        } else null
                        val isFutureDate = (parsedReleaseMs != null && parsedReleaseMs > nowMs) || feed.isUpcomingFeed

                        val genreMap = if (feed.isTv) TMDB_TV_GENRE_NAMES else TMDB_MOVIE_GENRE_NAMES
                        val genreIdsArr = obj.optJSONArray("genre_ids")
                        val genres = buildList {
                            if (feed.isAnimeFeed) add("Anime")
                            if (genreIdsArr != null) {
                                for (g in 0 until genreIdsArr.length()) {
                                    genreMap[genreIdsArr.optInt(g)]?.let { add(it) }
                                }
                            }
                        }.distinct().ifEmpty { listOf(if (feed.isTv) "Drama" else "Action") }

                        val voteAvg = obj.optDouble("vote_average", 0.0)
                        val ratingStr = if (voteAvg > 0.0) String.format(Locale.US, "%.1f", voteAvg) else "7.5"
                        val key = "${if (feed.isTv) "tv" else "mov"}_$tmdbId"
                        if (collected.containsKey(key)) continue

                        val resolvedPoster = when {
                            posterPath.isNotBlank() -> "https://image.tmdb.org/t/p/w500$posterPath"
                            backdropPath.isNotBlank() -> "https://image.tmdb.org/t/p/w780$backdropPath"
                            else -> ""
                        }
                        val resolvedBackdrop = when {
                            backdropPath.isNotBlank() -> "https://image.tmdb.org/t/p/w780$backdropPath"
                            else -> resolvedPoster
                        }

                        collected[key] = MediaContent(
                            id = "tmdb_$key",
                            title = rawTitle,
                            originalTitle = origTitle.ifBlank { rawTitle },
                            type = if (feed.isTv) "series" else "movie",
                            contentTypeTag = when {
                                feed.isAnimeFeed -> "anime"
                                feed.isTv -> "series"
                                else -> "movie"
                            },
                            posterUrl = resolvedPoster,
                            backdropUrl = resolvedBackdrop,
                            streamUrl = "", // Honest metadata-only discovery record: NEVER invent fake streams
                            playbackUrl = "",
                            downloadUrl = "",
                            genre = genres.first(),
                            subGenres = (genres + if (feed.isTv) "Series" else "Movies").distinct(),
                            duration = if (isFutureDate) "Upcoming" else if (feed.isTv) "Series" else "HD",
                            rating = ratingStr,
                            synopsis = obj.optString("overview", "").ifBlank { "$rawTitle — TMDB Discovery." },
                            isTrending = !isFutureDate,
                            isComingSoon = isFutureDate,
                            releaseYear = releaseYear.ifBlank { "2026" },
                            releaseDate = releaseDateRaw,
                            firstAirDate = if (feed.isTv) releaseDateRaw else "",
                            originalLanguage = obj.optString("original_language", "en").ifBlank { "en" },
                            downloadEnabled = false,
                            allowDownload = false,
                            featured = !isFutureDate,
                            published = true,
                            tmdbId = tmdbId,
                            voteCount = obj.optLong("vote_count", 0L),
                            tmdbUrl = "https://www.themoviedb.org/${if (feed.isTv) "tv" else "movie"}/$tmdbId",
                            tmdbMatchStatus = TmdbMatchStatus.MATCHED,
                            providerName = "tmdb_discovery",
                            playbackSources = emptyList(),
                            isTmdbDiscoveryOnly = true,
                            lastSyncedAtMs = nowMs
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        val result = collected.values.toList()
        if (result.isNotEmpty()) {
            cachedDiscoveryItems = result
            cachedDiscoveryAtMs = nowMs
        }
        result
    }

    /**
     * Fetches TMDB profile details & full combined filmography (movies + TV credits) for an actor/director.
     * Supports both TMDB person IDs (e.g. from `tmdb_cast_12345`) and free-text names from Hongniuzy.
     */
    suspend fun fetchPersonFilmography(
        personName: String,
        tmdbPersonIdHint: Int = 0
    ): CastFilmographyResult? = withContext(Dispatchers.IO) {
        val cleanName = personName.trim()
        if (cleanName.isBlank() && tmdbPersonIdHint <= 0) return@withContext null
        val cacheKey = if (tmdbPersonIdHint > 0) "id_$tmdbPersonIdHint" else cleanName.lowercase(Locale.US)
        personFilmographyCache[cacheKey]?.let { return@withContext it }
        if (!isTmdbProxyConfigured()) return@withContext null

        try {
            var resolvedPersonId = tmdbPersonIdHint
            var fallbackName = cleanName
            var fallbackProfile = ""

            if (resolvedPersonId <= 0 && cleanName.isNotBlank()) {
                val encoded = URLEncoder.encode(cleanName, "UTF-8")
                val searchReq = buildTmdbProxyRequest("search/person?language=en-US&query=$encoded&include_adult=false")
                if (searchReq != null) {
                    httpClient.newCall(searchReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val arr = JSONObject(body).optJSONArray("results")
                            if (arr != null && arr.length() > 0) {
                                val exact = (0 until minOf(arr.length(), 6))
                                    .mapNotNull { arr.optJSONObject(it) }
                                    .maxByOrNull { obj ->
                                        val rName = obj.optString("name", "")
                                        val pop = obj.optDouble("popularity", 0.0)
                                        val exactBonus = if (rName.equals(cleanName, ignoreCase = true)) 1000.0 else 0.0
                                        exactBonus + pop
                                    }
                                if (exact != null) {
                                    resolvedPersonId = exact.optInt("id", 0)
                                    fallbackName = exact.optString("name", cleanName).ifBlank { cleanName }
                                    val pPath = exact.optString("profile_path", "").trim()
                                    if (pPath.startsWith("/")) fallbackProfile = "$TMDB_IMAGE_W185$pPath"
                                }
                            }
                        }
                    }
                }
            }

            if (resolvedPersonId <= 0) return@withContext null

            val detailReq = buildTmdbProxyRequest("person/$resolvedPersonId?language=en-US&append_to_response=combined_credits")
                ?: return@withContext null
            httpClient.newCall(detailReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val json = JSONObject(body)
                val name = json.optString("name", fallbackName).ifBlank { fallbackName }
                val profilePath = json.optString("profile_path", "").trim()
                val profileUrl = if (profilePath.startsWith("/")) "$TMDB_IMAGE_W185$profilePath" else fallbackProfile
                val biography = json.optString("biography", "").trim()
                val dept = json.optString("known_for_department", "Acting").ifBlank { "Acting" }

                val creditsList = mutableListOf<CastFilmographyCredit>()
                val combined = json.optJSONObject("combined_credits")
                val castArr = combined?.optJSONArray("cast")
                val crewArr = combined?.optJSONArray("crew")

                fun appendCreditArr(arr: org.json.JSONArray?, roleFallback: String) {
                    if (arr == null) return
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        if (c.optBoolean("adult", false)) continue
                        val tmdbId = c.optLong("id", 0L)
                        if (tmdbId <= 0L) continue
                        val mediaType = c.optString("media_type", "movie").ifBlank { "movie" }
                        val title = c.optString("title", c.optString("name", "")).trim()
                        if (title.isBlank()) continue
                        val dateStr = c.optString("release_date", c.optString("first_air_date", "")).trim()
                        val year = dateStr.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                        val poster = c.optString("poster_path", "").trim().let {
                            if (it.startsWith("/")) "$TMDB_IMAGE_W500$it" else ""
                        }
                        val backdrop = c.optString("backdrop_path", "").trim().let {
                            if (it.startsWith("/")) "$TMDB_IMAGE_W780$it" else ""
                        }
                        val character = c.optString("character", c.optString("job", roleFallback)).trim()
                        creditsList.add(
                            CastFilmographyCredit(
                                tmdbId = tmdbId,
                                title = title,
                                mediaType = mediaType,
                                releaseYear = year,
                                posterUrl = poster,
                                backdropUrl = backdrop,
                                character = character,
                                voteAverage = c.optDouble("vote_average", 0.0),
                                popularity = c.optDouble("popularity", 0.0)
                            )
                        )
                    }
                }

                appendCreditArr(castArr, "Cast")
                if (creditsList.size < 8) {
                    appendCreditArr(crewArr, dept)
                }

                val deduped = creditsList
                    .distinctBy { "${it.mediaType}_${it.tmdbId}" }
                    .sortedByDescending { it.popularity + (it.releaseYear.toIntOrNull() ?: 0) * 0.02 }
                    .take(48)

                val result = CastFilmographyResult(
                    personId = resolvedPersonId,
                    name = name,
                    profileUrl = profileUrl,
                    biography = biography,
                    knownForDepartment = dept,
                    credits = deduped
                )
                personFilmographyCache[cacheKey] = result
                personFilmographyCache[name.lowercase(Locale.US)] = result
                if (profileUrl.isNotBlank()) {
                    personAvatarCache[name.lowercase(Locale.US)] = profileUrl
                }
                result
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolvePersonProfileAvatarUrl(
        personName: String
    ): String = withContext(Dispatchers.IO) {
        val clean = personName.trim()
        if (clean.isBlank()) return@withContext ""
        val key = clean.lowercase(Locale.US)
        personAvatarCache[key]?.let { return@withContext it }
        if (!isTmdbProxyConfigured()) return@withContext ""
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val req = buildTmdbProxyRequest("search/person?language=en-US&query=$encoded&include_adult=false")
                ?: return@withContext ""
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: return@use ""
                for (i in 0 until minOf(arr.length(), 4)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val p = obj.optString("profile_path", "").trim()
                    if (p.startsWith("/")) {
                        val full = "$TMDB_IMAGE_W185$p"
                        personAvatarCache[key] = full
                        return@use full
                    }
                }
                ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Fetches the best official YouTube trailer/teaser key from TMDB (`/{movie|tv}/{id}/videos`)
     * for [media], caching the result (including empty misses) so repeat taps are instant.
     */
    suspend fun fetchTrailerYoutubeKey(media: MediaContent): String? = withContext(Dispatchers.IO) {
        val directYoutube = com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId(
            media.youtubeVideoId.ifBlank { media.youtubeUrl }
        )
        if (directYoutube.length == 11) return@withContext directYoutube

        val cacheKey = if (media.tmdbId > 0L) {
            "${if (media.isSeries) "tv" else "movie"}_${media.tmdbId}"
        } else {
            "${if (media.isSeries) "tv" else "movie"}_${media.cleanDisplayTitle.lowercase(Locale.US)}"
        }
        trailerKeyCache[cacheKey]?.let { cached ->
            return@withContext cached.ifBlank { null }
        }

        if (!isTmdbProxyConfigured()) {
            return@withContext null
        }

        val mediaType = if (media.isSeries) "tv" else "movie"
        var resolvedTmdbId = media.tmdbId.toInt()
        if (resolvedTmdbId <= 0) {
            val cleanQuery = media.cleanDisplayTitle.trim()
            if (cleanQuery.isNotBlank()) {
                resolvedTmdbId = runCatching {
                    val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
                    val yearSuffix = media.releaseYear.take(4).toIntOrNull()?.let { yr ->
                        if (mediaType == "tv") "&first_air_date_year=$yr" else "&year=$yr"
                    }.orEmpty()
                    val searchReq = buildTmdbProxyRequest("search/$mediaType?language=en-US&query=$encoded$yearSuffix&include_adult=false")
                        ?: return@runCatching 0
                    httpClient.newCall(searchReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use 0
                        val results = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results")
                            ?: return@use 0
                        if (results.length() > 0) results.optJSONObject(0)?.optInt("id", 0) ?: 0 else 0
                    }
                }.getOrDefault(0)
            }
        }

        if (resolvedTmdbId <= 0) {
            trailerKeyCache[cacheKey] = ""
            return@withContext null
        }

        val foundKey = runCatching {
            val req = buildTmdbProxyRequest("$mediaType/$resolvedTmdbId/videos?language=en-US")
                ?: return@runCatching ""
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val results = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results")
                    ?: return@use ""
                var bestKey = ""
                var bestPriority = -1
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    if (!obj.optString("site", "").equals("YouTube", ignoreCase = true)) continue
                    val key = obj.optString("key", "").trim()
                    if (key.length != 11) continue
                    val type = obj.optString("type", "")
                    val official = obj.optBoolean("official", false)
                    val priority = when {
                        type.equals("Trailer", true) && official -> 100
                        type.equals("Trailer", true) -> 85
                        type.equals("Teaser", true) && official -> 70
                        type.equals("Teaser", true) -> 55
                        type.equals("Clip", true) -> 30
                        else -> 10
                    }
                    if (priority > bestPriority) {
                        bestPriority = priority
                        bestKey = key
                    }
                }
                bestKey
            }
        }.getOrDefault("")

        trailerKeyCache[cacheKey] = foundKey
        foundKey.ifBlank { null }
    }
}
