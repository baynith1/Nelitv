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
    val durationLabel: String = "",
    val runtimeMinutes: Int = 0,
    val primaryGenre: String = "",
    val genres: List<String> = emptyList(),
    val productionCountries: List<String> = emptyList(),
    val director: String = "",
    val seasons: List<SeriesSeason> = emptyList(),
    val matchStatus: TmdbMatchStatus = TmdbMatchStatus.MATCHED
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
            if (cached.tmdbId > 0 || translatedEnglishHint.isBlank()) return@withContext cached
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
                durationLabel = durationLabel,
                runtimeMinutes = runtimeMinutes,
                primaryGenre = genres.firstOrNull().orEmpty(),
                genres = genres,
                productionCountries = countries,
                director = directorName,
                seasons = tmdbSeasons
            )
            enrichmentCache[media.id] = enriched
            enriched
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchTmdbDetailsJson(mediaType: String, tmdbId: Int, apiKey: String): JSONObject? {
        return try {
            val appendParam = if (mediaType == "tv") "credits,aggregate_credits" else "credits"
            val url = "https://api.themoviedb.org/3/$mediaType/$tmdbId?api_key=$apiKey&language=en-US&append_to_response=$appendParam"
            val req = Request.Builder().url(url).get().build()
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
        val candidateTitles = listOf(
            translatedEnglishHint,
            media.title,
            media.originalTitle,
            media.alternativeTitle.substringBefore("/").trim()
        )
            .map {
                it.replace(Regex("\\(.*?\\)"), "")
                    .replace(Regex("《|》|【|】"), "")
                    .substringBefore(" - ")
                    .trim()
            }
            .filter { it.length >= 2 }
            .distinct()

        val targetYear = media.releaseYear.filter { it.isDigit() }.take(4).toIntOrNull()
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
                    val searchUrl =
                        "https://api.themoviedb.org/3/search/$mediaType?api_key=$apiKey&language=$lang&query=$encodedQuery&include_adult=false$yearParam"
                    val searchReq = Request.Builder().url(searchUrl).get().build()
                    httpClient.newCall(searchReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        val results = JSONObject(body).optJSONArray("results") ?: return@use
                        val limit = minOf(results.length(), 6)
                        for (i in 0 until limit) {
                            val item = results.optJSONObject(i) ?: continue
                            val id = item.optInt("id", 0)
                            if (id <= 0) continue
                            val rTitle = item.optString("title", item.optString("name", "")).trim()
                            val rOrig = item.optString("original_title", item.optString("original_name", "")).trim()
                            val rDate = item.optString("release_date", item.optString("first_air_date", "")).take(4).toIntOrNull()
                            val rLang = item.optString("original_language", "").lowercase(Locale.US)

                            var score = 0
                            val normQuery = normalizeForCompare(q)
                            val normTitle = normalizeForCompare(rTitle)
                            val normOrig = normalizeForCompare(rOrig)
                            val normOrigMedia = normalizeForCompare(media.originalTitle)

                            when {
                                normQuery == normTitle || normQuery == normOrig ||
                                    (normOrigMedia.length >= 2 && (normOrigMedia == normTitle || normOrigMedia == normOrig)) -> score += 62
                                normTitle.contains(normQuery) || normOrig.contains(normQuery) ||
                                    (normQuery.contains(normTitle) && normTitle.length >= 3) -> score += 40
                            }

                            if (targetYear != null && rDate != null) {
                                val diff = kotlin.math.abs(targetYear - rDate)
                                score += when {
                                    diff == 0 -> 30
                                    diff == 1 -> 18
                                    diff <= 2 -> 6
                                    else -> -20
                                }
                            } else if (targetYear == null && score >= 62) {
                                // Exact title match when provider omitted release year
                                score += 10
                            }

                            if (media.originalLanguage.isNotBlank() &&
                                media.originalLanguage.lowercase(Locale.US).startsWith(rLang) &&
                                rLang.isNotBlank()
                            ) {
                                score += 10
                            }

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
            bestId > 0 && bestScore >= 68 -> bestId to TmdbMatchStatus.MATCHED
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
            duration = if (!media.isSeries && res.durationLabel.isNotBlank()) res.durationLabel else media.duration,
            runtimeMinutes = if (res.runtimeMinutes > 0) res.runtimeMinutes else media.runtimeMinutes,
            genre = if (media.genre.isBlank() && res.primaryGenre.isNotBlank()) res.primaryGenre else media.genre,
            subGenres = mergedSubGenres,
            productionCountries = res.productionCountries.ifEmpty { media.productionCountries },
            production = res.productionCountries.joinToString(" • ").ifBlank { media.production },
            director = res.director.ifBlank { media.director },
            seasons = mergedSeasons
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
}
