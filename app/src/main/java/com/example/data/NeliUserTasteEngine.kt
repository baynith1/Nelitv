package com.example.data

import android.content.Context
import com.example.data.local.DownloadedItemEntity
import com.example.data.local.WatchlistItemEntity
import com.example.model.MediaContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Distinct, user-facing taste buckets used by NeliUserTasteEngine to detect
 * what each user likes watching most and surface diverse genre recommendations.
 */
enum class TasteBucket(
    val id: String,
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val accentColorHex: Long
) {
    JAPANESE_ANIME(
        id = "japanese_anime",
        label = "Japanese Anime",
        shortLabel = "Anime",
        subtitle = "Subbed, dubbed & top anime picks",
        accentColorHex = 0xFFFF4DA6L
    ),
    ACTION_THRILLER(
        id = "action_thriller",
        label = "Action & Thriller",
        shortLabel = "Action",
        subtitle = "High-octane fights, heists & suspense",
        accentColorHex = 0xFFFF7A00L
    ),
    K_DRAMA_ASIAN(
        id = "kdrama_asian",
        label = "K-Drama & Asian Hits",
        shortLabel = "Asian",
        subtitle = "Korean, Chinese & Asian fan favorites",
        accentColorHex = 0xFFA855F7L
    ),
    SCIFI_FANTASY(
        id = "scifi_fantasy",
        label = "Sci-Fi & Fantasy",
        shortLabel = "Sci-Fi",
        subtitle = "Futuristic worlds, magic & epic quests",
        accentColorHex = 0xFF00E5FFL
    ),
    HORROR_MYSTERY(
        id = "horror_mystery",
        label = "Horror & Mystery",
        shortLabel = "Horror",
        subtitle = "Dark twists, chills & late-night thrills",
        accentColorHex = 0xFFEF4444L
    ),
    ROMANCE_COMEDY(
        id = "romance_comedy",
        label = "Romance & Comedy",
        shortLabel = "Rom-Com",
        subtitle = "Feel-good laughs & heartfelt stories",
        accentColorHex = 0xFFF59E0BL
    ),
    DRAMA_SERIES(
        id = "drama_series",
        label = "Binge-Worthy Series",
        shortLabel = "Series",
        subtitle = "Multi-episode dramas ready to save",
        accentColorHex = 0xFF38BDF8L
    ),
    ANIMATION_FAMILY(
        id = "animation_family",
        label = "Animation & Family",
        shortLabel = "Family",
        subtitle = "Animated hits & adventures for everyone",
        accentColorHex = 0xFF34D399L
    ),
    SWAHILI_NARRATED(
        id = "swahili_narrated",
        label = "Swahili & DJ Narrated",
        shortLabel = "Swahili",
        subtitle = "Narrated movies & East African favorites",
        accentColorHex = 0xFFFFC400L
    ),
    SHORT_TV(
        id = "short_tv",
        label = "Short TV Dramas",
        shortLabel = "Short TV",
        subtitle = "Fast bite-sized dramatic stories",
        accentColorHex = 0xFFEC4899L
    );

    companion object {
        fun fromId(id: String): TasteBucket? = entries.firstOrNull { it.id == id }
    }
}

data class UserTasteProfile(
    val bucketScores: Map<TasteBucket, Int> = emptyMap(),
    val totalSignals: Int = 0,
    val topBuckets: List<TasteBucket> = emptyList(),
    val recentKeywords: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class PersonalizedGenreShelf(
    val id: String,
    val bucket: TasteBucket?,
    val title: String,
    val subtitle: String,
    val badge: String? = null,
    val accentColorHex: Long = 0xFFFF0099L,
    val items: List<MediaContent>
)

data class DownloadsRecommendationBundle(
    val detectedTasteSummary: String,
    val hasPersonalHistory: Boolean,
    val topDetectedBuckets: List<TasteBucket>,
    val availableChipBuckets: List<TasteBucket>,
    val shelves: List<PersonalizedGenreShelf>
)

data class BecauseYouWatchedRail(
    val headerTitle: String,
    val subtitle: String,
    val items: List<MediaContent>
)

/**
 * On-device User Taste & Preference Detection Engine.
 *
 * Automatically learns what each user likes watching most by combining:
 * 1. Persisted behavioral signals (playback progress, downloads, watchlist saves,
 *    detail views, search queries, and genre chip taps).
 * 2. Live history already on the device (Continue Watching / Watch History,
 *    Downloads, My List / Watchlist, and Onboarding / Home User Interests).
 *
 * Produces diverse, non-duplicated, taste-ranked genre shelves so the Downloads
 * "Recommended For You" section adapts to every user's real viewing habits.
 */
object NeliUserTasteEngine {

    private const val PREFS_NAME = "neli_user_taste_profile_v1"
    private const val KEY_PROFILE_JSON = "user_taste_profile_json"
    private const val WATCH_SIGNAL_COOLDOWN_MS = 120_000L // 2 minutes per media ID
    private const val MAX_STORED_KEYWORDS = 24
    private const val MAX_BUCKET_SCORE = 5_000

    private val lock = Any()
    private val lastWatchSignalById = ConcurrentHashMap<String, Long>()
    private val lastDetailSignalById = ConcurrentHashMap<String, Long>()

    @Volatile
    private var initialized = false

    private val _tasteProfile = MutableStateFlow(UserTasteProfile())
    val tasteProfile: StateFlow<UserTasteProfile> = _tasteProfile.asStateFlow()

    // Diverse default showcase order for brand-new users before history accumulates
    private val defaultDiscoveryOrder = listOf(
        TasteBucket.JAPANESE_ANIME,
        TasteBucket.ACTION_THRILLER,
        TasteBucket.K_DRAMA_ASIAN,
        TasteBucket.SCIFI_FANTASY,
        TasteBucket.HORROR_MYSTERY,
        TasteBucket.ROMANCE_COMEDY,
        TasteBucket.DRAMA_SERIES,
        TasteBucket.ANIMATION_FAMILY,
        TasteBucket.SWAHILI_NARRATED,
        TasteBucket.SHORT_TV
    )

    private val animeTitleHints = listOf(
        "anime", "naruto", "one piece", "bleach", "jujutsu", "demon slayer", "kimetsu",
        "attack on titan", "shingeki", "dragon ball", "solo leveling", "chainsaw man",
        "my hero academia", "boku no hero", "hunter x hunter", "death note", "tokyo ghoul",
        "spy x family", "boruto", "black clover", "blue lock", "frieren", "dandadan",
        "sakamoto", "kaiju", "goku", "luffy", "ghibli", "pokemon", "digimon", "sailor moon",
        "fullmetal", "fairy tail", "overlord", "re:zero", "sword art", "isekai", "shonen",
        "seinen", "donghua", "manga", "日漫", "动漫", "动画", "番剧"
    )

    private val asianOriginHints = listOf(
        "korea", "korean", "k-drama", "kdrama", "seoul", "china", "chinese", "c-drama",
        "cdrama", "hong kong", "taiwan", "thai", "thailand", "vietnam", "filipino",
        "philippines", "indonesia", "malaysia", "bollywood", "indian", "india", "wuxia",
        "xianxia", "韩剧", "国产", "港剧", "台剧", "泰剧", "大陆", "中国", "韩国"
    )

    private val swahiliHints = listOf(
        "swahili", "kiswahili", "bongo", "tanzania", "kenya", "dj afro", "dj murphy",
        "dj mack", "dj mark", "dj smith", "dj ", "imetafsiriwa", "tafsiri", "singeli"
    )

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val appCtx = context.applicationContext
            runCatching {
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val raw = prefs.getString(KEY_PROFILE_JSON, null)
                if (!raw.isNullOrBlank()) {
                    _tasteProfile.value = parseProfile(raw)
                }
            }
            initialized = true
        }
    }

    /**
     * Classifies a [MediaContent] item into one or more [TasteBucket]s using TMDB genres,
     * language, production countries, narration flags, provider category, and title cues.
     */
    fun classifyMedia(media: MediaContent): Set<TasteBucket> {
        val result = linkedSetOf<TasteBucket>()
        val combinedText = buildString {
            append(media.genre).append(' ')
            media.subGenres.forEach { append(it).append(' ') }
            append(media.contentTypeTag).append(' ')
            append(media.providerCategoryName).append(' ')
            append(media.title).append(' ')
            append(media.originalTitle).append(' ')
            append(media.alternativeTitle).append(' ')
            append(media.production).append(' ')
            media.productionCountries.forEach { append(it).append(' ') }
            append(media.narrationLanguage).append(' ')
            append(media.screenplay)
        }.lowercase(Locale.ROOT)

        val lang = media.originalLanguage.trim().lowercase(Locale.ROOT)
        val isJapanOrigin = lang == "ja" || lang == "jp" ||
            combinedText.contains("japan") ||
            combinedText.contains("日本") ||
            media.productionCountries.any {
                it.equals("jp", ignoreCase = true) || it.contains("japan", ignoreCase = true)
            }

        val isAnimationGenre = combinedText.contains("animation") ||
            combinedText.contains("animated") ||
            combinedText.contains("动漫") ||
            combinedText.contains("动画")

        val isAnimeItem = media.isAnime ||
            animeTitleHints.any { combinedText.contains(it) } ||
            (isAnimationGenre && isJapanOrigin)

        if (isAnimeItem) {
            result.add(TasteBucket.JAPANESE_ANIME)
        }

        if (media.isShortDrama || media.isVerticalShortDrama) {
            result.add(TasteBucket.SHORT_TV)
        }

        if (media.isSwahiliNarratedMovie ||
            (media.narrated && swahiliHints.any { combinedText.contains(it) }) ||
            lang == "sw" ||
            swahiliHints.any { combinedText.contains(it) }
        ) {
            result.add(TasteBucket.SWAHILI_NARRATED)
        }

        if (combinedText.contains("action") ||
            combinedText.contains("thriller") ||
            combinedText.contains("crime") ||
            combinedText.contains("martial") ||
            combinedText.contains("war") ||
            combinedText.contains("adventure") ||
            combinedText.contains("heist") ||
            combinedText.contains("spy") ||
            combinedText.contains("动作") ||
            combinedText.contains("犯罪") ||
            combinedText.contains("战争")
        ) {
            result.add(TasteBucket.ACTION_THRILLER)
        }

        val isAsianLang = lang in setOf("ko", "kr", "zh", "cn", "yue", "th", "hi", "tl", "id", "vi")
        if (!isAnimeItem && (isAsianLang || asianOriginHints.any { combinedText.contains(it) })) {
            result.add(TasteBucket.K_DRAMA_ASIAN)
        }

        if (combinedText.contains("sci-fi") ||
            combinedText.contains("scifi") ||
            combinedText.contains("science fiction") ||
            combinedText.contains("fantasy") ||
            combinedText.contains("supernatural") ||
            combinedText.contains("cyberpunk") ||
            combinedText.contains("magic") ||
            combinedText.contains("科幻") ||
            combinedText.contains("奇幻")
        ) {
            result.add(TasteBucket.SCIFI_FANTASY)
        }

        if (combinedText.contains("horror") ||
            combinedText.contains("mystery") ||
            combinedText.contains("suspense") ||
            combinedText.contains("ghost") ||
            combinedText.contains("zombie") ||
            combinedText.contains("paranormal") ||
            combinedText.contains("slasher") ||
            combinedText.contains("恐怖") ||
            combinedText.contains("悬疑") ||
            combinedText.contains("惊悚")
        ) {
            result.add(TasteBucket.HORROR_MYSTERY)
        }

        if (combinedText.contains("romance") ||
            combinedText.contains("romantic") ||
            combinedText.contains("comedy") ||
            combinedText.contains("romcom") ||
            combinedText.contains("love story") ||
            combinedText.contains("爱情") ||
            combinedText.contains("喜剧")
        ) {
            result.add(TasteBucket.ROMANCE_COMEDY)
        }

        if (media.isKids ||
            combinedText.contains("family") ||
            combinedText.contains("kids") ||
            combinedText.contains("cartoon") ||
            (isAnimationGenre && !isAnimeItem)
        ) {
            result.add(TasteBucket.ANIMATION_FAMILY)
        }

        if ((media.isSeries && !media.isVerticalShortDrama && !isAnimeItem) ||
            (combinedText.contains("drama") && !media.isVerticalShortDrama && result.isEmpty()) ||
            combinedText.contains("history") ||
            combinedText.contains("biography")
        ) {
            result.add(TasteBucket.DRAMA_SERIES)
        }

        return result
    }

    /**
     * Classifies free-form text (genre labels, titles, search terms, onboarding interests).
     */
    fun classifyTextSignals(text: String, isSeriesHint: Boolean = false): Set<TasteBucket> {
        val q = text.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return emptySet()
        val buckets = linkedSetOf<TasteBucket>()

        if (animeTitleHints.any { q.contains(it) } || q.contains("japanese")) {
            buckets.add(TasteBucket.JAPANESE_ANIME)
        }
        if (q.contains("action") || q.contains("thriller") || q.contains("crime") ||
            q.contains("fight") || q.contains("martial") || q.contains("war") ||
            q.contains("adventure") || q.contains("gun") || q.contains("sniper")
        ) {
            buckets.add(TasteBucket.ACTION_THRILLER)
        }
        if (asianOriginHints.any { q.contains(it) } || q.contains("asian")) {
            buckets.add(TasteBucket.K_DRAMA_ASIAN)
        }
        if (q.contains("sci-fi") || q.contains("scifi") || q.contains("science fiction") ||
            q.contains("fantasy") || q.contains("magic") || q.contains("space") ||
            q.contains("superhero") || q.contains("marvel") || q.contains("alien")
        ) {
            buckets.add(TasteBucket.SCIFI_FANTASY)
        }
        if (q.contains("horror") || q.contains("scary") || q.contains("mystery") ||
            q.contains("ghost") || q.contains("zombie") || q.contains("vampire") ||
            q.contains("demon") || q.contains("haunted")
        ) {
            buckets.add(TasteBucket.HORROR_MYSTERY)
        }
        if (q.contains("romance") || q.contains("romantic") || q.contains("comedy") ||
            q.contains("funny") || q.contains("love") || q.contains("romcom")
        ) {
            buckets.add(TasteBucket.ROMANCE_COMEDY)
        }
        if (q.contains("animation") || q.contains("cartoon") || q.contains("kids") ||
            q.contains("family") || q.contains("disney") || q.contains("pixar")
        ) {
            buckets.add(TasteBucket.ANIMATION_FAMILY)
        }
        if (swahiliHints.any { q.contains(it) }) {
            buckets.add(TasteBucket.SWAHILI_NARRATED)
        }
        if (q.contains("short drama") || q.contains("short tv") || q.contains("reel") ||
            q.contains("vertical") || q.contains("短剧")
        ) {
            buckets.add(TasteBucket.SHORT_TV)
        }
        if (isSeriesHint || q.contains("series") || q.contains("tv show") ||
            q.contains("season") || q.contains("episode") ||
            (q.contains("drama") && buckets.isEmpty())
        ) {
            buckets.add(TasteBucket.DRAMA_SERIES)
        }
        return buckets
    }

    fun recordWatchEvent(context: Context, media: MediaContent, progressPercent: Int) {
        if (media.isAdult || media.isSportsCategory) return
        val now = System.currentTimeMillis()
        val prev = lastWatchSignalById[media.id] ?: 0L
        if (now - prev < WATCH_SIGNAL_COOLDOWN_MS && progressPercent < 85) return
        lastWatchSignalById[media.id] = now

        val weight = when {
            progressPercent >= 80 -> 22
            progressPercent >= 35 -> 15
            else -> 9
        }
        val buckets = classifyMedia(media)
        if (buckets.isNotEmpty()) {
            addSignalWeights(context, buckets, weight, keyword = media.primaryGenre)
        }
    }

    fun recordWatchProgressSignal(
        context: Context,
        id: String,
        title: String,
        genre: String,
        isSeries: Boolean,
        progressPercent: Int
    ) {
        if (id.isBlank()) return
        val now = System.currentTimeMillis()
        val prev = lastWatchSignalById[id] ?: 0L
        if (now - prev < WATCH_SIGNAL_COOLDOWN_MS && progressPercent < 85) return
        lastWatchSignalById[id] = now

        val resolvedMedia = MediaContentRepository.getMediaById(id)
        if (resolvedMedia != null) {
            if (resolvedMedia.isAdult || resolvedMedia.isSportsCategory) return
            val weight = when {
                progressPercent >= 80 -> 22
                progressPercent >= 35 -> 15
                else -> 9
            }
            val buckets = classifyMedia(resolvedMedia)
            if (buckets.isNotEmpty()) {
                addSignalWeights(context, buckets, weight, keyword = resolvedMedia.primaryGenre)
            }
            return
        }

        val buckets = classifyTextSignals("$title $genre", isSeriesHint = isSeries)
        if (buckets.isNotEmpty()) {
            val weight = when {
                progressPercent >= 80 -> 18
                progressPercent >= 35 -> 12
                else -> 7
            }
            addSignalWeights(context, buckets, weight, keyword = genre)
        }
    }

    fun recordDownloadEvent(context: Context, media: MediaContent) {
        if (media.isAdult || media.isSportsCategory) return
        val buckets = classifyMedia(media)
        if (buckets.isNotEmpty()) {
            addSignalWeights(context, buckets, weight = 18, keyword = media.primaryGenre)
        }
    }

    fun recordDownloadSignalByMeta(
        context: Context,
        id: String,
        title: String,
        genre: String,
        isSeries: Boolean
    ) {
        val resolved = MediaContentRepository.getMediaById(id)
        if (resolved != null) {
            recordDownloadEvent(context, resolved)
            return
        }
        val buckets = classifyTextSignals("$title $genre", isSeriesHint = isSeries)
        if (buckets.isNotEmpty()) {
            addSignalWeights(context, buckets, weight = 16, keyword = genre)
        }
    }

    fun recordWatchlistEvent(context: Context, media: MediaContent) {
        if (media.isAdult || media.isSportsCategory) return
        val buckets = classifyMedia(media)
        if (buckets.isNotEmpty()) {
            addSignalWeights(context, buckets, weight = 14, keyword = media.primaryGenre)
        }
    }

    fun recordDetailViewEvent(context: Context, media: MediaContent) {
        if (media.isAdult || media.isSportsCategory) return
        val now = System.currentTimeMillis()
        val prev = lastDetailSignalById[media.id] ?: 0L
        if (now - prev < 60_000L) return
        lastDetailSignalById[media.id] = now

        val buckets = classifyMedia(media)
        if (buckets.isNotEmpty()) {
            addSignalWeights(context, buckets, weight = 5, keyword = null)
        }
    }

    fun recordSearchInterest(context: Context, rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.length < 2) return
        val buckets = classifyTextSignals(clean)
        if (buckets.isNotEmpty()) {
            addSignalWeights(context, buckets, weight = 8, keyword = clean.lowercase(Locale.ROOT))
        } else {
            // Still retain clean search keyword to boost matching titles/tags
            recordKeywordOnly(context, clean.lowercase(Locale.ROOT))
        }
    }

    fun recordGenreTap(context: Context, bucket: TasteBucket) {
        addSignalWeights(context, setOf(bucket), weight = 4, keyword = bucket.shortLabel.lowercase(Locale.ROOT))
    }

    /**
     * Combines persisted behavioral scores with live on-device history (Watch History,
     * Downloads, My List, and User Interests) so recommendations immediately reflect
     * what the user watches and downloads most.
     */
    fun computeEffectiveScores(
        catalogById: Map<String, MediaContent>,
        continueWatching: List<ContinueWatchingEntry>,
        downloads: List<DownloadedItemEntity>,
        watchlist: List<WatchlistItemEntity>,
        selectedInterests: Set<String>
    ): Map<TasteBucket, Int> {
        val scores = mutableMapOf<TasteBucket, Int>()
        val persisted = _tasteProfile.value.bucketScores
        persisted.forEach { (bucket, score) ->
            if (score > 0) scores[bucket] = score
        }

        // 1. Live Watch History / Continue Watching (strongest signal of what user actually watches)
        continueWatching.filterNot { it.isLiveBroadcast }.forEachIndexed { idx, entry ->
            val recencyBonus = (12 - idx).coerceAtLeast(2)
            val completionWeight = when {
                entry.progressPercent >= 75 -> 20
                entry.progressPercent >= 30 -> 14
                else -> 8
            }
            val media = catalogById[entry.id] ?: entry.seriesId.takeIf { it.isNotBlank() }?.let { catalogById[it] }
            val buckets = if (media != null) {
                classifyMedia(media)
            } else {
                classifyTextSignals("${entry.title} ${entry.genre}", isSeriesHint = entry.isSeries)
            }
            buckets.forEach { bucket ->
                scores[bucket] = (scores[bucket] ?: 0) + completionWeight + recencyBonus
            }
        }

        // 2. Downloads (high intent — user chose to store offline)
        downloads.forEach { dl ->
            val media = catalogById[dl.id]
            val buckets = if (media != null) {
                classifyMedia(media)
            } else {
                classifyTextSignals("${dl.title} ${dl.genre}", isSeriesHint = dl.type.equals("series", ignoreCase = true))
            }
            buckets.forEach { bucket ->
                scores[bucket] = (scores[bucket] ?: 0) + 15
            }
        }

        // 3. My List / Watchlist
        watchlist.filterNot { it.type.equals("live", ignoreCase = true) }.forEach { wl ->
            val media = catalogById[wl.id]
            val buckets = if (media != null) {
                classifyMedia(media)
            } else {
                classifyTextSignals("${wl.title} ${wl.genre}", isSeriesHint = wl.type.equals("series", ignoreCase = true))
            }
            buckets.forEach { bucket ->
                scores[bucket] = (scores[bucket] ?: 0) + 11
            }
        }

        // 4. Explicit User Interests (onboarding / Home personalization chips)
        selectedInterests.forEach { interest ->
            classifyTextSignals(interest).forEach { bucket ->
                scores[bucket] = (scores[bucket] ?: 0) + 14
            }
        }

        return scores
    }

    /**
     * Builds the full personalized Downloads recommendation bundle:
     * - Top "Picked For You" shelf blended from the user's highest-affinity genres
     * - Up to 6 distinct genre shelves ordered by the user's taste (starting with their #1 watched genre)
     * - Ordered genre filter chips for quick exploration
     */
    fun buildDownloadsRecommendations(
        mediaCatalog: List<MediaContent>,
        continueWatching: List<ContinueWatchingEntry>,
        downloads: List<DownloadedItemEntity>,
        watchlist: List<WatchlistItemEntity>,
        selectedInterests: Set<String>,
        downloadedIds: Set<String>,
        isOfflineMode: Boolean,
        tmdbSpotlight: TmdbRepository.TmdbTrendingSpotlight
    ): DownloadsRecommendationBundle {
        val safePool = mediaCatalog.filter { item ->
            item.published &&
                !item.isAdult &&
                !item.isSportsCategory &&
                (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank()) &&
                (item.hasPlayableStream || item.id in downloadedIds)
        }
        if (safePool.isEmpty()) {
            return DownloadsRecommendationBundle(
                detectedTasteSummary = "Discover movies, anime & series",
                hasPersonalHistory = false,
                topDetectedBuckets = emptyList(),
                availableChipBuckets = emptyList(),
                shelves = emptyList()
            )
        }

        val catalogById = safePool.associateBy { it.id }
        val effectiveScores = computeEffectiveScores(
            catalogById = catalogById,
            continueWatching = continueWatching,
            downloads = downloads,
            watchlist = watchlist,
            selectedInterests = selectedInterests
        )
        val hasPersonalHistory = effectiveScores.values.sum() > 0
        val recentKeywords = _tasteProfile.value.recentKeywords

        // Pre-classify the safe pool once for fast shelf assembly
        val bucketsByMediaId = HashMap<String, Set<TasteBucket>>(safePool.size)
        val itemsByBucket = mutableMapOf<TasteBucket, MutableList<MediaContent>>()
        safePool.forEach { item ->
            val buckets = classifyMedia(item)
            bucketsByMediaId[item.id] = buckets
            buckets.forEach { bucket ->
                itemsByBucket.getOrPut(bucket) { mutableListOf() }.add(item)
            }
        }

        val maxEffectiveScore = effectiveScores.values.maxOrNull()?.coerceAtLeast(1) ?: 1

        fun qualityAndPersonalScore(item: MediaContent, bucketFocus: TasteBucket?): Int {
            val itemBuckets = bucketsByMediaId[item.id].orEmpty()
            val tmdbBoost = TmdbRepository.tmdbLatestAndTrendingBoost(item, tmdbSpotlight)
            val hasTmdbPoster = if (item.posterUrl.contains("image.tmdb.org", ignoreCase = true)) 110 else 0
            val hasTmdbId = if (item.tmdbId > 0L) 55 else 0
            val yearScore = when {
                item.releaseYear.startsWith("2026") -> 85
                item.releaseYear.startsWith("2025") -> 50
                item.releaseYear.startsWith("2024") -> 25
                else -> 0
            }
            val ratingScore = (item.rating.toDoubleOrNull()?.times(8)?.toInt() ?: 0)
            val offlineBonus = if (isOfflineMode && item.id in downloadedIds) 500 else 0
            val notYetDownloadedBonus = if (!isOfflineMode && item.id !in downloadedIds) 35 else 0
            val tasteBonus = if (bucketFocus == null) {
                val rawAffinity = itemBuckets.sumOf { effectiveScores[it] ?: 0 }
                ((rawAffinity * 260) / maxEffectiveScore).coerceAtMost(320)
            } else {
                // Slightly boost items that match BOTH this shelf's bucket AND another liked bucket
                val secondaryAffinity = itemBuckets
                    .filter { it != bucketFocus }
                    .sumOf { effectiveScores[it] ?: 0 }
                ((secondaryAffinity * 80) / maxEffectiveScore).coerceAtMost(90)
            }
            val keywordBonus = if (recentKeywords.isNotEmpty()) {
                val titleLower = "${item.title} ${item.genre} ${item.originalTitle}".lowercase(Locale.ROOT)
                if (recentKeywords.any { kw -> kw.length >= 3 && titleLower.contains(kw) }) 75 else 0
            } else {
                0
            }
            return tmdbBoost + hasTmdbPoster + hasTmdbId + yearScore + ratingScore +
                offlineBonus + notYetDownloadedBonus + tasteBonus + keywordBonus
        }

        // Rank buckets: highest effective score first, then diverse discovery fallback order
        val rankedBuckets = TasteBucket.entries.sortedWith(
            compareByDescending<TasteBucket> { effectiveScores[it] ?: 0 }
                .thenBy { defaultDiscoveryOrder.indexOf(it).let { idx -> if (idx < 0) 99 else idx } }
        )

        val topDetectedBuckets = rankedBuckets
            .filter { (effectiveScores[it] ?: 0) > 0 }
            .take(3)

        val availableChipBuckets = rankedBuckets.filter { bucket ->
            (itemsByBucket[bucket]?.size ?: 0) >= 2
        }

        val shelves = mutableListOf<PersonalizedGenreShelf>()
        val usedIds = HashSet<String>()

        // 1. Primary "Picked For You" shelf (blends top detected tastes with diverse variety)
        val topMixCandidates = safePool
            .filter { !it.isVerticalShortDrama || TasteBucket.SHORT_TV in topDetectedBuckets }
            .sortedByDescending { qualityAndPersonalScore(it, bucketFocus = null) }

        val pickedForYouItems = if (hasPersonalHistory && topDetectedBuckets.size >= 2) {
            // Interleave from top detected genres so "Picked For You" feels rich & varied
            val blended = mutableListOf<MediaContent>()
            val seen = HashSet<String>()
            val perTopBucket = topDetectedBuckets.map { bucket ->
                (itemsByBucket[bucket].orEmpty())
                    .sortedByDescending { qualityAndPersonalScore(it, bucketFocus = null) }
            }
            var round = 0
            while (blended.size < 12 && round < 6) {
                perTopBucket.forEach { bucketList ->
                    val candidate = bucketList.getOrNull(round)
                    if (candidate != null && seen.add(candidate.id) && blended.size < 12) {
                        blended.add(candidate)
                    }
                }
                round++
            }
            topMixCandidates.forEach { candidate ->
                if (blended.size < 12 && seen.add(candidate.id)) {
                    blended.add(candidate)
                }
            }
            blended
        } else {
            topMixCandidates.take(12)
        }

        val detectedTasteSummary = when {
            topDetectedBuckets.size >= 2 ->
                "Because you enjoy ${topDetectedBuckets[0].label} & ${topDetectedBuckets[1].label}"
            topDetectedBuckets.size == 1 ->
                "Tuned to your love for ${topDetectedBuckets[0].label}"
            else ->
                "Personalized as you watch, search & download"
        }

        if (pickedForYouItems.isNotEmpty()) {
            pickedForYouItems.forEach { usedIds.add(it.id) }
            shelves.add(
                PersonalizedGenreShelf(
                    id = "shelf_for_you",
                    bucket = null,
                    title = if (hasPersonalHistory) "Picked For Your Taste" else "Top Picks For You",
                    subtitle = if (isOfflineMode) "Saved offline & quick picks" else detectedTasteSummary,
                    badge = if (hasPersonalHistory) "FOR YOU" else "TRENDING",
                    accentColorHex = 0xFFFF0099L,
                    items = pickedForYouItems
                )
            )
        }

        // 2. Distinct Genre Shelves ordered by what the user likes most (up to 6 varied rows)
        val genreShelvesToBuild = availableChipBuckets.take(6)
        genreShelvesToBuild.forEachIndexed { index, bucket ->
            val rawBucketItems = itemsByBucket[bucket].orEmpty()
                .sortedByDescending { qualityAndPersonalScore(it, bucketFocus = bucket) }

            val freshFirst = rawBucketItems.filter { it.id !in usedIds }
            val chosen = if (freshFirst.size >= 4) {
                freshFirst.take(10)
            } else {
                (freshFirst + rawBucketItems).distinctBy { it.id }.take(10)
            }

            if (chosen.size >= 2) {
                chosen.forEach { usedIds.add(it.id) }
                val bucketScore = effectiveScores[bucket] ?: 0
                val badge = when {
                    bucketScore > 0 && index == 0 -> "MOST WATCHED"
                    bucketScore > 0 && index == 1 -> "YOUR FAVORITE"
                    bucket == TasteBucket.JAPANESE_ANIME -> "ANIME"
                    else -> null
                }
                val subtitle = when {
                    bucketScore > 0 && index == 0 -> "Your #1 detected genre • ${bucket.subtitle}"
                    bucketScore > 0 -> "Matches your watch & download history"
                    else -> bucket.subtitle
                }
                shelves.add(
                    PersonalizedGenreShelf(
                        id = "shelf_${bucket.id}",
                        bucket = bucket,
                        title = bucket.label,
                        subtitle = subtitle,
                        badge = badge,
                        accentColorHex = bucket.accentColorHex,
                        items = chosen
                    )
                )
            }
        }

        return DownloadsRecommendationBundle(
            detectedTasteSummary = detectedTasteSummary,
            hasPersonalHistory = hasPersonalHistory,
            topDetectedBuckets = topDetectedBuckets,
            availableChipBuckets = availableChipBuckets,
            shelves = shelves
        )
    }

    /**
     * Returns a rich sorted list of playable items for a single selected [TasteBucket]
     * when the user taps a genre filter chip or "See All" on a genre shelf.
     */
    fun buildExpandedGenreItems(
        bucket: TasteBucket,
        mediaCatalog: List<MediaContent>,
        downloadedIds: Set<String>,
        isOfflineMode: Boolean,
        tmdbSpotlight: TmdbRepository.TmdbTrendingSpotlight,
        limit: Int = 24
    ): List<MediaContent> {
        return mediaCatalog
            .asSequence()
            .filter { item ->
                item.published &&
                    !item.isAdult &&
                    !item.isSportsCategory &&
                    (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank()) &&
                    (item.hasPlayableStream || item.id in downloadedIds) &&
                    bucket in classifyMedia(item)
            }
            .sortedByDescending { item ->
                val tmdbBoost = TmdbRepository.tmdbLatestAndTrendingBoost(item, tmdbSpotlight)
                val hasTmdbPoster = if (item.posterUrl.contains("image.tmdb.org", ignoreCase = true)) 110 else 0
                val yearScore = when {
                    item.releaseYear.startsWith("2026") -> 85
                    item.releaseYear.startsWith("2025") -> 50
                    else -> 0
                }
                val ratingScore = (item.rating.toDoubleOrNull()?.times(8)?.toInt() ?: 0)
                val offlineBonus = if (isOfflineMode && item.id in downloadedIds) 500 else 0
                tmdbBoost + hasTmdbPoster + yearScore + ratingScore + offlineBonus
            }
            .take(limit)
            .toList()
    }

    /**
     * Builds a Netflix-style "Because You Watched <Title>" (or "Picked For Your Taste") rail
     * for Phone, Tablet, and Android TV Home screens using live watch history + taste signals.
     */
    fun buildBecauseYouWatchedRail(
        mediaCatalog: List<MediaContent>,
        continueWatching: List<ContinueWatchingEntry>,
        limit: Int = 14
    ): BecauseYouWatchedRail? {
        val safePool = mediaCatalog.filter { item ->
            item.published &&
                !item.isAdult &&
                !item.isSportsCategory &&
                !item.isVerticalShortDrama &&
                item.hasPlayableStream &&
                (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank())
        }
        if (safePool.size < 4) return null

        val watchedVod = continueWatching.filterNot { it.isLiveBroadcast }
        val watchedIds = watchedVod.flatMap { listOfNotNull(it.id, it.seriesId.takeIf { s -> s.isNotBlank() }) }.toSet()
        val anchorEntry = watchedVod.firstOrNull()
        val profile = _tasteProfile.value

        val anchorMedia = anchorEntry?.let { entry ->
            mediaCatalog.firstOrNull { it.id == entry.id || (entry.seriesId.isNotBlank() && it.id == entry.seriesId) }
        }

        val anchorBuckets: Set<TasteBucket> = when {
            anchorMedia != null -> classifyMedia(anchorMedia)
            anchorEntry != null -> classifyTextSignals("${anchorEntry.title} ${anchorEntry.genre}", isSeriesHint = anchorEntry.isSeries)
            else -> emptySet()
        }
        val targetBuckets: Set<TasteBucket> = buildSet {
            addAll(anchorBuckets)
            addAll(profile.topBuckets.take(2))
        }
        if (targetBuckets.isEmpty()) return null

        val anchorGenreLower = (anchorMedia?.primaryGenre ?: anchorEntry?.genre.orEmpty()).lowercase(Locale.ROOT)
        val anchorIsSeries = anchorMedia?.isSeries ?: anchorEntry?.isSeries ?: false
        val recentKeywords = profile.recentKeywords

        val scored = safePool.asSequence()
            .filter { it.id !in watchedIds && it.id != anchorMedia?.id }
            .mapNotNull { candidate ->
                val candBuckets = classifyMedia(candidate)
                val anchorOverlap = candBuckets.count { it in anchorBuckets }
                val profileOverlap = candBuckets.count { it in targetBuckets }
                val sameGenre = anchorGenreLower.isNotBlank() &&
                    (candidate.primaryGenre.equals(anchorGenreLower, ignoreCase = true) ||
                        candidate.genre.contains(anchorGenreLower, ignoreCase = true))
                if (profileOverlap == 0 && !sameGenre) return@mapNotNull null

                var score = anchorOverlap * 160 + profileOverlap * 95 + if (sameGenre) 90 else 0
                if (candidate.isSeries == anchorIsSeries) score += 25
                if (candidate.posterUrl.contains("image.tmdb.org", ignoreCase = true)) score += 65
                if (candidate.releaseYear.startsWith("2026")) score += 45
                else if (candidate.releaseYear.startsWith("2025")) score += 25
                score += (candidate.rating.toDoubleOrNull()?.times(6)?.toInt() ?: 0)
                if (recentKeywords.isNotEmpty()) {
                    val lower = "${candidate.cleanDisplayTitle} ${candidate.genre}".lowercase(Locale.ROOT)
                    if (recentKeywords.any { kw -> kw.length >= 3 && lower.contains(kw) }) score += 40
                }
                candidate to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(limit)
            .toList()

        if (scored.size < 3) return null

        val cleanAnchorTitle = (anchorMedia?.cleanDisplayTitle ?: anchorEntry?.title.orEmpty()).trim()
        val header = if (cleanAnchorTitle.isNotBlank()) {
            val clipped = if (cleanAnchorTitle.length > 26) cleanAnchorTitle.take(25).trimEnd() + "…" else cleanAnchorTitle
            "Because You Watched $clipped"
        } else {
            val topBucket = targetBuckets.first()
            "Picked For You • ${topBucket.shortLabel}"
        }
        val subtitle = if (cleanAnchorTitle.isNotBlank()) {
            "Similar ${targetBuckets.first().shortLabel} picks tuned to your taste"
        } else {
            "Based on your searches & viewing taste"
        }
        return BecauseYouWatchedRail(
            headerTitle = header,
            subtitle = subtitle,
            items = scored
        )
    }

    private fun addSignalWeights(
        context: Context,
        buckets: Set<TasteBucket>,
        weight: Int,
        keyword: String?
    ) {
        if (buckets.isEmpty() || weight <= 0) return
        initialize(context)
        synchronized(lock) {
            val current = _tasteProfile.value
            val updatedScores = current.bucketScores.toMutableMap()
            buckets.forEach { bucket ->
                val next = ((updatedScores[bucket] ?: 0) + weight).coerceAtMost(MAX_BUCKET_SCORE)
                updatedScores[bucket] = next
            }
            val updatedKeywords = if (!keyword.isNullOrBlank() && keyword.length >= 2) {
                (listOf(keyword.trim().lowercase(Locale.ROOT)) + current.recentKeywords)
                    .distinct()
                    .take(MAX_STORED_KEYWORDS)
            } else {
                current.recentKeywords
            }
            val topBuckets = updatedScores.entries
                .filter { it.value > 0 }
                .sortedByDescending { it.value }
                .map { it.key }
                .take(4)

            val updatedProfile = UserTasteProfile(
                bucketScores = updatedScores,
                totalSignals = current.totalSignals + 1,
                topBuckets = topBuckets,
                recentKeywords = updatedKeywords,
                updatedAtMs = System.currentTimeMillis()
            )
            _tasteProfile.value = updatedProfile
            persistProfile(context.applicationContext, updatedProfile)
        }
    }

    private fun recordKeywordOnly(context: Context, keyword: String) {
        initialize(context)
        synchronized(lock) {
            val current = _tasteProfile.value
            val updatedKeywords = (listOf(keyword) + current.recentKeywords)
                .distinct()
                .take(MAX_STORED_KEYWORDS)
            val updatedProfile = current.copy(
                recentKeywords = updatedKeywords,
                updatedAtMs = System.currentTimeMillis()
            )
            _tasteProfile.value = updatedProfile
            persistProfile(context.applicationContext, updatedProfile)
        }
    }

    private fun persistProfile(appContext: Context, profile: UserTasteProfile) {
        runCatching {
            val root = JSONObject()
            val scoresObj = JSONObject()
            profile.bucketScores.forEach { (bucket, score) ->
                if (score > 0) scoresObj.put(bucket.id, score)
            }
            root.put("bucket_scores", scoresObj)
            root.put("total_signals", profile.totalSignals)
            root.put("updated_at_ms", profile.updatedAtMs)
            val kwArr = JSONArray()
            profile.recentKeywords.forEach { kwArr.put(it) }
            root.put("recent_keywords", kwArr)

            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PROFILE_JSON, root.toString())
                .apply()
        }
    }

    private fun parseProfile(raw: String): UserTasteProfile {
        return runCatching {
            val root = JSONObject(raw)
            val scoresObj = root.optJSONObject("bucket_scores") ?: JSONObject()
            val scores = mutableMapOf<TasteBucket, Int>()
            val keys = scoresObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val bucket = TasteBucket.fromId(key) ?: continue
                val value = scoresObj.optInt(key, 0)
                if (value > 0) scores[bucket] = value
            }
            val kwArr = root.optJSONArray("recent_keywords") ?: JSONArray()
            val keywords = buildList {
                for (i in 0 until kwArr.length()) {
                    val kw = kwArr.optString(i).trim()
                    if (kw.isNotBlank()) add(kw)
                }
            }
            val topBuckets = scores.entries
                .filter { it.value > 0 }
                .sortedByDescending { it.value }
                .map { it.key }
                .take(4)

            UserTasteProfile(
                bucketScores = scores,
                totalSignals = root.optInt("total_signals", 0),
                topBuckets = topBuckets,
                recentKeywords = keywords,
                updatedAtMs = root.optLong("updated_at_ms", 0L)
            )
        }.getOrDefault(UserTasteProfile())
    }
}
