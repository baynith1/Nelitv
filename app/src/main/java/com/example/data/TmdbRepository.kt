package com.example.data

import com.example.BuildConfig
import com.example.model.CastMember
import com.example.model.EpisodeItem
import com.example.model.MediaContent
import com.example.model.SeriesSeason
import com.example.model.TmdbMatchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TmdbEnrichmentResult(
    val tmdbId: Int,
    val englishTitle: String = "",
    val posterUrl: String,
    val backdropUrl: String,
    val cast: List<CastMember>,
    val overview: String = "",
    val rating: String = "",
    val releaseYear: String = "",
    val releaseDate: String = "",
    val durationLabel: String = "",
    val runtimeMinutes: Int = 0,
    val primaryGenre: String = "",
    val genres: List<String> = emptyList(),
    val productionCountries: List<String> = emptyList(),
    val director: String = "",
    val seasons: List<SeriesSeason> = emptyList(),
    val matchStatus: TmdbMatchStatus = TmdbMatchStatus.MATCHED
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
 * Integrates The Movie Database (TMDB) v3 API (`BuildConfig.TMDB_API_KEY`) for automatic enrichment of
 * `movie.json` and `series.json`:
 * - Fetches official Movie/TV posters, high-res backdrops, synopses, ratings, release years, runtimes,
 *   genres, countries, cast & crew photos, season posters, and per-season episode titles & still images.
 */
object TmdbRepository {

    const val TMDB_IMAGE_W500 = "https://image.tmdb.org/t/p/w500"
    const val TMDB_IMAGE_W780 = "https://image.tmdb.org/t/p/w780"
    const val TMDB_IMAGE_ORIGINAL = "https://image.tmdb.org/t/p/original"
    const val TMDB_IMAGE_W185 = "https://image.tmdb.org/t/p/w185"

    private val enrichmentCache = ConcurrentHashMap<String, TmdbEnrichmentResult>()
    private val seasonEpisodesCache = ConcurrentHashMap<String, Map<Int, TmdbSeasonEpisodeMeta>>()
    private val personFilmographyCache = ConcurrentHashMap<String, CastFilmographyResult>()
    private val personAvatarCache = ConcurrentHashMap<String, String>()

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

    fun resolveTmdbApiKey(): String {
        val fromBuildConfig = try {
            BuildConfig.TMDB_API_KEY.trim()
        } catch (_: Exception) {
            ""
        }
        return if (fromBuildConfig.isNotBlank() &&
            !fromBuildConfig.equals("YOUR_TMDB_API_KEY", ignoreCase = true) &&
            !fromBuildConfig.equals("null", ignoreCase = true)
        ) {
            fromBuildConfig
        } else {
            ""
        }
    }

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
        explicitApiKey: String = resolveTmdbApiKey(),
        translatedEnglishHint: String = ""
    ): TmdbEnrichmentResult? = withContext(Dispatchers.IO) {
        enrichmentCache[media.id]?.let { cached ->
            if (cached.tmdbId > 0) return@withContext cached
            if (translatedEnglishHint.isBlank() && TitleTranslationService.containsCjk(media.title)) return@withContext cached
        }
        if (explicitApiKey.isBlank()) return@withContext null

        try {
            val mediaType = when {
                media.tmdbUrl.contains("/tv/", ignoreCase = true) -> "tv"
                media.tmdbUrl.contains("/movie/", ignoreCase = true) -> "movie"
                media.isSeries -> "tv"
                else -> "movie"
            }
            var tmdbId = media.tmdbId.toInt()
            var matchStatus = if (tmdbId > 0) TmdbMatchStatus.MATCHED else TmdbMatchStatus.UNMATCHED
            if (tmdbId <= 0 && media.tmdbUrl.isNotBlank()) {
                tmdbId = CatalogJsonLoader.extractTmdbIdFromUrl(media.tmdbUrl).toInt()
                if (tmdbId > 0) matchStatus = TmdbMatchStatus.MATCHED
            }

            // If no explicit TMDB ID, run confidence-scored bilingual search (original Chinese + English hint)
            if (tmdbId <= 0) {
                val (candidateId, confidenceStatus) = searchTmdbIdWithConfidence(
                    media = media,
                    mediaType = mediaType,
                    apiKey = explicitApiKey,
                    translatedEnglishHint = translatedEnglishHint
                )
                matchStatus = confidenceStatus
                if (confidenceStatus == TmdbMatchStatus.MATCHED && candidateId > 0) {
                    tmdbId = candidateId
                } else {
                    val reviewOnly = TmdbEnrichmentResult(
                        tmdbId = 0,
                        posterUrl = media.posterUrl,
                        backdropUrl = media.backdropUrl,
                        cast = media.cast,
                        matchStatus = confidenceStatus
                    )
                    enrichmentCache[media.id] = reviewOnly
                    return@withContext reviewOnly
                }
            }

            var detailsJson: JSONObject? = null
            if (tmdbId > 0) {
                detailsJson = fetchTmdbDetailsJson(mediaType, tmdbId, explicitApiKey)
            }

            // If direct TMDB ID returned 404 (e.g. placeholder ID), fall back to confidence-scored title search
            if (detailsJson == null) {
                val (searchedId, fallbackStatus) = searchTmdbIdWithConfidence(media, mediaType, explicitApiKey)
                if (fallbackStatus == TmdbMatchStatus.MATCHED && searchedId > 0 && searchedId != tmdbId) {
                    tmdbId = searchedId
                    detailsJson = fetchTmdbDetailsJson(mediaType, tmdbId, explicitApiKey)
                }
            }

            val json = detailsJson ?: return@withContext null

            val pPath = json.optString("poster_path", "").trim()
            val bPath = json.optString("backdrop_path", "").trim()
            val posterUrl = if (pPath.startsWith("/")) "$TMDB_IMAGE_W500$pPath" else media.posterUrl
            val backdropUrl = if (bPath.startsWith("/")) "$TMDB_IMAGE_W780$bPath" else media.backdropUrl
            val overview = json.optString("overview", "").trim()
            val voteAvg = json.optDouble("vote_average", 0.0)
            val ratingStr = if (voteAvg > 0.1) String.format(Locale.US, "%.1f", voteAvg) else ""

            val rawDate = if (media.isSeries) {
                json.optString("first_air_date", "")
            } else {
                json.optString("release_date", "")
            }.trim()
            val releaseYear = rawDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()

            val runtimeMinutes = if (!media.isSeries) {
                json.optInt("runtime", 0)
            } else {
                json.optJSONArray("episode_run_time")?.optInt(0, 0) ?: 0
            }
            val durationLabel = if (!media.isSeries) {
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

            var castList = emptyList<CastMember>()
            var directorName = ""
            json.optJSONObject("credits")?.let { creditsObj ->
                castList = parseTmdbCreditsJson(creditsObj.toString())
                val crewArr = creditsObj.optJSONArray("crew")
                if (crewArr != null) {
                    for (i in 0 until crewArr.length()) {
                        val crew = crewArr.optJSONObject(i) ?: continue
                        val job = crew.optString("job", "")
                        if (job.equals("Director", true) || job.equals("Executive Producer", true)) {
                            directorName = crew.optString("name", "").trim()
                            if (job.equals("Director", true)) break
                        }
                    }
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
            if (media.isSeries) {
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

            val englishTitle = if (media.isSeries) {
                json.optString("name", "").trim()
            } else {
                json.optString("title", "").trim()
            }

            val enriched = TmdbEnrichmentResult(
                tmdbId = tmdbId.coerceAtLeast(0),
                englishTitle = englishTitle,
                posterUrl = posterUrl.ifBlank { media.posterUrl },
                backdropUrl = backdropUrl.ifBlank { media.backdropUrl },
                cast = castList.ifEmpty { media.cast },
                overview = overview,
                rating = ratingStr,
                releaseYear = releaseYear,
                releaseDate = rawDate,
                durationLabel = durationLabel,
                runtimeMinutes = runtimeMinutes,
                primaryGenre = genres.firstOrNull().orEmpty(),
                genres = genres,
                productionCountries = countries,
                director = directorName,
                seasons = tmdbSeasons
            )
            if (!isTmdbResultCompatibleWithMedia(media, enriched)) {
                return@withContext null
            }
            enrichmentCache[media.id] = enriched
            enriched
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Guards against applying a mismatched TMDB title/poster onto a Hongniu/catalog stream.
     * Note: Never rejects a playable stream just because its TMDB release date is in the future.
     */
    fun isTmdbResultCompatibleWithMedia(
        media: MediaContent,
        tmdb: TmdbEnrichmentResult
    ): Boolean {
        if (media.tmdbId > 0L && tmdb.tmdbId.toLong() == media.tmdbId) return true
        val tmdbTitleNorm = tmdb.englishTitle.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ").trim()
        if (tmdbTitleNorm.isBlank()) return true

        val candidateTitles = listOf(media.title, media.alternativeTitle, media.originalTitle)
            .map { it.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ").trim() }
            .filter { it.isNotBlank() }

        // If media only has non-Latin title (e.g., CJK before translation), allow TMDB match if year isn't wildly off
        val hasLatinCandidate = candidateTitles.any { it.any { c -> c in 'a'..'z' } }
        val titleMatches = if (!hasLatinCandidate) {
            true
        } else {
            val tmdbTokens = tmdbTitleNorm.split(Regex("\\s+")).filter { it.length >= 2 }.toSet()
            candidateTitles.any { cand ->
                cand == tmdbTitleNorm ||
                    cand.contains(tmdbTitleNorm) ||
                    tmdbTitleNorm.contains(cand) ||
                    run {
                        val candTokens = cand.split(Regex("\\s+")).filter { it.length >= 2 }.toSet()
                        if (candTokens.isEmpty() || tmdbTokens.isEmpty()) false
                        else {
                            val overlap = candTokens.intersect(tmdbTokens).size
                            val ratio = overlap.toDouble() / minOf(candTokens.size, tmdbTokens.size).toDouble()
                            overlap >= 1 && ratio >= 0.5
                        }
                    }
            }
        }
        if (!titleMatches) return false

        val mediaYear = media.releaseYear.trim().take(4).toIntOrNull()
        val tmdbYear = tmdb.releaseYear.trim().take(4).toIntOrNull()
        if (mediaYear != null && tmdbYear != null && kotlin.math.abs(mediaYear - tmdbYear) > 3) {
            return false
        }
        return true
    }

    private fun buildTmdbRequest(pathAndQuery: String, apiKey: String): Request {
        val cleanKey = apiKey.trim()
        val isBearerV4 = cleanKey.length > 45 && cleanKey.contains(".")
        val baseUrl = "https://api.themoviedb.org/3/$pathAndQuery"
        val finalUrl = if (isBearerV4) {
            baseUrl
        } else {
            val sep = if (baseUrl.contains("?")) "&" else "?"
            "$baseUrl${sep}api_key=$cleanKey"
        }
        val builder = Request.Builder()
            .url(finalUrl)
            .header("Accept", "application/json")
            .get()
        if (isBearerV4) {
            builder.header("Authorization", "Bearer $cleanKey")
        }
        return builder.build()
    }

    private fun fetchTmdbDetailsJson(mediaType: String, tmdbId: Int, apiKey: String): JSONObject? {
        return try {
            val appendParam = if (mediaType == "tv") "credits,aggregate_credits" else "credits"
            val req = buildTmdbRequest("$mediaType/$tmdbId?language=en-US&append_to_response=$appendParam", apiKey)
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

    private fun searchTmdbIdWithConfidence(
        media: MediaContent,
        mediaType: String,
        apiKey: String,
        translatedEnglishHint: String = ""
    ): Pair<Int, TmdbMatchStatus> {
        val qualitySuffixRegex = Regex("\\b(HD|CAM|TS|TC|4K|1080P|720P|480P|HDTV|WEBRIP|WEB-DL|BLURAY|BDRIP|DVDRIP|SUB|DUB)\\b", RegexOption.IGNORE_CASE)
        val rawCleaned = listOf(
            translatedEnglishHint,
            media.title,
            media.originalTitle,
            media.alternativeTitle.substringBefore("/").trim()
        )
            .map {
                it.replace(Regex("\\(.*?\\)"), "")
                    .replace(Regex("《|》|【|】|\\[.*?]"), "")
                    .replace(qualitySuffixRegex, "")
                    .substringBefore(" - ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { it.length >= 2 }

        // If title ends in a sequel number (e.g. "Spider-man 4"), also add franchise root ("Spider-man") paired with release year
        val targetYear = media.releaseYear.filter { it.isDigit() }.take(4).toIntOrNull()
        val candidateTitles = buildList {
            addAll(rawCleaned)
            if (targetYear != null) {
                rawCleaned.forEach { title ->
                    val strippedSequel = title.replace(Regex("\\s+[0-9]{1,2}$"), "").trim()
                    if (strippedSequel.length >= 4 && strippedSequel != title) {
                        add(strippedSequel)
                    }
                }
            }
        }.distinct()

        var bestId = 0
        var bestScore = 0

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
                    val searchReq = buildTmdbRequest(
                        "search/$mediaType?language=$lang&query=$encodedQuery&include_adult=false$yearParam",
                        apiKey
                    )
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

                            var score = 0
                            val normQuery = normalizeForCompare(q)
                            val normTitle = normalizeForCompare(rTitle)
                            val normOrig = normalizeForCompare(rOrig)
                            val normOrigMedia = normalizeForCompare(media.originalTitle)

                            val qWords = q.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ")
                                .split(Regex("\\s+")).filter { it.length >= 2 }.toSet()
                            val rWords = rTitle.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s]"), " ")
                                .split(Regex("\\s+")).filter { it.length >= 2 }.toSet()
                            val wordOverlap = if (qWords.isNotEmpty() && rWords.isNotEmpty()) {
                                qWords.intersect(rWords).size
                            } else 0
                            val wordRatio = if (qWords.isNotEmpty() && rWords.isNotEmpty()) {
                                wordOverlap.toDouble() / minOf(qWords.size, rWords.size).toDouble()
                            } else 0.0

                            val isExactTitleMatch = normQuery == normTitle || normQuery == normOrig ||
                                (normOrigMedia.length >= 2 && (normOrigMedia == normTitle || normOrigMedia == normOrig))
                            when {
                                isExactTitleMatch -> score += 68
                                normTitle.contains(normQuery) || normOrig.contains(normQuery) ||
                                    (normQuery.contains(normTitle) && normTitle.length >= 3) -> score += 48
                                wordOverlap >= 2 && wordRatio >= 0.5 -> score += 46
                                wordOverlap >= 1 && wordRatio >= 0.65 && qWords.size <= 2 -> score += 38
                            }

                            if (targetYear != null && rDate != null) {
                                val diff = kotlin.math.abs(targetYear - rDate)
                                score += when {
                                    diff == 0 -> 30
                                    diff == 1 -> 20
                                    diff == 2 -> 10
                                    isExactTitleMatch && rDate >= 2024 && targetYear >= 2024 -> 6
                                    else -> -12
                                }
                            } else if (isExactTitleMatch) {
                                // Exact title match when provider/TMDB release date is not finalized yet (e.g. upcoming 2026/2027 titles)
                                score += 14
                            }

                            if (media.originalLanguage.isNotBlank() &&
                                media.originalLanguage.lowercase(Locale.US).startsWith(rLang) &&
                                rLang.isNotBlank()
                            ) {
                                score += 10
                            }
                            if (hasPoster) score += 4

                            if (score > bestScore) {
                                bestScore = score
                                bestId = id
                            }
                        }
                    }
                } catch (_: Exception) {
                }
                if (bestScore >= 75) break
            }
            if (bestScore >= 75) break
        }

        return when {
            bestId > 0 && bestScore >= 60 -> bestId to TmdbMatchStatus.MATCHED
            bestId > 0 && bestScore >= 40 -> 0 to TmdbMatchStatus.MANUAL_REVIEW
            else -> 0 to TmdbMatchStatus.UNMATCHED
        }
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
        seasonNumber: Int,
        explicitApiKey: String = resolveTmdbApiKey()
    ): Map<Int, TmdbSeasonEpisodeMeta> = withContext(Dispatchers.IO) {
        if (tmdbTvId <= 0L || seasonNumber <= 0 || explicitApiKey.isBlank()) return@withContext emptyMap()
        val cacheKey = "${tmdbTvId}_s$seasonNumber"
        seasonEpisodesCache[cacheKey]?.let { return@withContext it }

        try {
            val url = "https://api.themoviedb.org/3/tv/$tmdbTvId/season/$seasonNumber?api_key=$explicitApiKey"
            val req = Request.Builder().url(url).get().build()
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
            return media.copy(
                title = fallbackEnglishTitle,
                originalTitle = originalSourceTitle,
                synopsis = fallbackSynopsis,
                tmdbMatchStatus = res?.matchStatus ?: media.tmdbMatchStatus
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
            addAll(media.subGenres)
            addAll(res.genres)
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

        val approvedMediaType = if (media.isSeries) "tv" else "movie"
        val approvedTmdbUrl = media.tmdbUrl.ifBlank {
            "https://www.themoviedb.org/$approvedMediaType/${res.tmdbId}"
        }

        val keepPlayableFromProvider = media.hasPlayableStream
        return media.copy(
            title = resolvedTitle,
            originalTitle = originalSourceTitle,
            tmdbId = res.tmdbId.toLong(),
            tmdbUrl = approvedTmdbUrl,
            tmdbMatchStatus = TmdbMatchStatus.MATCHED,
            posterUrl = res.posterUrl.ifBlank { media.posterUrl },
            backdropUrl = res.backdropUrl.ifBlank { media.backdropUrl },
            cast = if (res.cast.isNotEmpty()) res.cast else media.cast,
            synopsis = resolvedSynopsis,
            rating = res.rating.ifBlank { media.rating },
            releaseYear = res.releaseYear.ifBlank { media.releaseYear },
            releaseDate = res.releaseDate.ifBlank { media.releaseDate },
            duration = if (!media.isSeries && res.durationLabel.isNotBlank()) res.durationLabel else media.duration,
            runtimeMinutes = if (res.runtimeMinutes > 0) res.runtimeMinutes else media.runtimeMinutes,
            genre = if (media.genre.isBlank() && res.primaryGenre.isNotBlank()) res.primaryGenre else media.genre,
            subGenres = mergedSubGenres,
            productionCountries = res.productionCountries.ifEmpty { media.productionCountries },
            production = res.productionCountries.joinToString(" • ").ifBlank { media.production },
            director = res.director.ifBlank { media.director },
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
        val apiKey = resolveTmdbApiKey()
        if (apiKey.isBlank()) return@withContext

        val trendingIds = linkedSetOf<Long>()
        val trendingTitles = linkedSetOf<String>()
        val topRatedIds = linkedSetOf<Long>()

        val endpoints = listOf(
            "https://api.themoviedb.org/3/trending/movie/week?api_key=$apiKey&language=en-US" to false,
            "https://api.themoviedb.org/3/movie/now_playing?api_key=$apiKey&language=en-US&page=1" to false,
            "https://api.themoviedb.org/3/trending/tv/week?api_key=$apiKey&language=en-US" to false,
            "https://api.themoviedb.org/3/movie/top_rated?api_key=$apiKey&language=en-US&page=1" to true
        )

        for ((url, isTopRated) in endpoints) {
            try {
                val req = Request.Builder().url(url).get().build()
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
            _tmdbTrendingSpotlight.value = TmdbTrendingSpotlight(
                trendingTmdbIds = trendingIds,
                trendingNormalizedTitles = trendingTitles,
                topRatedTmdbIds = topRatedIds,
                fetchedAtMs = now
            )
        }
    }

    /**
     * Scores an in-app media item for Hero Slider / Latest Recommended placement:
     * - Strongly boosts current-year (2026) and recent (2025) movies available in the app
     * - Strongly boosts titles currently Trending / Now Playing / Top Rated on TMDB
     * - Rewards strong TMDB ratings (7.0+)
     */
    fun tmdbLatestAndTrendingBoost(
        media: MediaContent,
        spotlight: TmdbTrendingSpotlight = _tmdbTrendingSpotlight.value
    ): Int {
        var score = 0
        val year = media.releaseYear.trim().toIntOrNull() ?: 0
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        when {
            year >= currentYear -> score += 110
            year == currentYear - 1 -> score += 75
            year == currentYear - 2 -> score += 35
        }
        val normTitle = normalizeForCompare(media.title)
        val normOrig = normalizeForCompare(media.originalTitle)
        val isTrendingHit = (media.tmdbId > 0L && media.tmdbId in spotlight.trendingTmdbIds) ||
            (normTitle.isNotBlank() && normTitle in spotlight.trendingNormalizedTitles) ||
            (normOrig.isNotBlank() && normOrig in spotlight.trendingNormalizedTitles)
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
        val apiKey = resolveTmdbApiKey()
        if (apiKey.isBlank()) return@withContext emptyList()

        data class DiscoveryFeed(
            val url: String,
            val isTv: Boolean,
            val isUpcomingFeed: Boolean = false,
            val isAnimeFeed: Boolean = false
        )

        val feeds = buildList {
            add(DiscoveryFeed("https://api.themoviedb.org/3/trending/movie/week?api_key=$apiKey&language=en-US&include_adult=false", isTv = false))
            add(DiscoveryFeed("https://api.themoviedb.org/3/movie/now_playing?api_key=$apiKey&language=en-US&page=1&include_adult=false", isTv = false))
            add(DiscoveryFeed("https://api.themoviedb.org/3/movie/upcoming?api_key=$apiKey&language=en-US&page=1&include_adult=false", isTv = false, isUpcomingFeed = true))
            add(DiscoveryFeed("https://api.themoviedb.org/3/movie/popular?api_key=$apiKey&language=en-US&page=1&include_adult=false", isTv = false))
            add(DiscoveryFeed("https://api.themoviedb.org/3/movie/top_rated?api_key=$apiKey&language=en-US&page=1&include_adult=false", isTv = false))
            add(DiscoveryFeed("https://api.themoviedb.org/3/trending/tv/week?api_key=$apiKey&language=en-US&include_adult=false", isTv = true))
            add(DiscoveryFeed("https://api.themoviedb.org/3/tv/popular?api_key=$apiKey&language=en-US&page=1&include_adult=false", isTv = true))
            if (includeAnime) {
                add(DiscoveryFeed("https://api.themoviedb.org/3/discover/tv?api_key=$apiKey&language=en-US&with_genres=16&with_original_language=ja&sort_by=popularity.desc&include_adult=false", isTv = true, isAnimeFeed = true))
                add(DiscoveryFeed("https://api.themoviedb.org/3/discover/movie?api_key=$apiKey&language=en-US&with_genres=16&with_original_language=ja&sort_by=popularity.desc&include_adult=false", isTv = false, isAnimeFeed = true))
            }
        }

        val collected = linkedMapOf<String, MediaContent>()
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }

        for (feed in feeds) {
            try {
                val req = Request.Builder().url(feed.url).get().build()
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
                        val posterPath = obj.optString("poster_path", "").trim()
                        val backdropPath = obj.optString("backdrop_path", "").trim()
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

                        val resolvedPoster = if (posterPath.isNotBlank()) {
                            "https://image.tmdb.org/t/p/w500$posterPath"
                        } else {
                            "https://image.tmdb.org/t/p/w780$backdropPath"
                        }
                        val resolvedBackdrop = if (backdropPath.isNotBlank()) {
                            "https://image.tmdb.org/t/p/w780$backdropPath"
                        } else resolvedPoster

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
        tmdbPersonIdHint: Int = 0,
        explicitApiKey: String = resolveTmdbApiKey()
    ): CastFilmographyResult? = withContext(Dispatchers.IO) {
        val cleanName = personName.trim()
        if (cleanName.isBlank() && tmdbPersonIdHint <= 0) return@withContext null
        val cacheKey = if (tmdbPersonIdHint > 0) "id_$tmdbPersonIdHint" else cleanName.lowercase(Locale.US)
        personFilmographyCache[cacheKey]?.let { return@withContext it }
        if (explicitApiKey.isBlank()) return@withContext null

        try {
            var resolvedPersonId = tmdbPersonIdHint
            var fallbackName = cleanName
            var fallbackProfile = ""

            if (resolvedPersonId <= 0 && cleanName.isNotBlank()) {
                val encoded = URLEncoder.encode(cleanName, "UTF-8")
                val searchUrl = "https://api.themoviedb.org/3/search/person?api_key=$explicitApiKey&language=en-US&query=$encoded&include_adult=false"
                httpClient.newCall(Request.Builder().url(searchUrl).get().build()).execute().use { resp ->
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

            if (resolvedPersonId <= 0) return@withContext null

            val detailUrl = "https://api.themoviedb.org/3/person/$resolvedPersonId?api_key=$explicitApiKey&language=en-US&append_to_response=combined_credits"
            httpClient.newCall(Request.Builder().url(detailUrl).get().build()).execute().use { resp ->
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
        personName: String,
        explicitApiKey: String = resolveTmdbApiKey()
    ): String = withContext(Dispatchers.IO) {
        val clean = personName.trim()
        if (clean.isBlank()) return@withContext ""
        val key = clean.lowercase(Locale.US)
        personAvatarCache[key]?.let { return@withContext it }
        if (explicitApiKey.isBlank()) return@withContext ""
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://api.themoviedb.org/3/search/person?api_key=$explicitApiKey&language=en-US&query=$encoded&include_adult=false"
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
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
}
