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

    fun scoreMedia(item: MediaContent, rawQuery: String): Int {
        val normQ = normalize(rawQuery)
        if (normQ.isBlank()) return 0
        val compactQ = normQ.replace(" ", "")
        val queryTokens = normQ.split(" ").filter { it.isNotBlank() }

        val titleVariants = listOf(item.title, item.alternativeTitle, item.originalTitle)
            .map { normalize(it) }
            .filter { it.isNotBlank() }
        val compactTitles = titleVariants.map { it.replace(" ", "") }
        val titleTokens = titleVariants.flatMap { it.split(" ") }.filter { it.isNotBlank() }.distinct()
        val combinedTitleCompact = compactTitles.joinToString(" ")

        var score = 0
        for (i in titleVariants.indices) {
            val t = titleVariants[i]
            val ct = compactTitles[i]
            when {
                t == normQ || ct == compactQ -> score = maxOf(score, 1100)
                t.startsWith(normQ) || (compactQ.length >= 4 && ct.startsWith(compactQ)) -> score = maxOf(score, 900)
                t.contains(normQ) || (compactQ.length >= 5 && ct.contains(compactQ)) -> score = maxOf(score, 740)
            }
        }

        // Known bilingual / sequel title alias match (e.g. "Spider-man: New Day" <-> "Spider-man 4" / "蜘蛛侠：崭新之日")
        val rawTitlesLower = listOf(item.title, item.alternativeTitle, item.originalTitle).map { normalize(it) }
        for (group in FRANCHISE_ALIAS_GROUPS) {
            val queryMatchesGroup = group.any { alias ->
                val na = normalize(alias)
                normQ == na || compactQ == na.replace(" ", "") || normQ.contains(na) || na.contains(normQ) && normQ.length >= 10
            }
            if (queryMatchesGroup) {
                val itemMatchesGroup = group.any { alias ->
                    val na = normalize(alias)
                    val ca = na.replace(" ", "")
                    rawTitlesLower.any { rt -> rt == na || rt.contains(na) || rt.replace(" ", "").contains(ca) }
                }
                if (itemMatchesGroup) {
                    score = maxOf(score, 1020)
                }
            }
        }

        // Token + franchise-head + typo + year-aware scoring
        if (queryTokens.isNotEmpty()) {
            val yearTokens = queryTokens.filter { YEAR_TOKEN_REGEX.matches(it) }
            val wordTokens = queryTokens.filterNot { YEAR_TOKEN_REGEX.matches(it) }
            val itemYear = item.releaseYear.take(4)

            if (wordTokens.isNotEmpty()) {
                val distinctiveTokens = wordTokens.filter { it.length >= 4 && it !in GENERIC_QUERY_TOKENS }
                    .ifEmpty { listOf(wordTokens.first()) }
                val leadDistinctive = distinctiveTokens.first()
                val leadCompound = if (wordTokens.size >= 2) {
                    (wordTokens[0] + wordTokens[1]).takeIf { it.length >= 6 }
                } else null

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

                // Require at least one distinctive token match when query has distinctive terms
                // so unrelated titles matching only generic words ("man"/"day"/"new") never appear!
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

        // Metadata & Tag matching (cast, director, genres, TMDB keywords/tags, quality/format tags, countries, studio, year)
        if (score == 0) {
            val cleanTagQ = normQ.trimStart('#').trim()
            val cleanTagTokens = queryTokens.map { it.trimStart('#') }.filter { it.isNotBlank() }

            val castCorpus = (item.cast.map { it.name } + item.director).joinToString(" ").let(::normalize)
            val derivedTags = buildList {
                if (item.isMovie && !item.isSeries) add("movie film cinema")
                if (item.isSeries) add("series tv show drama episodes")
                if (item.isShortDrama || item.isVerticalShortDrama) add("short shorttv short drama vertical mini reel")
                if (item.isAnime) add("anime animation cartoon")
                if (item.isKids) add("kids family children")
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
 * Fast, race-safe search coordinator shared by Mobile SearchScreen and Android TV SearchPage.
 * Features:
 * - 250ms debounce + Job cancellation + monotonically increasing sequence guard against stale responses
 * - In-memory LRU cache (max 40 queries)
 * - YouTube-style fuzzy typo-tolerant scoring + live search suggestions
 * - Multi-variant remote search fallback (Hongniu + TMDB)
 * - Safe adult filtering (`allowMature = false` by default)
 */
class NeliSearchCoordinator(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val debounceMs: Long = 220L,
    private val pageSize: Int = 24,
    private val remoteSearchProvider: suspend (String) -> List<MediaContent> = { query ->
        runCatching { MediaContentRepository.searchHongniuRemote(query).items }.getOrDefault(emptyList())
    }
) {
    private val _state = MutableStateFlow(NeliSearchUiState())
    val state: StateFlow<NeliSearchUiState> = _state.asStateFlow()

    private val sequenceCounter = AtomicLong(0L)
    private var activeJob: Job? = null

    private val lruLock = Any()
    private val cache = object : LinkedHashMap<String, List<MediaContent>>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaContent>>?): Boolean {
            return size > 40
        }
    }

    fun updateQuery(
        rawQuery: String,
        localCatalog: List<MediaContent>,
        channels: List<LiveChannel>,
        allowMature: Boolean = false
    ) {
        val clean = rawQuery.trim()
        activeJob?.cancel()

        if (clean.isEmpty()) {
            sequenceCounter.incrementAndGet()
            _state.value = NeliSearchUiState(query = "", phase = SearchUiPhase.IDLE)
            return
        }

        val requestSeq = sequenceCounter.incrementAndGet()
        val cacheKey = "${NeliFuzzySearchMatcher.normalize(clean)}|$allowMature"

        // Immediate local fuzzy scoring + YouTube-style suggestions
        val localScored = scoreAndFilterMedia(clean, localCatalog, allowMature)
        val matchedChannels = filterChannels(clean, channels)
        val localSuggestions = NeliFuzzySearchMatcher.buildSuggestions(
            rawQuery = clean,
            catalog = localCatalog,
            allowMature = allowMature
        )

        val cachedRemote = synchronized(lruLock) { cache[cacheKey] }
        if (cachedRemote != null) {
            val merged = mergeAndScore(clean, localScored, cachedRemote, allowMature)
            val suggestions = NeliFuzzySearchMatcher.buildSuggestions(
                rawQuery = clean,
                catalog = (localCatalog + cachedRemote).distinctBy { it.id },
                allowMature = allowMature
            )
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
            return
        }

        _state.value = NeliSearchUiState(
            query = rawQuery,
            phase = if (localScored.isNotEmpty() || matchedChannels.isNotEmpty()) SearchUiPhase.PARTIAL else SearchUiPhase.LOADING,
            mediaResults = localScored,
            channelResults = matchedChannels,
            suggestions = localSuggestions,
            visibleCount = pageSize,
            hasMore = localScored.size > pageSize
        )

        activeJob = scope.launch {
            try {
                if (debounceMs > 0L) delay(debounceMs)
                if (sequenceCounter.get() != requestSeq) return@launch

                val (remoteItems, tmdbBridge) = withContext(ioDispatcher) {
                    val items = remoteSearchProvider(clean)
                    val bridge = runCatching { TmdbRepository.searchTmdbAliasesAndIds(clean) }
                        .getOrDefault(TmdbSearchBridgeResult())
                    items to bridge
                }
                if (sequenceCounter.get() != requestSeq) return@launch

                synchronized(lruLock) {
                    cache[cacheKey] = remoteItems
                }
                val merged = mergeAndScore(clean, localCatalog, remoteItems, allowMature, tmdbBridge)
                val updatedSuggestions = NeliFuzzySearchMatcher.buildSuggestions(
                    rawQuery = clean,
                    catalog = (localCatalog + remoteItems).distinctBy { it.id },
                    allowMature = allowMature
                )
                val finalPhase = if (merged.isEmpty() && matchedChannels.isEmpty()) {
                    SearchUiPhase.EMPTY
                } else {
                    SearchUiPhase.COMPLETED
                }
                _state.value = NeliSearchUiState(
                    query = rawQuery,
                    phase = finalPhase,
                    mediaResults = merged,
                    channelResults = matchedChannels,
                    suggestions = updatedSuggestions,
                    visibleCount = pageSize,
                    hasMore = merged.size > pageSize
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (sequenceCounter.get() != requestSeq) return@launch
                if (localScored.isNotEmpty() || matchedChannels.isNotEmpty()) {
                    _state.value = NeliSearchUiState(
                        query = rawQuery,
                        phase = SearchUiPhase.COMPLETED,
                        mediaResults = localScored,
                        channelResults = matchedChannels,
                        suggestions = localSuggestions,
                        visibleCount = pageSize,
                        hasMore = localScored.size > pageSize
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
        sequenceCounter.incrementAndGet()
        _state.value = NeliSearchUiState(query = "", phase = SearchUiPhase.IDLE)
    }

    private fun mergeAndScore(
        query: String,
        local: List<MediaContent>,
        remote: List<MediaContent>,
        allowMature: Boolean,
        tmdbBridge: TmdbSearchBridgeResult = TmdbSearchBridgeResult()
    ): List<MediaContent> {
        val seen = HashSet<String>(local.size + remote.size)
        val combined = ArrayList<MediaContent>(local.size + remote.size)
        for (item in local) {
            if (seen.add(item.id)) combined.add(item)
        }
        val remoteIds = HashSet<String>(remote.size)
        for (item in remote) {
            remoteIds.add(item.id)
            if (seen.add(item.id)) combined.add(item)
        }
        return scoreAndFilterMedia(query, combined, allowMature, tmdbBridge, remoteIds)
    }

    private fun filterChannels(query: String, channels: List<LiveChannel>): List<LiveChannel> {
        val q = NeliFuzzySearchMatcher.normalize(query)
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
        tmdbBridge: TmdbSearchBridgeResult = TmdbSearchBridgeResult(),
        remoteIds: Set<String> = emptySet()
    ): List<MediaContent> {
        val aliasQueries = (tmdbBridge.englishTitles + tmdbBridge.chineseTitles)
            .filter { it.length >= 2 && !it.equals(query, ignoreCase = true) }
            .distinct()
        return catalog.asSequence()
            .filter { item ->
                allowMature || !item.isAdultContent
            }
            .mapNotNull { item ->
                val direct = NeliFuzzySearchMatcher.scoreMedia(item, query)
                val tmdbIdBoost = if (item.tmdbId > 0L && item.tmdbId in tmdbBridge.tmdbIds) 980 else 0
                val aliasScore = if (direct < 700 && aliasQueries.isNotEmpty()) {
                    ((aliasQueries.maxOfOrNull { NeliFuzzySearchMatcher.scoreMedia(item, it) } ?: 0) * 9) / 10
                } else 0
                val remoteBoost = if (item.id in remoteIds && direct == 0 && tmdbIdBoost == 0 && aliasScore == 0) 260 else 0
                val score = maxOf(direct, tmdbIdBoost, aliasScore, remoteBoost)
                if (score > 0) item to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .toList()
    }
}
