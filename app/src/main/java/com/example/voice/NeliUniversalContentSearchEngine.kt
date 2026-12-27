package com.example.voice

import android.content.Context
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.data.NeliAdminManager
import com.example.data.NeliFuzzySearchMatcher
import com.example.data.NeliSubscriptionManager
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.security.NeliMidnightSecurityManager
import java.util.Locale

/**
 * Result of enforcing NeliPlay's existing subscription, channel-lock, and Midnight security rules.
 * External voice commands NEVER bypass these checks.
 */
sealed class NeliContentAccessDecision {
    data object Allowed : NeliContentAccessDecision()
    data class RequiresSubscription(
        val title: String,
        val lockedChannel: LiveChannel? = null
    ) : NeliContentAccessDecision()
    data object RequiresMidnightAuth : NeliContentAccessDecision()
    data class Unavailable(val reason: String) : NeliContentAccessDecision()
}

/**
 * Ranked candidate returned by [NeliUniversalContentSearchEngine].
 * References ONLY real records from NeliPlay's existing catalog — never synthesized titles or IDs.
 */
sealed class NeliVoiceSearchCandidate {
    abstract val id: String
    abstract val title: String
    abstract val subtitle: String
    abstract val artworkUrl: String
    abstract val score: Int
    abstract val isExactTitleMatch: Boolean
    abstract val contentType: NeliVoiceContentType

    data class MediaMatch(
        val media: MediaContent,
        val matchedEpisode: EpisodeItem? = null,
        override val score: Int,
        override val isExactTitleMatch: Boolean
    ) : NeliVoiceSearchCandidate() {
        override val id: String get() = matchedEpisode?.id ?: media.id
        override val title: String get() = if (matchedEpisode != null) {
            "${media.cleanDisplayTitle} • S${matchedEpisode.seasonNumber}E${matchedEpisode.episodeNumber}: ${matchedEpisode.name}"
        } else {
            media.cleanDisplayTitle
        }
        override val subtitle: String get() = buildString {
            append(if (media.isSeries) "Series" else if (media.isVerticalShortDrama) "Short TV" else "Movie")
            if (media.releaseYear.isNotBlank()) append(" • ${media.releaseYear}")
            if (media.hasSwahiliBadge) append(" • Swahili")
        }
        override val artworkUrl: String get() = media.posterUrl.ifBlank { media.backdropUrl }
        override val contentType: NeliVoiceContentType get() = when {
            MediaContentRepository.isMidnightMedia(media) -> NeliVoiceContentType.MIDNIGHT
            media.isVerticalShortDrama -> NeliVoiceContentType.SHORT_TV
            matchedEpisode != null -> NeliVoiceContentType.EPISODE
            media.isSeries -> NeliVoiceContentType.SERIES
            else -> NeliVoiceContentType.MOVIE
        }
    }

    data class LiveChannelMatch(
        val channel: LiveChannel,
        override val score: Int,
        override val isExactTitleMatch: Boolean
    ) : NeliVoiceSearchCandidate() {
        override val id: String get() = channel.id
        override val title: String get() = channel.name
        override val subtitle: String get() = "Live TV • ${channel.country.ifBlank { "Live" }}"
        override val artworkUrl: String get() = channel.thumbnailUrl
        override val contentType: NeliVoiceContentType get() = NeliVoiceContentType.LIVE_TV
    }
}

sealed class NeliVoiceSearchOutcome {
    data class NoMatch(val query: String) : NeliVoiceSearchOutcome()
    data class UnambiguousMatch(
        val query: String,
        val bestMatch: NeliVoiceSearchCandidate,
        val allMatches: List<NeliVoiceSearchCandidate>
    ) : NeliVoiceSearchOutcome()
    data class AmbiguousMatches(
        val query: String,
        val matches: List<NeliVoiceSearchCandidate>
    ) : NeliVoiceSearchOutcome()
}

/**
 * Shared Universal Content Search & Entitlement Guard for NeliPlay Voice / Media3 / Deep Links.
 *
 * Searches across existing NeliPlay catalog metadata without creating duplicate records:
 * - Full & partial movie titles (via [NeliFuzzySearchMatcher])
 * - Series titles & episode names
 * - Actors/cast & synopsis metadata
 * - Genres, languages & Swahili-narrated content
 * - Live TV channels (filtered by region rules)
 * - Short TV content
 * - Midnight content (strictly gated by existing Midnight access rules)
 */
object NeliUniversalContentSearchEngine {

    private val SWAHILI_KEYWORDS = setOf("swahili", "kiswahili", "tafsiri", "dj", "bongo", "tanzania")

    fun searchLiveCatalog(
        rawQuery: String,
        contentType: NeliVoiceContentType = NeliVoiceContentType.ANY,
        includeMidnight: Boolean = false,
        playFirstResult: Boolean = false,
        maxResults: Int = 25
    ): NeliVoiceSearchOutcome {
        return searchCatalogSnapshot(
            rawQuery = rawQuery,
            mediaCatalog = MediaContentRepository.mediaCatalog.value,
            episodesCatalog = MediaContentRepository.episodesCatalog.value,
            liveChannels = ChannelRepository.liveChannelsFlow.value.filter {
                ChannelRepository.isChannelAllowedInCurrentRegion(it)
            },
            contentType = contentType,
            includeMidnight = includeMidnight,
            playFirstResult = playFirstResult,
            maxResults = maxResults
        )
    }

    /**
     * Pure deterministic catalog search supporting both runtime queries and JVM/Robolectric tests.
     */
    fun searchCatalogSnapshot(
        rawQuery: String,
        mediaCatalog: List<MediaContent>,
        episodesCatalog: List<EpisodeItem> = emptyList(),
        liveChannels: List<LiveChannel> = emptyList(),
        contentType: NeliVoiceContentType = NeliVoiceContentType.ANY,
        includeMidnight: Boolean = false,
        playFirstResult: Boolean = false,
        maxResults: Int = 25
    ): NeliVoiceSearchOutcome {
        val cleanQuery = NeliVoiceCommand.sanitizeQuery(rawQuery)
        if (cleanQuery.isBlank()) return NeliVoiceSearchOutcome.NoMatch("")

        val normQuery = NeliFuzzySearchMatcher.normalize(cleanQuery)
        val compactQuery = NeliFuzzySearchMatcher.compact(cleanQuery)
        val queryTokens = NeliFuzzySearchMatcher.tokenize(cleanQuery)
        val prepared = NeliFuzzySearchMatcher.prepareQuery(cleanQuery)
        val wantsSwahili = queryTokens.any { it in SWAHILI_KEYWORDS }

        val candidates = mutableListOf<NeliVoiceSearchCandidate>()
        val seenIds = HashSet<String>()

        // 1. Live TV channels
        if (contentType == NeliVoiceContentType.ANY || contentType == NeliVoiceContentType.LIVE_TV) {
            for (ch in liveChannels) {
                val score = scoreLiveChannel(ch, normQuery, compactQuery, queryTokens)
                if (score > 0 && seenIds.add("ch:${ch.id}")) {
                    val normName = NeliFuzzySearchMatcher.normalize(ch.name)
                    val isExact = normName == normQuery ||
                        NeliFuzzySearchMatcher.compact(ch.name) == compactQuery ||
                        ch.id.equals(cleanQuery, ignoreCase = true) ||
                        ch.slug.equals(cleanQuery, ignoreCase = true)
                    val boosted = if (contentType == NeliVoiceContentType.LIVE_TV) score + 220 else score
                    candidates.add(
                        NeliVoiceSearchCandidate.LiveChannelMatch(
                            channel = ch,
                            score = boosted,
                            isExactTitleMatch = isExact
                        )
                    )
                }
            }
        }

        // 2. Movies, Series, Short TV & Midnight (gated)
        if (contentType != NeliVoiceContentType.LIVE_TV) {
            val mediaById = mediaCatalog.associateBy { it.id }

            for (media in mediaCatalog) {
                if (!media.published) continue
                val isMidnight = MediaContentRepository.isMidnightMedia(media)
                if (isMidnight && !includeMidnight && contentType != NeliVoiceContentType.MIDNIGHT) {
                    continue
                }
                if (!matchesRequestedContentType(media, contentType, isMidnight)) continue

                val (score, isExact) = scoreMediaItem(
                    media = media,
                    cleanQuery = cleanQuery,
                    normQuery = normQuery,
                    compactQuery = compactQuery,
                    queryTokens = queryTokens,
                    prepared = prepared,
                    wantsSwahili = wantsSwahili
                )
                if (score > 0 && seenIds.add("m:${media.id}")) {
                    candidates.add(
                        NeliVoiceSearchCandidate.MediaMatch(
                            media = media,
                            matchedEpisode = null,
                            score = score,
                            isExactTitleMatch = isExact
                        )
                    )
                }
            }

            // 3. Episode-level search (matches spoken episode titles or "S1 E2")
            if (contentType == NeliVoiceContentType.ANY ||
                contentType == NeliVoiceContentType.SERIES ||
                contentType == NeliVoiceContentType.EPISODE
            ) {
                for (ep in episodesCatalog) {
                    if (!ep.published) continue
                    val parent = mediaById[ep.seriesId] ?: continue
                    if (!parent.published) continue
                    val isMidnight = MediaContentRepository.isMidnightMedia(parent)
                    if (isMidnight && !includeMidnight) continue

                    val epNorm = NeliFuzzySearchMatcher.normalize(ep.name)
                    if (epNorm.isBlank()) continue
                    val epScore = when {
                        epNorm == normQuery -> 960
                        epNorm.contains(normQuery) && normQuery.length >= 3 -> 780
                        queryTokens.isNotEmpty() && queryTokens.all { tok -> epNorm.contains(tok) } -> 680
                        else -> 0
                    }
                    if (epScore > 0 && seenIds.add("ep:${ep.id}")) {
                        candidates.add(
                            NeliVoiceSearchCandidate.MediaMatch(
                                media = parent,
                                matchedEpisode = ep,
                                score = epScore,
                                isExactTitleMatch = epNorm == normQuery
                            )
                        )
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return NeliVoiceSearchOutcome.NoMatch(cleanQuery)
        }

        val ranked = candidates
            .sortedWith(
                compareByDescending<NeliVoiceSearchCandidate> { it.isExactTitleMatch }
                    .thenByDescending { it.score }
            )
            .take(maxResults)

        val top = ranked.first()
        val second = ranked.getOrNull(1)

        // Strict ambiguity guard:
        // - Play directly if user explicitly requested "play the first result"
        // - OR if there is a single match
        // - OR if the top result is an exact title/ID match clearly ahead of #2
        // - OR if the top result strongly outranks #2 (not a generic genre/category browse like "action" or "swahili")
        val isGenericCategorySearch = isGenericCategoryOrLanguageQuery(queryTokens, wantsSwahili)
        val isUnambiguous = when {
            playFirstResult -> true
            ranked.size == 1 -> !isGenericCategorySearch || top.isExactTitleMatch
            top.isExactTitleMatch && (second == null || !second.isExactTitleMatch) -> true
            !isGenericCategorySearch && top.score >= 820 && (second == null || top.score - second.score >= 160) -> true
            else -> false
        }

        return if (isUnambiguous) {
            NeliVoiceSearchOutcome.UnambiguousMatch(
                query = cleanQuery,
                bestMatch = top,
                allMatches = ranked
            )
        } else {
            NeliVoiceSearchOutcome.AmbiguousMatches(
                query = cleanQuery,
                matches = ranked
            )
        }
    }

    /**
     * Resolves an exact contentId across Live TV channels, Movies/Series, and Episodes.
     */
    fun findByExactId(
        contentId: String,
        mediaCatalog: List<MediaContent> = MediaContentRepository.mediaCatalog.value,
        episodesCatalog: List<EpisodeItem> = MediaContentRepository.episodesCatalog.value,
        liveChannels: List<LiveChannel> = ChannelRepository.liveChannelsFlow.value
    ): NeliVoiceSearchCandidate? {
        val cleanId = NeliVoiceCommand.sanitizeContentId(contentId)
        if (cleanId.isBlank()) return null

        liveChannels.firstOrNull { ch ->
            ChannelRepository.isChannelAllowedInCurrentRegion(ch) && (
                ch.id.equals(cleanId, ignoreCase = true) ||
                    ch.slug.equals(cleanId, ignoreCase = true)
                )
        }?.let { ch ->
            return NeliVoiceSearchCandidate.LiveChannelMatch(
                channel = ch,
                score = 1000,
                isExactTitleMatch = true
            )
        }

        mediaCatalog.firstOrNull { m ->
            m.published && (
                m.id.equals(cleanId, ignoreCase = true) ||
                    (m.tmdbId != null && m.tmdbId.toString().equals(cleanId, ignoreCase = true))
                )
        }?.let { media ->
            return NeliVoiceSearchCandidate.MediaMatch(
                media = media,
                matchedEpisode = null,
                score = 1000,
                isExactTitleMatch = true
            )
        }

        episodesCatalog.firstOrNull { it.published && it.id.equals(cleanId, ignoreCase = true) }?.let { ep ->
            val parent = mediaCatalog.firstOrNull { it.id == ep.seriesId && it.published }
            if (parent != null) {
                return NeliVoiceSearchCandidate.MediaMatch(
                    media = parent,
                    matchedEpisode = ep,
                    score = 1000,
                    isExactTitleMatch = true
                )
            }
        }
        return null
    }

    /**
     * Enforces NeliPlay's existing subscription, Live TV channel-lock, and Midnight security rules.
     */
    fun checkAccess(
        candidate: NeliVoiceSearchCandidate,
        context: Context,
        isTvDevice: Boolean,
        isPremiumActive: Boolean = NeliSubscriptionManager.subscriptionState.value.isActiveNow,
        isMidnightUnlocked: Boolean = NeliMidnightSecurityManager.isMidnightUnlocked.value
    ): NeliContentAccessDecision {
        return when (candidate) {
            is NeliVoiceSearchCandidate.LiveChannelMatch -> {
                if (!ChannelRepository.isChannelAllowedInCurrentRegion(candidate.channel)) {
                    return NeliContentAccessDecision.Unavailable("Channel not available in your region")
                }
                val locked = !isTvDevice && NeliAdminManager.isChannelLockedForUser(
                    channelId = candidate.channel.id,
                    channelObj = candidate.channel,
                    isPremiumActive = isPremiumActive,
                    context = context
                )
                if (locked) {
                    NeliContentAccessDecision.RequiresSubscription(
                        title = candidate.channel.name,
                        lockedChannel = candidate.channel
                    )
                } else {
                    NeliContentAccessDecision.Allowed
                }
            }

            is NeliVoiceSearchCandidate.MediaMatch -> {
                val isMidnight = MediaContentRepository.isMidnightMedia(candidate.media)
                if (isMidnight && !isTvDevice && !isMidnightUnlocked) {
                    return NeliContentAccessDecision.RequiresMidnightAuth
                }
                val hasPlayable = candidate.matchedEpisode?.let {
                    it.streamUrl.isNotBlank() || it.playbackSources.any { s -> s.streamUrl.isNotBlank() }
                } ?: candidate.media.hasPlayableStream
                if (!hasPlayable) {
                    NeliContentAccessDecision.Unavailable("Stream not available for ${candidate.media.cleanDisplayTitle}")
                } else {
                    NeliContentAccessDecision.Allowed
                }
            }
        }
    }

    private fun matchesRequestedContentType(
        media: MediaContent,
        requested: NeliVoiceContentType,
        isMidnight: Boolean
    ): Boolean {
        return when (requested) {
            NeliVoiceContentType.ANY -> true
            NeliVoiceContentType.MOVIE -> !media.isSeries && !media.isVerticalShortDrama && !isMidnight
            NeliVoiceContentType.SERIES, NeliVoiceContentType.EPISODE -> media.isSeries && !media.isVerticalShortDrama && !isMidnight
            NeliVoiceContentType.SHORT_TV -> media.isVerticalShortDrama
            NeliVoiceContentType.MIDNIGHT -> isMidnight
            NeliVoiceContentType.LIVE_TV -> false
        }
    }

    private fun scoreLiveChannel(
        ch: LiveChannel,
        normQuery: String,
        compactQuery: String,
        queryTokens: List<String>
    ): Int {
        val normName = NeliFuzzySearchMatcher.normalize(ch.name)
        val compactName = NeliFuzzySearchMatcher.compact(ch.name)
        val categoryCorpus = (ch.categories + listOf(ch.country, ch.description, ch.language))
            .joinToString(" ")
            .lowercase(Locale.US)
        return when {
            normName == normQuery || compactName == compactQuery -> 1050
            normName.startsWith(normQuery) && normQuery.length >= 2 -> 920
            compactName.contains(compactQuery) && compactQuery.length >= 3 -> 850
            queryTokens.isNotEmpty() && queryTokens.all { tok -> normName.contains(tok) } -> 820
            queryTokens.isNotEmpty() && queryTokens.all { tok -> "$normName $categoryCorpus".contains(tok) } -> 520
            else -> 0
        }
    }

    private fun scoreMediaItem(
        media: MediaContent,
        cleanQuery: String,
        normQuery: String,
        compactQuery: String,
        queryTokens: List<String>,
        prepared: NeliFuzzySearchMatcher.PreparedQuery?,
        wantsSwahili: Boolean
    ): Pair<Int, Boolean> {
        val displayTitle = media.cleanDisplayTitle.ifBlank { media.title }
        val normTitle = NeliFuzzySearchMatcher.normalize(displayTitle)
        val compactTitle = NeliFuzzySearchMatcher.compact(displayTitle)

        if (media.id.equals(cleanQuery, ignoreCase = true) ||
            (media.tmdbId != null && media.tmdbId.toString().equals(cleanQuery, ignoreCase = true))
        ) {
            return 1100 to true
        }
        if (normTitle == normQuery || compactTitle == compactQuery) {
            return 1040 to true
        }
        if (normTitle.startsWith(normQuery) && normQuery.length >= 3) {
            return 900 to false
        }
        if (compactTitle.contains(compactQuery) && compactQuery.length >= 4) {
            return 840 to false
        }

        // Reuse NeliPlay's typo-tolerant fuzzy title/cast/genre scorer
        if (prepared != null) {
            val fuzzy = NeliFuzzySearchMatcher.scoreMediaPrepared(media, prepared)
            if (fuzzy > 0) {
                val normalizedScore = (520 + (fuzzy / 10).coerceAtMost(360))
                return normalizedScore to false
            }
        }

        // Explicit language / Swahili-narrated & genre/cast matching
        val genreCorpus = (media.productionCountries + listOf(media.genre, media.originalLanguage, media.narrationLanguage))
            .joinToString(" ")
            .lowercase(Locale.US)
        val castCorpus = media.cast.joinToString(" ") { "${it.name} ${it.role}" }.lowercase(Locale.US)
        val audioCorpus = media.audioTracks.joinToString(" ") { "${it.lang} ${it.label}" }.lowercase(Locale.US)
        val fullMeta = "$normTitle $genreCorpus $castCorpus $audioCorpus ${media.releaseYear}".lowercase(Locale.US)

        if (wantsSwahili && media.hasSwahiliBadge) {
            val nonSwahiliTokens = queryTokens.filter { it !in SWAHILI_KEYWORDS }
            if (nonSwahiliTokens.isEmpty()) {
                val recencyBoost = if (media.isTrending) 40 else 0
                return (640 + recencyBoost) to false
            }
            if (nonSwahiliTokens.all { tok -> fullMeta.contains(tok) }) {
                return 740 to false
            }
        }

        if (queryTokens.isNotEmpty() && queryTokens.all { tok -> fullMeta.contains(tok) }) {
            val inCast = queryTokens.all { tok -> castCorpus.contains(tok) }
            val inGenre = queryTokens.all { tok -> genreCorpus.contains(tok) }
            val base = when {
                inCast -> 700
                inGenre -> 620
                else -> 540
            }
            return base to false
        }

        return 0 to false
    }

    private fun isGenericCategoryOrLanguageQuery(queryTokens: List<String>, wantsSwahili: Boolean): Boolean {
        val genericWords = setOf(
            "action", "comedy", "drama", "horror", "romance", "thriller", "scifi", "sci", "fi",
            "anime", "kids", "cartoon", "documentary", "crime", "adventure", "fantasy", "family",
            "swahili", "kiswahili", "english", "korean", "chinese", "indian", "bollywood", "nollywood",
            "bongo", "latest", "new", "trending", "popular", "movies", "movie", "series", "shows",
            "2024", "2025", "2026"
        )
        return (wantsSwahili && queryTokens.size <= 2) ||
            (queryTokens.isNotEmpty() && queryTokens.all { it in genericWords })
    }
}
