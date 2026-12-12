package com.example.data

import android.content.Context
import com.example.model.AudioTrackOption
import com.example.model.EpisodeItem
import com.example.model.MediaContent
import com.example.model.SeriesSeason
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class LoadedJsonCatalog(
    val media: List<MediaContent>,
    val episodes: List<EpisodeItem>
)

/**
 * Loads the complete Neliplay Movie & Series catalog directly from bundled `movie.json` and `series.json`
 * (synced into Android assets from project root at build time).
 *
 * Supports:
 * - `movie.json`: direct `streamUrl`, `streamDomains` + `streamDomainKey`/`streamPath`, multi-language `tracks`,
 *   and `tmdbUrl` for automatic TMDB enrichment.
 * - `series.json`: BOTH structured `"series"` JSON entries AND plain-text `"cvEntries"` (or raw CV text):
 *     Mama ana
 *     season 1
 *     tmdb link (https://www.themoviedb.org/tv/93405)
 *     ep 01 (https://...)
 *     ep 02 (https://...)
 *   Automatically merges multiple seasons sharing the same series name or TMDB ID into a single multi-season Series.
 */
object CatalogJsonLoader {

    private data class RawSeriesSeasonBlock(
        val name: String,
        val tmdbUrl: String,
        val tmdbId: Long,
        val seasonNumber: Int,
        val genre: String,
        val country: String,
        val year: String,
        val lang: String,
        val posterUrl: String,
        val backdropUrl: String,
        val episodes: List<RawEpisodeEntry>
    )

    private data class RawEpisodeEntry(
        val episodeNumber: Int,
        val title: String,
        val streamUrl: String,
        val audioTracks: List<AudioTrackOption> = emptyList()
    )

    fun loadCatalog(context: Context): LoadedJsonCatalog {
        val moviesText = readAssetText(context, "movie.json")
        val seriesText = readAssetText(context, "series.json")

        val movies = parseMoviesJson(moviesText)
        val (seriesList, episodesList) = parseSeriesJsonOrCv(seriesText)

        return LoadedJsonCatalog(
            media = movies + seriesList,
            episodes = episodesList
        )
    }

    private fun readAssetText(context: Context, fileName: String): String {
        return try {
            context.assets.open(fileName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Throwable) {
            ""
        }
    }

    fun extractTmdbIdFromUrl(url: String?): Long {
        if (url.isNullOrBlank()) return 0L
        val clean = url.trim()
        clean.toLongOrNull()?.let { return it }
        val match = Regex("(?:movie|tv)/(\\d+)", RegexOption.IGNORE_CASE).find(clean)
        return match?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
    }

    private fun parseStreamDomains(root: JSONObject): Map<String, String> {
        val obj = root.optJSONObject("streamDomains") ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k, "").trim().removeSuffix("/")
            if (k.isNotBlank() && v.isNotBlank()) {
                map[k.trim()] = v
            }
        }
        return map
    }

    private fun resolveStreamUrl(
        directUrl: String,
        domainKey: String,
        streamPath: String,
        domains: Map<String, String>
    ): String {
        val cleanDirect = directUrl.trim()
        if (cleanDirect.isNotBlank()) return cleanDirect
        val domainBase = domains[domainKey.trim()].orEmpty().removeSuffix("/")
        val cleanPath = streamPath.trim()
        if (domainBase.isNotBlank() && cleanPath.isNotBlank()) {
            val normalizedPath = if (cleanPath.startsWith("/")) cleanPath else "/$cleanPath"
            return "$domainBase$normalizedPath"
        }
        return cleanPath
    }

    private fun detectStreamFormat(url: String): String {
        val lower = url.substringBefore("?").lowercase(Locale.US)
        return when {
            lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".ts") -> "mp4"
            lower.endsWith(".mpd") -> "dash"
            else -> "hls"
        }
    }

    private fun languageCodeToLabel(lang: String): String {
        return when (lang.trim().lowercase(Locale.US)) {
            "sw", "swahili", "kiswahili" -> "Swahili"
            "en", "eng", "english" -> "English"
            "fr", "french" -> "French"
            "hi", "hindi" -> "Hindi"
            "ko", "korean" -> "Korean"
            "es", "spanish" -> "Spanish"
            else -> lang.trim().uppercase(Locale.US).ifBlank { "Original" }
        }
    }

    fun parseMoviesJson(rawJson: String): List<MediaContent> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(rawJson)
            val domains = parseStreamDomains(root)
            val moviesArr = root.optJSONArray("movies") ?: return emptyList()

            buildList {
                for (i in 0 until moviesArr.length()) {
                    val item = moviesArr.optJSONObject(i) ?: continue
                    val title = item.optString("title", "").trim()
                    if (title.isBlank()) continue

                    val number = item.optInt("number", i + 1)
                    val tmdbUrl = item.optString("tmdbUrl", "")
                        .ifBlank { item.optString("tmdbLink", "") }
                        .trim()
                    val tmdbId = item.optLong("tmdbId", 0L).takeIf { it > 0L }
                        ?: extractTmdbIdFromUrl(tmdbUrl)

                    val tracks = mutableListOf<AudioTrackOption>()
                    val tracksArr = item.optJSONArray("tracks")
                    if (tracksArr != null) {
                        for (t in 0 until tracksArr.length()) {
                            val tObj = tracksArr.optJSONObject(t) ?: continue
                            val tLang = tObj.optString("lang", "en").trim()
                            val tUrl = resolveStreamUrl(
                                directUrl = tObj.optString("streamUrl", ""),
                                domainKey = tObj.optString("streamDomainKey", ""),
                                streamPath = tObj.optString("streamPath", ""),
                                domains = domains
                            )
                            if (tUrl.isNotBlank()) {
                                tracks.add(
                                    AudioTrackOption(
                                        lang = tLang.lowercase(Locale.US),
                                        label = tObj.optString("label", "").ifBlank { languageCodeToLabel(tLang) },
                                        streamUrl = tUrl
                                    )
                                )
                            }
                        }
                    }

                    val primaryStream = resolveStreamUrl(
                        directUrl = item.optString("streamUrl", ""),
                        domainKey = item.optString("streamDomainKey", ""),
                        streamPath = item.optString("streamPath", ""),
                        domains = domains
                    ).ifBlank {
                        tracks.firstOrNull { it.lang.equals("sw", true) }?.streamUrl
                            ?: tracks.firstOrNull()?.streamUrl.orEmpty()
                    }

                    val lang = item.optString("lang", "").trim().lowercase(Locale.US)
                    val hasSwahili = lang == "sw" || lang == "swahili" ||
                        tracks.any { it.lang.equals("sw", true) } ||
                        title.contains("swahili", ignoreCase = true)

                    val genre = item.optString("genre", "Action").trim().ifBlank { "Action" }
                    val country = item.optString("country", "International").trim().ifBlank { "International" }
                    val year = item.optString("year", "").trim()
                        .ifBlank { item.optInt("year", 2026).takeIf { it > 1900 }?.toString() ?: "2026" }
                    val rating = item.optString("rating", "8.0").trim().ifBlank { "8.0" }
                    val duration = item.optString("duration", "1h 55m").trim().ifBlank { "1h 55m" }
                    val posterUrl = item.optString("posterUrl", "").trim()
                    val backdropUrl = item.optString("backdropUrl", "").trim().ifBlank { posterUrl }
                    val synopsis = item.optString("synopsis", "").trim()
                        .ifBlank { "$title ($year) • $genre cinema from $country streaming in HD on Neliplay." }

                    val slug = title.lowercase(Locale.US)
                        .replace(Regex("[^a-z0-9]+"), "_")
                        .trim('_')
                        .take(36)
                    val id = if (tmdbId > 0L) "json_mov_${tmdbId}_$number" else "json_mov_${number}_$slug"

                    val subGenres = buildList {
                        add("Popular")
                        add("Movies")
                        add(genre)
                        if (hasSwahili) add("Swahili")
                    }.distinct()

                    val bunnySources = buildList {
                        val primaryAudioLang = if (hasSwahili) "Swahili Narrated" else com.example.model.inferVerifiedAudioLanguage(lang)
                        if (primaryStream.isNotBlank()) {
                            add(
                                com.example.model.PlaybackSourceOption(
                                    sourceName = "neliplay_bunny",
                                    label = "Bunny CDN (HD)",
                                    streamUrl = primaryStream,
                                    format = detectStreamFormat(primaryStream),
                                    isDirectPlayable = true,
                                    isAuthorized = true,
                                    providerName = "neliplay_bunny",
                                    providerRecordId = id,
                                    audioLanguage = primaryAudioLang,
                                    versionLabel = if (hasSwahili) "Swahili Narrated • Bunny HD" else "$primaryAudioLang • Bunny HD",
                                    availabilityStatus = "available"
                                )
                            )
                        }
                        tracks.forEach { t ->
                            if (t.streamUrl.isNotBlank() && none { it.streamUrl == t.streamUrl }) {
                                val tAudioLang = if (t.lang.equals("sw", true)) {
                                    "Swahili Narrated"
                                } else {
                                    com.example.model.inferVerifiedAudioLanguage(t.lang)
                                }
                                add(
                                    com.example.model.PlaybackSourceOption(
                                        sourceName = "bunny_track_${t.lang}",
                                        label = t.label.ifBlank { tAudioLang },
                                        streamUrl = t.streamUrl,
                                        format = detectStreamFormat(t.streamUrl),
                                        isDirectPlayable = true,
                                        isAuthorized = true,
                                        providerName = "neliplay_bunny",
                                        providerRecordId = id,
                                        audioLanguage = tAudioLang,
                                        versionLabel = "${t.label.ifBlank { tAudioLang }} • Bunny CDN",
                                        availabilityStatus = "available"
                                    )
                                )
                            }
                        }
                    }

                    add(
                        MediaContent(
                            id = id,
                            title = title,
                            originalTitle = title,
                            originalLanguage = lang.ifBlank { if (hasSwahili) "sw" else "Unknown Language" },
                            type = "movie",
                            posterUrl = posterUrl,
                            backdropUrl = backdropUrl,
                            streamUrl = primaryStream,
                            streamFormat = detectStreamFormat(primaryStream),
                            genre = genre,
                            subGenres = subGenres,
                            duration = duration,
                            rating = rating,
                            director = "Neliplay Cinema",
                            screenplay = if (hasSwahili) "Swahili Narrated" else "Original Audio",
                            production = country,
                            synopsis = synopsis,
                            isTrending = true,
                            isKids = genre.equals("Animation", true) || genre.equals("Kids", true),
                            releaseYear = year,
                            narrated = hasSwahili,
                            narrationLanguage = if (hasSwahili) "Swahili" else "",
                            downloadEnabled = true,
                            featured = true,
                            published = true,
                            tmdbId = tmdbId,
                            productionCountries = listOf(country),
                            audioTracks = tracks,
                            playbackSources = bunnySources,
                            providerId = id,
                            providerName = "neliplay_bunny",
                            tmdbUrl = tmdbUrl
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun parseSeriesJsonOrCv(rawText: String): Pair<List<MediaContent>, List<EpisodeItem>> {
        if (rawText.isBlank()) return emptyList<MediaContent>() to emptyList()
        val trimmed = rawText.trim()
        val rawBlocks = mutableListOf<RawSeriesSeasonBlock>()

        if (trimmed.startsWith("{")) {
            try {
                val root = JSONObject(trimmed)
                val domains = parseStreamDomains(root)

                // 1. Structured "series" JSON entries
                val seriesArr = root.optJSONArray("series")
                if (seriesArr != null) {
                    for (i in 0 until seriesArr.length()) {
                        val obj = seriesArr.optJSONObject(i) ?: continue
                        parseStructuredSeriesObject(obj, domains)?.let { rawBlocks.add(it) }
                    }
                }

                // 2. Plain-text "cvEntries" array (exact CV format user writes!)
                val cvArr = root.optJSONArray("cvEntries")
                if (cvArr != null) {
                    for (i in 0 until cvArr.length()) {
                        val blockText = cvArr.optString(i, "").trim()
                        if (blockText.isNotBlank()) {
                            rawBlocks.addAll(parseCvTextBlocks(blockText, domains))
                        }
                    }
                }
            } catch (_: Throwable) {
                rawBlocks.addAll(parseCvTextBlocks(trimmed, emptyMap()))
            }
        } else {
            // Raw CV text directly inside series.json
            rawBlocks.addAll(parseCvTextBlocks(trimmed, emptyMap()))
        }

        if (rawBlocks.isEmpty()) return emptyList<MediaContent>() to emptyList()
        return mergeRawSeriesBlocks(rawBlocks)
    }

    private fun parseStructuredSeriesObject(
        obj: JSONObject,
        domains: Map<String, String>
    ): RawSeriesSeasonBlock? {
        val name = obj.optString("name", "")
            .ifBlank { obj.optString("title", "") }
            .trim()
        if (name.isBlank()) return null

        val tmdbUrl = obj.optString("tmdbLink", "")
            .ifBlank { obj.optString("tmdbUrl", "") }
            .ifBlank { obj.optString("tmbdLink", "") }
            .trim()
        val tmdbId = obj.optLong("tmdbId", 0L).takeIf { it > 0L }
            ?: extractTmdbIdFromUrl(tmdbUrl)
        val seasonNum = obj.optInt("season", 1).coerceAtLeast(1)
        val genre = obj.optString("genre", "Drama").trim().ifBlank { "Drama" }
        val country = obj.optString("country", "International").trim().ifBlank { "International" }
        val year = obj.optString("year", "").trim()
            .ifBlank { obj.optInt("year", 2025).takeIf { it > 1900 }?.toString() ?: "2025" }
        val lang = obj.optString("lang", "sw").trim().lowercase(Locale.US)
        val posterUrl = obj.optString("posterUrl", "").trim()
        val backdropUrl = obj.optString("backdropUrl", "").trim()

        val epArr = obj.optJSONArray("episodes") ?: JSONArray()
        val episodes = mutableListOf<RawEpisodeEntry>()
        for (e in 0 until epArr.length()) {
            val rawElem = epArr.opt(e)
            when (rawElem) {
                is String -> {
                    parseCvEpisodeLine(rawElem, e + 1, domains)?.let { episodes.add(it) }
                }
                is JSONObject -> {
                    val epNum = rawElem.optInt("episode", rawElem.optInt("number", e + 1)).coerceAtLeast(1)
                    val epTitle = rawElem.optString("title", "").ifBlank { "Episode $epNum" }
                    val tracks = mutableListOf<AudioTrackOption>()
                    val tArr = rawElem.optJSONArray("tracks")
                    if (tArr != null) {
                        for (t in 0 until tArr.length()) {
                            val tObj = tArr.optJSONObject(t) ?: continue
                            val tLang = tObj.optString("lang", "sw").trim()
                            val tUrl = resolveStreamUrl(
                                directUrl = tObj.optString("streamUrl", ""),
                                domainKey = tObj.optString("streamDomainKey", ""),
                                streamPath = tObj.optString("streamPath", ""),
                                domains = domains
                            )
                            if (tUrl.isNotBlank()) {
                                tracks.add(AudioTrackOption(tLang, languageCodeToLabel(tLang), tUrl))
                            }
                        }
                    }
                    val streamUrl = resolveStreamUrl(
                        directUrl = rawElem.optString("streamUrl", ""),
                        domainKey = rawElem.optString("streamDomainKey", ""),
                        streamPath = rawElem.optString("streamPath", ""),
                        domains = domains
                    ).ifBlank { tracks.firstOrNull()?.streamUrl.orEmpty() }

                    if (streamUrl.isNotBlank()) {
                        episodes.add(RawEpisodeEntry(epNum, epTitle, streamUrl, tracks))
                    }
                }
            }
        }

        return RawSeriesSeasonBlock(
            name = name,
            tmdbUrl = tmdbUrl,
            tmdbId = tmdbId,
            seasonNumber = seasonNum,
            genre = genre,
            country = country,
            year = year,
            lang = lang,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            episodes = episodes
        )
    }

    /**
     * Parses free-form CV text blocks such as:
     *   Mama ana
     *   season 1
     *   tmbd link (https://www.themoviedb.org/tv/93405)
     *   ep 01 (https://.../playlist.m3u8)
     *   ep 02 (https://.../playlist.m3u8)
     *
     * Supports multiple seasons inside one block OR separate CV entries for Season 2, Season 3, etc.
     */
    private fun parseCvTextBlocks(text: String, domains: Map<String, String>): List<RawSeriesSeasonBlock> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val blocks = mutableListOf<RawSeriesSeasonBlock>()
        var currentName = ""
        var currentTmdbUrl = ""
        var currentSeason = 1
        var currentLang = "sw"
        var currentGenre = "Drama"
        var currentEpisodes = mutableListOf<RawEpisodeEntry>()

        fun flushBlock() {
            if (currentName.isNotBlank() && currentEpisodes.isNotEmpty()) {
                blocks.add(
                    RawSeriesSeasonBlock(
                        name = currentName,
                        tmdbUrl = currentTmdbUrl,
                        tmdbId = extractTmdbIdFromUrl(currentTmdbUrl),
                        seasonNumber = currentSeason,
                        genre = currentGenre,
                        country = "International",
                        year = "2025",
                        lang = currentLang,
                        posterUrl = "",
                        backdropUrl = "",
                        episodes = currentEpisodes.toList()
                    )
                )
            }
            currentEpisodes = mutableListOf()
        }

        val seasonRegex = Regex("^season\\s*(\\d+)$", RegexOption.IGNORE_CASE)
        val tmdbRegex = Regex("^(?:tmdb|tmbd)\\s*(?:link|url)?\\s*[:=]?\\s*\\(?\\s*(https?://[^)\\s]+|\\d+)\\s*\\)?$", RegexOption.IGNORE_CASE)
        val epCheckRegex = Regex("^(?:ep|episode)\\s*0*(\\d+)", RegexOption.IGNORE_CASE)
        val langRegex = Regex("^lang(?:uage)?\\s*[:=]?\\s*(\\w+)$", RegexOption.IGNORE_CASE)
        val genreRegex = Regex("^genre\\s*[:=]?\\s*(.+)$", RegexOption.IGNORE_CASE)

        for (line in lines) {
            val seasonMatch = seasonRegex.find(line)
            if (seasonMatch != null) {
                if (currentEpisodes.isNotEmpty()) {
                    flushBlock()
                }
                currentSeason = seasonMatch.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                continue
            }

            val tmdbMatch = tmdbRegex.find(line)
            if (tmdbMatch != null) {
                currentTmdbUrl = tmdbMatch.groupValues[1].trim()
                continue
            }

            val langMatch = langRegex.find(line)
            if (langMatch != null) {
                currentLang = langMatch.groupValues[1].trim().lowercase(Locale.US)
                continue
            }

            val genreMatch = genreRegex.find(line)
            if (genreMatch != null) {
                currentGenre = genreMatch.groupValues[1].trim()
                continue
            }

            if (epCheckRegex.containsMatchIn(line)) {
                parseCvEpisodeLine(line, currentEpisodes.size + 1, domains)?.let {
                    currentEpisodes.add(it)
                }
                continue
            }

            // Otherwise, this line is a new Series Title!
            if (currentEpisodes.isNotEmpty()) {
                flushBlock()
                currentTmdbUrl = ""
                currentSeason = 1
            }
            currentName = line
        }
        flushBlock()
        return blocks
    }

    private fun parseCvEpisodeLine(
        line: String,
        fallbackNumber: Int,
        domains: Map<String, String>
    ): RawEpisodeEntry? {
        val epNumMatch = Regex("(?:ep|episode)\\s*0*(\\d+)", RegexOption.IGNORE_CASE).find(line)
        val epNumber = epNumMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1)
            ?: fallbackNumber

        val parenUrl = Regex("\\(([^)]+)\\)").find(line)?.groupValues?.getOrNull(1)?.trim()
        val httpUrl = Regex("(https?://[^\\s)]+)", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)?.trim()
        val rawLink = (httpUrl ?: parenUrl).orEmpty().trim()
        if (rawLink.isBlank()) return null

        val resolvedUrl = if (rawLink.startsWith("http", ignoreCase = true)) {
            rawLink
        } else {
            val defaultDomain = domains.values.firstOrNull().orEmpty().removeSuffix("/")
            if (defaultDomain.isNotBlank()) {
                val p = if (rawLink.startsWith("/")) rawLink else "/$rawLink"
                "$defaultDomain$p"
            } else {
                rawLink
            }
        }

        return RawEpisodeEntry(
            episodeNumber = epNumber,
            title = "Episode $epNumber",
            streamUrl = resolvedUrl
        )
    }

    private fun mergeRawSeriesBlocks(
        blocks: List<RawSeriesSeasonBlock>
    ): Pair<List<MediaContent>, List<EpisodeItem>> {
        // Group by normalized series name (or TMDB ID if two entries have the same name/ID)
        // Note: if the user gives two DIFFERENT series names pointing to the same test TMDB link
        // (e.g., "Squid Game" and "Mama ana" in series.json), keep them separate by normalized name,
        // while merging multiple seasons of the SAME series name (e.g., Squid Game S1 + S2 + S3)!
        val grouped = LinkedHashMap<String, MutableList<RawSeriesSeasonBlock>>()
        for (block in blocks) {
            val normalizedNameKey = block.name.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
            grouped.getOrPut(normalizedNameKey) { mutableListOf() }.add(block)
        }

        val seriesList = mutableListOf<MediaContent>()
        val allEpisodes = mutableListOf<EpisodeItem>()

        for ((slugKey, seasonBlocks) in grouped) {
            val primary = seasonBlocks.first()
            val tmdbUrl = seasonBlocks.firstOrNull { it.tmdbUrl.isNotBlank() }?.tmdbUrl.orEmpty()
            val tmdbId = seasonBlocks.firstOrNull { it.tmdbId > 0L }?.tmdbId ?: 0L
            val seriesId = "json_ser_${slugKey}"

            val genre = seasonBlocks.firstOrNull { it.genre.isNotBlank() && it.genre != "Drama" }?.genre
                ?: primary.genre.ifBlank { "Drama" }
            val country = seasonBlocks.firstOrNull { it.country.isNotBlank() && it.country != "International" }?.country
                ?: primary.country.ifBlank { "International" }
            val year = seasonBlocks.minOfOrNull { it.year.toIntOrNull() ?: 2025 }?.toString() ?: "2025"
            val hasSwahili = seasonBlocks.any { it.lang.equals("sw", true) || it.lang.equals("swahili", true) }

            // Merge episodes per season number
            val episodesBySeason = LinkedHashMap<Int, MutableList<RawEpisodeEntry>>()
            seasonBlocks.sortedBy { it.seasonNumber }.forEach { sb ->
                val list = episodesBySeason.getOrPut(sb.seasonNumber) { mutableListOf() }
                sb.episodes.forEach { ep ->
                    if (list.none { it.episodeNumber == ep.episodeNumber }) {
                        list.add(ep)
                    }
                }
            }

            val seasons = mutableListOf<SeriesSeason>()
            val mergedEpisodes = mutableListOf<EpisodeItem>()

            episodesBySeason.entries.sortedBy { it.key }.forEach { (seasonNum, epEntries) ->
                val sortedEps = epEntries.sortedBy { it.episodeNumber }
                seasons.add(
                    SeriesSeason(
                        seasonNumber = seasonNum,
                        name = "Season $seasonNum",
                        episodeCount = sortedEps.size,
                        airDate = year,
                        overview = "${primary.name} — Season $seasonNum (${sortedEps.size} episodes)"
                    )
                )

                sortedEps.forEach { ep ->
                    val epId = "${seriesId}_s${seasonNum}_e${ep.episodeNumber}"
                    mergedEpisodes.add(
                        EpisodeItem(
                            id = epId,
                            seriesId = seriesId,
                            seasonNumber = seasonNum,
                            episodeNumber = ep.episodeNumber,
                            name = ep.title,
                            overview = "${primary.name} • Season $seasonNum Episode ${ep.episodeNumber}",
                            stillPath = primary.backdropUrl.ifBlank { primary.posterUrl },
                            streamUrl = ep.streamUrl,
                            playbackType = detectStreamFormat(ep.streamUrl),
                            runtime = 48,
                            airDate = year,
                            narrated = hasSwahili,
                            narrationLanguage = if (hasSwahili) "Swahili" else "",
                            downloadEnabled = true,
                            published = true,
                            audioTracks = ep.audioTracks,
                            tmdbUrl = tmdbUrl
                        )
                    )
                }
            }

            val firstEpisodeStream = mergedEpisodes.firstOrNull()?.streamUrl.orEmpty()
            val totalSeasons = seasons.size.coerceAtLeast(1)
            val totalEpisodes = mergedEpisodes.size
            val durationLabel = "$totalSeasons Season${if (totalSeasons > 1) "s" else ""} • $totalEpisodes Ep${if (totalEpisodes != 1) "s" else ""}"

            val subGenres = buildList {
                add("Popular")
                add("Series")
                add(genre)
                if (hasSwahili) add("Swahili")
            }.distinct()

            seriesList.add(
                MediaContent(
                    id = seriesId,
                    title = primary.name,
                    originalTitle = primary.name,
                    originalLanguage = if (hasSwahili) "sw" else primary.lang.ifBlank { "en" },
                    type = "series",
                    posterUrl = primary.posterUrl,
                    backdropUrl = primary.backdropUrl.ifBlank { primary.posterUrl },
                    streamUrl = firstEpisodeStream,
                    streamFormat = detectStreamFormat(firstEpisodeStream),
                    genre = genre,
                    subGenres = subGenres,
                    duration = durationLabel,
                    rating = "8.2",
                    director = "Neliplay Series",
                    screenplay = if (hasSwahili) "Swahili Narrated" else "Original Audio",
                    production = country,
                    synopsis = "${primary.name} — $durationLabel streaming on Neliplay.",
                    isTrending = true,
                    releaseYear = year,
                    narrated = hasSwahili,
                    narrationLanguage = if (hasSwahili) "Swahili" else "",
                    downloadEnabled = true,
                    featured = true,
                    published = true,
                    tmdbId = tmdbId,
                    productionCountries = listOf(country),
                    numberOfSeasons = totalSeasons,
                    numberOfEpisodes = totalEpisodes,
                    seasons = seasons,
                    tmdbUrl = tmdbUrl
                )
            )
            allEpisodes.addAll(mergedEpisodes)
        }

        return seriesList to allEpisodes
    }
}
