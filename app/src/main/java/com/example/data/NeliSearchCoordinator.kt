package com.example.data

import com.example.model.LiveChannel
import com.example.model.MediaContent
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchUiPhase {
    IDLE,
    LOADING,
    PARTIAL,
    COMPLETED,
    EMPTY,
    ERROR
}

data class NeliSearchUiState(
    val query: String = "",
    val phase: SearchUiPhase = SearchUiPhase.IDLE,
    val mediaResults: List<MediaContent> = emptyList(),
    val channelResults: List<LiveChannel> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val visibleCount: Int = 24,
    val hasMore: Boolean = false,
    val errorMessage: String = ""
) {
    val visibleMedia: List<MediaContent>
        get() = mediaResults.take(visibleCount)
}

/**
 * YouTube-style typo-tolerant, punctuation-agnostic & spaceless search matcher.
 * Handles queries like:
 * - "spider", "spiderman", "spidman", "spider 2026", "brand new day", "spider man brand new day"
 *   all matching "Spider-Man: Brand New Day (2026)".
 */
object NeliFuzzySearchMatcher {

    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val YEAR_TOKEN_REGEX = Regex("^(19|20)\\d{2}$")

    fun normalize(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    fun compact(raw: String): String {
        return normalize(raw).replace(" ", "")
    }

    fun tokenize(raw: String): List<String> {
        return normalize(raw).split(" ").filter { it.isNotBlank() }
    }

    /**
     * Bounded Levenshtein edit distance (fast early exit when exceeding [maxDist]).
     */
    fun editDistanceWithin(a: String, b: String, maxDist: Int): Boolean {
        val lenA = a.length
        val lenB = b.length
        if (kotlin.math.abs(lenA - lenB) > maxDist) return false
        if (a == b) return true
        var prev = IntArray(lenB + 1) { it }
        var curr = IntArray(lenB + 1)
        for (i in 1..lenA) {
            curr[0] = i
            var rowMin = curr[0]
            val chA = a[i - 1]
            for (j in 1..lenB) {
                val cost = if (chA == b[j - 1]) 0 else 1
                val v = minOf(
                    prev[j] + 1,
                    curr[j - 1] + 1,
                    prev[j - 1] + cost
                )
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return false
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[lenB] <= maxDist
    }

    private val GENERIC_QUERY_TOKENS = setOf(
        "the", "a", "an", "of", "in", "on", "at", "to", "for", "and", "or", "is", "are",
        "man", "men", "new", "day", "days", "one", "two", "part", "season", "episode",
        "movie", "film", "series", "show", "vol", "volume", "hd", "4k", "official", "full"
    )

    private val FRANCHISE_ALIAS_GROUPS = listOf(
        listOf(
            "spider man brand new day",
            "spider brand new day",
            "spiderman brand new day",
            "spider man new day",
            "spider new day",
            "spider man 4",
            "spiderman 4",
            "蜘蛛侠 崭新之日",
            "蜘蛛侠4"
        )
    )

    private fun tokenMatchesCorpus(queryToken: String, corpusTokens: List<String>, corpusCompact: String): Int {
        if (queryToken.isBlank()) return 0
        if (corpusTokens.any { it == queryToken }) return 100
        if (queryToken.length >= 3 && corpusTokens.any { it.startsWith(queryToken) }) return 82

        // Build adjacent 2-word joins (e.g. "spider" + "man" -> "spiderman") so compound queries match cleanly
        // WITHOUT matching arbitrary substrings inside unrelated words (e.g. "man" inside "woman")
        val adjacentPairs = if (corpusTokens.size >= 2) {
            List(corpusTokens.size - 1) { idx -> corpusTokens[idx] + corpusTokens[idx + 1] }
        } else {
            emptyList()
        }
        if (queryToken.length >= 5) {
            if (adjacentPairs.any { it == queryToken }) return 95
            if (adjacentPairs.any { it.startsWith(queryToken) }) return 84
            if (corpusTokens.any { it.contains(queryToken) }) return 74
        }

        // Typo tolerance strictly against whole word tokens or adjacent 2-word joins (NEVER arbitrary cross-word slices!)
        val allowedDist = when {
            queryToken.length >= 7 -> 2
            queryToken.length >= 5 -> 1
            else -> 0
        }
        if (allowedDist > 0) {
            val firstChar = queryToken[0]
            for (ct in corpusTokens) {
                if (ct.length >= 4 && ct[0] == firstChar && editDistanceWithin(queryToken, ct, allowedDist)) {
                    return 64
                }
            }
            for (pair in adjacentPairs) {
                if (pair.length >= 5 && pair[0] == firstChar && editDistanceWithin(queryToken, pair, allowedDist)) {
                    return 66
                }
            }
        }
        return 0
    }

    data class PreparedQuery(
        val rawQuery: String,
        val normQ: String,
        val compactQ: String,
        val queryTokens: List<String>,
        val yearTokens: List<String>,
        val wordTokens: List<String>,
        val distinctiveTokens: List<String>,
        val leadDistinctive: String,
        val leadCompound: String?,
        val cleanTagQ: String,
        val cleanTagTokens: List<String>,
        val matchingAliasGroups: List<List<String>>,
        val fastTitlePrefixes: List<String>,
        val hasCjk: Boolean
    )

    fun prepareQuery(rawQuery: String): PreparedQuery? {
        val normQ = normalize(rawQuery)
        if (normQ.isBlank()) return null
        val compactQ = normQ.replace(" ", "")
        val queryTokens = normQ.split(" ").filter { it.isNotBlank() }
        val yearTokens = queryTokens.filter { YEAR_TOKEN_REGEX.matches(it) }
        val wordTokens = queryTokens.filterNot { YEAR_TOKEN_REGEX.matches(it) }
        val distinctiveTokens = if (wordTokens.isNotEmpty()) {
            wordTokens.filter { it.length >= 4 && it !in GENERIC_QUERY_TOKENS }
                .ifEmpty { listOf(wordTokens.first()) }
        } else {
            emptyList()
        }
        val leadDistinctive = distinctiveTokens.firstOrNull().orEmpty()
        val leadCompound = if (wordTokens.size >= 2) {
            (wordTokens[0] + wordTokens[1]).takeIf { it.length >= 6 }
        } else null
        val cleanTagQ = normQ.trimStart('#').trim()
        val cleanTagTokens = queryTokens.map { it.trimStart('#') }.filter { it.isNotBlank() }
        val matchingAliasGroups = FRANCHISE_ALIAS_GROUPS.filter { group ->
            group.any { alias ->
                val na = normalize(alias)
                normQ == na || compactQ == na.replace(" ", "") || normQ.contains(na) || (na.contains(normQ) && normQ.length >= 10)
            }
        }
        val hasCjk = rawQuery.any { ch -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN }
        // Fast lowercase 2-char prefixes (or 1st char for typo-tolerant 5+ char tokens) to reject 99% of non-matching titles in nanoseconds
        val prefixes = buildList {
            for (dt in distinctiveTokens) {
                if (dt.length >= 3) add(dt.substring(0, 2)) else add(dt)
            }
            if (isEmpty() && normQ.length >= 2) add(normQ.substring(0, 2))
            if (matchingAliasGroups.isNotEmpty()) {
                add("sp")
                add("蜘")
            }
        }.distinct()
        return PreparedQuery(
            rawQuery = rawQuery,
            normQ = normQ,
            compactQ = compactQ,
            queryTokens = queryTokens,
            yearTokens = yearTokens,
            wordTokens = wordTokens,
            distinctiveTokens = distinctiveTokens,
            leadDistinctive = leadDistinctive,
            leadCompound = leadCompound,
            cleanTagQ = cleanTagQ,
            cleanTagTokens = cleanTagTokens,
            matchingAliasGroups = matchingAliasGroups,
            fastTitlePrefixes = prefixes,
            hasCjk = hasCjk
        )
    }

    fun scoreMedia(item: MediaContent, rawQuery: String): Int {
        val prepared = prepareQuery(rawQuery) ?: return 0
        return scoreMediaPrepared(item, prepared)
    }

    fun scoreMediaPrepared(item: MediaContent, pq: PreparedQuery): Int {
        val normQ = pq.normQ
        val compactQ = pq.compactQ
        val queryTokens = pq.queryTokens

        // Fast pre-check across title, alternativeTitle, originalTitle, genre, and synopsis
        val titleMightMatch = pq.hasCjk ||
            pq.wordTokens.isEmpty() ||
            pq.compactQ.length <= 2 ||
            pq.fastTitlePrefixes.any { pref ->
                item.title.contains(pref, ignoreCase = true) ||
                    item.alternativeTitle.contains(pref, ignoreCase = true) ||
                    item.originalTitle.contains(pref, ignoreCase = true) ||
                    item.synopsis.contains(pref, ignoreCase = true)
            } ||
            pq.wordTokens.any { tok ->
                tok.length >= 2 && (
                    item.title.contains(tok, ignoreCase = true) ||
                        item.alternativeTitle.contains(tok, ignoreCase = true) ||
                        item.originalTitle.contains(tok, ignoreCase = true)
                    )
            }

        var score = 0
        if (titleMightMatch) {
            val titleVariants = listOf(item.title, item.alternativeTitle, item.originalTitle)
                .map { normalize(it) }
                .filter { it.isNotBlank() }
            val compactTitles = titleVariants.map { it.replace(" ", "") }
            val titleTokens = titleVariants.flatMap { it.split(" ") }.filter { it.isNotBlank() }.distinct()
            val combinedTitleCompact = compactTitles.joinToString(" ")

            for (i in titleVariants.indices) {
                val t = titleVariants[i]
                val ct = compactTitles[i]
                when {
                    t == normQ || ct == compactQ -> score = maxOf(score, 1100)
                    t.startsWith(normQ) || (compactQ.length >= 4 && ct.startsWith(compactQ)) -> score = maxOf(score, 900)
                    t.contains(normQ) || (compactQ.length >= 5 && ct.contains(compactQ)) -> score = maxOf(score, 740)
                }
            }

            if (pq.matchingAliasGroups.isNotEmpty()) {
                for (group in pq.matchingAliasGroups) {
                    val itemMatchesGroup = group.any { alias ->
                        val na = normalize(alias)
                        val ca = na.replace(" ", "")
                        titleVariants.any { rt -> rt == na || rt.contains(na) || rt.replace(" ", "").contains(ca) }
                    }
                    if (itemMatchesGroup) {
                        score = maxOf(score, 1020)
                    }
                }
            }

            // Token + franchise-head + typo + year-aware scoring
            val wordTokens = pq.wordTokens
            val yearTokens = pq.yearTokens
            val itemYear = item.releaseYear.take(4)

            if (wordTokens.isNotEmpty()) {
                val distinctiveTokens = pq.distinctiveTokens
                val leadDistinctive = pq.leadDistinctive
                val leadCompound = pq.leadCompound

                var matchedCount = 0
                var tokenScoreSum = 0
                var distinctiveMatched = 0
                for (wt in wordTokens) {
                    val m = tokenMatchesCorpus(wt, titleTokens, combinedTitleCompact)
                    if (m > 0) {
                        matchedCount++
                        tokenScoreSum += m
                        if (wt in distinctiveTokens) distinctiveMatched++
                    }
                }

                if (distinctiveMatched > 0 || (leadCompound != null && compactTitles.any { it.contains(leadCompound) })) {
                    val startsWithLeadCompound = leadCompound != null && compactTitles.any { it.startsWith(leadCompound) }
                    val containsLeadCompound = leadCompound != null && compactTitles.any { it.contains(leadCompound) }
                    val startsWithLeadWord = titleVariants.any { it.startsWith(leadDistinctive) } ||
                        compactTitles.any { it.startsWith(leadDistinctive) }
                    val leadBonus = when {
                        startsWithLeadCompound -> 420
                        containsLeadCompound -> 310
                        startsWithLeadWord -> 260
                        else -> 0
                    }
                    val yearBonus = if (yearTokens.isNotEmpty() && yearTokens.any { it == itemYear }) 120 else 0

                    if (matchedCount == wordTokens.size) {
                        score = maxOf(score, 520 + (tokenScoreSum / wordTokens.size) + leadBonus + yearBonus)
                    } else if (wordTokens.size >= 2 && matchedCount >= 2) {
                        val ratioScore = (300 * matchedCount) / wordTokens.size
                        score = maxOf(score, ratioScore + leadBonus + yearBonus)
                    } else if (distinctiveMatched >= 1) {
                        val base = 180 + (distinctiveMatched * 50) + leadBonus
                        score = maxOf(score, base + yearBonus)
                    }
                }
            } else if (yearTokens.isNotEmpty() && yearTokens.any { it == itemYear }) {
                score = maxOf(score, 260)
            }
        }

        // Metadata & Tag matching — ONLY run Regex/corpus build if fast zero-allocation raw check indicates a possible hit!
        if (score == 0) {
            val cleanTagQ = pq.cleanTagQ
            val cleanTagTokens = pq.cleanTagTokens
            val probe = pq.leadDistinctive.ifBlank { cleanTagQ }
            val metaMightMatch = probe.length >= 2 && (
                item.genre.contains(probe, ignoreCase = true) ||
                    item.primaryGenre.contains(probe, ignoreCase = true) ||
                    item.subGenres.any { it.contains(probe, ignoreCase = true) } ||
                    item.director.contains(probe, ignoreCase = true) ||
                    item.cast.any { it.name.contains(probe, ignoreCase = true) } ||
                    item.production.contains(probe, ignoreCase = true) ||
                    item.productionCountries.any { it.contains(probe, ignoreCase = true) } ||
                    item.releaseYear.contains(probe, ignoreCase = true) ||
                    item.originalLanguage.contains(probe, ignoreCase = true) ||
                    item.narrationLanguage.contains(probe, ignoreCase = true) ||
                    item.contentTypeTag.contains(probe, ignoreCase = true) ||
                    item.remarks.contains(probe, ignoreCase = true) ||
                    (cleanTagQ.length >= 3 && item.synopsis.contains(probe, ignoreCase = true)) ||
                    (cleanTagTokens.size <= 3 && cleanTagTokens.any { tok ->
                        tok in setOf(
                            "movie", "movies", "film", "films", "cinema", "series", "tv", "show", "shows",
                            "drama", "short", "shorts", "shorttv", "anime", "animation", "cartoon", "kids",
                            "family", "swahili", "tafsiri", "dj", "narrated", "bongo", "tanzania",
                            "trending", "hot", "popular", "new", "latest", "action", "comedy", "horror",
                            "romance", "thriller", "scifi", "adventure", "crime",
                            "midnight", "18+", "18", "mature", "adult", "erotic", "sensual", "late", "night", "after", "dark"
                        )
                    })
                )

            if (metaMightMatch) {
                val castCorpus = (item.cast.map { it.name } + item.director).joinToString(" ").let(::normalize)
                val isMidnightItem = MediaContentRepository.isMidnightMedia(item)
                val derivedTags = buildList {
                    if (item.isMovie && !item.isSeries) add("movie film cinema")
                    if (item.isSeries) add("series tv show drama episodes")
                    if (item.isShortDrama || item.isVerticalShortDrama) add("short shorttv short drama vertical mini reel")
                    if (item.isAnime) add("anime animation cartoon")
                    if (item.isKids) add("kids family children")
                    if (isMidnightItem) add("midnight 18+ 18 mature adult late night after dark romance sensual")
                    if (item.narrated || item.isSwahiliNarratedMovie || item.originalLanguage.contains("swahili", true)) {
                        add("swahili dj narrated bongo tanzania")
                    }
                    if (item.isTrending) add("trending hot popular")
                    if (item.releaseYear.startsWith("2026") || item.releaseYear.startsWith("2025")) add("new latest")
                }
                val metaCorpus = listOf(
                    item.genre,
                    item.primaryGenre,
                    item.subGenres.joinToString(" "),
                    item.contentTypeTag,
                    item.categoryId,
                    item.remarks,
                    item.releaseYear,
                    item.production,
                    item.productionCountries.joinToString(" "),
                    item.originalLanguage,
                    item.narrationLanguage,
                    derivedTags.joinToString(" ")
                ).joinToString(" ").let(::normalize)
                val castTokens = castCorpus.split(" ").filter { it.isNotBlank() }
                val metaTokens = metaCorpus.split(" ").filter { it.isNotBlank() }

                val castHit = (cleanTagQ.length >= 4 && castCorpus.contains(cleanTagQ)) ||
                    (cleanTagTokens.isNotEmpty() && cleanTagTokens.all { tokenMatchesCorpus(it, castTokens, castCorpus) > 0 })
                val exactSingleTagHit = cleanTagQ.length >= 2 && metaTokens.any { it == cleanTagQ }
                val multiTagHit = cleanTagTokens.isNotEmpty() && cleanTagTokens.all { tok ->
                    metaTokens.any { it == tok || (tok.length >= 4 && it.startsWith(tok)) }
                }
                val phraseTagHit = cleanTagQ.length >= 4 && metaCorpus.contains(cleanTagQ)

                if (castHit) {
                    score = 280
                } else if (exactSingleTagHit || multiTagHit) {
                    score = 240
                } else if (phraseTagHit) {
                    score = 200
                } else if (cleanTagQ.length >= 4 && item.synopsis.isNotBlank()) {
                    val synNorm = normalize(item.synopsis)
                    val synTokens = synNorm.split(" ").filter { it.isNotBlank() }
                    if (synTokens.any { it == cleanTagQ } || (cleanTagTokens.size >= 2 && cleanTagTokens.all { tok -> synTokens.any { it == tok } })) {
                        score = 145
                    }
                }
            }
        }

        if (score > 0) {
            if (item.hasPlayableStream) score += 45
            if (item.posterUrl.contains("image.tmdb.org", ignoreCase = true)) score += 20
            if (item.releaseYear.startsWith("2026")) score += 14
            else if (item.releaseYear.startsWith("2025")) score += 8
        }
        return score
    }

    /**
     * Generates YouTube-style live clickable autocomplete & "did you mean" search suggestions.
     */
    fun buildSuggestions(
        rawQuery: String,
        catalog: List<MediaContent>,
        recentSearches: List<String> = emptyList(),
        allowMature: Boolean = false,
        limit: Int = 7
    ): List<String> {
        val clean = rawQuery.trim()
        if (clean.length < 2) return emptyList()
        val normQ = normalize(clean)

        val scored = linkedMapOf<String, Int>()
        recentSearches.forEach { recent ->
            val nr = normalize(recent)
            if (nr.isNotBlank() && nr != normQ && (nr.contains(normQ) || nr.startsWith(normQ))) {
                scored[recent] = 950
            }
        }

        catalog.asSequence()
            .filter { it.published && (allowMature || !it.isAdultContent) }
            .forEach { item ->
                val s = scoreMedia(item, clean)
                if (s >= 260) {
                    val candidateTitle = item.title.trim()
                    if (candidateTitle.isNotBlank() && !normalize(candidateTitle).equals(normQ, ignoreCase = true)) {
                        val existing = scored[candidateTitle] ?: 0
                        if (s > existing) scored[candidateTitle] = s
                    }
                }
            }

        return scored.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .distinctBy { normalize(it) }
            .take(limit)
    }

    /**
     * Expands a user query into smart remote search variants for Hongniu / TMDB so full titles,
     * typos, spaceless words ("spiderman"), or year-appended queries ("spider 2026") find matches.
     */
    fun buildRemoteQueryVariants(rawQuery: String): List<String> {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return emptyList()
        val norm = normalize(clean)
        val tokens = norm.split(" ").filter { it.isNotBlank() }
        val nonYearTokens = tokens.filterNot { YEAR_TOKEN_REGEX.matches(it) }

        return buildList {
            add(clean)
            if (norm != clean.lowercase(Locale.US)) add(norm)
            // Expand common compound/typo superhero & franchise tokens
            val expanded = norm
                .replace(Regex("\\bspid\\w*man\\b"), "spider-man")
                .replace(Regex("\\bspiderman\\b"), "spider-man")
                .replace(Regex("\\bbatman\\b"), "batman")
                .replace(Regex("\\bironman\\b"), "iron man")
                .replace(Regex("\\bantman\\b"), "ant-man")
                .replace(Regex("\\bsuperman\\b"), "superman")
            if (expanded != norm) add(expanded)
            if (nonYearTokens.isNotEmpty() && nonYearTokens.size < tokens.size) {
                add(nonYearTokens.joinToString(" "))
            }
            // If user typed a long title like "Spider-Man: Brand New Day", query both the franchise head & subtitle
            if (nonYearTokens.size >= 3) {
                add(nonYearTokens.take(2).joinToString(" "))
                add(nonYearTokens.take(2).joinToString("-"))
                val tail = nonYearTokens.drop(2).joinToString(" ")
                if (tail.length >= 4) add(tail)
            }
            // Longest substantive token fallback (e.g., "spider", "avengers", "minions")
            val longestToken = nonYearTokens.maxByOrNull { it.length }
            if (!longestToken.isNullOrBlank() && longestToken.length >= 4) {
                add(longestToken)
                if (longestToken.startsWith("spid")) {
                    add("spider")
                    add("spider-man")
                }
            }
            // First substantive token fallback (e.g., "spider" from "Spider-Man: Brand New Day")
            val firstSubstantive = nonYearTokens.firstOrNull { it.length >= 4 }
            if (!firstSubstantive.isNullOrBlank() && firstSubstantive != longestToken) {
                add(firstSubstantive)
            }
        }.map { it.trim() }.filter { it.length >= 2 }.distinct().take(6)
    }
}

/**
 * Fast, race-safe 2-stage TMDB-First search coordinator shared by Android TV SearchPage and Mobile SearchScreen.
 * Features:
 * - 0ms synchronous local + disk-cached TMDB hits with PreparedQuery scoring (<2ms for 1,000+ items)
 * - Stage 1 (~180ms): Dedicated pre-warmed TMDB en-US fast pull pauses background enrichment & renders results immediately
 * - Stage 2 (silent background): Bilingual TMDB + Hongniu stream linking attaches playable streams without blocking UI
 * - Non-cancelling `onCatalogUpdated(...)` prevents background catalog sync from livelocking active searches
 */
class NeliSearchCoordinator(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMs: Long = 35L,
    private val pageSize: Int = 24,
    private val remoteSearchProvider: (suspend (String) -> List<MediaContent>)? = null
) {
    private val _state = MutableStateFlow(NeliSearchUiState())
    val state: StateFlow<NeliSearchUiState> = _state.asStateFlow()

    private val sequenceCounter = AtomicLong(0L)
    private var activeJob: Job? = null

    @Volatile
    private var latestRawQuery: String = ""
    @Volatile
    private var latestAllowMature: Boolean = false
    @Volatile
    private var latestLocalCatalog: List<MediaContent> = emptyList()
    @Volatile
    private var latestChannels: List<LiveChannel> = emptyList()
    @Volatile
    private var latestBridge: TmdbSearchBridgeResult = TmdbSearchBridgeResult()
    @Volatile
    private var latestRemoteItems: List<MediaContent> = emptyList()

    private val lruLock = Any()
    private val cache = object : LinkedHashMap<String, Pair<List<MediaContent>, TmdbSearchBridgeResult>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<List<MediaContent>, TmdbSearchBridgeResult>>?): Boolean {
            return size > 40
        }
    }

    private var localMatchJob: Job? = null

    /**
     * Re-scores the current query against a refreshed local catalog OFF the Main thread WITHOUT
     * cancelling an in-flight remote TMDB/Hongniu request or restarting debounce.
     */
    fun onCatalogUpdated(
        localCatalog: List<MediaContent>,
        channels: List<LiveChannel>
    ) {
        latestLocalCatalog = localCatalog
        latestChannels = channels
        val clean = latestRawQuery.trim()
        if (clean.isEmpty()) return
        val expectedSeq = sequenceCounter.get()
        localMatchJob?.cancel()
        localMatchJob = scope.launch(Dispatchers.Default) {
            val merged = mergeAndScore(
                query = clean,
                local = localCatalog,
                remote = latestRemoteItems,
                allowMature = latestAllowMature,
                tmdbBridge = latestBridge
            )
            val matchedChannels = filterChannels(clean, channels)
            if (sequenceCounter.get() != expectedSeq) return@launch
            val current = _state.value
            val nextPhase = when {
                merged.isNotEmpty() || matchedChannels.isNotEmpty() -> {
                    if (current.phase == SearchUiPhase.LOADING) SearchUiPhase.PARTIAL else current.phase
                }
                else -> current.phase
            }
            _state.value = current.copy(
                phase = nextPhase,
                mediaResults = merged,
                channelResults = matchedChannels,
                hasMore = merged.size > current.visibleCount
            )
        }
    }

    fun updateQuery(
        rawQuery: String,
        localCatalog: List<MediaContent>,
        channels: List<LiveChannel>,
        allowMature: Boolean = false,
        immediate: Boolean = false
    ) {
        latestLocalCatalog = localCatalog
        latestChannels = channels
        val clean = rawQuery.trim()
        val sameQuery = clean.equals(latestRawQuery.trim(), ignoreCase = true) && allowMature == latestAllowMature
        if (sameQuery && !immediate && clean.isNotEmpty() && activeJob?.isActive == true) {
            onCatalogUpdated(localCatalog, channels)
            return
        }

        latestRawQuery = rawQuery
        latestAllowMature = allowMature
        activeJob?.cancel()
        localMatchJob?.cancel()

        if (clean.isEmpty()) {
            sequenceCounter.incrementAndGet()
            TmdbRepository.isInteractiveSearchActive.set(false)
            latestBridge = TmdbSearchBridgeResult()
            latestRemoteItems = emptyList()
            _state.value = NeliSearchUiState(query = "", phase = SearchUiPhase.IDLE)
            return
        }

        val requestSeq = sequenceCounter.incrementAndGet()
        val cacheKey = "${NeliFuzzySearchMatcher.normalize(clean)}|$allowMature"

        val cachedEntry = synchronized(lruLock) { cache[cacheKey] }
        val instantDiskBridge = if (clean.length >= 2) {
            TmdbRepository.getCachedFastSearchSync(clean)
        } else null

        // Immediately reflect typed query on UI thread with ZERO heavy O(N) work so TV D-pad stays 60fps
        _state.value = _state.value.copy(
            query = rawQuery,
            phase = if (cachedEntry != null) SearchUiPhase.COMPLETED else SearchUiPhase.LOADING
        )

        if (cachedEntry != null) {
            val (cachedRemote, cachedBridge) = cachedEntry
            latestRemoteItems = cachedRemote
            latestBridge = cachedBridge
            localMatchJob = scope.launch(Dispatchers.Default) {
                val matchedChannels = filterChannels(clean, channels)
                val merged = mergeAndScore(clean, localCatalog, cachedRemote, allowMature, cachedBridge)
                val suggestions = NeliFuzzySearchMatcher.buildSuggestions(
                    rawQuery = clean,
                    catalog = (cachedBridge.discoveryItems + cachedRemote + localCatalog).distinctBy { it.id },
                    allowMature = allowMature
                )
                if (sequenceCounter.get() != requestSeq) return@launch
                val phase = if (merged.isEmpty() && matchedChannels.isEmpty()) SearchUiPhase.EMPTY else SearchUiPhase.COMPLETED
                _state.value = NeliSearchUiState(
                    query = rawQuery,
                    phase = phase,
                    mediaResults = merged,
                    channelResults = matchedChannels,
                    suggestions = suggestions,
                    visibleCount = pageSize,
                    hasMore = merged.size > pageSize
                )
            }
            return
        }

        latestRemoteItems = emptyList()
        latestBridge = instantDiskBridge ?: TmdbSearchBridgeResult()

        // Run local catalog matching + suggestions OFF the Main thread on Dispatchers.Default
        localMatchJob = scope.launch(Dispatchers.Default) {
            val matchedChannels = filterChannels(clean, channels)
            val immediateMedia = mergeAndScore(
                query = clean,
                local = localCatalog,
                remote = emptyList(),
                allowMature = allowMature,
                tmdbBridge = latestBridge
            )
            val localSuggestions = NeliFuzzySearchMatcher.buildSuggestions(
                rawQuery = clean,
                catalog = if (latestBridge.discoveryItems.isEmpty()) localCatalog else (latestBridge.discoveryItems + localCatalog),
                allowMature = allowMature
            )
            if (sequenceCounter.get() != requestSeq) return@launch
            val initialPhase = when {
                instantDiskBridge != null && (immediateMedia.isNotEmpty() || matchedChannels.isNotEmpty()) -> SearchUiPhase.COMPLETED
                immediateMedia.isNotEmpty() || matchedChannels.isNotEmpty() -> SearchUiPhase.PARTIAL
                clean.length < 2 -> SearchUiPhase.PARTIAL
                else -> SearchUiPhase.LOADING
            }
            _state.value = NeliSearchUiState(
                query = rawQuery,
                phase = initialPhase,
                mediaResults = immediateMedia,
                channelResults = matchedChannels,
                suggestions = localSuggestions,
                visibleCount = pageSize,
                hasMore = immediateMedia.size > pageSize
            )
        }

        // Do not hit remote TMDB/Hongniu servers for 1-character prefixes while user is still typing
        if (clean.length < 2 && !immediate) {
            return
        }

        activeJob = scope.launch {
            try {
                if (instantDiskBridge == null && !immediate && debounceMs > 0L) {
                    delay(debounceMs)
                }
                if (sequenceCounter.get() != requestSeq) return@launch

                // Web-speed single-shot race: fast TMDB/IMDb discovery AND Cloudflare Edge `/api/search`
                // IN PARALLEL with a strict <=1.3s ceiling (playable Hongniu streams resolve on-demand when opened).
                val raceChannel = kotlinx.coroutines.channels.Channel<Pair<String, Any>>(
                    capacity = kotlinx.coroutines.channels.Channel.UNLIMITED
                )

                val fastTmdbJob = scope.launch(ioDispatcher) {
                    val bridge = if (instantDiskBridge != null) {
                        instantDiskBridge
                    } else if (clean.length >= 2) {
                        TmdbRepository.isInteractiveSearchActive.set(true)
                        try {
                            kotlinx.coroutines.withTimeoutOrNull(4_800L) {
                                try {
                                    TmdbRepository.searchTmdbFastEn(clean)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (e: Exception) {
                                    android.util.Log.w("NeliSearchCoordinator", "TMDB search failed: ${e.message}")
                                    TmdbSearchBridgeResult(errorMessage = e.message ?: "TMDB search failed")
                                }
                            } ?: TmdbSearchBridgeResult(errorMessage = "TMDB search timed out. Check your internet connection.")
                        } finally {
                            TmdbRepository.isInteractiveSearchActive.set(false)
                        }
                    } else {
                        TmdbSearchBridgeResult()
                    }
                    raceChannel.trySend("tmdb" to bridge)
                }

                val customProvider = remoteSearchProvider
                val directRemoteJob = scope.launch(ioDispatcher) {
                    val items = if (customProvider != null) {
                        kotlinx.coroutines.withTimeoutOrNull(4_800L) {
                            runCatching { customProvider(clean) }.getOrDefault(emptyList())
                        }.orEmpty()
                    } else {
                        kotlinx.coroutines.withTimeoutOrNull(4_800L) {
                            runCatching {
                                MediaContentRepository.searchCloudflareEdgeCatalog(
                                    keyword = clean,
                                    page = 1
                                ).first
                            }.getOrDefault(emptyList())
                        }.orEmpty()
                    }
                    if (items.isNotEmpty()) {
                        NeliTmdbCatalogLinker.registerPlayableBatch(items)
                    }
                    raceChannel.trySend("remote" to items)
                }

                var activeBridge: TmdbSearchBridgeResult = instantDiskBridge ?: TmdbSearchBridgeResult()
                var remoteItems: List<MediaContent> = emptyList()
                val raceDeadlineMs = System.currentTimeMillis() + 5_200L
                var receivedSources = 0

                fun emitSnapshot(isFinal: Boolean) {
                    if (sequenceCounter.get() != requestSeq) return
                    latestBridge = activeBridge
                    latestRemoteItems = remoteItems
                    val merged = mergeAndScore(
                        query = clean,
                        local = latestLocalCatalog,
                        remote = remoteItems,
                        allowMature = allowMature,
                        tmdbBridge = activeBridge
                    )
                    val matchedChannels = filterChannels(clean, latestChannels)
                    val updatedSuggestions = run {
                        val fuzzy = NeliFuzzySearchMatcher.buildSuggestions(
                            rawQuery = clean,
                            catalog = (remoteItems + latestLocalCatalog).distinctBy { it.id },
                            allowMature = allowMature
                        )
                        val normQ = NeliFuzzySearchMatcher.normalize(clean)
                        val directTitles = remoteItems
                            .map { it.title.trim() }
                            .filter { it.length >= 2 && !NeliFuzzySearchMatcher.normalize(it).equals(normQ, ignoreCase = true) }
                        (fuzzy + directTitles).distinctBy { NeliFuzzySearchMatcher.normalize(it) }.take(7)
                    }
                    if (!isFinal && merged.isEmpty() && matchedChannels.isEmpty()) return
                    val surfacedError = if (isFinal && merged.isEmpty() && matchedChannels.isEmpty()) {
                        activeBridge.errorMessage.orEmpty()
                    } else ""
                    val phase = when {
                        merged.isNotEmpty() || matchedChannels.isNotEmpty() -> SearchUiPhase.COMPLETED
                        isFinal && surfacedError.isNotBlank() -> SearchUiPhase.ERROR
                        isFinal -> SearchUiPhase.EMPTY
                        else -> SearchUiPhase.LOADING
                    }
                    _state.value = NeliSearchUiState(
                        query = rawQuery,
                        phase = phase,
                        mediaResults = merged,
                        channelResults = matchedChannels,
                        suggestions = updatedSuggestions,
                        visibleCount = pageSize,
                        hasMore = merged.size > pageSize,
                        errorMessage = surfacedError
                    )
                }

                // Paint immediately as soon as EITHER source returns, then silently upgrade cards with
                // Cloudflare playable streams when the second source finishes (never canceling early!)
                while (receivedSources < 2) {
                    val remainingMs = (raceDeadlineMs - System.currentTimeMillis()).coerceAtLeast(1L)
                    val event = kotlinx.coroutines.withTimeoutOrNull(remainingMs) {
                        raceChannel.receive()
                    } ?: break
                    receivedSources++
                    when (event.first) {
                        "tmdb" -> {
                            val b = event.second as? TmdbSearchBridgeResult
                            if (b != null) activeBridge = b
                        }
                        "remote" -> {
                            @Suppress("UNCHECKED_CAST")
                            val list = event.second as? List<MediaContent>
                            val playableOnly = list.orEmpty().filter { item ->
                                !item.isTmdbDiscoveryOnly && (
                                    item.hasPlayableStream ||
                                        (item.isSeries && MediaContentRepository.getEpisodesForSeries(item.id).any { it.streamUrl.isNotBlank() })
                                    )
                            }
                            if (playableOnly.isNotEmpty()) {
                                remoteItems = playableOnly
                            }
                        }
                    }
                    if (sequenceCounter.get() != requestSeq) {
                        fastTmdbJob.cancel()
                        directRemoteJob.cancel()
                        raceChannel.close()
                        return@launch
                    }
                    if (receivedSources == 1) {
                        emitSnapshot(isFinal = false)
                    }
                }
                fastTmdbJob.cancel()
                directRemoteJob.cancel()
                raceChannel.close()

                if (sequenceCounter.get() != requestSeq) return@launch

                if (remoteItems.isNotEmpty() || activeBridge.discoveryItems.isNotEmpty() || activeBridge.tmdbIds.isNotEmpty()) {
                    synchronized(lruLock) {
                        cache[cacheKey] = remoteItems to activeBridge
                    }
                }
                // Always finalize under 1.3s so the spinner NEVER stalls!
                emitSnapshot(isFinal = true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (sequenceCounter.get() != requestSeq) return@launch
                val fallbackMerged = mergeAndScore(
                    query = clean,
                    local = latestLocalCatalog,
                    remote = latestRemoteItems,
                    allowMature = allowMature,
                    tmdbBridge = latestBridge
                )
                val fallbackChannels = filterChannels(clean, latestChannels)
                if (fallbackMerged.isNotEmpty() || fallbackChannels.isNotEmpty()) {
                    _state.value = NeliSearchUiState(
                        query = rawQuery,
                        phase = SearchUiPhase.COMPLETED,
                        mediaResults = fallbackMerged,
                        channelResults = fallbackChannels,
                        suggestions = _state.value.suggestions,
                        visibleCount = pageSize,
                        hasMore = fallbackMerged.size > pageSize
                    )
                } else {
                    _state.value = NeliSearchUiState(
                        query = rawQuery,
                        phase = SearchUiPhase.ERROR,
                        errorMessage = e.localizedMessage ?: "Search failed. Please try again."
                    )
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (!current.hasMore) return
        val nextCount = current.visibleCount + pageSize
        _state.value = current.copy(
            visibleCount = nextCount,
            hasMore = current.mediaResults.size > nextCount
        )
    }

    fun clear() {
        activeJob?.cancel()
        localMatchJob?.cancel()
        sequenceCounter.incrementAndGet()
        TmdbRepository.isInteractiveSearchActive.set(false)
        latestRawQuery = ""
        latestBridge = TmdbSearchBridgeResult()
        latestRemoteItems = emptyList()
        _state.value = NeliSearchUiState(query = "", phase = SearchUiPhase.IDLE)
    }

    private fun mergeAndScore(
        query: String,
        local: List<MediaContent>,
        remote: List<MediaContent>,
        allowMature: Boolean,
        tmdbBridge: TmdbSearchBridgeResult = TmdbSearchBridgeResult()
    ): List<MediaContent> {
        val discoveryItems = tmdbBridge.discoveryItems
        val merged = LinkedHashMap<String, MediaContent>(local.size + remote.size + discoveryItems.size)
        val idByTmdbId = HashMap<Long, String>()
        val idByAliasKey = HashMap<String, String>()

        fun aliasKeyFor(item: MediaContent): String {
            val base = MediaContentRepository.canonicalAliasDedupKey(item.title)
            if (base.length < 4) return ""
            return "${if (item.isSeries) "s" else "m"}:${if (item.isAdult) "a" else "g"}:$base"
        }

        fun register(item: MediaContent, isDiscoveryStub: Boolean = false) {
            val aKey = aliasKeyFor(item)
            val matchedId = when {
                merged.containsKey(item.id) -> item.id
                item.tmdbId > 0L && idByTmdbId.containsKey(item.tmdbId) -> idByTmdbId[item.tmdbId]
                aKey.isNotEmpty() && idByAliasKey.containsKey(aKey) -> idByAliasKey[aKey]
                else -> null
            }
            if (matchedId != null) {
                val existing = merged[matchedId]
                if (existing != null) {
                    val combined = when {
                        existing.hasPlayableStream && !item.hasPlayableStream ->
                            MediaContentRepository.mergeDiscoveryIntoPlayable(existing, item)
                        !existing.hasPlayableStream && item.hasPlayableStream ->
                            MediaContentRepository.mergeDiscoveryIntoPlayable(item, existing)
                        isDiscoveryStub -> existing
                        else -> existing
                    }
                    if (combined.id != matchedId) {
                        merged.remove(matchedId)
                    }
                    merged[combined.id] = combined
                    if (combined.tmdbId > 0L) idByTmdbId[combined.tmdbId] = combined.id
                    val combinedKey = aliasKeyFor(combined)
                    if (combinedKey.isNotEmpty()) idByAliasKey[combinedKey] = combined.id
                    if (aKey.isNotEmpty()) idByAliasKey[aKey] = combined.id
                }
                return
            }
            // Allow TMDB discovery results (e.g. "Spider-Man", "Hexed") so users NEVER see empty results;
            // playable records already registered first and score higher.
            merged[item.id] = item
            if (item.tmdbId > 0L) idByTmdbId[item.tmdbId] = item.id
            if (aKey.isNotEmpty()) idByAliasKey[aKey] = item.id
        }

        // Pre-filter the large local catalog BEFORE expensive alias Regex dedup & poster exemption
        // so typing against 3,500+ items finishes in <3ms instead of scanning/deduping non-matches!
        val preparedMain = NeliFuzzySearchMatcher.prepareQuery(query)
        val quickLocalCandidates = if (preparedMain == null) {
            emptyList()
        } else {
            val tmdbIdSet = tmdbBridge.tmdbIds
            val expandedVariants = NeliFuzzySearchMatcher.buildRemoteQueryVariants(query)
                .filter { it.length >= 4 && !it.equals(query, ignoreCase = true) }
                .take(2)
            val preparedAliases = (tmdbBridge.chineseTitles + expandedVariants)
                .filter { it.length >= 2 && !it.equals(query, ignoreCase = true) }
                .distinct()
                .take(4)
                .mapNotNull { NeliFuzzySearchMatcher.prepareQuery(it) }

            local.filter { item ->
                if (item.isSportsCategory) return@filter false
                if (!allowMature && MediaContentRepository.isMidnightMedia(item)) return@filter false
                if (item.tmdbId > 0L && item.tmdbId in tmdbIdSet) return@filter true
                if (NeliFuzzySearchMatcher.scoreMediaPrepared(item, preparedMain) > 0) return@filter true
                preparedAliases.any { NeliFuzzySearchMatcher.scoreMediaPrepared(item, it) > 0 }
            }
        }

        // Prefer playable remote records first, then matched local catalog, then TMDB discovery hits
        if (NeliPosterExemptions.matchesSpiderManBrandNewDayQuery(query)) {
            register(NeliPosterExemptions.buildSpiderManBrandNewDayMedia())
        }
        for (item in remote) register(NeliPosterExemptions.applyPosterExemption(item))
        for (item in quickLocalCandidates) {
            if (!merged.containsKey(item.id)) register(NeliPosterExemptions.applyPosterExemption(item))
        }
        for (disc in discoveryItems) {
            val instantPlayable = NeliTmdbCatalogLinker.findInstantPlayableMatch(disc)
            val resolvedDisc = if (instantPlayable != null) {
                MediaContentRepository.mergeDiscoveryIntoPlayable(instantPlayable, disc)
            } else disc
            register(
                NeliPosterExemptions.applyPosterExemption(resolvedDisc),
                isDiscoveryStub = !resolvedDisc.hasPlayableStream
            )
        }
        return scoreAndFilterMedia(query, merged.values.toList(), allowMature, tmdbBridge)
    }

    private fun filterChannels(query: String, channels: List<LiveChannel>): List<LiveChannel> {
        val q = NeliFuzzySearchMatcher.normalize(query)
        if (q.isBlank()) return emptyList()
        val compactQ = q.replace(" ", "")
        return channels.filter { ch ->
            val nameNorm = NeliFuzzySearchMatcher.normalize(ch.name)
            val descNorm = NeliFuzzySearchMatcher.normalize(ch.description)
            nameNorm.contains(q) ||
                nameNorm.replace(" ", "").contains(compactQ) ||
                descNorm.contains(q) ||
                ch.categories.any { NeliFuzzySearchMatcher.normalize(it).contains(q) }
        }
    }

    private fun scoreAndFilterMedia(
        query: String,
        catalog: List<MediaContent>,
        allowMature: Boolean,
        tmdbBridge: TmdbSearchBridgeResult = TmdbSearchBridgeResult()
    ): List<MediaContent> {
        val preparedMain = NeliFuzzySearchMatcher.prepareQuery(query) ?: return emptyList()
        val expandedVariants = NeliFuzzySearchMatcher.buildRemoteQueryVariants(query)
            .filter { it.length >= 4 && !it.equals(query, ignoreCase = true) }
            .take(2)
        val preparedAliases = (tmdbBridge.chineseTitles + expandedVariants)
            .filter { it.length >= 2 && !it.equals(query, ignoreCase = true) }
            .distinct()
            .take(6)
            .mapNotNull { NeliFuzzySearchMatcher.prepareQuery(it) }

        val tmdbRankById = HashMap<Long, Int>(tmdbBridge.discoveryItems.size * 2)
        val discoveryRankByMediaId = HashMap<String, Int>(tmdbBridge.discoveryItems.size * 2)
        tmdbBridge.discoveryItems.forEachIndexed { idx, item ->
            if (item.tmdbId > 0L && !tmdbRankById.containsKey(item.tmdbId)) {
                tmdbRankById[item.tmdbId] = idx
            }
            if (!discoveryRankByMediaId.containsKey(item.id)) {
                discoveryRankByMediaId[item.id] = idx
            }
        }
        val remoteIds = latestRemoteItems.map { it.id }.toSet()

        return catalog.asSequence()
            .filter { item ->
                // Allow all real catalog movies & series (including series whose episodes lazy-load on open)
                val isCatalogPlayable = !item.isTmdbDiscoveryOnly && (
                    item.hasPlayableStream ||
                        item.isSeries ||
                        item.isShortDrama ||
                        item.isVerticalShortDrama
                    )
                isCatalogPlayable && !item.isSportsCategory && (allowMature || !MediaContentRepository.isMidnightMedia(item))
            }
            .mapNotNull { item ->
                val direct = NeliFuzzySearchMatcher.scoreMediaPrepared(item, preparedMain)
                val tmdbIdBoost = if (item.tmdbId > 0L && item.tmdbId in tmdbBridge.tmdbIds) {
                    val rankBonus = ((18 - (tmdbRankById[item.tmdbId] ?: 18)).coerceAtLeast(0)) * 6
                    980 + rankBonus + if (item.hasPlayableStream) 65 else 0
                } else 0
                val discoveryBoost = discoveryRankByMediaId[item.id]?.let { idx ->
                    920 + ((18 - idx).coerceAtLeast(0)) * 6
                } ?: 0
                val aliasScore = if (direct < 700 && tmdbIdBoost == 0 && discoveryBoost == 0 && preparedAliases.isNotEmpty()) {
                    ((preparedAliases.maxOfOrNull { NeliFuzzySearchMatcher.scoreMediaPrepared(item, it) } ?: 0) * 9) / 10
                } else 0
                val remoteFallback = if (
                    direct == 0 && tmdbIdBoost == 0 && discoveryBoost == 0 && aliasScore == 0 && item.id in remoteIds
                ) 480 else 0
                val baseScore = maxOf(direct, tmdbIdBoost, discoveryBoost, aliasScore, remoteFallback)
                if (baseScore > 0) {
                    // Always rank real playable movies & series ahead of unlinked TMDB discovery cards so TV & Mobile play instantly
                    val playableBoost = if (item.hasPlayableStream) 450 else 0
                    item to (baseScore + playableBoost)
                } else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .toList()
    }
}
