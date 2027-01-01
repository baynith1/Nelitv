package com.example.data

import android.content.Context
import com.example.data.local.DownloadedItemEntity
import com.example.model.CastMember
import com.example.model.CatalogSyncStatus
import com.example.model.ContentClassification
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.model.SeriesSeason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object MediaContentRepository {

    const val DEFAULT_PROJECT_ID = "neliplay"
    const val DEFAULT_DATABASE_URL = "https://neliplay-default-rtdb.firebaseio.com"
    const val MAX_CONCURRENT_USERS_CAPACITY = 10_000_000L

    private data class CachedEdgePayload(
        val body: String,
        val timestampMs: Long
    )

    private val edgeResponseCache = ConcurrentHashMap<String, CachedEdgePayload>()
    private const val EDGE_CACHE_TTL_MS = 300_000L
    private val catalogSyncMutex = Mutex()
    private val tokenSyncMutex = Mutex()

    // High-concurrency OkHttpClient with 64-connection keep-alive pool for 10M+ user scale
    private val highScaleHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 32
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(64, 5, TimeUnit.MINUTES))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    // Reused fast search client for Cloudflare Edge /api/search so sockets stay warm and timeouts cancel immediately
    private val edgeSearchHttpClient: OkHttpClient by lazy {
        highScaleHttpClient.newBuilder()
            .connectTimeout(1_200, TimeUnit.MILLISECONDS)
            .readTimeout(1_400, TimeUnit.MILLISECONDS)
            .callTimeout(1_600, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private val backgroundMergeScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.Default
    )

    private val quickFranchiseZhAliases: List<Pair<String, String>> = listOf(
        "spider" to "蜘蛛侠",
        "batman" to "蝙蝠侠",
        "superman" to "超人",
        "iron man" to "钢铁侠",
        "ironman" to "钢铁侠",
        "avenger" to "复仇者联盟",
        "deadpool" to "死侍",
        "venom" to "毒液",
        "thor" to "雷神",
        "black panther" to "黑豹",
        "doctor strange" to "奇异博士",
        "captain america" to "美国队长",
        "fast and furious" to "速度与激情",
        "john wick" to "疾速追杀",
        "mission impossible" to "碟中谍",
        "harry potter" to "哈利波特",
        "transformer" to "变形金刚",
        "jurassic" to "侏罗纪",
        "avatar" to "阿凡达",
        "titanic" to "泰坦尼克号",
        "godzilla" to "哥斯拉",
        "joker" to "小丑",
        "squid game" to "鱿鱼游戏",
        "stranger things" to "怪奇物语",
        "breaking bad" to "绝命毒师",
        "game of thrones" to "权力的游戏",
        "money heist" to "纸钞屋",
        "wednesday" to "星期三",
        "walking dead" to "行尸走肉",
        "naruto" to "火影忍者",
        "one piece" to "海贼王",
        "dragon ball" to "七龙珠",
        "demon slayer" to "鬼灭之刃",
        "attack on titan" to "进击的巨人",
        "jujutsu" to "咒术回战",
        "solo leveling" to "我独自升级",
        "zootopia" to "疯狂动物城",
        "frozen" to "冰雪奇缘",
        "minion" to "小黄人",
        "dune" to "沙丘",
        "sonic" to "刺猬索尼克",
        "minecraft" to "我的世界"
    )

    private fun lookupQuickZhAlias(englishQuery: String): String? {
        val lower = englishQuery.trim().lowercase(Locale.US)
        if (lower.length < 3) return null
        return quickFranchiseZhAliases.firstOrNull { (key, _) ->
            lower.contains(key) || (lower.length >= 4 && key.startsWith(lower))
        }?.second
    }

    /**
     * Computes randomized backoff jitter (in milliseconds) so 10,000,000+ concurrent clients
     * stagger their background sync cycles smoothly without thundering-herd spikes.
     */
    fun computeJitterDelayMsFor10MScale(baseIntervalMs: Long = 180_000L): Long {
        val jitterSpread = (baseIntervalMs * 0.25).toLong().coerceAtLeast(5_000L)
        return baseIntervalMs + Random.Default.nextLong(0L, jitterSpread)
    }

    val homeGenreTabs = listOf(
        "Popular",
        "Swahili",
        "Action",
        "Crime",
        "Drama",
        "Thriller",
        "Mystery",
        "Comedy",
        "Sci-Fi",
        "Series",
        "Movies",
        "Kids"
    )

    // Episodes are hydrated dynamically from saved disk cache, bundled offline catalog, CDN, and Firebase
    private val initialProductionEpisodes: List<EpisodeItem> = emptyList()

    // Midnight baseline items (all mainstream movies & series hydrate from disk cache, offline bootstrap, CDN, and Firebase)
    private val initialProductionCatalog: List<MediaContent> = listOf(
        MediaContent(
            id = "adult_midnight_desire_hd",
            title = "Midnight Velvet (18+)",
            originalTitle = "Midnight Velvet",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Erotic Romance",
            subGenres = listOf("Erotic Romance", "Mature Drama", "Adults 18+", "18+"),
            duration = "1h 42m",
            rating = "18+",
            director = "Late Night Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Exclusive late-night mature romance feature streaming in HD.",
            isTrending = false,
            isComingSoon = false,
            isKids = false,
            releaseYear = "2025",
            narrated = false,
            narrationLanguage = "",
            downloadEnabled = true,
            featured = false,
            published = true,
            runtimeMinutes = 102
        ),
        MediaContent(
            id = "adult_crimson_nights_hd",
            title = "After Hours Secrets (18+)",
            originalTitle = "After Hours Secrets",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Mature Drama",
            subGenres = listOf("Mature Drama", "Sensual Drama", "Erotic Romance", "Adults 18+", "18+"),
            duration = "1h 36m",
            rating = "18+",
            director = "Late Night Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Late-night 18+ mature romance cinema feature with HD streaming.",
            isTrending = false,
            isComingSoon = false,
            isKids = false,
            releaseYear = "2025",
            narrated = false,
            narrationLanguage = "",
            downloadEnabled = true,
            featured = false,
            published = true,
            runtimeMinutes = 96
        ),
        MediaContent(
            id = "adult_velvet_temptation_hd",
            title = "Velvet Temptation (18+)",
            originalTitle = "Velvet Temptation",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Sensual Drama",
            subGenres = listOf("Sensual Drama", "Erotic Romance", "Mature Drama", "Adults 18+", "18+"),
            duration = "1h 28m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Mature 18+ romantic drama organized by genre and category in HD.",
            isTrending = false,
            isComingSoon = false,
            isKids = false,
            releaseYear = "2025",
            narrated = false,
            narrationLanguage = "",
            downloadEnabled = true,
            featured = false,
            published = true,
            runtimeMinutes = 88
        ),
        MediaContent(
            id = "adult_obsidian_whisper_hd",
            title = "Obsidian Whisper (18+)",
            originalTitle = "Obsidian Whisper",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Late Night Thriller",
            subGenres = listOf("Late Night Thriller", "Sensual Drama", "Mature Drama", "Adults 18+", "18+"),
            duration = "1h 36m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "A hypnotic late-night mystery thriller unfolding across private lounges and hidden confessions.",
            releaseYear = "2026",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 96
        ),
        MediaContent(
            id = "adult_scarlet_confession_hd",
            title = "Scarlet Confession (18+)",
            originalTitle = "Scarlet Confession",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9af12e30-1b3f-469f-9bfe-db895030c77a/playlist.m3u8",
            streamFormat = "hls",
            genre = "Erotic Romance",
            subGenres = listOf("Erotic Romance", "Forbidden Passion", "Mature Drama", "Adults 18+", "18+"),
            duration = "1h 42m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Two strangers caught in a tangled midnight affair uncover secrets that test trust and desire.",
            releaseYear = "2026",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 102
        ),
        MediaContent(
            id = "adult_silk_after_hours_hd",
            title = "Silk After Hours (18+)",
            originalTitle = "Silk After Hours",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Forbidden Passion",
            subGenres = listOf("Forbidden Passion", "Sensual Drama", "Erotic Romance", "Adults 18+", "18+"),
            duration = "1h 31m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "When the city lights dim, a high-stakes fashion house harbors an irresistible secret romance.",
            releaseYear = "2025",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 91
        ),
        MediaContent(
            id = "adult_neon_seduction_hd",
            title = "Neon Seduction (18+)",
            originalTitle = "Neon Seduction",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9af12e30-1b3f-469f-9bfe-db895030c77a/playlist.m3u8",
            streamFormat = "hls",
            genre = "Noir Drama",
            subGenres = listOf("Noir Drama", "Late Night Thriller", "Mature Drama", "Adults 18+", "18+"),
            duration = "1h 34m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "A sultry neo-noir tale set in rain-soaked neon alleys where every promise comes with a price.",
            releaseYear = "2026",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 94
        ),
        MediaContent(
            id = "adult_amber_embrace_hd",
            title = "Amber Embrace (18+)",
            originalTitle = "Amber Embrace",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Mature Drama",
            subGenres = listOf("Mature Drama", "Erotic Romance", "Sensual Drama", "Adults 18+", "18+"),
            duration = "1h 40m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "An intimate coastal retreat rekindles an unspoken connection between former lovers.",
            releaseYear = "2025",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 100
        ),
        MediaContent(
            id = "adult_midnight_mirage_hd",
            title = "Midnight Mirage (18+)",
            originalTitle = "Midnight Mirage",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9af12e30-1b3f-469f-9bfe-db895030c77a/playlist.m3u8",
            streamFormat = "hls",
            genre = "Sensual Drama",
            subGenres = listOf("Sensual Drama", "Noir Drama", "Forbidden Passion", "Adults 18+", "18+"),
            duration = "1h 29m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Behind velvet curtains, an enigmatic lounge singer draws an investigative journalist into a seductive web.",
            releaseYear = "2026",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 89
        ),
        MediaContent(
            id = "adult_velvet_horizon_hd",
            title = "Velvet Horizon (18+)",
            originalTitle = "Velvet Horizon",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Erotic Romance",
            subGenres = listOf("Erotic Romance", "Sensual Drama", "Mature Drama", "Adults 18+", "18+"),
            duration = "1h 37m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Across a sultry Mediterranean summer, passion blurs the line between ambition and devotion.",
            releaseYear = "2025",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 97
        ),
        MediaContent(
            id = "adult_crimson_lounge_hd",
            title = "Crimson Lounge (18+)",
            originalTitle = "Crimson Lounge",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9af12e30-1b3f-469f-9bfe-db895030c77a/playlist.m3u8",
            streamFormat = "hls",
            genre = "Late Night Thriller",
            subGenres = listOf("Late Night Thriller", "Noir Drama", "Adults 18+", "18+"),
            duration = "1h 33m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "Inside an exclusive after-hours club, a clandestine rendezvous turns into a pulse-racing psychological game.",
            releaseYear = "2026",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 93
        ),
        MediaContent(
            id = "adult_dark_desire_nights_hd",
            title = "After Midnight Desire (18+)",
            originalTitle = "After Midnight Desire",
            originalLanguage = "en",
            type = "adult",
            contentTypeTag = "mature_romance",
            classification = ContentClassification.MIDNIGHT,
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4",
            streamFormat = "mp4",
            genre = "Forbidden Passion",
            subGenres = listOf("Forbidden Passion", "Erotic Romance", "Sensual Drama", "Adults 18+", "18+"),
            duration = "1h 38m",
            rating = "18+",
            director = "Midnight Cinema",
            screenplay = "Original",
            production = "International 18+",
            synopsis = "A provocative midnight drama exploring temptation, loyalty, and unspoken longing.",
            releaseYear = "2026",
            downloadEnabled = true,
            published = true,
            runtimeMinutes = 98
        )
    )

    val DEMO_FALLBACK_MOVIE_IDS = setOf(
        "mov_2026_shadow_protocol",
        "mov_2026_crimson_horizon",
        "mov_2026_dar_express"
    )

    val FALLBACK_PLACEHOLDER_DISCOVERY_IDS = setOf(
        "mov_1788911132603_wdgav",
        "ser_1788988691994_5tt72",
        "mov_2026_shadow_protocol",
        "mov_2026_crimson_horizon",
        "mov_2026_dar_express",
        "adult_midnight_desire_hd",
        "adult_crimson_nights_hd",
        "adult_velvet_temptation_hd",
        "adult_obsidian_whisper_hd",
        "adult_scarlet_confession_hd",
        "adult_silk_after_hours_hd",
        "adult_neon_seduction_hd",
        "adult_amber_embrace_hd",
        "adult_midnight_mirage_hd",
        "adult_velvet_horizon_hd",
        "adult_crimson_lounge_hd",
        "adult_dark_desire_nights_hd"
    )

    private fun baselineMidnightItems(): List<MediaContent> {
        return initialProductionCatalog.filter { item ->
            item.classification == ContentClassification.MIDNIGHT ||
                item.type.equals("adult", ignoreCase = true) ||
                item.contentTypeTag.equals("mature_romance", ignoreCase = true)
        }
    }

    private val _mediaCatalog = MutableStateFlow<List<MediaContent>>(initialProductionCatalog)
    val mediaCatalog: StateFlow<List<MediaContent>> = _mediaCatalog.asStateFlow()

    /**
     * Guarantees Midnight (18+) baseline titles remain available even if remote syncs are partial, empty, or offline.
     */
    fun ensureMidnightCatalogSeeded() {
        val current = _mediaCatalog.value
        val existingIds = current.map { it.id }.toHashSet()
        val missing = baselineMidnightItems().filter { it.id !in existingIds }
        if (missing.isNotEmpty()) {
            _mediaCatalog.value = current + missing
        }
    }

    private val _episodesCatalog = MutableStateFlow<List<EpisodeItem>>(emptyList())
    val episodesCatalog: StateFlow<List<EpisodeItem>> = _episodesCatalog.asStateFlow()

    private val _catalogRotationSeed = MutableStateFlow(0L)
    val catalogRotationSeed: StateFlow<Long> = _catalogRotationSeed.asStateFlow()

    private val _catalogSyncStatus = MutableStateFlow(CatalogSyncStatus())
    val catalogSyncStatus: StateFlow<CatalogSyncStatus> = _catalogSyncStatus.asStateFlow()

    private const val INTERESTS_PREFS_NAME = "neli_user_interests_prefs"
    private const val KEY_USER_INTERESTS = "picked_interest_genres"
    val AVAILABLE_USER_INTERESTS = listOf(
        "Action", "Thriller", "Drama", "Sci-Fi", "Comedy",
        "Horror", "Romance", "Crime", "Anime", "Documentary",
        "Short Drama", "Swahili", "Mystery", "Adventure"
    )
    private val _userInterests = MutableStateFlow<Set<String>>(emptySet())
    val userInterests: StateFlow<Set<String>> = _userInterests.asStateFlow()

    fun loadUserInterests(context: Context) {
        try {
            val prefs = context.applicationContext.getSharedPreferences(INTERESTS_PREFS_NAME, Context.MODE_PRIVATE)
            _userInterests.value = prefs.getStringSet(KEY_USER_INTERESTS, emptySet()).orEmpty().toSet()
        } catch (_: Exception) {
        }
    }

    fun toggleUserInterest(context: Context, genre: String) {
        val clean = genre.trim()
        if (clean.isBlank()) return
        val updated = _userInterests.value.toMutableSet()
        if (!updated.add(clean)) {
            updated.remove(clean)
        }
        setUserInterests(context, updated)
    }

    fun setUserInterests(context: Context, genres: Set<String>) {
        val cleaned = genres.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        _userInterests.value = cleaned
        try {
            context.applicationContext.getSharedPreferences(INTERESTS_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putStringSet(KEY_USER_INTERESTS, cleaned)
                .apply()
        } catch (_: Exception) {
        }
    }

    private val _hasSyncedRealFirebaseMovies = MutableStateFlow(false)
    val hasSyncedRealFirebaseMovies: StateFlow<Boolean> = _hasSyncedRealFirebaseMovies.asStateFlow()

    private val _firebaseSyncStatus = MutableStateFlow("Connecting to Neliplay Catalog...")
    val firebaseSyncStatus: StateFlow<String> = _firebaseSyncStatus.asStateFlow()

    @Volatile
    private var hasSyncedInitialCatalog = false

    @Volatile
    private var hasLoadedSwahiliMoviesJson = false

    internal const val DISK_CATALOG_SNAPSHOT_FILE = "neli_instant_catalog_snapshot_v1.json"
    private const val BUNDLED_OFFLINE_BOOTSTRAP_ASSET = "neli_offline_bootstrap_catalog.json"

    @Volatile
    private var hasRestoredDiskCatalogSnapshot = false

    @Volatile
    private var hasLoadedBundledOfflineBootstrap = false

    @Volatile
    private var lastDiskSnapshotSavedAtMs = 0L

    @Volatile
    private var lastPosterPrefetchAtMs = 0L

    @Volatile
    private var hasCompletedInstantPrewarm = false

    private val instantPrewarmLock = Any()

    fun initializeAndPrewarmFromCache(context: Context) {
        // Lock-free fast exit: prevents NeliViewModel / Home / Splash callers from ever blocking on
        // synchronized(instantPrewarmLock) once initial disk/asset hydration has completed.
        if (hasCompletedInstantPrewarm && _mediaCatalog.value.any { it.published && !it.isAdult }) {
            return
        }
        synchronized(instantPrewarmLock) {
            if (hasCompletedInstantPrewarm && _mediaCatalog.value.any { it.published && !it.isAdult }) {
                return
            }
            val appCtx = context.applicationContext ?: context
            // Step 1 (FASTEST — <60ms): Load saved disk snapshot + bundled offline bootstrap FIRST
            // so Trending, Movies, Series, Anime, Kids & ShortTV are populated immediately on Frame 1
            // before any secondary caches or network warmups run.
            val restoredDiskCount = runCatching { restoreDiskCatalogSnapshotIfNeeded(appCtx) }.getOrDefault(0)
            runCatching { loadSwahiliMoviesFromAssetIfNeeded(appCtx) }

            val currentItems = _mediaCatalog.value
            val safeCount = currentItems.count { it.published && !it.isAdult && !it.narrated }
            val hasMoviesGap = currentItems.count { !it.isAdult && it.isMovie && !it.isSeries && !it.narrated } < 12
            val hasSeriesGap = currentItems.count { !it.isAdult && it.isSeries && !it.isVerticalShortDrama } < 8
            val hasAnimeOrKidsGap = currentItems.count { !it.isAdult && (it.isAnime || it.isKids) } < 6
            if (safeCount < 30 || restoredDiskCount < 120 || hasMoviesGap || hasSeriesGap || hasAnimeOrKidsGap) {
                runCatching { loadBundledOfflineBootstrapIfNeeded(appCtx) }
            }
            runCatching { ensureMidnightCatalogSeeded() }

            if (_mediaCatalog.value.any { it.published && !it.isAdult }) {
                _hasSyncedRealFirebaseMovies.value = true
                _firebaseSyncStatus.value = "Neliplay Catalog • ${_mediaCatalog.value.size} Titles Ready"
                com.example.ads.NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = false)
                hasCompletedInstantPrewarm = true
            }

            // Step 2: Hydrate secondary preferences & search caches safely (never blocks Step 1)
            runCatching { TitleTranslationService.initPersistentCache(appCtx) }
            runCatching { TmdbRepository.initSearchDiskCache(appCtx) }
            runCatching { TmdbRepository.prewarmSearchConnection() }
            runCatching { loadPersistedProviderSyncStates(appCtx) }
            runCatching { loadUserInterests(appCtx) }
        }
    }

    /**
     * Restores the last synced & TMDB-enriched catalog snapshot (up to 1,200 balanced movies, series,
     * anime, K-Drama, C-Drama, Short Drama, Kids, Swahili, Midnight titles + series episodes) from
     * internal storage in ~30-60ms so opening NeliPlay is instant online or offline.
     */
    private fun restoreDiskCatalogSnapshotIfNeeded(context: Context): Int {
        if (hasRestoredDiskCatalogSnapshot) {
            return _mediaCatalog.value.count { it.published && !it.isAdult }
        }
        return try {
            val file = java.io.File(context.applicationContext.filesDir, DISK_CATALOG_SNAPSHOT_FILE)
            if (!file.exists() || file.length() < 32L) {
                hasRestoredDiskCatalogSnapshot = true
                return 0
            }
            val raw = file.readText(Charsets.UTF_8)
            val (restoredItems, restoredEpisodes) = parseCatalogSnapshotPayload(raw)
            if (restoredItems.isNotEmpty() || restoredEpisodes.isNotEmpty()) {
                mergeProviderRecordsSafely(restoredItems, restoredEpisodes, includeAdult = true)
            }
            hasRestoredDiskCatalogSnapshot = true
            restoredItems.size
        } catch (t: Throwable) {
            android.util.Log.w("MediaContentRepo", "Disk catalog snapshot restore skipped: ${t.message}")
            0
        }
    }

    /**
     * Loads the lightweight pre-bundled APK offline bootstrap snapshot (`neli_offline_bootstrap_catalog.json`)
     * so even a brand-new install opened offline has categorized Trending, Movies, TV, Anime, K-Drama,
     * C-Drama, Kids, and ShortTV titles waiting on Frame 1.
     */
    private fun loadBundledOfflineBootstrapIfNeeded(context: Context): Int {
        if (hasLoadedBundledOfflineBootstrap && _mediaCatalog.value.any { it.published && !it.isAdult }) {
            return 0
        }
        return try {
            val raw = context.applicationContext.assets
                .open(BUNDLED_OFFLINE_BOOTSTRAP_ASSET)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            if (raw.length < 32) return 0
            val (items, episodes) = parseCatalogSnapshotPayload(raw)
            if (items.isNotEmpty() || episodes.isNotEmpty()) {
                mergeProviderRecordsSafely(items, episodes, includeAdult = true)
                hasLoadedBundledOfflineBootstrap = true
            }
            items.size
        } catch (t: Throwable) {
            android.util.Log.w("MediaContentRepo", "Bundled bootstrap load failed: ${t.message}")
            0
        }
    }

    private fun parseCatalogSnapshotPayload(rawJson: String): Pair<List<MediaContent>, Map<String, List<EpisodeItem>>> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("items") ?: return emptyList<MediaContent>() to emptyMap()
        val restored = ArrayList<MediaContent>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            val title = o.optString("title", "").trim()
            if (id.isBlank() || title.isBlank()) continue
            val isAdult = o.optBoolean("isAdult", false) || id.startsWith("adult_")
            val tmdbIdVal = o.optLong("tmdbId", 0L).takeIf { it > 0L } ?: o.optLong("tmdb_id", 0L)
            val expandTmdbImage: (String, String) -> String = { raw, sizeSegment ->
                val trimmed = raw.trim()
                when {
                    trimmed.isBlank() -> ""
                    trimmed.startsWith("/") && !trimmed.startsWith("//") ->
                        "https://image.tmdb.org/t/p/$sizeSegment$trimmed"
                    trimmed.startsWith("//") -> "https:$trimmed"
                    else -> trimmed
                }
            }
            val rawPoster = expandTmdbImage(
                o.optString("posterUrl", "").ifBlank { o.optString("poster", "") },
                "w500"
            )
            val rawBackdrop = expandTmdbImage(
                o.optString("backdropUrl", "").ifBlank { o.optString("backdrop", "") },
                "w780"
            )
            if (id.startsWith("boot_") && rawPoster.isBlank()) continue
            if (id == "mov_2026_shadow_protocol" ||
                id == "mov_2026_crimson_horizon" ||
                id == "mov_2026_dar_express" ||
                id == "mov_1788911132603_wdgav" ||
                id == "ser_1788988691994_5tt72"
            ) continue
            val isNeverAThief = title.equals("Never a Thief", ignoreCase = true) ||
                o.optString("originalTitle", "").contains("缉盗")
            val isSquidGame = title.contains("Squid Game", ignoreCase = true) ||
                o.optString("originalTitle", "").contains("오징어")
            val isSeededLocalMidnight = id.startsWith("adult_") && !id.startsWith("adult_hn_")
            val rejectPosterArt: (String) -> Boolean = { candidate ->
                val lowerCand = candidate.lowercase(Locale.US)
                val isMalformedNullUrl = lowerCand.endsWith("null") || lowerCand.endsWith("/null")
                val isStolenNeverAThiefArt = !isNeverAThief && (
                    lowerCand.contains("ui5ujx256vai5jbxzetgvwmkvhs.jpg") ||
                        lowerCand.contains("vuq5efa9ed9vnxqgev4zweafmkj.jpg")
                    )
                val isStolenSquidGameArt = !isSquidGame && (
                    lowerCand.contains("1qdxdryfktusonkl1od5gc6be0s.jpg") ||
                        lowerCand.contains("2mex1nmdscfoov4370rqhwkmxhy.jpg")
                    )
                val isMidnightMismatch = isAdult && (
                    isSeededLocalMidnight ||
                        isGenericFallbackCinemaArtUrl(candidate) ||
                        (tmdbIdVal <= 0L && lowerCand.contains("image.tmdb.org"))
                    )
                isMalformedNullUrl || isStolenNeverAThiefArt || isStolenSquidGameArt || isMidnightMismatch
            }
            val cleanPoster = if (rejectPosterArt(rawPoster)) "" else rawPoster
            val cleanBackdrop = if (rejectPosterArt(rawBackdrop)) "" else rawBackdrop

            val derivedProviderId = o.optString("providerId", "").trim().ifBlank {
                if (id.startsWith("hn_")) id.removePrefix("hn_").trim() else ""
            }
            val derivedProviderName = o.optString("providerName", "").trim().ifBlank {
                if (id.startsWith("hn_")) HongniuApiService.PROVIDER_NAME else ""
            }
            val directStreamUrl = o.optString("streamUrl", "").trim()
                .ifBlank { o.optString("url", "").trim() }
            val declaredStreamFormat = o.optString("streamFormat", "").trim().ifBlank {
                if (directStreamUrl.contains(".mp4", ignoreCase = true)) "mp4" else "hls"
            }

            val sources = mutableListOf<com.example.model.PlaybackSourceOption>()
            if (directStreamUrl.isNotBlank()) {
                val lowerDirect = directStreamUrl.substringBefore("?").lowercase(Locale.US)
                val isWebDirect = declaredStreamFormat.equals("web", ignoreCase = true) ||
                    declaredStreamFormat.equals("embed", ignoreCase = true) ||
                    (!lowerDirect.endsWith(".m3u8") && !lowerDirect.endsWith(".mp4") && !lowerDirect.endsWith(".mpd"))
                val isHongniuDirect = derivedProviderName.equals(HongniuApiService.PROVIDER_NAME, ignoreCase = true) ||
                    id.startsWith("hn_") ||
                    HongniuApiService.isHongniuStreamOrParserUrl(directStreamUrl)
                sources.add(
                    com.example.model.PlaybackSourceOption(
                        sourceName = if (isHongniuDirect) "hnm3u8" else "primary",
                        label = if (isWebDirect) "Server 1 (Cloud)" else "HD Server 1",
                        streamUrl = directStreamUrl,
                        format = if (isWebDirect) "embed" else declaredStreamFormat,
                        isDirectPlayable = !isWebDirect,
                        parserUrl = if (isHongniuDirect) HongniuApiService.buildAcceleratedParserUrl(directStreamUrl, useBackup = false) else "",
                        backupParserUrl = if (isHongniuDirect) HongniuApiService.buildAcceleratedParserUrl(directStreamUrl, useBackup = true) else "",
                        isAuthorized = true,
                        providerName = derivedProviderName,
                        providerRecordId = derivedProviderId,
                        audioLanguage = "Original",
                        versionLabel = "HD",
                        availabilityStatus = "available"
                    )
                )
            }
            val srcArr = o.optJSONArray("sources")
            if (srcArr != null) {
                for (s in 0 until srcArr.length()) {
                    val so = srcArr.optJSONObject(s) ?: continue
                    val sUrl = so.optString("u", "").trim()
                    if (sUrl.isBlank() || sources.any { it.streamUrl.equals(sUrl, ignoreCase = true) }) continue
                    val srcName = so.optString("n", "primary").trim()
                    val rawFmt = so.optString("f", "hls").trim().lowercase(Locale.US)
                    val cleanUrlPath = sUrl.substringBefore("?").lowercase(Locale.US)
                    val isWebOrYun = rawFmt == "web" || rawFmt == "embed" || srcName.equals("hnyun", ignoreCase = true) ||
                        (!cleanUrlPath.endsWith(".m3u8") && !cleanUrlPath.endsWith(".mp4") && !cleanUrlPath.endsWith(".mpd") &&
                            !so.optBoolean("d", true))
                    val normalizedFmt = if (isWebOrYun) "embed" else rawFmt.ifBlank { "hls" }
                    val isDirect = !isWebOrYun && so.optBoolean("d", true)
                    val provName = so.optString("p", derivedProviderName).trim()
                    val isHongniuSrc = provName.equals(HongniuApiService.PROVIDER_NAME, ignoreCase = true) ||
                        id.startsWith("hn_") ||
                        HongniuApiService.isHongniuStreamOrParserUrl(sUrl)
                    sources.add(
                        com.example.model.PlaybackSourceOption(
                            sourceName = srcName,
                            label = so.optString("l", if (isWebOrYun) "Server 2 (Cloud)" else "Server 1 (HD)"),
                            streamUrl = sUrl,
                            format = normalizedFmt,
                            isDirectPlayable = isDirect,
                            parserUrl = if (isHongniuSrc) HongniuApiService.buildAcceleratedParserUrl(sUrl, useBackup = false) else "",
                            backupParserUrl = if (isHongniuSrc) HongniuApiService.buildAcceleratedParserUrl(sUrl, useBackup = true) else "",
                            isAuthorized = true,
                            providerName = provName,
                            providerRecordId = so.optString("r", derivedProviderId),
                            audioLanguage = so.optString("a", "Unknown Language"),
                            versionLabel = so.optString("v", ""),
                            availabilityStatus = "available"
                        )
                    )
                }
            }
            val rankedSources = com.example.model.rankPlaybackSourcesPreferEnglish(sources)
            val primaryUrl = rankedSources.firstOrNull { it.isDirectPlayable }?.streamUrl
                ?: rankedSources.firstOrNull()?.streamUrl
                ?: directStreamUrl

            val subGenresList = mutableListOf<String>()
            val sgArr = o.optJSONArray("subGenres")
            if (sgArr != null) {
                for (g in 0 until sgArr.length()) {
                    val gv = sgArr.optString(g, "").trim()
                    if (gv.isNotBlank()) subGenresList.add(gv)
                }
            }
            val prodCountries = mutableListOf<String>()
            val pcArr = o.optJSONArray("countries")
            if (pcArr != null) {
                for (c in 0 until pcArr.length()) {
                    val cv = pcArr.optString(c, "").trim()
                    if (cv.isNotBlank()) prodCountries.add(cv)
                }
            }

            val parsedRating = o.optString("rating", "").trim()
            val rawOriginalTitle = o.optString("originalTitle", title)
            val rawAltTitle = o.optString("altTitle", "")
            val resolvedDisplayTitle = TitleTranslationService.extractBestEnglishTitle(
                rawTitle = title,
                altTitle = rawAltTitle,
                originalTitle = rawOriginalTitle
            ).ifBlank { title }
            val resolvedYear = o.optString("releaseYear", "").ifBlank { o.optString("year", "") }
            val resolvedGenre = o.optString("genre", "").ifBlank { if (isAdult) "Mature Drama" else "Drama" }
            restored.add(
                MediaContent(
                    id = id,
                    title = resolvedDisplayTitle,
                    originalTitle = rawOriginalTitle,
                    alternativeTitle = rawAltTitle,
                    type = if (isAdult) "adult" else o.optString("type", "movie"),
                    contentTypeTag = if (isAdult) "mature_romance" else o.optString("contentTypeTag", o.optString("type", "movie")),
                    posterUrl = cleanPoster,
                    backdropUrl = cleanBackdrop,
                    streamUrl = primaryUrl,
                    playbackUrl = primaryUrl,
                    downloadUrl = primaryUrl,
                    streamFormat = declaredStreamFormat,
                    genre = resolvedGenre,
                    subGenres = subGenresList.ifEmpty { listOf(resolvedGenre) },
                    duration = o.optString("duration", "HD"),
                    rating = if (isAdult && parsedRating.isBlank()) "18+" else parsedRating,
                    production = o.optString("production", ""),
                    productionCountries = prodCountries,
                    synopsis = o.optString("synopsis", ""),
                    releaseYear = resolvedYear,
                    releaseDate = o.optString("releaseDate", ""),
                    originalLanguage = o.optString("originalLanguage", "en"),
                    narrated = o.optBoolean("narrated", false),
                    narrationLanguage = o.optString("narrationLanguage", ""),
                    isComingSoon = o.optBoolean("isComingSoon", false),
                    isKids = o.optBoolean("isKids", false),
                    numberOfSeasons = o.optInt("seasons", 0),
                    numberOfEpisodes = o.optInt("episodes", 0),
                    tmdbId = tmdbIdVal,
                    tmdbMatchStatus = if (tmdbIdVal > 0L) {
                        com.example.model.TmdbMatchStatus.MATCHED
                    } else {
                        com.example.model.TmdbMatchStatus.UNMATCHED
                    },
                    providerId = derivedProviderId,
                    providerName = derivedProviderName,
                    playbackSources = rankedSources,
                    published = true,
                    classification = if (isAdult) ContentClassification.MIDNIGHT else ContentClassification.GENERAL
                )
            )
        }

        val episodesMap = mutableMapOf<String, MutableList<EpisodeItem>>()
        val epArr = root.optJSONArray("episodes")
        if (epArr != null) {
            for (i in 0 until epArr.length()) {
                val eo = epArr.optJSONObject(i) ?: continue
                val epId = eo.optString("id", "").trim()
                val sId = eo.optString("sid", "").trim()
                val sUrl = eo.optString("u", "").trim()
                if (epId.isBlank() || sId.isBlank() || sUrl.isBlank()) continue
                episodesMap.getOrPut(sId) { mutableListOf() }.add(
                    EpisodeItem(
                        id = epId,
                        seriesId = sId,
                        seasonNumber = eo.optInt("sn", 1),
                        episodeNumber = eo.optInt("en", 1),
                        name = eo.optString("t", "Episode ${eo.optInt("en", 1)}"),
                        overview = eo.optString("ov", ""),
                        stillPath = eo.optString("img", ""),
                        streamUrl = sUrl,
                        playbackType = eo.optString("f", "m3u8"),
                        runtime = eo.optInt("rt", 45),
                        airDate = eo.optString("ad", ""),
                        narrated = eo.optBoolean("nar", false),
                        narrationLanguage = eo.optString("nl", ""),
                        downloadEnabled = true,
                        published = true
                    )
                )
            }
        }
        return restored to episodesMap
    }

    fun saveDiskCatalogSnapshot(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastDiskSnapshotSavedAtMs) < 12_000L) return
        val current = _mediaCatalog.value
        if (current.size < 10) return
        lastDiskSnapshotSavedAtMs = now
        try {
            val qualityRank = compareByDescending<MediaContent> { it.hasPlayableStream }
                .thenByDescending { it.tmdbId > 0L }
                .thenByDescending { it.posterUrl.contains("image.tmdb.org", true) }
                .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
                .thenByDescending { it.rating.toDoubleOrNull() ?: 0.0 }

            val valid = current.filter { it.published && it.title.isNotBlank() }
            val maxDiskItems = 1200
            val picked = LinkedHashMap<String, MediaContent>(maxDiskItems + 32)
            fun addBucket(list: List<MediaContent>, limit: Int) {
                list.sortedWith(qualityRank).take(limit).forEach { m ->
                    if (picked.size < maxDiskItems) picked.putIfAbsent(m.id, m)
                }
            }
            // Balanced category quotas so EVERY tab (Trending, Movies, TV, Anime, K-Drama, C-Drama,
            // ShortTV, Kids, Swahili, Midnight) is always richly populated instantly on reopen or offline.
            addBucket(valid.filter { !it.isAdult && it.isMovie && !it.isSeries && !it.narrated }, 380)
            addBucket(valid.filter { !it.isAdult && it.isSeries && !it.isVerticalShortDrama && !it.isAnime }, 260)
            addBucket(valid.filter { !it.isAdult && it.isAnime }, 120)
            addBucket(valid.filter { !it.isAdult && (it.isVerticalShortDrama || it.isShortDrama) }, 100)
            addBucket(valid.filter { !it.isAdult && (it.isKids || it.genre.contains("Animation", true) || it.genre.contains("Family", true)) }, 90)
            addBucket(valid.filter { !it.isAdult && it.narrated }, 120)
            addBucket(valid.filter { it.isAdult }, 90)
            addBucket(valid, maxDiskItems)

            val prioritized = picked.values.toList()
            val savedIds = prioritized.map { it.id }.toHashSet()

            val arr = JSONArray()
            prioritized.forEach { m ->
                val o = JSONObject()
                o.put("id", m.id)
                o.put("title", m.title)
                o.put("originalTitle", m.originalTitle)
                if (m.alternativeTitle.isNotBlank()) o.put("altTitle", m.alternativeTitle)
                o.put("type", m.type)
                o.put("contentTypeTag", m.contentTypeTag)
                o.put("posterUrl", m.posterUrl)
                o.put("backdropUrl", m.backdropUrl)
                o.put("streamUrl", m.streamUrl)
                o.put("streamFormat", m.streamFormat)
                o.put("genre", m.genre)
                o.put("subGenres", JSONArray(m.subGenres.take(5)))
                if (m.productionCountries.isNotEmpty()) {
                    o.put("countries", JSONArray(m.productionCountries.take(3)))
                }
                o.put("duration", m.duration)
                o.put("rating", m.rating)
                o.put("production", m.production)
                o.put("synopsis", m.synopsis.take(320))
                o.put("releaseYear", m.releaseYear)
                o.put("releaseDate", m.releaseDate)
                o.put("originalLanguage", m.originalLanguage)
                if (m.narrated) {
                    o.put("narrated", true)
                    o.put("narrationLanguage", m.narrationLanguage)
                }
                if (m.isComingSoon) o.put("isComingSoon", true)
                if (m.isKids) o.put("isKids", true)
                if (m.isAdult) o.put("isAdult", true)
                if (m.numberOfSeasons > 0) o.put("seasons", m.numberOfSeasons)
                if (m.numberOfEpisodes > 0) o.put("episodes", m.numberOfEpisodes)
                if (m.tmdbId > 0L) o.put("tmdbId", m.tmdbId)
                if (m.providerId.isNotBlank()) o.put("providerId", m.providerId)
                if (m.providerName.isNotBlank()) o.put("providerName", m.providerName)
                if (m.playbackSources.isNotEmpty()) {
                    val sArr = JSONArray()
                    m.playbackSources.take(5).forEach { src ->
                        if (src.streamUrl.isNotBlank()) {
                            sArr.put(
                                JSONObject().apply {
                                    put("n", src.sourceName)
                                    put("l", src.label)
                                    put("u", src.streamUrl)
                                    put("f", src.format)
                                    put("d", src.isDirectPlayable)
                                    put("p", src.providerName)
                                    put("r", src.providerRecordId)
                                    put("a", src.audioLanguage)
                                    put("v", src.versionLabel)
                                }
                            )
                        }
                    }
                    o.put("sources", sArr)
                }
                arr.put(o)
            }

            // Persist episodes for cached series so users can browse series seasons & episodes offline too
            val epArr = JSONArray()
            _episodesCatalog.value
                .filter { it.published && it.seriesId in savedIds && it.streamUrl.isNotBlank() }
                .take(400)
                .forEach { ep ->
                    epArr.put(
                        JSONObject().apply {
                            put("id", ep.id)
                            put("sid", ep.seriesId)
                            put("sn", ep.seasonNumber)
                            put("en", ep.episodeNumber)
                            put("t", ep.name.take(120))
                            if (ep.overview.isNotBlank()) put("ov", ep.overview.take(200))
                            if (ep.stillPath.isNotBlank()) put("img", ep.stillPath)
                            put("u", ep.streamUrl)
                            put("f", ep.playbackType)
                            put("rt", ep.runtime)
                            if (ep.airDate.isNotBlank()) put("ad", ep.airDate)
                            if (ep.narrated) {
                                put("nar", true)
                                put("nl", ep.narrationLanguage)
                            }
                        }
                    )
                }

            val root = JSONObject().apply {
                put("savedAtMs", now)
                put("items", arr)
                if (epArr.length() > 0) put("episodes", epArr)
            }
            val tmpFile = java.io.File(context.applicationContext.filesDir, "$DISK_CATALOG_SNAPSHOT_FILE.tmp")
            val targetFile = java.io.File(context.applicationContext.filesDir, DISK_CATALOG_SNAPSHOT_FILE)
            tmpFile.writeText(root.toString(), Charsets.UTF_8)
            tmpFile.renameTo(targetFile)
        } catch (_: Exception) {
            // Non-fatal persistence error
        }
    }

    /**
     * Quietly prefetches the top Hero backdrops and Home posters into Coil's persistent disk cache
     * while online so reopening the app completely offline renders crisp artwork with zero blank cards.
     */
    fun prefetchTopCatalogPostersToDisk(context: Context, maxPosters: Int = 56, force: Boolean = false) {
        val appCtx = context.applicationContext
        if (!OfflineDownloadManager.isDeviceOnline(appCtx)) return
        val now = System.currentTimeMillis()
        if (!force && (now - lastPosterPrefetchAtMs) < 90_000L) return
        lastPosterPrefetchAtMs = now

        runCatching {
            val imageLoader = coil.Coil.imageLoader(appCtx)
            val safeItems = _mediaCatalog.value
                .filter { it.published && !it.isAdult }
                .sortedWith(
                    compareByDescending<MediaContent> { it.posterUrl.contains("image.tmdb.org", true) }
                        .thenByDescending { it.hasPlayableStream }
                        .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
                )

            val urls = LinkedHashSet<String>(maxPosters + 12)
            // Top 10 Hero backdrops first
            safeItems.take(12).forEach { item ->
                val backdrop = resolveMediaImageUrlForContent(item, isBackdrop = true)
                if (backdrop.startsWith("http", ignoreCase = true)) {
                    urls.add(backdrop)
                }
            }
            // Top Home posters across categories
            safeItems.forEach { item ->
                if (urls.size >= maxPosters) return@forEach
                val poster = resolveMediaImageUrlForContent(item, isBackdrop = false)
                if (poster.startsWith("http", ignoreCase = true)) {
                    urls.add(poster)
                }
            }

            urls.forEach { url ->
                val request = coil.request.ImageRequest.Builder(appCtx)
                    .data(url)
                    .size(480, 720)
                    .memoryCachePolicy(coil.request.CachePolicy.DISABLED)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .networkCachePolicy(coil.request.CachePolicy.ENABLED)
                    .build()
                imageLoader.enqueue(request)
            }
        }
    }

    /**
     * Loads bundled `movie.json` AND `series.json` immediately on startup/splash
     * so all Swahili films & series are ready instantly without waiting on network calls.
     */
    fun loadSwahiliMoviesFromAssetIfNeeded(context: Context): Int {
        if (hasLoadedSwahiliMoviesJson && _mediaCatalog.value.any { it.narrated && it.streamUrl.contains("b-cdn.net", true) }) {
            return _mediaCatalog.value.count { it.narrated }
        }
        return try {
            val loaded = CatalogJsonLoader.loadCatalog(context)
            val episodesBySeries = loaded.episodes.groupBy { it.seriesId }
            if (loaded.media.isNotEmpty()) {
                mergeProviderRecordsSafely(loaded.media, episodesBySeries)
                hasLoadedSwahiliMoviesJson = true
                _hasSyncedRealFirebaseMovies.value = true
                com.example.ads.NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = false)
                recordProviderSyncResult(
                    context = context,
                    providerKey = "swahili_local",
                    success = true,
                    syncedRecordsCount = loaded.media.size
                )
            }
            loaded.media.size
        } catch (e: Exception) {
            recordProviderSyncResult(
                context = context,
                providerKey = "swahili_local",
                success = false,
                errorMessage = e.message.orEmpty()
            )
            0
        }
    }

    fun updateSeriesEpisodes(seriesId: String, enrichedEpisodes: List<EpisodeItem>) {
        if (enrichedEpisodes.isEmpty()) return
        val others = _episodesCatalog.value.filterNot { it.seriesId == seriesId }
        _episodesCatalog.value = others + enrichedEpisodes
    }

    private const val DEFAULT_CDN_CATALOG_URL = "https://neliplay-catalog.aibaynith.workers.dev/catalog.json"

    @Volatile
    private var lastCdnSyncAtMs: Long = 0L

    /**
     * Resolves the pre-synced Cloudflare CDN catalog URL from `BuildConfig.NELIPLAY_CDN_CATALOG_URL`
     * with fallback to the live production Cloudflare Workers CDN.
     */
    fun resolveCdnCatalogUrl(): String {
        val raw = try {
            com.example.BuildConfig.NELIPLAY_CDN_CATALOG_URL.trim()
        } catch (_: Exception) {
            ""
        }
        val effective = if (raw.isBlank() ||
            raw.equals("YOUR_NELIPLAY_CDN_CATALOG_URL", ignoreCase = true) ||
            raw.equals("null", ignoreCase = true)
        ) {
            DEFAULT_CDN_CATALOG_URL
        } else {
            raw
        }
        return if (effective.startsWith("https://", ignoreCase = true) || effective.startsWith("http://", ignoreCase = true)) {
            if (effective.endsWith(".json", ignoreCase = true)) effective else "${effective.trimEnd('/')}/catalog.json"
        } else {
            DEFAULT_CDN_CATALOG_URL
        }
    }

    /**
     * Derives the Cloudflare Worker base origin (e.g. `https://neliplay-catalog.aibaynith.workers.dev`)
     * for live `/api/search`, `/api/detail`, and `/shards/` archive requests.
     */
    fun resolveCdnBaseUrl(): String {
        val catalogUrl = resolveCdnCatalogUrl().trim()
        val idx = catalogUrl.indexOf("/catalog.json", ignoreCase = true)
        return if (idx > 0) catalogUrl.substring(0, idx).trimEnd('/') else catalogUrl.trimEnd('/')
    }

    /**
     * Queries the Cloudflare Edge Worker `/api/search` endpoint which searches BOTH the unlimited
     * sharded Cloudflare archive AND live Hongniu upstream servers in parallel (100% of server catalog).
     */
    suspend fun searchCloudflareEdgeCatalog(
        keyword: String,
        chineseTitles: List<String> = emptyList(),
        tmdbId: Long = 0L,
        page: Int = 1
    ): Pair<List<MediaContent>, Map<String, List<EpisodeItem>>> = withContext(Dispatchers.IO) {
        val cleanQ = keyword.trim()
        val cleanZh = chineseTitles.map { it.trim() }.filter { it.length >= 2 }.distinct().take(3)
        if (cleanQ.length < 2 && cleanZh.isEmpty() && tmdbId <= 0L) {
            return@withContext emptyList<MediaContent>() to emptyMap()
        }
        val base = resolveCdnBaseUrl()
        if (!base.startsWith("http://", true) && !base.startsWith("https://", true)) {
            return@withContext emptyList<MediaContent>() to emptyMap()
        }
        try {
            val params = buildList {
                if (cleanQ.isNotBlank()) add("q=${java.net.URLEncoder.encode(cleanQ, "UTF-8")}")
                if (cleanZh.isNotEmpty()) add("zh=${java.net.URLEncoder.encode(cleanZh.joinToString(","), "UTF-8")}")
                if (tmdbId > 0L) add("tmdbId=$tmdbId")
                if (page > 1) add("page=$page")
            }.joinToString("&")
            val req = Request.Builder()
                .url("$base/api/search?$params")
                .header("Accept", "application/json")
                .get()
                .build()
            val body = edgeSearchHttpClient.executeCancellable(req).use { resp ->
                if (!resp.isSuccessful) return@use ""
                resp.body?.string().orEmpty()
            }
            if (body.isBlank() || !body.trimStart().startsWith("{")) {
                return@withContext emptyList<MediaContent>() to emptyMap()
            }
            parseCatalogSnapshotPayload(body)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList<MediaContent>() to emptyMap()
        }
    }

    /**
     * Downloads the pre-synced Cloudflare CDN `catalog.json` (generated by GitHub Actions from
     * Hongniu + TMDB) in a single fast HTTP GET (<0.5s) and merges all movies, series, anime,
     * Short TV, and episodes directly into the live catalog.
     */
    suspend fun syncCdnCatalogSnapshot(
        context: Context,
        forceRefresh: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        val cdnUrl = resolveCdnCatalogUrl()
        if (cdnUrl.isBlank()) return@withContext Result.success(0)

        val now = System.currentTimeMillis()
        if (!forceRefresh && (now - lastCdnSyncAtMs) < 90_000L && _mediaCatalog.value.size >= 40) {
            return@withContext Result.success(_mediaCatalog.value.size)
        }

        try {
            val req = Request.Builder()
                .url(cdnUrl)
                .header("Accept", "application/json")
                .header("Cache-Control", if (forceRefresh) "no-cache" else "max-age=300")
                .get()
                .build()

            val cdnClient = highScaleHttpClient.newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
            val body = cdnClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                resp.body?.string().orEmpty()
            }
            if (body.isBlank() || !body.trimStart().startsWith("{")) {
                return@withContext Result.failure(IllegalStateException("Empty CDN catalog response"))
            }

            val (items, episodesMap) = parseCatalogSnapshotPayload(body)
            if (items.isEmpty()) {
                return@withContext Result.success(0)
            }

            mergeProviderRecordsSafely(items, episodesMap, includeAdult = true)
            NeliTmdbCatalogLinker.registerPlayableBatch(items)
            hasSyncedInitialCatalog = true
            lastCdnSyncAtMs = System.currentTimeMillis()
            saveDiskCatalogSnapshot(context, force = false)
            Result.success(items.size)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Loads local Swahili films & disk snapshot first, then prefers the instant pre-synced
     * Cloudflare CDN `catalog.json` (when configured) before falling back to direct Hongniu + TMDB.
     */
    suspend fun syncLocalJsonCatalogWithTmdb(
        context: Context,
        forceRefresh: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        catalogSyncMutex.withLock {
            // Always ensure instant local/disk catalog is hydrated first (0ms offline-ready)
            initializeAndPrewarmFromCache(context)
            val alreadyHasSafeContent = _mediaCatalog.value.any { it.published && !it.isAdult }
            com.example.ads.NeliAdManager.setCatalogLoadingOrErrorState(isLoading = !alreadyHasSafeContent, hasError = false)
            _catalogSyncStatus.value = _catalogSyncStatus.value.copy(
                isSyncing = forceRefresh || !alreadyHasSafeContent,
                totalItems = _mediaCatalog.value.size,
                midnightItemsCount = _mediaCatalog.value.count { it.isAdult && it.published },
                activeError = ""
            )
            // When offline, immediately keep the cached/pre-bundled catalog ready with zero error flicker
            if (!OfflineDownloadManager.isDeviceOnline(context) && alreadyHasSafeContent) {
                _hasSyncedRealFirebaseMovies.value = true
                _firebaseSyncStatus.value = "Offline Catalog Ready • ${_mediaCatalog.value.size} Titles"
                _catalogSyncStatus.value = _catalogSyncStatus.value.copy(isSyncing = false)
                return@withLock Result.success(_mediaCatalog.value.size)
            }
            try {
                // Step 1 (FASTEST PATH): Try single-request pre-synced Cloudflare CDN catalog
                var cdnLoadedCount = 0
                if (resolveCdnCatalogUrl().isNotBlank()) {
                    val cdnResult = kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                        syncCdnCatalogSnapshot(context = context, forceRefresh = forceRefresh)
                    }
                    cdnLoadedCount = cdnResult?.getOrDefault(0) ?: 0
                    if (cdnLoadedCount > 0) {
                        recordProviderSyncResult(
                            context = context,
                            providerKey = "cloudflare_cdn",
                            success = true,
                            cursorOrPage = 1,
                            syncedRecordsCount = cdnLoadedCount,
                            errorMessage = ""
                        )
                    }
                }

                // Step 2: Only hit direct Hongniu / custom backend if Cloudflare CDN isn't configured yet
                // or returned fewer than 15 items (keeps startup ultra-light and instant on real phones & TV!)
                if (cdnLoadedCount < 15) {
                    val webCatalogJob = if (HongniuApiService.neliplayBackendBaseUrl.isNotBlank()) {
                        async {
                            kotlinx.coroutines.withTimeoutOrNull(4_000L) {
                                val webRes = runCatching { NeliDeepLinkManager.syncWebAndroidCatalog(maxPages = 2, limit = 30) }
                                recordProviderSyncResult(
                                    context = context,
                                    providerKey = "neliplay_web",
                                    success = webRes.isSuccess,
                                    cursorOrPage = 2,
                                    syncedRecordsCount = webRes.getOrDefault(0),
                                    errorMessage = webRes.exceptionOrNull()?.message.orEmpty()
                                )
                                webRes
                            }
                        }
                    } else null

                    val tmdbTrendingJob = async {
                        if (TmdbRepository.isTmdbProxyConfigured()) {
                            kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                                runCatching { TmdbRepository.refreshTmdbTrendingAndLatest(force = forceRefresh) }
                            }
                        }
                    }

                    val hongniuJob = async {
                        if (forceRefresh || !hasSyncedInitialCatalog || _mediaCatalog.value.none { it.providerName == HongniuApiService.PROVIDER_NAME }) {
                            kotlinx.coroutines.withTimeoutOrNull(14_000L) {
                                val count = syncHongniuInitialCatalogLocked(forceRefresh = forceRefresh)
                                val hongniuOk = _mediaCatalog.value.any { it.providerName == HongniuApiService.PROVIDER_NAME }
                                hasSyncedInitialCatalog = hongniuOk
                                recordProviderSyncResult(
                                    context = context,
                                    providerKey = "hongniu",
                                    success = hongniuOk || count > 0,
                                    cursorOrPage = HongniuApiService.pipelineMetrics.value.lastPageFetched,
                                    syncedRecordsCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME },
                                    errorMessage = HongniuApiService.syncStatus.value.lastError
                                )
                            }
                        }
                    }

                    hongniuJob.await()
                    tmdbTrendingJob.await()
                    webCatalogJob?.await()
                }

                val totalReady = _mediaCatalog.value.size
                _hasSyncedRealFirebaseMovies.value = totalReady > 0
                _firebaseSyncStatus.value = if (cdnLoadedCount >= 15) {
                    "NeliPlay CDN Ready • $totalReady Titles"
                } else {
                    "Neliplay Catalog • $totalReady Titles Ready"
                }
                _catalogSyncStatus.value = CatalogSyncStatus(
                    isSyncing = false,
                    activeProvider = if (cdnLoadedCount >= 15) {
                        "Cloudflare CDN (Pre-Synced)"
                    } else {
                        HongniuApiService.syncStatus.value.activeEndpointLabel
                    },
                    totalItems = totalReady,
                    midnightItemsCount = _mediaCatalog.value.count { it.isAdult && it.published },
                    tmdbDiscoveryCount = _mediaCatalog.value.count { it.isTmdbDiscoveryOnly },
                    lastSyncedAtMs = System.currentTimeMillis(),
                    activeError = ""
                )
                com.example.ads.NeliAdManager.setCatalogLoadingOrErrorState(
                    isLoading = false,
                    hasError = totalReady == 0
                )
                saveDiskCatalogSnapshot(context, force = false)

                // Run heavier background enrichment gently AFTER first-install browsing settles
                // so CPU, disk I/O, and Compose stay 100% responsive while the user switches tabs!
                val appCtx = context.applicationContext ?: context
                val tmdbReadyCount = _mediaCatalog.value.count { it.tmdbId > 0L }
                val alreadyPreEnrichedByCdn = cdnLoadedCount >= 15 && tmdbReadyCount >= (cdnLoadedCount / 2).coerceAtLeast(10)
                if (!alreadyPreEnrichedByCdn) {
                    autoPullScope.launch {
                        kotlinx.coroutines.delay(6_500L)
                        runCatching { translateCatalogCjkTitlesToEnglish(context = appCtx) }
                        if (TmdbRepository.isTmdbProxyConfigured()) {
                            kotlinx.coroutines.delay(2_000L)
                            runCatching { enrichAllCatalogItemsWithTmdb(maxItems = 24, gentleBatchDelayMs = 900L, contextToPersist = appCtx) }
                            runCatching { launchProgressiveFullCatalogTmdbPosterSync(appCtx) }
                        }
                        runCatching { saveDiskCatalogSnapshot(appCtx, force = true) }
                        runCatching { prefetchTopCatalogPostersToDisk(appCtx, maxPosters = 16, force = forceRefresh) }
                    }
                }
                // Always ensure real Midnight (18+) titles from Hongniu category t=21 are populated quietly in background
                autoPullScope.launch {
                    kotlinx.coroutines.delay(8_000L)
                    val currentRealMidnight = _mediaCatalog.value.count {
                        isMidnightMedia(it) && !isSeededLocalMidnightId(it.id)
                    }
                    if (forceRefresh || currentRealMidnight < 20) {
                        kotlinx.coroutines.withTimeoutOrNull(9_000L) {
                            runCatching { syncMoreMidnightPages(context = appCtx, pagesToFetch = 3, forceRefresh = forceRefresh) }
                        }
                    }
                }
                startContinuousAutoPull(appCtx)
                Result.success(totalReady)
            } catch (e: Exception) {
                _catalogSyncStatus.value = _catalogSyncStatus.value.copy(
                    isSyncing = false,
                    activeError = if (_mediaCatalog.value.isNotEmpty()) "" else (e.localizedMessage ?: "Catalog sync failed")
                )
                com.example.ads.NeliAdManager.setCatalogLoadingOrErrorState(
                    isLoading = false,
                    hasError = _mediaCatalog.value.isEmpty()
                )
                if (_mediaCatalog.value.isNotEmpty()) {
                    Result.success(_mediaCatalog.value.size)
                } else {
                    Result.failure(e)
                }
            }
        }
    }

    private val autoPullStarted = java.util.concurrent.atomic.AtomicBoolean(false)
    private val autoPullScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    private const val SYNC_PREFS_NAME = "neli_provider_sync_state"
    private val _providerSyncStates = MutableStateFlow(defaultProviderSyncStates())
    val providerSyncStates: StateFlow<Map<String, com.example.model.ProviderSyncState>> =
        _providerSyncStates.asStateFlow()

    private fun defaultProviderSyncStates(): Map<String, com.example.model.ProviderSyncState> = linkedMapOf(
        "swahili_local" to com.example.model.ProviderSyncState(
            providerKey = "swahili_local",
            providerLabel = "Swahili Bunny Cinema",
            supportsWebhooks = false,
            syncMode = "local_asset_index",
            pollingIntervalMs = 0L
        ),
        "hongniu" to com.example.model.ProviderSyncState(
            providerKey = "hongniu",
            providerLabel = "Hongniu VOD API",
            supportsWebhooks = false,
            syncMode = "scheduled_polling",
            pollingIntervalMs = 90_000L
        ),
        "neliplay_web" to com.example.model.ProviderSyncState(
            providerKey = "neliplay_web",
            providerLabel = "NeliPlay Web Catalog API",
            supportsWebhooks = false,
            syncMode = "scheduled_polling",
            pollingIntervalMs = 180_000L
        ),
        "firebase_streamzone" to com.example.model.ProviderSyncState(
            providerKey = "firebase_streamzone",
            providerLabel = "StreamZone / Firebase",
            supportsWebhooks = false,
            syncMode = "scheduled_polling",
            pollingIntervalMs = 300_000L
        )
    )

    fun loadPersistedProviderSyncStates(context: Context) {
        try {
            val prefs = context.applicationContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
            val updated = _providerSyncStates.value.toMutableMap()
            updated.keys.forEach { key ->
                val existing = updated[key] ?: return@forEach
                updated[key] = existing.copy(
                    lastSyncAtMs = prefs.getLong("${key}_last_sync_ms", existing.lastSyncAtMs),
                    lastSuccessAtMs = prefs.getLong("${key}_last_ok_ms", existing.lastSuccessAtMs),
                    lastCursorOrPage = prefs.getInt("${key}_cursor", existing.lastCursorOrPage),
                    consecutiveFailures = prefs.getInt("${key}_failures", existing.consecutiveFailures),
                    lastError = prefs.getString("${key}_err", existing.lastError).orEmpty(),
                    isHealthy = prefs.getBoolean("${key}_healthy", existing.isHealthy),
                    totalSyncedRecords = prefs.getInt("${key}_count", existing.totalSyncedRecords)
                )
            }
            _providerSyncStates.value = updated
        } catch (_: Exception) {
        }
    }

    internal fun recordProviderSyncResult(
        context: Context?,
        providerKey: String,
        success: Boolean,
        cursorOrPage: Int = 0,
        syncedRecordsCount: Int = 0,
        errorMessage: String = ""
    ) {
        val nowMs = System.currentTimeMillis()
        val map = _providerSyncStates.value.toMutableMap()
        val prev = map[providerKey] ?: com.example.model.ProviderSyncState(
            providerKey = providerKey,
            providerLabel = providerKey
        )
        val next = if (success) {
            prev.copy(
                lastSyncAtMs = nowMs,
                lastSuccessAtMs = nowMs,
                lastCursorOrPage = if (cursorOrPage > 0) cursorOrPage else prev.lastCursorOrPage,
                consecutiveFailures = 0,
                lastError = "",
                isHealthy = true,
                totalSyncedRecords = syncedRecordsCount.coerceAtLeast(prev.totalSyncedRecords)
            )
        } else {
            prev.copy(
                lastSyncAtMs = nowMs,
                consecutiveFailures = prev.consecutiveFailures + 1,
                lastError = errorMessage.ifBlank { "Sync error" },
                isHealthy = false
            )
        }
        map[providerKey] = next
        _providerSyncStates.value = map

        if (context != null) {
            try {
                context.applicationContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong("${providerKey}_last_sync_ms", next.lastSyncAtMs)
                    .putLong("${providerKey}_last_ok_ms", next.lastSuccessAtMs)
                    .putInt("${providerKey}_cursor", next.lastCursorOrPage)
                    .putInt("${providerKey}_failures", next.consecutiveFailures)
                    .putString("${providerKey}_err", next.lastError)
                    .putBoolean("${providerKey}_healthy", next.isHealthy)
                    .putInt("${providerKey}_count", next.totalSyncedRecords)
                    .apply()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Runs automatic multi-provider synchronization using scheduled incremental polling across all
     * configured movie sources. Transient failures are retried once; persistent source failures are
     * logged on that provider's state without stopping healthy providers.
     */
    suspend fun syncAllConfiguredProviders(
        context: Context,
        forceRefresh: Boolean = false
    ): Map<String, com.example.model.ProviderSyncState> = withContext(Dispatchers.IO) {
        loadPersistedProviderSyncStates(context)

        // 1. Local Swahili Bunny Catalog
        runCatching {
            val count = loadSwahiliMoviesFromAssetIfNeeded(context)
            recordProviderSyncResult(context, "swahili_local", success = true, syncedRecordsCount = count)
        }.onFailure { err ->
            recordProviderSyncResult(context, "swahili_local", success = false, errorMessage = err.message.orEmpty())
        }

        // 2. Hongniu API (scheduled polling + retry once on transient failure, isolated from NeliPlay Web)
        if (forceRefresh || hasSyncedInitialCatalog) {
            var hongniuErr = ""
            var hongniuOk = false
            var hongniuCount = 0
            for (attempt in 1..2) {
                val res = syncHongniuRecentUpdates(hours = 24)
                if (res.isSuccess) {
                    hongniuOk = true
                    hongniuCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME }
                    break
                } else {
                    hongniuErr = res.exceptionOrNull()?.message ?: HongniuApiService.syncStatus.value.lastError
                    if (attempt < 2) kotlinx.coroutines.delay(900L)
                }
            }
            recordProviderSyncResult(
                context = context,
                providerKey = "hongniu",
                success = hongniuOk,
                cursorOrPage = HongniuApiService.pipelineMetrics.value.lastPageFetched,
                syncedRecordsCount = hongniuCount,
                errorMessage = hongniuErr
            )
        }

        // 3. NeliPlay Web Catalog API (/api/v1/android/catalog, isolated error handling)
        var webOk = false
        var webErr = ""
        var webCount = 0
        for (attempt in 1..2) {
            val webRes = runCatching { NeliDeepLinkManager.syncWebAndroidCatalog(maxPages = 3, limit = 40) }
            if (webRes.isSuccess) {
                webOk = true
                webCount = webRes.getOrDefault(0)
                break
            } else {
                webErr = webRes.exceptionOrNull()?.message ?: "Web catalog error"
                if (attempt < 2) kotlinx.coroutines.delay(900L)
            }
        }
        recordProviderSyncResult(
            context = context,
            providerKey = "neliplay_web",
            success = webOk,
            cursorOrPage = 3,
            syncedRecordsCount = webCount,
            errorMessage = webErr
        )

        _providerSyncStates.value
    }

    /**
     * Continuously polls upstream provider APIs via scheduled polling (never pretending real-time)
     * in the background so newly added movies, series, and playback versions appear automatically
     * without manual admin import.
     */
    fun startContinuousAutoPull(context: Context? = null) {
        if (!autoPullStarted.compareAndSet(false, true)) return
        val appCtx = context?.applicationContext
        if (appCtx != null) loadPersistedProviderSyncStates(appCtx)
        autoPullScope.launch {
            while (true) {
                // Poll gently every 10 minutes so background sync never drains CPU/battery or causes UI jank
                kotlinx.coroutines.delay(10 * 60 * 1_000L)
                try {
                    val res = syncHongniuRecentUpdates(hours = 2)
                    recordProviderSyncResult(
                        context = appCtx,
                        providerKey = "hongniu",
                        success = res.isSuccess,
                        cursorOrPage = HongniuApiService.pipelineMetrics.value.lastPageFetched,
                        syncedRecordsCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME },
                        errorMessage = res.exceptionOrNull()?.message.orEmpty()
                    )
                    if (res.isSuccess && (res.getOrNull() ?: 0) > 0) {
                        translateCatalogCjkTitlesToEnglish(context = appCtx)
                    }
                    if (appCtx != null) {
                        val webRes = runCatching { NeliDeepLinkManager.syncWebAndroidCatalog(maxPages = 2, limit = 40) }
                        recordProviderSyncResult(
                            context = appCtx,
                            providerKey = "neliplay_web",
                            success = webRes.isSuccess,
                            syncedRecordsCount = webRes.getOrDefault(0),
                            errorMessage = webRes.exceptionOrNull()?.message.orEmpty()
                        )
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Synchronizes fresh multi-page batches from the live Hongniu API (`ac=videolist&pagesize=100`).
     * Preserves existing Swahili Bunny films and never deletes stored records on partial/failed syncs.
     */
    suspend fun syncHongniuProviderNow(forceRefresh: Boolean = true): Result<Int> = withContext(Dispatchers.IO) {
        catalogSyncMutex.withLock {
            try {
                val count = syncHongniuInitialCatalogLocked(forceRefresh = forceRefresh)
                runCatching {
                    val midnightPage = HongniuApiService.fetchAllMatureMidnightPages(maxPagesSafetyCap = 30, forceRefresh = forceRefresh)
                    if (midnightPage.items.isNotEmpty()) {
                        mergeProviderRecordsSafely(midnightPage.items, midnightPage.episodesBySeriesId, includeAdult = true)
                    }
                }
                runCatching {
                    NeliDeepLinkManager.syncWebAndroidCatalog(maxPages = 10, limit = 50)
                }
                hasSyncedInitialCatalog = _mediaCatalog.value.any { it.providerName == HongniuApiService.PROVIDER_NAME }
                translateCatalogCjkTitlesToEnglish()
                if (TmdbRepository.isTmdbProxyConfigured()) {
                    runCatching { TmdbRepository.refreshTmdbTrendingAndLatest(force = forceRefresh) }
                    enrichAllCatalogItemsWithTmdb(maxItems = 80)
                    launchProgressiveFullCatalogTmdbPosterSync(null)
                }
                ensureMidnightCatalogSeeded()
                Result.success(count)
            } catch (e: Exception) {
                ensureMidnightCatalogSeeded()
                HongniuApiService.updateSyncProgress(isSyncing = false, error = e.localizedMessage ?: "Sync error")
                Result.failure(e)
            }
        }
    }

    /**
     * Admin Sync: progressively crawls the next [pagesToFetch] full `ac=videolist` pages (`pagesize=100`)
     * starting from `lastPageFetched + 1`, protected by `catalogSyncMutex` to prevent concurrent jobs.
     */
    suspend fun syncMoreHongniuPages(pagesToFetch: Int = 3, pageSize: Int = 100): Result<Int> = withContext(Dispatchers.IO) {
        catalogSyncMutex.withLock {
            HongniuApiService.updateSyncProgress(isSyncing = true)
            var imported = 0
            try {
                val metrics = HongniuApiService.pipelineMetrics.value
                val startPage = (metrics.lastPageFetched + 1).coerceAtLeast(1)
                val maxKnownPages = metrics.apiPageCount.takeIf { it > 0 } ?: 1199
                for (offset in 0 until pagesToFetch.coerceIn(1, 20)) {
                    val targetPage = startPage + offset
                    if (targetPage > maxKnownPages) break
                    val pageRes = HongniuApiService.fetchCatalogPage(
                        typeId = null,
                        page = targetPage,
                        pageSize = pageSize,
                        forceRefresh = true
                    )
                    if (pageRes.errorMessage.isNotBlank()) {
                        recordPageMetricsLocked(pageRes, MergeCounts(), syncMode = "all", failedPage = targetPage)
                        continue
                    }
                    val counts = mergeProviderRecordsSafely(pageRes.items, pageRes.episodesBySeriesId)
                    recordPageMetricsLocked(pageRes, counts, syncMode = "all")
                    imported += counts.savedNew + counts.updated
                    if (pageRes.items.isEmpty() && pageRes.rawReceivedCount == 0) break
                }
                translateCatalogCjkTitlesToEnglish()
                HongniuApiService.updateSyncProgress(
                    isSyncing = false,
                    importedCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME },
                    error = ""
                )
                Result.success(imported)
            } catch (e: Exception) {
                HongniuApiService.updateSyncProgress(isSyncing = false, error = e.localizedMessage ?: "Sync error")
                Result.failure(e)
            }
        }
    }

    private val midnightSyncMutex = Mutex()

    @Volatile
    private var lastMidnightPageFetched: Int = 0

    @Volatile
    private var maxKnownMidnightPages: Int = 200

    /**
     * Progressively fetches dedicated Midnight (18+ / t=21) pages from Hongniu,
     * merges them with `includeAdult = true`, translates CJK titles, and caches to disk.
     */
    suspend fun syncMoreMidnightPages(
        context: Context? = null,
        pagesToFetch: Int = 2,
        forceRefresh: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        midnightSyncMutex.withLock {
            try {
                var imported = 0
                val startPage = if (forceRefresh && lastMidnightPageFetched == 0) {
                    1
                } else {
                    (lastMidnightPageFetched + 1).coerceAtLeast(1)
                }
                if (startPage > maxKnownMidnightPages) {
                    return@withLock Result.success(0)
                }
                for (offset in 0 until pagesToFetch.coerceIn(1, 5)) {
                    val targetPage = startPage + offset
                    if (targetPage > maxKnownMidnightPages) break
                    val pageRes = HongniuApiService.fetchCatalogPage(
                        typeId = 21,
                        page = targetPage,
                        pageSize = 60,
                        forceRefresh = forceRefresh || targetPage > 1
                    )
                    if (pageRes.errorMessage.isNotBlank()) break
                    if (pageRes.pageCount > 0) {
                        maxKnownMidnightPages = pageRes.pageCount
                    }
                    lastMidnightPageFetched = targetPage
                    if (pageRes.items.isNotEmpty()) {
                        val counts = mergeProviderRecordsSafely(
                            pageRes.items,
                            pageRes.episodesBySeriesId,
                            includeAdult = true
                        )
                        imported += counts.savedNew + counts.updated
                    } else {
                        break
                    }
                }
                if (imported > 0) {
                    runCatching { translateCatalogCjkTitlesToEnglish(context = context) }
                    _catalogSyncStatus.value = _catalogSyncStatus.value.copy(
                        totalItems = _mediaCatalog.value.size,
                        midnightItemsCount = _mediaCatalog.value.count { isMidnightMedia(it) && it.published }
                    )
                    if (context != null) {
                        runCatching { saveDiskCatalogSnapshot(context.applicationContext ?: context, force = false) }
                    }
                }
                Result.success(imported)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private val shortDramaSyncMutex = Mutex()
    @Volatile
    private var lastShortDramaPageFetched: Int = 0
    @Volatile
    private var maxKnownShortDramaPages: Int = 100

    /**
     * Progressively fetches dedicated Short Drama (短剧 / t=30, fallback t=43/51) pages from Hongniu,
     * merges them into the live catalog, translates CJK titles, and caches to disk.
     */
    suspend fun syncMoreShortDramaPages(
        context: Context? = null,
        pagesToFetch: Int = 2,
        forceRefresh: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        shortDramaSyncMutex.withLock {
            try {
                var imported = 0
                val startPage = if (forceRefresh && lastShortDramaPageFetched == 0) {
                    1
                } else {
                    (lastShortDramaPageFetched + 1).coerceAtLeast(1)
                }
                if (startPage > maxKnownShortDramaPages) {
                    return@withLock Result.success(0)
                }
                val shortTypeIds = listOf(30, 43, 44, 45, 51)
                for (offset in 0 until pagesToFetch.coerceIn(1, 4)) {
                    val targetPage = startPage + offset
                    if (targetPage > maxKnownShortDramaPages) break
                    var pageRes = HongniuApiService.fetchCatalogPage(
                        typeId = shortTypeIds.first(),
                        page = targetPage,
                        pageSize = 60,
                        forceRefresh = forceRefresh || targetPage > 1
                    )
                    if (pageRes.items.isEmpty() && targetPage == 1) {
                        for (fallbackTid in shortTypeIds.drop(1)) {
                            val alt = HongniuApiService.fetchCatalogPage(
                                typeId = fallbackTid,
                                page = 1,
                                pageSize = 60,
                                forceRefresh = forceRefresh
                            )
                            if (alt.items.isNotEmpty()) {
                                pageRes = alt
                                break
                            }
                        }
                    }
                    if (pageRes.errorMessage.isNotBlank()) break
                    if (pageRes.pageCount > 0) {
                        maxKnownShortDramaPages = pageRes.pageCount
                    }
                    lastShortDramaPageFetched = targetPage
                    if (pageRes.items.isNotEmpty()) {
                        val taggedItems = pageRes.items.map { item ->
                            if (item.isShortDrama || item.isVerticalShortDrama) {
                                item
                            } else {
                                item.copy(
                                    type = "short_drama",
                                    categoryId = "short_drama"
                                )
                            }
                        }
                        val counts = mergeProviderRecordsSafely(
                            taggedItems,
                            pageRes.episodesBySeriesId,
                            includeAdult = false
                        )
                        imported += counts.savedNew + counts.updated
                    } else {
                        break
                    }
                }
                if (imported > 0) {
                    runCatching { translateCatalogCjkTitlesToEnglish(context = context) }
                    _catalogSyncStatus.value = _catalogSyncStatus.value.copy(
                        totalItems = _mediaCatalog.value.size
                    )
                    if (context != null) {
                        runCatching { saveDiskCatalogSnapshot(context.applicationContext ?: context, force = false) }
                    }
                }
                Result.success(imported)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    fun isSeededLocalMidnightId(id: String): Boolean {
        val clean = id.trim()
        return clean in FALLBACK_PLACEHOLDER_DISCOVERY_IDS ||
            (clean.startsWith("adult_") && !clean.startsWith("adult_hn_"))
    }

    /**
     * Admin Sync: syncs recent updates (`h = hours`, default 24h) via `ac=videolist`.
     */
    suspend fun syncHongniuRecentUpdates(hours: Int = 24): Result<Int> = withContext(Dispatchers.IO) {
        catalogSyncMutex.withLock {
            HongniuApiService.updateSyncProgress(isSyncing = true)
            try {
                val pageRes = HongniuApiService.fetchCatalogPage(
                    typeId = null,
                    page = 1,
                    pageSize = 100,
                    hoursRecent = hours,
                    forceRefresh = true
                )
                val counts = if (pageRes.errorMessage.isBlank()) {
                    mergeProviderRecordsSafely(pageRes.items, pageRes.episodesBySeriesId)
                } else MergeCounts()
                translateCatalogCjkTitlesToEnglish(targetIds = pageRes.items.map { it.id }.toSet())
                recordPageMetricsLocked(pageRes, counts, syncMode = "recent", failedPage = if (pageRes.errorMessage.isNotBlank()) 1 else null)
                HongniuApiService.updateSyncProgress(
                    isSyncing = false,
                    importedCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME },
                    error = pageRes.errorMessage
                )
                Result.success(counts.savedNew + counts.updated)
            } catch (e: Exception) {
                HongniuApiService.updateSyncProgress(isSyncing = false, error = e.localizedMessage ?: "Recent sync error")
                Result.failure(e)
            }
        }
    }

    /**
     * Admin Sync: retries any pages that previously failed during multi-page import.
     */
    suspend fun retryFailedHongniuPages(): Result<Int> = withContext(Dispatchers.IO) {
        catalogSyncMutex.withLock {
            val failed = HongniuApiService.pipelineMetrics.value.failedPages.toList()
            if (failed.isEmpty()) return@withContext Result.success(0)
            HongniuApiService.updateSyncProgress(isSyncing = true)
            var recovered = 0
            try {
                for (pg in failed) {
                    val pageRes = HongniuApiService.fetchCatalogPage(
                        typeId = null,
                        page = pg,
                        pageSize = 100,
                        forceRefresh = true
                    )
                    if (pageRes.errorMessage.isBlank()) {
                        val counts = mergeProviderRecordsSafely(pageRes.items, pageRes.episodesBySeriesId)
                        recordPageMetricsLocked(pageRes, counts, syncMode = "retry_failed")
                        recovered += counts.savedNew + counts.updated
                    }
                }
                HongniuApiService.updateSyncProgress(
                    isSyncing = false,
                    importedCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME },
                    error = ""
                )
                Result.success(recovered)
            } catch (e: Exception) {
                HongniuApiService.updateSyncProgress(isSyncing = false, error = e.localizedMessage ?: "Retry failed")
                Result.failure(e)
            }
        }
    }

    /**
     * Production Daily Auto-Pull:
     * Automatically pulls the last 24h of newly uploaded Hongniu movies/series + 3 fresh catalog pages
     * once every 24 hours so NeliPlay continuously grows its catalog every day without manual action.
     */
    suspend fun syncDailyFreshCatalog(context: Context, force: Boolean = false): Int = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences("neli_daily_catalog_prefs", Context.MODE_PRIVATE)
        val lastSyncMs = prefs.getLong("last_daily_sync_epoch_ms", 0L)
        val nowMs = System.currentTimeMillis()
        val oneDayMs = 24L * 60L * 60L * 1000L
        if (!force && lastSyncMs > 0L && (nowMs - lastSyncMs) < oneDayMs) {
            return@withContext 0
        }

        var totalAdded = 0
        runCatching {
            totalAdded += syncHongniuRecentUpdates(hours = 24).getOrDefault(0)
        }
        runCatching {
            totalAdded += syncMoreHongniuPages(pagesToFetch = 3, pageSize = 100).getOrDefault(0)
        }
        if (totalAdded > 0 || _mediaCatalog.value.any { it.providerName == HongniuApiService.PROVIDER_NAME }) {
            prefs.edit().putLong("last_daily_sync_epoch_ms", nowMs).apply()
            runCatching {
                com.example.notifications.NeliNotificationScheduler.notifyNewCatalogReleases(
                    context = context.applicationContext,
                    freshItems = _mediaCatalog.value
                )
            }
        }
        totalAdded
    }

    private suspend fun syncHongniuInitialCatalogLocked(forceRefresh: Boolean): Int = coroutineScope {
        HongniuApiService.updateSyncProgress(isSyncing = true)
        var importedTotal = 0
        try {
            // Fetch top 3 Hongniu pages in parallel for fast cold-start without stalling first launch
            val pageJobs = (1..3).map { targetPage ->
                async(Dispatchers.IO) {
                    targetPage to HongniuApiService.fetchCatalogPage(
                        typeId = null,
                        page = targetPage,
                        pageSize = 60,
                        forceRefresh = forceRefresh
                    )
                }
            }
            val fetchedPages = pageJobs.map { it.await() }
            val combinedItems = ArrayList<MediaContent>(180)
            val combinedEpisodes = LinkedHashMap<String, MutableList<EpisodeItem>>()
            var lastGoodPage: com.example.model.HongniuCatalogPage? = null
            for ((targetPage, pageRes) in fetchedPages) {
                if (pageRes.errorMessage.isNotBlank()) {
                    recordPageMetricsLocked(pageRes, MergeCounts(), syncMode = "all", failedPage = targetPage)
                    continue
                }
                if (pageRes.items.isNotEmpty()) {
                    combinedItems.addAll(pageRes.items)
                    pageRes.episodesBySeriesId.forEach { (sid, eps) ->
                        combinedEpisodes.getOrPut(sid) { mutableListOf() }.addAll(eps)
                    }
                    lastGoodPage = pageRes
                }
            }
            // Perform ONE atomic merge so Compose only updates ONCE instead of 3 back-to-back storms!
            if (combinedItems.isNotEmpty()) {
                val counts = mergeProviderRecordsSafely(
                    combinedItems,
                    combinedEpisodes,
                    includeAdult = true
                )
                lastGoodPage?.let { recordPageMetricsLocked(it, counts, syncMode = "all") }
                importedTotal = counts.savedNew + counts.updated
                _hasSyncedRealFirebaseMovies.value = true
            }

            // Populate dynamic category list
            HongniuApiService.fetchCategories(forceRefresh = false)

            HongniuApiService.updateSyncProgress(
                isSyncing = false,
                importedCount = _mediaCatalog.value.count { it.providerName == HongniuApiService.PROVIDER_NAME },
                error = ""
            )
            importedTotal
        } catch (e: Exception) {
            HongniuApiService.updateSyncProgress(
                isSyncing = false,
                error = e.localizedMessage ?: "Provider sync interrupted"
            )
            importedTotal
        }
    }

    private fun recordPageMetricsLocked(
        page: com.example.model.HongniuCatalogPage,
        counts: MergeCounts,
        syncMode: String,
        failedPage: Int? = null
    ) {
        val allProvider = _mediaCatalog.value.filter { it.providerName == HongniuApiService.PROVIDER_NAME }
        val unmatched = allProvider.count { it.tmdbMatchStatus != com.example.model.TmdbMatchStatus.MATCHED }
        val withSrc = allProvider.count { it.playbackSources.isNotEmpty() || it.streamUrl.isNotBlank() }
        val withoutSrc = allProvider.size - withSrc
        HongniuApiService.recordPipelinePageOutcome(
            page = page,
            savedNew = counts.savedNew,
            updated = counts.updated,
            duplicates = counts.duplicates,
            catalogTotal = _mediaCatalog.value.size,
            unmatchedTmdb = unmatched,
            withSources = withSrc,
            withoutSources = withoutSrc,
            syncMode = syncMode,
            failedPageNumber = failedPage
        )
    }

    /**
     * Loads a specific page for a Hongniu category or full catalogue (`typeId == null`) using `ac=videolist`.
     */
    suspend fun loadHongniuCategoryPage(
        typeId: Int?,
        page: Int,
        pageSize: Int = 60
    ): com.example.model.HongniuCatalogPage = withContext(Dispatchers.IO) {
        val result = HongniuApiService.fetchCatalogPage(
            typeId = typeId,
            page = page,
            pageSize = pageSize
        )
        if (result.items.isNotEmpty()) {
            val translatedItems = translateItemListTitlesToEnglish(result.items)
            val counts = mergeProviderRecordsSafely(translatedItems, result.episodesBySeriesId)
            recordPageMetricsLocked(result, counts, syncMode = if (typeId != null) "category" else "all")
            return@withContext result.copy(items = translatedItems)
        }
        result
    }

    /**
     * Runs remote provider search (`wd=keyword`) and also translates English queries to Chinese
     * so Chinese-indexed Hongniu titles are found when searching in English.
     * Merges matching titles into the repository cache and returns the canonical merged items
     * so tapping ANY search result reliably opens full details & playback.
     */
    private val remoteSearchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, com.example.model.HongniuCatalogPage>>()

    suspend fun searchHongniuRemote(
        keyword: String,
        page: Int = 1,
        prefetchedTmdbBridge: TmdbSearchBridgeResult? = null,
        fastMode: Boolean = false
    ): com.example.model.HongniuCatalogPage = withContext(Dispatchers.IO) {
        val cleanKeyword = keyword.trim()
        val cacheKey = "${NeliFuzzySearchMatcher.normalize(cleanKeyword)}_${page}_${if (fastMode) "f" else "s"}"
        val cached = remoteSearchCache[cacheKey]
            ?: remoteSearchCache["${NeliFuzzySearchMatcher.normalize(cleanKeyword)}_${page}_s"]
        if (cached != null && cached.second.items.isNotEmpty() && (System.currentTimeMillis() - cached.first) < 180_000L) {
            return@withContext cached.second
        }

        // 1. Reuse already-fetched TMDB bridge when supplied by the UI to avoid duplicate TMDB network calls.
        val tmdbBridge = prefetchedTmdbBridge ?: if (fastMode) {
            TmdbSearchBridgeResult()
        } else {
            kotlinx.coroutines.withTimeoutOrNull(2_400L) {
                runCatching { TmdbRepository.searchTmdbAliasesAndIds(cleanKeyword) }.getOrNull()
            } ?: TmdbSearchBridgeResult()
        }

        // Only query the optional custom web catalog API when NELIPLAY_CATALOG_API_BASE is explicitly configured
        val configuredWebBase = HongniuApiService.neliplayBackendBaseUrl.trim()
        val webCatalogDeferred = if (!fastMode && (configuredWebBase.startsWith("http://", true) || configuredWebBase.startsWith("https://", true))) {
            async {
                kotlinx.coroutines.withTimeoutOrNull(1_600L) {
                    runCatching {
                        NeliDeepLinkManager.searchWebCatalog(cleanKeyword, webBaseUrl = configuredWebBase)
                    }.getOrNull()
                }.orEmpty()
            }
        } else {
            null
        }

        // 2. Build up to 2 high-precision Hongniu queries with ZERO sequential blocking in fastMode!
        val instantZhAlias = lookupQuickZhAlias(cleanKeyword)
        val hongniuQueries = buildList {
            if (TitleTranslationService.containsCjk(cleanKeyword)) {
                add(cleanKeyword)
            }
            tmdbBridge.chineseTitles.forEach { zh ->
                val trimmed = zh.trim()
                if (trimmed.length >= 2 && none { it.equals(trimmed, ignoreCase = true) }) {
                    add(trimmed)
                }
            }
            if (instantZhAlias != null && none { it.equals(instantZhAlias, ignoreCase = true) }) {
                add(instantZhAlias)
            }
            if (!fastMode && isEmpty() && !TitleTranslationService.containsCjk(cleanKeyword) && cleanKeyword.length >= 2) {
                val zhQuery = kotlinx.coroutines.withTimeoutOrNull(850L) {
                    runCatching { TitleTranslationService.translateEnglishQueryToChinese(cleanKeyword) }.getOrNull()
                }
                if (!zhQuery.isNullOrBlank() && zhQuery != cleanKeyword) {
                    add(zhQuery.trim())
                }
            }
            if (cleanKeyword.length >= 2 && none { it.equals(cleanKeyword, ignoreCase = true) }) {
                add(cleanKeyword)
            }
        }.take(2)

        val edgeZhHints = buildList {
            addAll(tmdbBridge.chineseTitles)
            if (instantZhAlias != null) add(instantZhAlias)
        }.distinct().take(3)

        val collectedItems = mutableListOf<MediaContent>()
        val combinedEpisodes = linkedMapOf<String, List<EpisodeItem>>()
        var directRes = com.example.model.HongniuCatalogPage(items = emptyList())

        if (fastMode) {
            // FAST RACE: Fire Cloudflare Edge + Hongniu in parallel and return IMMEDIATELY as soon as the
            // FIRST source delivers hits (cancelling any slow hanging sibling instead of waiting 3-5s!).
            val winnerChannel = kotlinx.coroutines.channels.Channel<Pair<List<MediaContent>, Map<String, List<EpisodeItem>>>>(
                capacity = kotlinx.coroutines.channels.Channel.UNLIMITED
            )
            val totalProbes = 1 + hongniuQueries.size
            coroutineScope {
                val edgeJob = launch {
                    val res = kotlinx.coroutines.withTimeoutOrNull(1_250L) {
                        runCatching {
                            searchCloudflareEdgeCatalog(
                                keyword = cleanKeyword,
                                chineseTitles = edgeZhHints,
                                tmdbId = tmdbBridge.tmdbIds.firstOrNull() ?: 0L,
                                page = page
                            )
                        }.getOrNull()
                    } ?: (emptyList<MediaContent>() to emptyMap())
                    winnerChannel.trySend(res)
                }
                val hnJobs = hongniuQueries.map { qTerm ->
                    launch {
                        val res = kotlinx.coroutines.withTimeoutOrNull(1_350L) {
                            runCatching {
                                HongniuApiService.searchProvider(keyword = qTerm, page = page, pageSize = 24)
                            }.getOrNull()
                        }
                        winnerChannel.trySend(
                            (res?.items.orEmpty()) to (res?.episodesBySeriesId.orEmpty())
                        )
                    }
                }

                var receivedCount = 0
                while (receivedCount < totalProbes) {
                    val timeoutForNext = if (collectedItems.isNotEmpty()) 100L else 1_400L
                    val next = kotlinx.coroutines.withTimeoutOrNull(timeoutForNext) {
                        winnerChannel.receive()
                    } ?: break
                    receivedCount++
                    if (next.first.isNotEmpty()) {
                        collectedItems.addAll(next.first)
                        combinedEpisodes.putAll(next.second)
                    }
                }
                edgeJob.cancel()
                hnJobs.forEach { it.cancel() }
            }
            winnerChannel.close()
        } else {
            val edgeSearchDeferred = async {
                kotlinx.coroutines.withTimeoutOrNull(2_000L) {
                    runCatching {
                        searchCloudflareEdgeCatalog(
                            keyword = cleanKeyword,
                            chineseTitles = edgeZhHints,
                            tmdbId = tmdbBridge.tmdbIds.firstOrNull() ?: 0L,
                            page = page
                        )
                    }.getOrNull()
                } ?: (emptyList<MediaContent>() to emptyMap())
            }

            val hongniuJobs = hongniuQueries.map { qTerm ->
                async {
                    kotlinx.coroutines.withTimeoutOrNull(2_000L) {
                        runCatching {
                            HongniuApiService.searchProvider(keyword = qTerm, page = page, pageSize = 30)
                        }.getOrNull()
                    }
                }
            }

            val webCatalogHits = webCatalogDeferred?.await().orEmpty()
            val (edgeItems, edgeEpisodes) = edgeSearchDeferred.await()
            val hongniuResults = hongniuJobs.mapNotNull { it.await() }

            webCatalogHits.forEach { resolved ->
                collectedItems.add(resolved.media)
                if (resolved.episodes.isNotEmpty()) {
                    combinedEpisodes[resolved.media.id] = resolved.episodes
                }
            }
            collectedItems.addAll(edgeItems)
            combinedEpisodes.putAll(edgeEpisodes)
            hongniuResults.forEach { res ->
                collectedItems.addAll(res.items)
                combinedEpisodes.putAll(res.episodesBySeriesId)
            }
            directRes = hongniuResults.firstOrNull() ?: directRes
        }

        val combinedRaw = collectedItems.distinctBy { it.providerId.ifBlank { it.id } }

        // 3. Apply TMDB bridge metadata + cached English titles in 0ms; cap quick CJK title translation strictly
        val initialResolvedPlayable = combinedRaw.map { item ->
            applyCachedEnglishFields(TmdbRepository.applyTmdbBridgeMetadataToItem(item, tmdbBridge))
        }
        val cjkSubset = initialResolvedPlayable.filter { TitleTranslationService.containsCjk(it.title) }.take(if (fastMode) 6 else 8)
        val resolvedPlayable = if (cjkSubset.isNotEmpty() && !fastMode) {
            val translatedNow = kotlinx.coroutines.withTimeoutOrNull(850L) {
                runCatching { translateItemListTitlesToEnglish(cjkSubset) }.getOrNull()
            }.orEmpty()
            if (translatedNow.isNotEmpty()) {
                val byId = translatedNow.associateBy { it.id }
                initialResolvedPlayable.map { byId[it.id] ?: it }
            } else {
                initialResolvedPlayable
            }
        } else {
            if (cjkSubset.isNotEmpty() && fastMode) {
                // Warm English titles asynchronously without delaying search results!
                backgroundMergeScope.launch {
                    runCatching { translateItemListTitlesToEnglish(cjkSubset) }
                }
            }
            initialResolvedPlayable
        }

        // 4. Commit to the central catalog ASYNCHRONOUSLY so Search UI receives posters immediately without
        //    blocking on 3,500-item Regex re-indexing or triggering mid-search full-app recompositions!
        val canonicalPlayable = if (resolvedPlayable.isNotEmpty()) {
            val episodesSnapshot = combinedEpisodes.toMap()
            backgroundMergeScope.launch {
                runCatching {
                    val counts = mergeProviderRecordsSafely(resolvedPlayable, episodesSnapshot)
                    val mergedResult = directRes.copy(
                        items = resolvedPlayable,
                        episodesBySeriesId = episodesSnapshot
                    )
                    recordPageMetricsLocked(mergedResult, counts, syncMode = "search")
                }
            }

            // O(1) lightweight canonical merge against current snapshot if an item already exists in catalog
            val currentCatalog = _mediaCatalog.value
            val byId = HashMap<String, MediaContent>(currentCatalog.size)
            val byProv = HashMap<String, MediaContent>(currentCatalog.size)
            currentCatalog.forEach { existing ->
                byId[existing.id] = existing
                if (existing.providerId.isNotBlank()) {
                    byProv["${existing.providerName}:${existing.providerId}"] = existing
                }
            }
            resolvedPlayable.map { item ->
                val provKey = if (item.providerId.isNotBlank()) "${item.providerName}:${item.providerId}" else ""
                val existing = byProv[provKey] ?: byId[item.id]
                when {
                    existing == null -> item
                    item.tmdbId > 0L && (existing.tmdbId <= 0L || !existing.posterUrl.contains("image.tmdb.org", ignoreCase = true)) ->
                        TmdbRepository.applyTmdbBridgeMetadataToItem(existing, tmdbBridge)
                    else -> existing
                }
            }.distinctBy { it.id }
        } else {
            emptyList()
        }

        // 5. Append deduplicated TMDB discovery items WITHOUT looping ensureMediaInCatalog 8x
        val existingTmdbIds = canonicalPlayable.mapNotNull { it.tmdbId.takeIf { id -> id > 0L } }.toSet()
        val existingNormTitles = canonicalPlayable.map { normalizeDedupTitleKey(it.title) }.toSet()
        val tmdbExtras = tmdbBridge.discoveryItems
            .filter { disc ->
                disc.tmdbId !in existingTmdbIds &&
                    normalizeDedupTitleKey(disc.title) !in existingNormTitles
            }
            .take(6)

        val finalItems = (canonicalPlayable + tmdbExtras).distinctBy { it.id }
        val finalPage = directRes.copy(
            items = finalItems,
            episodesBySeriesId = combinedEpisodes
        )
        if (finalItems.isNotEmpty()) {
            if (remoteSearchCache.size > 40) remoteSearchCache.clear()
            remoteSearchCache[cacheKey] = System.currentTimeMillis() to finalPage
        }
        finalPage
    }

    /**
     * Ensures a media item (e.g., from remote search or recommendation) exists inside `_mediaCatalog`
     * or merges its playback versions into the existing canonical catalog entry if one already exists.
     */
    fun ensureMediaInCatalog(media: MediaContent): MediaContent {
        val current = _mediaCatalog.value
        val normOrig = normalizeDedupTitleKey(media.originalTitle.ifBlank { media.title })
        val normDisp = normalizeDedupTitleKey(media.title)
        val existingIdx = current.indexOfFirst { it.id == media.id }.takeIf { it >= 0 }
            ?: if (media.providerId.isNotBlank()) {
                current.indexOfFirst {
                    it.providerName == media.providerName && it.providerId == media.providerId
                }.takeIf { it >= 0 }
            } else {
                null
            }
            ?: if (media.tmdbId > 0L) {
                current.indexOfFirst {
                    it.tmdbId == media.tmdbId && it.isSeries == media.isSeries && it.isAdult == media.isAdult
                }.takeIf { it >= 0 }
            } else {
                null
            }
            ?: if (media.watchId.isNotBlank()) {
                current.indexOfFirst {
                    it.watchId.isNotBlank() && it.watchId.equals(media.watchId, ignoreCase = true)
                }.takeIf { it >= 0 }
            } else {
                null
            }
            ?: if (normOrig.length >= 4 || normDisp.length >= 4) {
                current.indexOfFirst { existing ->
                    if (existing.isSeries != media.isSeries || existing.isAdult != media.isAdult) return@indexOfFirst false
                    if (!areReleaseYearsCompatible(existing.releaseYear, media.releaseYear)) return@indexOfFirst false
                    val eOrig = normalizeDedupTitleKey(existing.originalTitle.ifBlank { existing.title })
                    val eDisp = normalizeDedupTitleKey(existing.title)
                    (normOrig.length >= 4 && (eOrig == normOrig || eDisp == normOrig)) ||
                        (normDisp.length >= 4 && (eOrig == normDisp || eDisp == normDisp)) ||
                        areTitlesEquivalentAlias(existing.title, media.title)
                }.takeIf { it >= 0 }
            } else {
                null
            }

        if (existingIdx != null && existingIdx in current.indices) {
            val old = current[existingIdx]
            val incomingSources = if (media.playbackSources.isEmpty() && media.streamUrl.isNotBlank()) {
                listOf(
                    com.example.model.PlaybackSourceOption(
                        sourceName = media.providerName.ifBlank { "incoming" },
                        label = if (media.isSwahiliNarratedMovie) "Swahili Narrated" else "Provider Stream",
                        streamUrl = media.streamUrl,
                        format = media.streamFormat,
                        isDirectPlayable = true,
                        isAuthorized = true,
                        providerName = media.providerName,
                        providerRecordId = media.providerId,
                        audioLanguage = com.example.model.inferVerifiedAudioLanguage(
                            media.originalLanguage,
                            media.narrated,
                            media.narrationLanguage
                        )
                    )
                )
            } else media.playbackSources
            val (mergedSources, _) = mergePlaybackSourcesSafely(old.playbackSources, incomingSources)
            val resolvedStreamUrl = old.streamUrl.ifBlank { media.streamUrl }
            val resolvedPlaybackUrl = old.playbackUrl.ifBlank { media.playbackUrl }.ifBlank { resolvedStreamUrl }
            val resolvedDownloadUrl = old.downloadUrl.ifBlank { media.downloadUrl }.ifBlank { resolvedStreamUrl }
            val hasAnyPlayable = resolvedStreamUrl.isNotBlank() ||
                resolvedPlaybackUrl.isNotBlank() ||
                mergedSources.any { it.streamUrl.isNotBlank() }
            val incomingHasBetterTmdbMeta = media.tmdbId > 0L && old.tmdbId <= 0L
            val enriched = old.copy(
                title = if (incomingHasBetterTmdbMeta && media.title.isNotBlank() && !TitleTranslationService.containsCjk(media.title)) {
                    media.title
                } else {
                    choosePreferredUnifiedTitle(old.title, media.title, old.tmdbMatchStatus, mergedSources)
                },
                posterUrl = if (media.posterUrl.contains("image.tmdb.org", ignoreCase = true) && !old.posterUrl.contains("image.tmdb.org", ignoreCase = true)) {
                    media.posterUrl
                } else {
                    old.posterUrl.ifBlank { media.posterUrl }
                },
                backdropUrl = if (media.backdropUrl.contains("image.tmdb.org", ignoreCase = true) && !old.backdropUrl.contains("image.tmdb.org", ignoreCase = true)) {
                    media.backdropUrl
                } else {
                    old.backdropUrl.ifBlank { media.backdropUrl }
                },
                synopsis = if (old.synopsis.length < 30 && media.synopsis.length >= 30 && !TitleTranslationService.containsCjk(media.synopsis)) {
                    media.synopsis
                } else {
                    old.synopsis.ifBlank { media.synopsis }
                },
                watchId = old.watchId.ifBlank { media.watchId },
                shareId = old.shareId.ifBlank { media.shareId },
                contentId = old.contentId.ifBlank { media.contentId },
                sourceId = old.sourceId.ifBlank { media.sourceId },
                watchUrl = old.watchUrl.ifBlank { media.watchUrl },
                shareUrl = old.shareUrl.ifBlank { media.shareUrl },
                streamUrl = resolvedStreamUrl,
                playbackUrl = resolvedPlaybackUrl,
                downloadUrl = resolvedDownloadUrl,
                downloadEnabled = old.downloadEnabled || hasAnyPlayable,
                allowDownload = old.allowDownload || hasAnyPlayable,
                providerName = if (old.providerName == "tmdb_discovery" && media.providerName.isNotBlank() && media.providerName != "tmdb_discovery") {
                    media.providerName
                } else {
                    old.providerName.ifBlank { media.providerName }
                },
                providerId = old.providerId.ifBlank { media.providerId },
                isTmdbDiscoveryOnly = if (hasAnyPlayable) false else old.isTmdbDiscoveryOnly && media.isTmdbDiscoveryOnly,
                playbackSources = mergedSources,
                audioTracks = (old.audioTracks + media.audioTracks).distinctBy { it.streamUrl },
                narrated = old.narrated || media.narrated,
                narrationLanguage = old.narrationLanguage.ifBlank { media.narrationLanguage },
                tmdbId = if (old.tmdbId > 0L) old.tmdbId else media.tmdbId,
                tmdbMatchStatus = if (incomingHasBetterTmdbMeta) media.tmdbMatchStatus else old.tmdbMatchStatus
            )
            if (enriched != old) {
                val mutable = current.toMutableList()
                mutable[existingIdx] = enriched
                _mediaCatalog.value = mutable
            }
            return enriched
        }
        val normalized = applyCachedEnglishFields(media)
        _mediaCatalog.value = current + normalized
        return normalized
    }

    /**
     * Merges episodes (e.g., resolved from a NeliPlay web deep link) into `_episodesCatalog`
     * without duplicating existing episode IDs.
     */
    fun ensureEpisodesInCatalog(episodes: List<EpisodeItem>) {
        if (episodes.isEmpty()) return
        val existingById = _episodesCatalog.value.associateBy { it.id }.toMutableMap()
        episodes.forEach { ep ->
            if (ep.id.isNotBlank() && ep.streamUrl.isNotBlank()) {
                existingById[ep.id] = ep
            }
        }
        _episodesCatalog.value = existingById.values.toList()
    }

    private fun applyCachedEnglishFields(item: MediaContent): MediaContent {
        var out = item
        if (TitleTranslationService.containsCjk(out.title)) {
            val cachedTitle = TitleTranslationService.getCachedEnglishTitle(out.title)
                ?: TitleTranslationService.getCachedEnglishTitle(out.originalTitle)
            if (!cachedTitle.isNullOrBlank() && !TitleTranslationService.containsCjk(cachedTitle)) {
                out = out.copy(
                    title = cachedTitle,
                    originalTitle = out.originalTitle.ifBlank { out.title }
                )
            }
        }
        if (TitleTranslationService.containsCjk(out.synopsis)) {
            val cachedSyn = TitleTranslationService.getCachedEnglishSynopsis(out.synopsis)
            if (!cachedSyn.isNullOrBlank() && !TitleTranslationService.containsCjk(cachedSyn)) {
                out = out.copy(synopsis = cachedSyn)
            }
        }
        return out
    }

    /**
     * Hydrates complete provider detail (all episodes + playback sources + English synopsis) on-demand
     * when opening Details or Vertical Short Drama Player.
     */
    suspend fun hydrateHongniuDetailIfNeeded(
        media: MediaContent,
        forceRefresh: Boolean = false
    ): Pair<MediaContent, List<EpisodeItem>> =
        withContext(Dispatchers.IO) {
            val existingEps = getEpisodesForSeries(media.id)

            // Universal Stream Resolver for TMDB discovery items or ANY catalog entry missing a playable stream:
            // Ensures tapping "Spider-Man: Brand New Day", "Hexed", or any searched movie/series ALWAYS attaches
            // its real Hongniu / catalog stream link and episodes automatically!
            val missingPlayableStream = !media.hasPlayableStream &&
                !(media.isSeries && existingEps.any { it.streamUrl.isNotBlank() })
            val derivedHongniuId = media.providerId.trim().ifBlank {
                if (media.id.startsWith("hn_")) media.id.removePrefix("hn_").trim() else ""
            }
            val hasDirectHongniuId = derivedHongniuId.isNotBlank() &&
                (media.providerName == HongniuApiService.PROVIDER_NAME || media.id.startsWith("hn_"))
            if (!hasDirectHongniuId) {
                if (missingPlayableStream || forceRefresh) {
                    val resolvedPair = resolveStreamForUnlinkedMedia(media)
                    if (resolvedPair != null) {
                        return@withContext resolvedPair
                    }
                }
                val englishFixed = ensureEnglishTitleAndSynopsis(media)
                return@withContext englishFixed to getEpisodesForSeries(englishFixed.id)
            }
            // Always hydrate if forceRefresh, stream is missing, OR series/short drama has <= 1 episode
            val needsEpisodeHydration = (media.isSeries || media.isShortDrama) && existingEps.size <= 1
            if (!forceRefresh && !missingPlayableStream && media.playbackSources.isNotEmpty() && !needsEpisodeHydration && !TitleTranslationService.containsCjk(media.synopsis)) {
                return@withContext media to existingEps
            }
            val (freshMedia, freshEps) = HongniuApiService.fetchDetailByProviderId(
                providerVodId = derivedHongniuId,
                forceRefresh = forceRefresh
            )
            if (freshMedia != null) {
                val keepTitle = if (media.tmdbMatchStatus == com.example.model.TmdbMatchStatus.MATCHED ||
                    (!TitleTranslationService.containsCjk(media.title) && TitleTranslationService.containsCjk(freshMedia.title))
                ) media.title else freshMedia.title

                val rawSynopsis = when {
                    !TitleTranslationService.containsCjk(media.synopsis) && media.synopsis.length >= 24 -> media.synopsis
                    freshMedia.synopsis.isNotBlank() -> freshMedia.synopsis
                    else -> media.synopsis
                }
                val englishTitle = if (TitleTranslationService.containsCjk(keepTitle)) {
                    TitleTranslationService.translateTitleToEnglish(keepTitle)
                } else keepTitle
                val englishSynopsis = if (TitleTranslationService.containsCjk(rawSynopsis)) {
                    TitleTranslationService.translateSynopsisToEnglish(rawSynopsis)
                } else rawSynopsis

                val normalizedEps = if (freshEps.isNotEmpty()) {
                    freshEps.map { ep -> ep.copy(seriesId = media.id) }
                } else existingEps

                val bestDirectUrl = freshMedia.playbackSources.firstOrNull { it.isDirectPlayable && it.streamUrl.isNotBlank() }?.streamUrl
                    ?: freshMedia.streamUrl.ifBlank { freshMedia.playbackUrl }.ifBlank { media.streamUrl }
                val merged = freshMedia.copy(
                    id = media.id, // Preserve stable NeliPlay ID
                    title = englishTitle,
                    originalTitle = media.originalTitle.ifBlank { freshMedia.originalTitle.ifBlank { freshMedia.title } },
                    synopsis = englishSynopsis,
                    posterUrl = if (media.posterUrl.contains("image.tmdb.org", ignoreCase = true)) media.posterUrl else freshMedia.posterUrl.ifBlank { media.posterUrl },
                    backdropUrl = if (media.backdropUrl.contains("image.tmdb.org", ignoreCase = true)) media.backdropUrl else freshMedia.backdropUrl.ifBlank { media.backdropUrl },
                    streamUrl = bestDirectUrl,
                    playbackUrl = bestDirectUrl,
                    downloadUrl = freshMedia.downloadUrl.ifBlank { bestDirectUrl },
                    downloadEnabled = bestDirectUrl.isNotBlank() || normalizedEps.any { it.streamUrl.isNotBlank() },
                    allowDownload = bestDirectUrl.isNotBlank() || normalizedEps.any { it.streamUrl.isNotBlank() },
                    isTmdbDiscoveryOnly = false,
                    tmdbId = if (media.tmdbId > 0L) media.tmdbId else freshMedia.tmdbId,
                    tmdbUrl = media.tmdbUrl.ifBlank { freshMedia.tmdbUrl },
                    tmdbMatchStatus = if (media.tmdbMatchStatus == com.example.model.TmdbMatchStatus.MATCHED) {
                        media.tmdbMatchStatus
                    } else freshMedia.tmdbMatchStatus,
                    cast = preferRicherCast(media.cast, freshMedia.cast),
                    productionCountries = media.productionCountries.ifEmpty { freshMedia.productionCountries },
                    director = media.director.ifBlank { freshMedia.director },
                    type = if (media.isAdult) "adult" else if (media.isSeries || normalizedEps.size > 1) "series" else media.type,
                    categoryId = if (media.isSeries || normalizedEps.size > 1) "series" else media.categoryId,
                    playbackSources = freshMedia.playbackSources.ifEmpty { media.playbackSources }
                )
                mergeProviderRecordsSafely(
                    listOf(merged),
                    if (normalizedEps.isNotEmpty()) mapOf(merged.id to normalizedEps) else emptyMap()
                )
                return@withContext merged to normalizedEps
            }
            val englishFallback = ensureEnglishTitleAndSynopsis(media)
            englishFallback to existingEps
        }

    /**
     * Resolves a real playable stream + episodes for any TMDB discovery card or unlinked catalog item
     * by checking the live in-memory catalog first (0ms), then running parallel Hongniu bilingual search
     * using the official Chinese title, franchise root, and English title.
     */
    suspend fun resolveStreamForUnlinkedMedia(media: MediaContent): Pair<MediaContent, List<EpisodeItem>>? = coroutineScope {
        val normTitle = normalizeDedupTitleKey(media.title)
        val normOrig = normalizeDedupTitleKey(media.originalTitle)
        val searchCandidates = listOf(media.title, media.originalTitle, media.alternativeTitle)
            .flatMap { it.split("/") }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()

        fun isSeriesLikeCandidate(cand: MediaContent): Boolean {
            if (cand.isSeries || cand.seasons.isNotEmpty()) return true
            val labels = cand.playbackSources.map { it.label + " " + it.versionLabel }
            return labels.any { lbl ->
                lbl.contains("集") || lbl.contains("完结") ||
                    Regex("""(?i)\b(?:ep|episode|s\d+e\d+|season)\b""").containsMatchIn(lbl)
            }
        }

        val mediaDistinctiveTokens = normalizeDedupTitleKey(media.title)
            .let {
                media.title.lowercase(Locale.US)
                    .replace(Regex("""[^a-z0-9\u4e00-\u9fff]+"""), " ")
                    .trim()
                    .split(Regex("""\s+"""))
                    .filter { tok -> tok.length >= 2 && tok !in setOf("the", "and", "of", "in", "to", "a", "an", "for", "part", "vol") }
            }
        val subtitleTokens = if (media.title.contains(":") || media.title.contains("：")) {
            media.title.substringAfter(":", media.title.substringAfter("：", ""))
                .lowercase(Locale.US)
                .replace(Regex("""[^a-z0-9\u4e00-\u9fff]+"""), " ")
                .trim()
                .split(Regex("""\s+"""))
                .filter { tok -> tok.length >= 2 && tok !in setOf("the", "and", "of", "in", "to", "a", "an", "for") }
        } else {
            emptyList()
        }

        fun scorePlayableCandidate(cand: MediaContent): Int {
            if (!cand.hasPlayableStream) return 0
            if (cand.isAdult != media.isAdult) return 0
            // Strict Movie vs Series isolation: NEVER attach a TV series (e.g., Spider-Noir 8 episodes) to a Movie or vice versa
            val candLooksSeries = isSeriesLikeCandidate(cand)
            if (candLooksSeries != media.isSeries) return 0
            // Strict TMDB ID conflict guard: if both have TMDB IDs and they differ, it is a DIFFERENT title!
            if (media.tmdbId > 0L && cand.tmdbId > 0L && media.tmdbId != cand.tmdbId) return 0
            // Strict release year compatibility (tolerance ±1 year) when both years are known
            if (!areReleaseYearsCompatible(media.releaseYear, cand.releaseYear)) {
                return 0
            }

            if (media.tmdbId > 0L && cand.tmdbId == media.tmdbId) return 1500

            val cTitle = normalizeDedupTitleKey(cand.title)
            val cOrig = normalizeDedupTitleKey(cand.originalTitle)
            val cAlt = normalizeDedupTitleKey(cand.alternativeTitle)
            if (normTitle.length >= 4 && (cTitle == normTitle || cOrig == normTitle || cAlt == normTitle)) return 1300
            val candAliasFields = buildList {
                if (cand.title.isNotBlank()) add(cand.title)
                if (cand.originalTitle.isNotBlank()) add(cand.originalTitle)
                cand.alternativeTitle.split("/", ",").map { it.trim() }.filter { it.length >= 2 }.forEach { add(it) }
            }
            if (candAliasFields.any { field -> areTitlesEquivalentAlias(media.title, field) }) return 1280
            if (normOrig.length >= 2 && (cOrig == normOrig || cTitle == normOrig)) return 1250

            // Require strict full-title & subtitle token alignment (NEVER match another movie/series just by franchise prefix like "Spider-Man"!)
            val candBlob = "${cand.title} ${cand.originalTitle} ${cand.alternativeTitle}".lowercase(Locale.US)
                .replace(Regex("""[^a-z0-9\u4e00-\u9fff]+"""), " ")
            if (subtitleTokens.isNotEmpty()) {
                val matchedSubTokens = subtitleTokens.count { tok -> candBlob.contains(tok) }
                // Require at least all (or 2+ out of 3+) distinctive subtitle tokens to appear in candidate!
                val requiredSubMatches = if (subtitleTokens.size <= 2) subtitleTokens.size else subtitleTokens.size - 1
                if (matchedSubTokens < requiredSubMatches) return 0
            }
            if (mediaDistinctiveTokens.size >= 2) {
                val matchedAll = mediaDistinctiveTokens.count { tok -> candBlob.contains(tok) }
                val requiredAll = if (mediaDistinctiveTokens.size <= 3) mediaDistinctiveTokens.size else mediaDistinctiveTokens.size - 1
                if (matchedAll < requiredAll) return 0
            }

            val bestFuzzy = searchCandidates.maxOfOrNull { q -> NeliFuzzySearchMatcher.scoreMedia(cand, q) } ?: 0
            if (bestFuzzy >= 860) return bestFuzzy
            return 0
        }

        // 0. Instant 0ms O(1) TMDB-ID & canonical-title index lookup
        NeliTmdbCatalogLinker.findInstantPlayableMatch(media)?.let { indexedMatch ->
            if (scorePlayableCandidate(indexedMatch) > 0) {
                val eps = getEpisodesForSeries(indexedMatch.id).map { it.copy(seriesId = media.id) }
                return@coroutineScope attachResolvedStreamToMedia(media, indexedMatch, eps)
            }
        }

        // 1. Instant 0ms match against already-loaded catalog items
        val localMatch = _mediaCatalog.value
            .asSequence()
            .filter { it.id != media.id && it.hasPlayableStream }
            .map { it to scorePlayableCandidate(it) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first

        if (localMatch != null) {
            val eps = getEpisodesForSeries(localMatch.id).map { it.copy(seriesId = media.id) }
            return@coroutineScope attachResolvedStreamToMedia(media, localMatch, eps)
        }

        // 2. Build immediate bilingual queries and launch English Edge + Hongniu searches IN PARALLEL with TMDB/translation alias lookup
        val initialQueries = linkedSetOf<String>()
        if (TitleTranslationService.containsCjk(media.originalTitle)) {
            val zh = media.originalTitle.trim()
            initialQueries.add(zh)
        }
        media.alternativeTitle.split("/").map { it.trim() }.forEach { alt ->
            if (alt.length >= 2 && TitleTranslationService.containsCjk(alt)) {
                initialQueries.add(alt)
            }
        }
        val cleanTitle = media.title.trim()

        // Generate Chinese-server-style shortened English aliases (e.g., "Spider-Man: Brand New Day" -> "Spiderman New Day")
        val shortenedEnglishAliases = buildList {
            if (cleanTitle.length >= 3 && !TitleTranslationService.containsCjk(cleanTitle)) {
                val collapsed = cleanTitle
                    .replace(Regex("""[:：\-]+"""), " ")
                    .replace(Regex("""(?i)\bspider\s+man\b"""), "Spiderman")
                    .replace(Regex("""(?i)\biron\s+man\b"""), "Ironman")
                    .replace(Regex("""(?i)\bant\s+man\b"""), "Antman")
                    .replace(Regex("""(?i)\bsuper\s+man\b"""), "Superman")
                    .replace(Regex("""(?i)\bbat\s+man\b"""), "Batman")
                    .replace(Regex("""(?i)\bx\s+men\b"""), "Xmen")
                    .replace(Regex("""(?i)\bbrand\s+new\b"""), "New")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (collapsed.length >= 3 && !collapsed.equals(cleanTitle, ignoreCase = true)) {
                    add(collapsed)
                }
                val noColonShort = cleanTitle
                    .replace(Regex("""[:：]+"""), " ")
                    .replace(Regex("""(?i)\bbrand\s+new\b"""), "New")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (noColonShort.length >= 3 && !noColonShort.equals(cleanTitle, ignoreCase = true) && noColonShort !in this) {
                    add(noColonShort)
                }
            }
        }

        // Start immediate Cloudflare Edge (TMDB ID + exact English title) AND English Hongniu searches AT t=0ms
        val edgeImmediateDeferred = async {
            kotlinx.coroutines.withTimeoutOrNull(2_800L) {
                runCatching {
                    searchCloudflareEdgeCatalog(
                        keyword = cleanTitle,
                        chineseTitles = initialQueries.filter { TitleTranslationService.containsCjk(it) },
                        tmdbId = media.tmdbId,
                        page = 1
                    )
                }.getOrNull()
            } ?: (emptyList<MediaContent>() to emptyMap())
        }

        val immediateEnglishDeferred = if (cleanTitle.length >= 2) {
            async {
                kotlinx.coroutines.withTimeoutOrNull(2_600L) {
                    runCatching {
                        HongniuApiService.searchProvider(keyword = cleanTitle, page = 1, pageSize = 25)
                    }.getOrNull()
                }
            }
        } else null

        val immediateAliasEnglishDeferred = shortenedEnglishAliases.firstOrNull()?.let { shortAlias ->
            async {
                kotlinx.coroutines.withTimeoutOrNull(2_600L) {
                    runCatching {
                        HongniuApiService.searchProvider(keyword = shortAlias, page = 1, pageSize = 25)
                    }.getOrNull()
                }
            }
        }

        // Run TMDB Chinese alias lookup + translation concurrently with the fast t=0ms queries above
        val aliasDeferred = if (initialQueries.isEmpty() && cleanTitle.length >= 2) {
            async {
                val aliases = linkedSetOf<String>()
                val bridge = kotlinx.coroutines.withTimeoutOrNull(1_600L) {
                    runCatching { TmdbRepository.searchTmdbAliasesAndIds(cleanTitle) }.getOrNull()
                }
                bridge?.chineseTitles?.forEach { zh ->
                    val trimmed = zh.trim()
                    if (trimmed.length >= 2) {
                        aliases.add(trimmed)
                    }
                }
                if (aliases.isEmpty() && !TitleTranslationService.containsCjk(cleanTitle)) {
                    val zhTrans = kotlinx.coroutines.withTimeoutOrNull(900L) {
                        runCatching { TitleTranslationService.translateEnglishQueryToChinese(cleanTitle) }.getOrNull()
                    }
                    if (!zhTrans.isNullOrBlank() && zhTrans != cleanTitle) {
                        aliases.add(zhTrans.trim())
                    }
                }
                aliases
            }
        } else null

        // Fast-path: check Edge + immediate English & shortened-alias Hongniu first (typically completes in 250-700ms!)
        val (fastEdgeItems, fastEdgeEpisodes) = edgeImmediateDeferred.await()
        val fastEnglishPage = immediateEnglishDeferred?.await()
        val fastAliasPage = immediateAliasEnglishDeferred?.await()
        val fastItems = (fastEdgeItems + fastEnglishPage?.items.orEmpty() + fastAliasPage?.items.orEmpty())
            .distinctBy { it.providerId.ifBlank { it.id } }
        val fastEpisodesById = linkedMapOf<String, List<EpisodeItem>>().apply {
            putAll(fastEdgeEpisodes)
            fastEnglishPage?.episodesBySeriesId?.let { putAll(it) }
            fastAliasPage?.episodesBySeriesId?.let { putAll(it) }
        }
        val fastBestPair = fastItems
            .map { it to scorePlayableCandidate(it) }
            .filter { it.second >= 860 }
            .maxByOrNull { it.second }

        val bestRemote: MediaContent
        val allEpisodesById = linkedMapOf<String, List<EpisodeItem>>().apply {
            putAll(fastEpisodesById)
        }

        if (fastBestPair != null) {
            aliasDeferred?.cancel()
            bestRemote = fastBestPair.first
        } else {
            val zhQueries = linkedSetOf<String>().apply {
                addAll(initialQueries)
                aliasDeferred?.await()?.let { addAll(it) }
            }
            val newZhOnly = zhQueries.filter { TitleTranslationService.containsCjk(it) && it !in initialQueries }

            val edgeZhDeferred: kotlinx.coroutines.Deferred<Pair<List<MediaContent>, Map<String, List<EpisodeItem>>>>? =
                if (newZhOnly.isNotEmpty()) {
                    async {
                        kotlinx.coroutines.withTimeoutOrNull(2_600L) {
                            runCatching {
                                searchCloudflareEdgeCatalog(
                                    keyword = cleanTitle,
                                    chineseTitles = newZhOnly,
                                    tmdbId = media.tmdbId,
                                    page = 1
                                )
                            }.getOrNull()
                        } ?: (emptyList<MediaContent>() to emptyMap<String, List<EpisodeItem>>())
                    }
                } else {
                    null
                }

            val fallbackSearchTerms = linkedSetOf<String>().apply {
                addAll(zhQueries.take(3))
                shortenedEnglishAliases.drop(1).forEach { add(it) }
            }
            val zhPages = fallbackSearchTerms.take(4).map { qTerm ->
                async {
                    kotlinx.coroutines.withTimeoutOrNull(2_400L) {
                        runCatching {
                            HongniuApiService.searchProvider(keyword = qTerm, page = 1, pageSize = 25)
                        }.getOrNull()
                    }
                }
            }.mapNotNull { it.await() }

            val pages = buildList {
                fastEnglishPage?.let { add(it) }
                fastAliasPage?.let { add(it) }
                addAll(zhPages)
            }

            val (zhEdgeItems, zhEdgeEpisodes) = edgeZhDeferred?.await()
                ?: (emptyList<MediaContent>() to emptyMap<String, List<EpisodeItem>>())
            val allItems = (fastEdgeItems + zhEdgeItems + pages.flatMap { it.items })
                .distinctBy { it.providerId.ifBlank { it.id } }
            allEpisodesById.putAll(zhEdgeEpisodes)
            pages.forEach { allEpisodesById.putAll(it.episodesBySeriesId) }

            bestRemote = allItems
                .map { it to scorePlayableCandidate(it) }
                .filter { it.second > 0 }
                .maxByOrNull { it.second }
                ?.first ?: return@coroutineScope null
        }

        // Hydrate full detail if episodes or direct playback sources are missing
        var resolvedSourceMedia = bestRemote
        var resolvedEps = allEpisodesById[bestRemote.id].orEmpty()
        if ((bestRemote.playbackSources.isEmpty() || (media.isSeries && resolvedEps.size <= 1)) &&
            bestRemote.providerId.isNotBlank()
        ) {
            val detailPair = kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                runCatching { HongniuApiService.fetchDetailByProviderId(bestRemote.providerId) }.getOrNull()
            }
            if (detailPair?.first != null) {
                resolvedSourceMedia = detailPair.first!!
                if (detailPair.second.isNotEmpty()) {
                    resolvedEps = detailPair.second
                }
            }
        }

        attachResolvedStreamToMedia(
            media = media,
            source = resolvedSourceMedia,
            sourceEpisodes = resolvedEps.map { it.copy(seriesId = media.id) }
        )
    }

    private fun attachResolvedStreamToMedia(
        media: MediaContent,
        source: MediaContent,
        sourceEpisodes: List<EpisodeItem>
    ): Pair<MediaContent, List<EpisodeItem>> {
        val directSource = source.playbackSources.firstOrNull { it.isDirectPlayable && it.streamUrl.isNotBlank() }
            ?: source.playbackSources.firstOrNull { it.streamUrl.isNotBlank() }
        val resolvedStreamUrl = directSource?.streamUrl
            ?: source.streamUrl.ifBlank { source.playbackUrl }.ifBlank { sourceEpisodes.firstOrNull { it.streamUrl.isNotBlank() }?.streamUrl.orEmpty() }
        if (resolvedStreamUrl.isBlank() && sourceEpisodes.none { it.streamUrl.isNotBlank() }) {
            return media to sourceEpisodes
        }
        val (mergedSources, _) = mergePlaybackSourcesSafely(media.playbackSources, source.playbackSources)
        val merged = media.copy(
            streamUrl = resolvedStreamUrl,
            playbackUrl = resolvedStreamUrl,
            downloadUrl = source.downloadUrl.ifBlank { resolvedStreamUrl },
            streamFormat = directSource?.format?.takeIf { it.isNotBlank() } ?: source.streamFormat,
            playbackSources = mergedSources,
            providerName = source.providerName.ifBlank { HongniuApiService.PROVIDER_NAME },
            providerId = source.providerId.ifBlank { media.providerId },
            isTmdbDiscoveryOnly = false,
            downloadEnabled = true,
            allowDownload = true,
            originalTitle = media.originalTitle.ifBlank { source.originalTitle },
            seasons = if (media.seasons.isNotEmpty()) media.seasons else source.seasons
        )
        mergeProviderRecordsSafely(
            listOf(merged),
            if (sourceEpisodes.isNotEmpty()) mapOf(merged.id to sourceEpisodes) else emptyMap()
        )
        ensureMediaInCatalog(merged)
        NeliTmdbCatalogLinker.recordResolvedTmdbLink(merged)
        if (sourceEpisodes.isNotEmpty()) {
            ensureEpisodesInCatalog(sourceEpisodes)
        }
        return merged to sourceEpisodes
    }

    private suspend fun ensureEnglishTitleAndSynopsis(media: MediaContent): MediaContent {
        var out = applyCachedEnglishFields(media)
        if (TitleTranslationService.containsCjk(out.title)) {
            val engT = TitleTranslationService.translateTitleToEnglish(out.title)
            if (engT.isNotBlank() && !TitleTranslationService.containsCjk(engT)) {
                out = out.copy(title = engT, originalTitle = out.originalTitle.ifBlank { out.title })
            }
        }
        if (TitleTranslationService.containsCjk(out.synopsis)) {
            val engS = TitleTranslationService.translateSynopsisToEnglish(out.synopsis)
            if (engS.isNotBlank() && !TitleTranslationService.containsCjk(engS)) {
                out = out.copy(synopsis = engS)
            }
        }
        if (out != media) {
            mergeProviderRecordsSafely(listOf(out), emptyMap())
        }
        return out
    }

    internal data class MergeCounts(
        val savedNew: Int = 0,
        val updated: Int = 0,
        val duplicates: Int = 0,
        val addedEpisodes: Int = 0
    )

    internal fun resetCatalogForTest(
        catalog: List<MediaContent> = emptyList(),
        episodes: List<EpisodeItem> = emptyList()
    ) {
        _mediaCatalog.value = catalog
        _episodesCatalog.value = episodes
        hasLoadedSwahiliMoviesJson = false
        hasSyncedInitialCatalog = false
        _providerSyncStates.value = defaultProviderSyncStates()
    }

    internal fun cleanUnifiedDisplayTitle(title: String): String {
        var cleaned = title.trim()
        if (cleaned.isEmpty()) return ""
        cleaned = cleaned.replace(
            Regex(
                "(?i)^(?:swahili|kiswahili|english|chinese|hindi|korean|japanese|french|bongo|dj\\s*afro)\\s*[:\\-–—/|]+\\s*"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex(
                "(?i)\\s*[(\\[\\{]\\s*(?:swahili|kiswahili|english|chinese|hindi|korean|japanese|french|bongo|dj\\s*afro|dub|dubbed|sub|subbed|narrated|multi[-\\s]?audio|version|original|1080p|720p|480p|4k|hd|cam|ts)\\b[^)\\]\\}]*[)\\]\\}]"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex(
                "(?i)\\s*[-–—/|:]\\s*(?:swahili|kiswahili|english|chinese|hindi|korean|japanese|french|bongo|dj\\s*afro)\\b(?:\\s+(?:version|dub|dubbed|sub|subbed|audio|narrated|mov|movie))?.*$"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex(
                "(?i)\\s+(?:swahili|kiswahili|english|chinese|hindi|korean|japanese|french)\\s+(?:version|dubbed|dub|narrated|audio)\\s*$"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex("(?i)\\s+(?:swahili\\s*narrated|kiswahili|bongo\\s*movie|dj\\s*afro)\\s*$"),
            ""
        )
        cleaned = cleaned.replace(Regex("\\s{2,}"), " ").trim(' ', '-', ':', '|', '/')
        return cleaned.ifBlank { title.trim() }
    }

    internal fun choosePreferredUnifiedTitle(
        oldTitle: String,
        incomingTitle: String,
        tmdbMatchStatus: com.example.model.TmdbMatchStatus,
        mergedSources: List<com.example.model.PlaybackSourceOption>
    ): String {
        val cleanOld = cleanUnifiedDisplayTitle(oldTitle)
        val cleanIncoming = cleanUnifiedDisplayTitle(incomingTitle)
        val preferClean = mergedSources.size > 1 ||
            !oldTitle.equals(cleanOld, ignoreCase = true) ||
            !incomingTitle.equals(cleanIncoming, ignoreCase = true)
        val candidateOld = if (preferClean && cleanOld.isNotBlank()) cleanOld else oldTitle.trim()
        val candidateInc = if (preferClean && cleanIncoming.isNotBlank()) cleanIncoming else incomingTitle.trim()
        val oldHasCjk = TitleTranslationService.containsCjk(candidateOld)
        val incHasCjk = TitleTranslationService.containsCjk(candidateInc)
        return when {
            tmdbMatchStatus == com.example.model.TmdbMatchStatus.MATCHED && candidateOld.isNotBlank() && !oldHasCjk -> candidateOld
            oldHasCjk && !incHasCjk && candidateInc.isNotBlank() -> candidateInc
            candidateOld.isNotBlank() -> candidateOld
            else -> candidateInc.ifBlank { oldTitle.ifBlank { incomingTitle } }
        }
    }

    internal fun areReleaseYearsCompatible(yearA: String, yearB: String): Boolean {
        val yA = yearA.filter { it.isDigit() }.take(4).toIntOrNull()
        val yB = yearB.filter { it.isDigit() }.take(4).toIntOrNull()
        if (yA == null || yB == null) return true
        return kotlin.math.abs(yA - yB) <= 1
    }

    internal fun normalizeDedupTitleKey(title: String): String {
        val stripped = cleanUnifiedDisplayTitle(title)
        return stripped.lowercase(Locale.US)
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace(Regex("[^a-z0-9\\u4e00-\\u9fff]+"), " ")
            .trim()
    }

    /**
     * Canonical franchise/alias deduplication key that unifies shortened provider titles with full
     * TMDB titles (e.g. "Spider-Man: Brand New Day" and "Spider: New Day" both -> "spider new day").
     */
    internal fun canonicalAliasDedupKey(title: String): String {
        val norm = normalizeDedupTitleKey(title)
        if (norm.isBlank()) return ""
        val aliasNormalized = norm
            .replace(Regex("\\bspider\\s*man\\b"), "spider")
            .replace(Regex("\\bspiderman\\b"), "spider")
            .replace(Regex("\\biron\\s*man\\b"), "ironman")
            .replace(Regex("\\bbat\\s*man\\b"), "batman")
            .replace(Regex("\\bant\\s*man\\b"), "antman")
            .replace(Regex("\\bsuper\\s*man\\b"), "superman")
            .replace(Regex("\\bx\\s*men\\b"), "xmen")
            .replace(Regex("\\bbrand\\s+new\\b"), "new")
        val stopWords = setOf("the", "a", "an", "of", "movie", "film", "hd", "4k", "cam", "ts", "tc")
        val tokens = aliasNormalized.split(" ").filter { it.isNotBlank() && it !in stopWords }
        return if (tokens.isEmpty()) aliasNormalized else tokens.joinToString(" ")
    }

    internal fun areTitlesEquivalentAlias(titleA: String, titleB: String): Boolean {
        val keyA = canonicalAliasDedupKey(titleA)
        val keyB = canonicalAliasDedupKey(titleB)
        if (keyA.length < 4 || keyB.length < 4) return false
        if (keyA == keyB) return true
        if (keyA.replace(" ", "") == keyB.replace(" ", "")) return true
        val tokA = keyA.split(" ").filter { it.length >= 2 }
        val tokB = keyB.split(" ").filter { it.length >= 2 }
        if (tokA.size >= 3 && tokB.size >= 3 && tokA.first() == tokB.first()) {
            val shorter = if (tokA.size <= tokB.size) tokA else tokB
            val longerSet = (if (tokA.size <= tokB.size) tokB else tokA).toSet()
            if (shorter.all { it in longerSet }) return true
        }
        return false
    }

    /**
     * Combines a playable provider record (e.g. "Spider: New Day" with working streamUrl) and a rich
     * TMDB discovery record (e.g. "Spider-Man: Brand New Day" with official poster/synopsis/tmdbId)
     * into ONE playable entry so users never see duplicate cards or unplayable TMDB stubs.
     */
    internal fun mergeDiscoveryIntoPlayable(playable: MediaContent, discovery: MediaContent): MediaContent {
        val (mergedSources, _) = mergePlaybackSourcesSafely(playable.playbackSources, discovery.playbackSources)
        val cleanTmdbTitle = discovery.title.takeIf {
            it.isNotBlank() && !TitleTranslationService.containsCjk(it) &&
                (discovery.tmdbId > 0L || it.length > playable.title.length)
        } ?: playable.title
        return playable.copy(
            title = cleanTmdbTitle,
            posterUrl = if (discovery.posterUrl.contains("image.tmdb.org", ignoreCase = true) &&
                !playable.posterUrl.contains("image.tmdb.org", ignoreCase = true)
            ) discovery.posterUrl else playable.posterUrl.ifBlank { discovery.posterUrl },
            backdropUrl = if (discovery.backdropUrl.contains("image.tmdb.org", ignoreCase = true) &&
                !playable.backdropUrl.contains("image.tmdb.org", ignoreCase = true)
            ) discovery.backdropUrl else playable.backdropUrl.ifBlank { discovery.backdropUrl },
            synopsis = if (playable.synopsis.length < 30 && discovery.synopsis.length >= 30) discovery.synopsis else playable.synopsis.ifBlank { discovery.synopsis },
            releaseYear = playable.releaseYear.ifBlank { discovery.releaseYear },
            rating = if (playable.rating.isBlank() || playable.rating == "0.0") discovery.rating else playable.rating,
            tmdbId = if (playable.tmdbId > 0L) playable.tmdbId else discovery.tmdbId,
            tmdbMatchStatus = if (discovery.tmdbId > 0L) com.example.model.TmdbMatchStatus.MATCHED else playable.tmdbMatchStatus,
            isTmdbDiscoveryOnly = false,
            playbackSources = mergedSources
        )
    }

    internal fun mergePlaybackSourcesSafely(
        existingSources: List<com.example.model.PlaybackSourceOption>,
        incomingSources: List<com.example.model.PlaybackSourceOption>
    ): Pair<List<com.example.model.PlaybackSourceOption>, Boolean> {
        if (incomingSources.isEmpty()) return existingSources to false
        if (existingSources.isEmpty()) {
            val ranked = com.example.model.rankPlaybackSourcesPreferEnglish(incomingSources)
            return ranked to ranked.any { it.isAuthorized && it.streamUrl.isNotBlank() }
        }

        val merged = existingSources.toMutableList()
        var addedNewAuthorizedVersion = false
        incomingSources.forEach { inc ->
            if (inc.streamUrl.isBlank()) return@forEach
            val existingIdx = merged.indexOfFirst { old ->
                old.streamUrl.equals(inc.streamUrl, ignoreCase = true) ||
                    (inc.providerName.isNotBlank() &&
                        old.providerName.equals(inc.providerName, ignoreCase = true) &&
                        inc.providerRecordId.isNotBlank() &&
                        old.providerRecordId == inc.providerRecordId &&
                        old.sourceName.equals(inc.sourceName, ignoreCase = true) &&
                        old.audioLanguage.equals(inc.audioLanguage, ignoreCase = true))
            }
            if (existingIdx >= 0) {
                val old = merged[existingIdx]
                merged[existingIdx] = old.copy(
                    isAuthorized = inc.isAuthorized,
                    availabilityStatus = inc.availabilityStatus.ifBlank { old.availabilityStatus },
                    lastVerifiedAtMs = maxOf(old.lastVerifiedAtMs, inc.lastVerifiedAtMs),
                    audioLanguage = if (old.audioLanguage.isBlank() || old.audioLanguage == "Unknown Language") {
                        inc.audioLanguage.ifBlank { "Unknown Language" }
                    } else old.audioLanguage,
                    versionLabel = inc.versionLabel.ifBlank { old.versionLabel }
                )
            } else {
                merged.add(inc)
                if (inc.isAuthorized && !inc.availabilityStatus.equals("unavailable", ignoreCase = true)) {
                    addedNewAuthorizedVersion = true
                }
            }
        }
        return com.example.model.rankPlaybackSourcesPreferEnglish(merged) to addedNewAuthorizedVersion
    }

    /**
     * Merges and deduplicates provider records into the central NeliPlay catalog safely:
     * 1. Primary identity match by `tmdbId + isSeries` (or `providerName:providerId`), keeping movies & series separate.
     * 2. Secondary strict match by normalized `originalTitle + releaseYear + isSeries` when year is valid.
     * 3. Retains ALL genuinely different language/playback versions (`PlaybackSourceOption`) under ONE central entry.
     * 4. Preserves all existing Swahili Bunny films & never deletes records on partial/failed syncs.
     */
    internal fun mergeProviderRecordsSafely(
        incomingMedia: List<MediaContent>,
        incomingEpisodes: Map<String, List<EpisodeItem>>,
        includeAdult: Boolean = true
    ): MergeCounts {
        if (incomingMedia.isEmpty() && incomingEpisodes.isEmpty()) return MergeCounts()
        val (mergedCatalog, updatedEpisodes, counts) = mergeIntoSnapshotSafely(
            baseCatalog = _mediaCatalog.value,
            baseEpisodes = _episodesCatalog.value,
            incomingMedia = incomingMedia,
            incomingEpisodes = incomingEpisodes,
            includeAdult = includeAdult
        )
        _mediaCatalog.value = mergedCatalog
        if (updatedEpisodes !== _episodesCatalog.value) {
            _episodesCatalog.value = updatedEpisodes
        }
        return counts
    }

    private fun mergeIntoSnapshotSafely(
        baseCatalog: List<MediaContent>,
        baseEpisodes: List<EpisodeItem>,
        incomingMedia: List<MediaContent>,
        incomingEpisodes: Map<String, List<EpisodeItem>>,
        includeAdult: Boolean
    ): Triple<List<MediaContent>, List<EpisodeItem>, MergeCounts> {
        val current = baseCatalog.toMutableList()
        val byProviderId = mutableMapOf<String, Int>()
        val byTmdbTypeKey = mutableMapOf<String, Int>()
        val byTitleYearTypeKey = mutableMapOf<String, Int>()
        val byTitleTypeIndices = mutableMapOf<String, MutableList<Int>>()
        val byId = mutableMapOf<String, Int>()

        fun indexRecord(record: MediaContent, index: Int) {
            byId[record.id] = index
            if (record.providerId.isNotBlank()) {
                byProviderId["${record.providerName}:${record.providerId}"] = index
            }
            if (record.tmdbId > 0L) {
                byTmdbTypeKey["${record.tmdbId}_${record.isSeries}_${record.isAdult}"] = index
            }
            val yearDigits = record.releaseYear.filter { it.isDigit() }.take(4)
            val titleVariants = listOf(
                record.originalTitle.ifBlank { record.title },
                record.title,
                record.alternativeTitle
            ).map { normalizeDedupTitleKey(it) }
                .filter { it.isNotBlank() }
                .distinct()

            titleVariants.forEach { normTitle ->
                if (yearDigits.length == 4) {
                    byTitleYearTypeKey["${normTitle}_${yearDigits}_${record.isSeries}_${record.isAdult}"] = index
                }
                byTitleTypeIndices.getOrPut("${normTitle}_${record.isSeries}_${record.isAdult}") { mutableListOf() }
                    .apply { if (!contains(index)) add(index) }
            }
        }

        current.forEachIndexed { idx, media -> indexRecord(media, idx) }

        var savedNew = 0
        var updated = 0
        var duplicates = 0
        val nowMs = System.currentTimeMillis()
        val episodeSeriesRemap = mutableMapOf<String, String>()

        incomingMedia.forEach { rawItem ->
            if (rawItem.classification == ContentClassification.EXCLUDED) {
                return@forEach
            }
            val normalizedItem = if (rawItem.classification == ContentClassification.REVIEW_REQUIRED) {
                if (includeAdult && rawItem.isAdult) {
                    rawItem.copy(classification = ContentClassification.MIDNIGHT)
                } else {
                    return@forEach
                }
            } else {
                rawItem
            }
            if (!includeAdult && normalizedItem.isAdult) return@forEach
            val item = applyCachedEnglishFields(normalizedItem)
            val provKey = if (item.providerId.isNotBlank()) "${item.providerName}:${item.providerId}" else ""
            val tmdbKey = if (item.tmdbId > 0L) "${item.tmdbId}_${item.isSeries}_${item.isAdult}" else ""
            val normOrig = normalizeDedupTitleKey(item.originalTitle.ifBlank { item.title })
            val normDisp = normalizeDedupTitleKey(item.title)
            val normAlt = normalizeDedupTitleKey(item.alternativeTitle)
            val yearDigits = item.releaseYear.filter { it.isDigit() }.take(4)
            val titleYearKey = if (yearDigits.length == 4 && normOrig.isNotBlank()) {
                "${normOrig}_${yearDigits}_${item.isSeries}_${item.isAdult}"
            } else ""
            val dispYearKey = if (yearDigits.length == 4 && normDisp.isNotBlank()) {
                "${normDisp}_${yearDigits}_${item.isSeries}_${item.isAdult}"
            } else ""
            val altYearKey = if (yearDigits.length == 4 && normAlt.isNotBlank()) {
                "${normAlt}_${yearDigits}_${item.isSeries}_${item.isAdult}"
            } else ""

            val compatibleTitleMatchIdx = run {
                val candKeys = buildList {
                    if (normOrig.length >= 4 || TitleTranslationService.containsCjk(normOrig)) {
                        add("${normOrig}_${item.isSeries}_${item.isAdult}")
                    }
                    if ((normDisp.length >= 4 || TitleTranslationService.containsCjk(normDisp)) && normDisp != normOrig) {
                        add("${normDisp}_${item.isSeries}_${item.isAdult}")
                    }
                    if ((normAlt.length >= 4 || TitleTranslationService.containsCjk(normAlt)) && normAlt != normOrig && normAlt != normDisp) {
                        add("${normAlt}_${item.isSeries}_${item.isAdult}")
                    }
                }
                candKeys.firstNotNullOfOrNull { bucketKey ->
                    byTitleTypeIndices[bucketKey]?.firstOrNull { candIdx ->
                        candIdx in current.indices &&
                            areReleaseYearsCompatible(current[candIdx].releaseYear, item.releaseYear)
                    }
                }
            }

            val existingIdx = when {
                provKey.isNotBlank() && byProviderId.containsKey(provKey) -> byProviderId[provKey]
                tmdbKey.isNotBlank() && byTmdbTypeKey.containsKey(tmdbKey) -> byTmdbTypeKey[tmdbKey]
                titleYearKey.isNotBlank() && byTitleYearTypeKey.containsKey(titleYearKey) -> byTitleYearTypeKey[titleYearKey]
                dispYearKey.isNotBlank() && byTitleYearTypeKey.containsKey(dispYearKey) -> byTitleYearTypeKey[dispYearKey]
                altYearKey.isNotBlank() && byTitleYearTypeKey.containsKey(altYearKey) -> byTitleYearTypeKey[altYearKey]
                compatibleTitleMatchIdx != null -> compatibleTitleMatchIdx
                byId.containsKey(item.id) -> byId[item.id]
                else -> null
            }

            if (existingIdx != null && existingIdx in current.indices) {
                val old = current[existingIdx]
                duplicates++
                updated++
                if (item.id != old.id) {
                    episodeSeriesRemap[item.id] = old.id
                }
                val oldFallbackSources = if (old.playbackSources.isEmpty() && old.streamUrl.isNotBlank()) {
                    listOf(
                        com.example.model.PlaybackSourceOption(
                            sourceName = old.providerName.ifBlank { "primary" },
                            label = if (old.isSwahiliNarratedMovie) "Swahili Narrated" else "Primary Server",
                            streamUrl = old.streamUrl,
                            format = old.streamFormat,
                            isDirectPlayable = true,
                            isAuthorized = true,
                            providerName = old.providerName,
                            providerRecordId = old.providerId,
                            audioLanguage = com.example.model.inferVerifiedAudioLanguage(
                                old.originalLanguage,
                                old.narrated,
                                old.narrationLanguage
                            )
                        )
                    )
                } else old.playbackSources
                val incFallbackSources = if (item.playbackSources.isEmpty() && item.streamUrl.isNotBlank()) {
                    listOf(
                        com.example.model.PlaybackSourceOption(
                            sourceName = item.providerName.ifBlank { "incoming" },
                            label = if (item.isSwahiliNarratedMovie) "Swahili Narrated" else "Provider Stream",
                            streamUrl = item.streamUrl,
                            format = item.streamFormat,
                            isDirectPlayable = true,
                            isAuthorized = true,
                            providerName = item.providerName,
                            providerRecordId = item.providerId,
                            audioLanguage = com.example.model.inferVerifiedAudioLanguage(
                                item.originalLanguage,
                                item.narrated,
                                item.narrationLanguage
                            )
                        )
                    )
                } else item.playbackSources

                val (mergedSources, addedNewAuthSource) = mergePlaybackSourcesSafely(
                    oldFallbackSources,
                    incFallbackSources
                )
                val topRankedStreamUrl = mergedSources.firstOrNull {
                    it.isAuthorized && it.streamUrl.isNotBlank() && !it.availabilityStatus.equals("unavailable", ignoreCase = true)
                }?.streamUrl.orEmpty()
                val promotedStreamUrl = topRankedStreamUrl.ifBlank { old.streamUrl.ifBlank { item.streamUrl } }
                val promotedPlaybackUrl = promotedStreamUrl.ifBlank { old.playbackUrl.ifBlank { item.playbackUrl } }
                val promotedDownloadUrl = promotedStreamUrl.ifBlank { old.downloadUrl.ifBlank { item.downloadUrl } }
                val hasVerifiedStream = promotedStreamUrl.isNotBlank() ||
                    mergedSources.any { it.isAuthorized && it.streamUrl.isNotBlank() && !it.availabilityStatus.equals("unavailable", ignoreCase = true) }

                val oldIsTmdbVerified = old.tmdbMatchStatus == com.example.model.TmdbMatchStatus.MATCHED && old.tmdbId > 0L
                val incomingIsTmdbVerified = item.tmdbMatchStatus == com.example.model.TmdbMatchStatus.MATCHED && item.tmdbId > 0L
                val promoteIncomingTmdb = incomingIsTmdbVerified && !oldIsTmdbVerified

                val resolvedUnifiedTitle = when {
                    promoteIncomingTmdb && item.title.isNotBlank() && !TitleTranslationService.containsCjk(item.title) ->
                        item.title.trim()
                    else ->
                        choosePreferredUnifiedTitle(old.title, item.title, old.tmdbMatchStatus, mergedSources)
                }

                val mergedAltTitle = buildList {
                    old.alternativeTitle.split("/").map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
                    item.alternativeTitle.split("/").map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
                    if (old.title.isNotBlank() && !old.title.equals(resolvedUnifiedTitle, ignoreCase = true)) {
                        add(old.title.trim())
                    }
                    if (item.title.isNotBlank() && !item.title.equals(resolvedUnifiedTitle, ignoreCase = true)) {
                        add(item.title.trim())
                    }
                }.distinctBy { it.lowercase() }.take(5).joinToString(" / ")

                val keepOldEnglishSynopsis = old.synopsis.isNotBlank() &&
                    !TitleTranslationService.containsCjk(old.synopsis) &&
                    (item.synopsis.isBlank() || TitleTranslationService.containsCjk(item.synopsis) || (oldIsTmdbVerified && !promoteIncomingTmdb))

                val oldHasTmdbPoster = old.posterUrl.contains("image.tmdb.org", ignoreCase = true)
                val itemHasTmdbPoster = item.posterUrl.contains("image.tmdb.org", ignoreCase = true)
                val resolvedPosterUrl = when {
                    oldHasTmdbPoster -> old.posterUrl
                    itemHasTmdbPoster -> item.posterUrl
                    else -> old.posterUrl.ifBlank { item.posterUrl }
                }
                val oldHasTmdbBackdrop = old.backdropUrl.contains("image.tmdb.org", ignoreCase = true)
                val itemHasTmdbBackdrop = item.backdropUrl.contains("image.tmdb.org", ignoreCase = true)
                val resolvedBackdropUrl = when {
                    oldHasTmdbBackdrop -> old.backdropUrl
                    itemHasTmdbBackdrop -> item.backdropUrl
                    else -> old.backdropUrl.ifBlank { item.backdropUrl }
                }

                val mergedItem = old.copy(
                    title = resolvedUnifiedTitle,
                    originalTitle = old.originalTitle.ifBlank { item.originalTitle.ifBlank { item.title } },
                    alternativeTitle = mergedAltTitle.ifBlank { old.alternativeTitle.ifBlank { item.alternativeTitle } },
                    synopsis = if (keepOldEnglishSynopsis) old.synopsis else item.synopsis.ifBlank { old.synopsis },
                    rating = if (promoteIncomingTmdb && item.rating.isNotBlank()) item.rating else old.rating.ifBlank { item.rating },
                    voteCount = maxOf(old.voteCount, item.voteCount),
                    genre = if (promoteIncomingTmdb && item.genre.isNotBlank()) item.genre else old.genre.ifBlank { item.genre },
                    subGenres = (if (promoteIncomingTmdb) (item.subGenres + old.subGenres) else (old.subGenres + item.subGenres)).distinct(),
                    duration = if (promoteIncomingTmdb && !old.isSeries && item.duration.isNotBlank()) item.duration else old.duration.ifBlank { item.duration },
                    runtimeMinutes = if (promoteIncomingTmdb && item.runtimeMinutes > 0) item.runtimeMinutes else maxOf(old.runtimeMinutes, item.runtimeMinutes),
                    tmdbId = if (old.tmdbId > 0L) old.tmdbId else item.tmdbId,
                    tmdbUrl = old.tmdbUrl.ifBlank { item.tmdbUrl },
                    tmdbMatchStatus = if (oldIsTmdbVerified) {
                        old.tmdbMatchStatus
                    } else item.tmdbMatchStatus,
                    posterUrl = resolvedPosterUrl,
                    backdropUrl = resolvedBackdropUrl,
                    releaseYear = if (promoteIncomingTmdb && item.releaseYear.isNotBlank()) item.releaseYear else old.releaseYear.ifBlank { item.releaseYear },
                    releaseDate = if (promoteIncomingTmdb && item.releaseDate.isNotBlank()) item.releaseDate else old.releaseDate.ifBlank { item.releaseDate },
                    numberOfSeasons = maxOf(old.numberOfSeasons, item.numberOfSeasons),
                    numberOfEpisodes = maxOf(old.numberOfEpisodes, item.numberOfEpisodes),
                    remarks = if (item.numberOfEpisodes > old.numberOfEpisodes && item.remarks.isNotBlank()) {
                        item.remarks
                    } else {
                        old.remarks.ifBlank { item.remarks }
                    },
                    cast = preferRicherCast(old.cast, item.cast),
                    productionCountries = if (promoteIncomingTmdb && item.productionCountries.isNotEmpty()) item.productionCountries else old.productionCountries.ifEmpty { item.productionCountries },
                    production = if (promoteIncomingTmdb && item.production.isNotBlank()) item.production else if (old.productionCountries.isNotEmpty()) old.production.ifBlank { item.production } else item.production.ifBlank { old.production },
                    director = if (promoteIncomingTmdb && item.director.isNotBlank()) item.director else old.director.ifBlank { item.director },
                    screenplay = if (promoteIncomingTmdb && item.screenplay.isNotBlank()) item.screenplay else old.screenplay.ifBlank { item.screenplay },
                    providerId = old.providerId.ifBlank { item.providerId },
                    providerName = if (old.isTmdbDiscoveryOnly && !item.isTmdbDiscoveryOnly && item.providerName.isNotBlank()) {
                        item.providerName
                    } else {
                        old.providerName.ifBlank { item.providerName }
                    },
                    streamUrl = promotedStreamUrl,
                    playbackUrl = promotedPlaybackUrl,
                    downloadUrl = promotedDownloadUrl,
                    streamFormat = if (old.streamUrl.isBlank() && item.streamUrl.isNotBlank()) item.streamFormat else old.streamFormat,
                    downloadEnabled = if (hasVerifiedStream) (old.downloadEnabled || item.downloadEnabled) else false,
                    allowDownload = if (hasVerifiedStream) (old.allowDownload || item.allowDownload) else false,
                    isComingSoon = if (hasVerifiedStream) false else (old.isComingSoon && item.isComingSoon),
                    isTmdbDiscoveryOnly = (old.isTmdbDiscoveryOnly && item.isTmdbDiscoveryOnly) || !hasVerifiedStream,
                    classification = if (old.classification != ContentClassification.GENERAL) old.classification else item.classification,
                    categoryId = if (old.isSeries || item.isSeries) "series" else old.categoryId.ifBlank { item.categoryId },
                    playbackSources = mergedSources,
                    audioTracks = (old.audioTracks + item.audioTracks).distinctBy { it.streamUrl },
                    narrated = old.narrated || item.narrated,
                    narrationLanguage = old.narrationLanguage.ifBlank { item.narrationLanguage },
                    newlyAvailableAtMs = if (addedNewAuthSource || (old.isTmdbDiscoveryOnly && hasVerifiedStream)) nowMs else maxOf(old.newlyAvailableAtMs, item.newlyAvailableAtMs),
                    lastSyncedAtMs = nowMs,
                    updatedAtMs = maxOf(old.updatedAtMs, item.updatedAtMs),
                    watchId = old.watchId.ifBlank { item.watchId },
                    shareId = old.shareId.ifBlank { item.shareId },
                    contentId = old.contentId.ifBlank { item.contentId },
                    sourceId = old.sourceId.ifBlank { item.sourceId },
                    watchUrl = old.watchUrl.ifBlank { item.watchUrl },
                    shareUrl = old.shareUrl.ifBlank { item.shareUrl }
                )
                current[existingIdx] = mergedItem
                indexRecord(mergedItem, existingIdx)
            } else {
                val newIdx = current.size
                current.add(item)
                indexRecord(item, newIdx)
                savedNew++
            }
        }

        var finalCatalog: List<MediaContent> = current
        var finalEpisodes: List<EpisodeItem> = baseEpisodes
        var addedEpisodesCount = 0
        if (incomingEpisodes.isNotEmpty() || episodeSeriesRemap.isNotEmpty()) {
            val epsMutable = baseEpisodes.map { ep ->
                val remappedSeries = episodeSeriesRemap[ep.seriesId]
                if (remappedSeries != null && remappedSeries != ep.seriesId) {
                    ep.copy(seriesId = remappedSeries)
                } else ep
            }.toMutableList()

            val episodeIndexByKey = HashMap<String, Int>(epsMutable.size + incomingEpisodes.size * 4 + 32)
            epsMutable.forEachIndexed { idx, ep ->
                episodeIndexByKey["${ep.seriesId}_${ep.seasonNumber}_${ep.episodeNumber}"] = idx
            }

            val seriesWithNewEpisodes = mutableSetOf<String>()
            incomingEpisodes.forEach { (rawSeriesId, epList) ->
                val targetSeriesId = episodeSeriesRemap[rawSeriesId] ?: rawSeriesId
                if (epList.isNotEmpty()) {
                    epList.forEach { rawEp ->
                        val newEp = if (rawEp.seriesId == targetSeriesId) rawEp else rawEp.copy(seriesId = targetSeriesId)
                        val epKey = "${targetSeriesId}_${newEp.seasonNumber}_${newEp.episodeNumber}"
                        val matchIdx = episodeIndexByKey[epKey]
                        if (matchIdx != null && matchIdx in epsMutable.indices) {
                            val existingEp = epsMutable[matchIdx]
                            val (mergedEpSources, addedEpSrc) = mergePlaybackSourcesSafely(
                                existingEp.playbackSources,
                                newEp.playbackSources
                            )
                            if (addedEpSrc) seriesWithNewEpisodes.add(targetSeriesId)
                            epsMutable[matchIdx] = existingEp.copy(
                                streamUrl = existingEp.streamUrl.ifBlank { newEp.streamUrl },
                                playbackSources = mergedEpSources
                            )
                        } else {
                            val insertedIdx = epsMutable.size
                            epsMutable.add(newEp)
                            episodeIndexByKey[epKey] = insertedIdx
                            addedEpisodesCount++
                            seriesWithNewEpisodes.add(targetSeriesId)
                        }
                    }
                }
            }
            finalEpisodes = epsMutable

            if (addedEpisodesCount > 0 || seriesWithNewEpisodes.isNotEmpty()) {
                val episodeCountsBySeries = epsMutable.groupBy { it.seriesId }
                    .mapValues { (_, list) -> list.distinctBy { "${it.seasonNumber}_${it.episodeNumber}" }.size }
                finalCatalog = current.map { s ->
                    val epCount = episodeCountsBySeries[s.id] ?: 0
                    if (s.id in seriesWithNewEpisodes || (s.isSeries && epCount > s.numberOfEpisodes)) {
                        s.copy(
                            numberOfEpisodes = maxOf(s.numberOfEpisodes, epCount),
                            remarks = if (epCount > 0) "$epCount Eps" else s.remarks,
                            newlyAvailableAtMs = nowMs,
                            lastSyncedAtMs = nowMs,
                            updatedAtMs = nowMs
                        )
                    } else s
                }
            }
        }

        val counts = MergeCounts(
            savedNew = savedNew,
            updated = updated,
            duplicates = duplicates,
            addedEpisodes = addedEpisodesCount
        )
        return Triple(finalCatalog, finalEpisodes, counts)
    }

    internal fun deduplicateCatalogSafely(): Int {
        val snapshot = _mediaCatalog.value
        if (snapshot.size <= 1) return 0
        // Build deduplicated snapshot locally so _mediaCatalog is NEVER momentarily wiped to emptyList()
        val (dedupedCatalog, updatedEpisodes, counts) = mergeIntoSnapshotSafely(
            baseCatalog = emptyList(),
            baseEpisodes = _episodesCatalog.value,
            incomingMedia = snapshot,
            incomingEpisodes = emptyMap(),
            includeAdult = true
        )
        _mediaCatalog.value = dedupedCatalog
        if (updatedEpisodes !== _episodesCatalog.value) {
            _episodesCatalog.value = updatedEpisodes
        }
        return counts.duplicates
    }

    fun findAllLanguageVersionsInCatalog(
        media: MediaContent,
        catalog: List<MediaContent> = _mediaCatalog.value
    ): List<com.example.model.PlaybackSourceOption> {
        val targetOrig = normalizeDedupTitleKey(media.originalTitle.ifBlank { media.title })
        val targetDisp = normalizeDedupTitleKey(media.title)
        val matchingRecords = buildList {
            add(media)
            catalog.forEach { cand ->
                if (cand.id == media.id) return@forEach
                if (cand.isSeries != media.isSeries || cand.isAdult != media.isAdult) return@forEach
                val sameTmdb = media.tmdbId > 0L && cand.tmdbId == media.tmdbId
                val candOrig = normalizeDedupTitleKey(cand.originalTitle.ifBlank { cand.title })
                val candDisp = normalizeDedupTitleKey(cand.title)
                val titleMatch = (
                    (targetOrig.length >= 4 || TitleTranslationService.containsCjk(targetOrig)) &&
                        (candOrig == targetOrig || candDisp == targetOrig)
                    ) || (
                    (targetDisp.length >= 4 || TitleTranslationService.containsCjk(targetDisp)) &&
                        (candOrig == targetDisp || candDisp == targetDisp)
                    )
                val yearMatch = areReleaseYearsCompatible(media.releaseYear, cand.releaseYear)
                if (sameTmdb || (titleMatch && yearMatch)) {
                    add(cand)
                }
            }
        }

        val collected = mutableListOf<com.example.model.PlaybackSourceOption>()
        val seenUrls = hashSetOf<String>()

        fun addOption(opt: com.example.model.PlaybackSourceOption) {
            val urlKey = opt.streamUrl.trim().lowercase(Locale.US)
            if (urlKey.isBlank() || urlKey in seenUrls) return
            if (!opt.isAuthorized) return
            seenUrls.add(urlKey)
            collected.add(opt)
        }

        matchingRecords.forEach { cand ->
            val inferredLang = com.example.model.inferVerifiedAudioLanguage(
                cand.originalLanguage,
                cand.narrated,
                cand.narrationLanguage
            )
            if (cand.playbackSources.isNotEmpty()) {
                cand.playbackSources.forEach { src ->
                    val fixedLang = if (src.audioLanguage.isBlank() || src.audioLanguage == "Unknown Language") {
                        inferredLang
                    } else src.audioLanguage
                    addOption(
                        src.copy(
                            audioLanguage = fixedLang,
                            providerName = src.providerName.ifBlank { cand.providerName },
                            providerRecordId = src.providerRecordId.ifBlank { cand.providerId }
                        )
                    )
                }
            } else if (cand.streamUrl.isNotBlank()) {
                addOption(
                    com.example.model.PlaybackSourceOption(
                        sourceName = cand.providerName.ifBlank { "primary" },
                        label = if (cand.isSwahiliNarratedMovie || cand.narrated) {
                            "Swahili Narrated"
                        } else {
                            cand.providerName.ifBlank { "Primary Stream" }
                        },
                        streamUrl = cand.streamUrl,
                        format = cand.streamFormat,
                        isDirectPlayable = true,
                        isAuthorized = true,
                        providerName = cand.providerName,
                        providerRecordId = cand.providerId,
                        audioLanguage = inferredLang
                    )
                )
            }
            cand.audioTracks.forEach { track ->
                if (track.streamUrl.isNotBlank()) {
                    addOption(
                        com.example.model.PlaybackSourceOption(
                            sourceName = "audio_track",
                            label = track.label.ifBlank { track.lang },
                            streamUrl = track.streamUrl,
                            format = cand.streamFormat,
                            isDirectPlayable = true,
                            isAuthorized = true,
                            providerName = cand.providerName,
                            providerRecordId = cand.providerId,
                            audioLanguage = com.example.model.inferVerifiedAudioLanguage(track.lang, false, "")
                        )
                    )
                }
            }
        }

        return com.example.model.rankPlaybackSourcesPreferEnglish(collected)
    }

    /**
     * Classifies catalog freshness strictly separating genuine release dates from import/authorization timestamps.
     * Classic/older films (e.g. 1998, 2012) imported today are classified as NEWLY_AVAILABLE or NEWLY_ADDED —
     * NEVER falsely badged as "New Release".
     */
    fun classifyFreshness(
        media: MediaContent,
        currentYear: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
        nowMs: Long = System.currentTimeMillis()
    ): com.example.model.FreshnessCategory {
        val parsedYear = media.releaseYear.filter { it.isDigit() }.take(4).toIntOrNull()
            ?: media.firstAirDate.take(4).toIntOrNull()
            ?: 0
        val isRecentReleaseYear = parsedYear in (currentYear - 1)..(currentYear + 1)
        if (isRecentReleaseYear) {
            return com.example.model.FreshnessCategory.NEW_RELEASE
        }
        val windowMs = 7L * 24L * 3600L * 1000L
        if (media.newlyAvailableAtMs > 0L && (nowMs - media.newlyAvailableAtMs) <= windowMs) {
            return com.example.model.FreshnessCategory.NEWLY_AVAILABLE
        }
        if (media.lastSyncedAtMs > 0L && (nowMs - media.lastSyncedAtMs) <= windowMs) {
            return com.example.model.FreshnessCategory.NEWLY_ADDED
        }
        return com.example.model.FreshnessCategory.CATALOG
    }

    fun getAvailableLanguages(catalog: List<MediaContent> = _mediaCatalog.value): List<String> {
        val counts = linkedMapOf<String, Int>()
        catalog.filter { it.published && !it.isAdultContent }.forEach { item ->
            item.availableLanguages.forEach { lang ->
                if (lang.isNotBlank() && !lang.equals("Unknown Language", ignoreCase = true)) {
                    counts[lang] = (counts[lang] ?: 0) + 1
                }
            }
        }
        return listOf("All Languages") + counts.entries
            .sortedByDescending { it.value }
            .map { it.key }
    }

    fun filterCatalogByLanguage(
        language: String,
        catalog: List<MediaContent> = _mediaCatalog.value
    ): List<MediaContent> {
        val clean = language.trim()
        if (clean.isBlank() || clean.equals("All", ignoreCase = true) || clean.equals("All Languages", ignoreCase = true)) {
            return catalog
        }
        return catalog.filter { item ->
            item.availableLanguages.any { it.contains(clean, ignoreCase = true) } ||
                item.originalLanguage.contains(clean, ignoreCase = true) ||
                (clean.contains("Swahili", ignoreCase = true) && item.narrated)
        }
    }

    /**
     * Always prefers real TMDB cast records (containing verified `tmdb.org` actor photos)
     * over raw text-only actor strings from upstream VOD feeds.
     */
    internal fun preferRicherCast(
        existingCast: List<CastMember>,
        incomingCast: List<CastMember>
    ): List<CastMember> {
        if (existingCast.isEmpty()) return incomingCast
        if (incomingCast.isEmpty()) return existingCast
        val existingPhotoCount = existingCast.count { it.avatarUrl.contains("tmdb.org", ignoreCase = true) || it.avatarUrl.startsWith("http", ignoreCase = true) }
        val incomingPhotoCount = incomingCast.count { it.avatarUrl.contains("tmdb.org", ignoreCase = true) || it.avatarUrl.startsWith("http", ignoreCase = true) }
        return when {
            incomingPhotoCount > existingPhotoCount -> incomingCast
            existingPhotoCount > incomingPhotoCount -> existingCast
            incomingCast.size > existingCast.size -> incomingCast
            else -> existingCast
        }
    }

    fun rotateMovieCatalogOrder(): Long {
        val nextSeed = System.currentTimeMillis() + Random.Default.nextLong(1L, 10_000L)
        _catalogRotationSeed.value = nextSeed
        return nextSeed
    }

    fun rotateMediaListForSeed(
        items: List<MediaContent>,
        seed: Long = _catalogRotationSeed.value,
        sectionKey: String = "default"
    ): List<MediaContent> {
        if (items.size <= 1 || seed == 0L) return items
        val combinedSeed = seed xor sectionKey.hashCode().toLong()
        return items.shuffled(java.util.Random(combinedSeed))
    }

    fun getRotatingSpotlightMovies(
        catalog: List<MediaContent> = _mediaCatalog.value,
        rotationSeed: Long = _catalogRotationSeed.value,
        limit: Int = 12
    ): List<MediaContent> {
        val candidates = catalog.filter { it.published && !it.isAdultContent }
            .distinctBy { it.id }
        if (candidates.isEmpty()) return emptyList()
        return rotateMediaListForSeed(candidates, rotationSeed, "spotlight").take(limit)
    }

    /**
     * Returns the top [limit] New 2026 Movies from the catalog, strictly excluding any adult content (`!it.isAdultContent`).
     */
    fun getLatest2026NonAdultMovies(limit: Int = 3): List<MediaContent> {
        val nonAdultMovies = _mediaCatalog.value.filter {
            it.published && it.isMovie && !it.isAdultContent
        }
        val movies2026 = nonAdultMovies.filter { it.releaseYear.trim() == "2026" }
        val remaining = nonAdultMovies.filter { it.releaseYear.trim() != "2026" }
            .sortedByDescending { it.releaseYear }
        return (movies2026 + remaining).take(limit)
    }

    fun getMediaById(id: String): MediaContent? {
        return _mediaCatalog.value.find { it.id == id }
    }

    /**
     * Resolves the corresponding Movie or Series [MediaContent] for a non-live playback [LiveChannel].
     * Used when returning from the Watchpage (`PlayerScreen`) so the user is always taken to the
     * Movie/Series Details page of that respective title instead of the Homepage.
     */
    fun resolveMediaForPlaybackChannel(channel: LiveChannel): MediaContent? {
        if (channel.isLiveBroadcast) return null

        // 1. Explicit seriesId on the channel
        if (channel.seriesId.isNotBlank()) {
            getMediaById(channel.seriesId)?.let { return it }
        }

        // 2. Strip known playback prefixes (vod_, ep_, dl_)
        val cleanId = channel.id
            .removePrefix("vod_")
            .removePrefix("ep_")
            .removePrefix("dl_")
            .trim()

        getMediaById(cleanId)?.let { return it }
        getMediaById(channel.id)?.let { return it }

        // 3. Check if cleanId or episodeId matches an episode in episodesCatalog, then find its parent Series
        val epIdCandidate = channel.episodeId.ifBlank { cleanId }
        val matchedEpisode = _episodesCatalog.value.find {
            it.id.equals(epIdCandidate, ignoreCase = true) ||
                it.id.equals(cleanId, ignoreCase = true) ||
                "ep_${it.id}".equals(channel.id, ignoreCase = true)
        }
        if (matchedEpisode != null) {
            getMediaById(matchedEpisode.seriesId)?.let { return it }
        }

        // 4. Match by title or streamUrl against mediaCatalog
        val cleanTitle = channel.name
            .substringBefore(" •")
            .substringBefore(" (")
            .trim()
        _mediaCatalog.value.find { media ->
            media.title.equals(cleanTitle, ignoreCase = true) ||
                (channel.streamUrl.isNotBlank() && media.streamUrl.equals(channel.streamUrl, ignoreCase = true))
        }?.let { return it }

        // 5. Do not fabricate an unrelated first movie on miss — return null so back navigation returns cleanly
        return null
    }

    fun updateSingleEnrichedMedia(enriched: MediaContent) {
        updateEnrichedMediaBatch(listOf(enriched))
    }

    /**
     * Applies a batch of TMDB-enriched items into `_mediaCatalog` in ONE single StateFlow emission,
     * eliminating hundreds of per-item list copies and full-screen Compose recompositions.
     */
    fun updateEnrichedMediaBatch(enrichedItems: List<MediaContent>) {
        if (enrichedItems.isEmpty()) return
        val byId = enrichedItems.associateBy { it.id }
        val current = _mediaCatalog.value
        var changed = false
        var needsDedup = false
        val seenTmdbKeys = HashSet<String>(current.size)
        val mutable = current.map { existing ->
            val replacement = byId[existing.id]
            val item = if (replacement != null && replacement != existing) {
                changed = true
                replacement
            } else {
                existing
            }
            if (item.tmdbId > 0L) {
                val key = "${item.tmdbId}_${item.isSeries}_${item.isAdult}"
                if (!seenTmdbKeys.add(key)) {
                    needsDedup = true
                }
            }
            item
        }
        if (changed) {
            _mediaCatalog.value = mutable
            if (needsDedup) {
                deduplicateCatalogSafely()
            }
        }
    }

    fun getEpisodesForSeries(seriesId: String, seasonNumber: Int? = null): List<EpisodeItem> {
        val seriesEpisodes = _episodesCatalog.value
            .filter { it.seriesId == seriesId && it.published }
            .sortedWith(compareBy<EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
        return if (seasonNumber != null) {
            seriesEpisodes.filter { it.seasonNumber == seasonNumber }
        } else {
            seriesEpisodes
        }
    }

    fun filterByGenreTab(tab: String): List<MediaContent> {
        val all = _mediaCatalog.value.filter { it.published && !it.isAdultContent }
        return when (tab.lowercase()) {
            "all", "popular" -> all.filter { it.featured || it.isTrending }.ifEmpty { all }
            "swahili" -> all.filter { it.narrated || it.narrationLanguage.equals("Swahili", ignoreCase = true) }.ifEmpty { all }
            "series" -> all.filter { it.isSeries }
            "movies" -> all.filter { it.isMovie }
            "kids" -> all.filter {
                it.isKids ||
                        it.genre.contains("kids", ignoreCase = true) ||
                        it.genre.contains("animation", ignoreCase = true) ||
                        it.genre.contains("family", ignoreCase = true) ||
                        it.subGenres.any { g ->
                            g.contains("kids", ignoreCase = true) ||
                                    g.contains("animation", ignoreCase = true) ||
                                    g.contains("family", ignoreCase = true)
                        }
            }.ifEmpty { all }
            else -> all.filter { item ->
                item.genre.contains(tab, ignoreCase = true) ||
                        item.subGenres.any { it.contains(tab, ignoreCase = true) }
            }.ifEmpty { all }
        }
    }

    private val FALLBACK_POSTER_URLS = listOf(
        "https://image.tmdb.org/t/p/w500/ui5Ujx256vAI5JbXzeTGVwMkVhs.jpg",
        "https://image.tmdb.org/t/p/w500/f89U3ADr1oiB1s9GkdPOEpXUk5H.jpg",
        "https://image.tmdb.org/t/p/w500/qJ2tW6WMUDux911r6m7haRef0WH.jpg",
        "https://image.tmdb.org/t/p/w500/udDclJoHjfjb8Ekgsd4FDteOkCU.jpg",
        "https://image.tmdb.org/t/p/w500/8Gxv8gSFCU0XGDykEGv7zR1n2ua.jpg",
        "https://image.tmdb.org/t/p/w500/okJESjE3wqN4qDNFOM8TecUVfHX.jpg"
    )

    private val FALLBACK_BACKDROP_URLS = listOf(
        "https://image.tmdb.org/t/p/original/2meX1nMdScFOoV4370rqHWKmXhY.jpg",
        "https://image.tmdb.org/t/p/original/vuq5EfA9ED9vnxQgEV4zWEAFmKJ.jpg",
        "https://image.tmdb.org/t/p/w780/oYuLEt3zVCKq57qu2F8dT7NIa6f.jpg",
        "https://image.tmdb.org/t/p/w780/hkBaDkMWbLaf8B1lsWsKX7Ew3Xq.jpg",
        "https://image.tmdb.org/t/p/w780/n6bUvigpRFqSwmPp1m2YADdbRBc.jpg",
        "https://image.tmdb.org/t/p/w780/fm6KqXpk3M2HVveHwCrBSSBaO0V.jpg"
    )

    private val FALLBACK_CINEMA_ART_SLUGS: Set<String> = setOf(
        // Squid Game / Never a Thief / Hollywood fallback posters & backdrops that MUST NEVER appear on Midnight (18+) items
        "ui5ujx256vai5jbxzetgvwmkvhs.jpg",
        "f89u3adr1oib1s9gkdpoepxuk5h.jpg",
        "qj2tw6wmudux911r6m7haref0wh.jpg",
        "uddcljohjfjb8ekgsd4fdteokcu.jpg",
        "8gxv8gsfcu0xgdykegv7zr1n2ua.jpg",
        "okjesje3wqn4qdnfom8tecuvfhx.jpg",
        "1qdxDryfktusonkl1od5gc6be0s.jpg".lowercase(Locale.US),
        "osk0j4yedoqxnhijyehgsj2wujm.jpg",
        "yeb6bmygnu6qeqwobvlkg6ea5p.jpg",
        "3sudp791smnequjniprct49pkxe.jpg",
        "rczpdglboopwljy3oam5nupotrc.jpg",
        "q6y0go1tsgesmtfrydojo3demqu.jpg",
        "pb8bm7pdsp6b6ih7qz4drq3pmjk.jpg",
        "3bhkrj58vtu7enysrold1fzdja1.jpg",
        "d5iilfn5s0imszyzbpb8jpifbxd.jpg",
        "velwphvmqeqkcxggneu8ymio52r.jpg",
        "6oom5qyq2yqtmjibnvbkbl9cho6.jpg",
        "2mex1nmdscfoov4370rqhwkmxhy.jpg",
        "vuq5efa9ed9vnxqgev4zweafmkj.jpg",
        "oyulet3zvckq57qu2f8dt7nia6f.jpg",
        "hkbadkmwblaf8b1lswskx7ew3xq.jpg",
        "n6buvigprfqswmpp1m2yaddbrbc.jpg",
        "fm6kqxpk3m2hvvehwcrbssbao0v.jpg"
    )

    private val DEMO_BUNNY_STREAM_IDS: Set<String> = setOf(
        "9d14eb59-d3a0-4b01-9010-ba9bc5492865",
        "9af12e30-1b3f-469f-9bfe-db895030c77a"
    )

    private val FALLBACK_CINEMA_ART_URL_SET: Set<String> = (FALLBACK_POSTER_URLS + FALLBACK_BACKDROP_URLS)
        .map { it.lowercase(Locale.US) }
        .toSet()

    fun isGenericFallbackCinemaArtUrl(url: String): Boolean {
        val clean = url.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return false
        if (clean in FALLBACK_CINEMA_ART_URL_SET) return true
        val fileSlug = clean.substringBefore("?").substringAfterLast("/")
        if (fileSlug.isNotEmpty() && fileSlug in FALLBACK_CINEMA_ART_SLUGS) return true
        if (DEMO_BUNNY_STREAM_IDS.any { clean.contains(it) }) return true
        return false
    }

    fun isMidnightMedia(media: MediaContent): Boolean {
        return media.isAdult ||
            media.id.startsWith("adult_") ||
            media.classification == ContentClassification.MIDNIGHT ||
            media.contentTypeTag.equals("mature_romance", ignoreCase = true) ||
            media.rating.equals("18+", ignoreCase = true)
    }

    /**
     * Resolves artwork for a [MediaContent] item.
     * For Midnight/18+ content, strictly returns ONLY its own real provider poster/backdrop
     * (never substituting Squid Game, Lord of the Rings, or other movies' posters; returns "" so the UI shows the NeliPlay app logo).
     */
    fun resolveMediaImageUrlForContent(
        media: MediaContent,
        isBackdrop: Boolean = false
    ): String {
        val isMidnight = isMidnightMedia(media)
        if (isMidnight && isSeededLocalMidnightId(media.id)) {
            // Seeded local fallback Midnight items have no dedicated official poster — show crisp NeliPlay logo
            return ""
        }
        fun filterMidnightUrl(candidate: String): String {
            val trimmed = candidate.trim()
            if (trimmed.isEmpty()) return ""
            if (isMidnight) {
                if (isGenericFallbackCinemaArtUrl(trimmed)) return ""
                // Unmatched Midnight items (tmdbId <= 0) must never display unrelated TMDB movie posters
                if (media.tmdbId <= 0L && trimmed.contains("image.tmdb.org", ignoreCase = true)) return ""
            }
            return trimmed
        }
        val safePoster = filterMidnightUrl(media.posterUrl)
        val safeBackdrop = filterMidnightUrl(media.backdropUrl)
        val primary = if (isBackdrop) safeBackdrop.ifBlank { safePoster } else safePoster
        val secondary = if (isBackdrop) safePoster else safeBackdrop
        return resolveGuaranteedMediaImageUrl(
            primaryCandidate = primary,
            secondaryCandidate = secondary,
            streamUrl = if (isMidnight) "" else media.streamUrl,
            isBackdrop = isBackdrop,
            allowGenericMovieFallback = !isMidnight
        )
    }

    /**
     * Resolves a poster or thumbnail URL for any Movie, Series, or Adult item.
     * Supports full HTTP/HTTPS URLs, relative TMDB paths (`/abc.jpg`), and BunnyCDN automatic `thumbnail.jpg`.
     * Never substitutes another movie's poster when a title lacks its own artwork — returns `""` so
     * the UI cleanly displays the NeliPlay app logo.
     * When [allowGenericMovieFallback] is `false` (Midnight 18+ items), also strips known mainstream cinema art slugs.
     */
    fun resolveGuaranteedMediaImageUrl(
        primaryCandidate: String,
        secondaryCandidate: String = "",
        streamUrl: String = "",
        isBackdrop: Boolean = false,
        allowGenericMovieFallback: Boolean = true
    ): String {
        fun normalizeSingleUrl(raw: String): String {
            val trimmed = raw.trim().replace("\\/", "/")
            if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return ""
            val lowerTrimmed = trimmed.lowercase(Locale.US)
            if (lowerTrimmed.endsWith("w500null") ||
                lowerTrimmed.endsWith("w780null") ||
                lowerTrimmed.endsWith("originalnull") ||
                lowerTrimmed.endsWith("/null")
            ) {
                return ""
            }
            val normalized = when {
                trimmed.startsWith("http://image.tmdb.org", ignoreCase = true) ->
                    "https://" + trimmed.substring("http://".length)
                trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true) ->
                    trimmed
                trimmed.startsWith("//") ->
                    "https:$trimmed"
                trimmed.startsWith("/") -> {
                    val lower = trimmed.lowercase(Locale.US)
                    if (lower.startsWith("/upload/") || lower.startsWith("/mac/") || lower.startsWith("/pic/")) {
                        HongniuApiService.sanitizeHttpUrl(trimmed)
                    } else {
                        val sizeSegment = if (isBackdrop) "w780" else "w500"
                        "https://image.tmdb.org/t/p/$sizeSegment$trimmed"
                    }
                }
                trimmed.startsWith("upload/", ignoreCase = true) || trimmed.startsWith("mac/", ignoreCase = true) ->
                    HongniuApiService.sanitizeHttpUrl(trimmed)
                else -> ""
            }
            if (!allowGenericMovieFallback && isGenericFallbackCinemaArtUrl(normalized)) {
                return ""
            }
            return normalized
        }

        val normPrimary = normalizeSingleUrl(primaryCandidate)
        if (normPrimary.isNotEmpty()) return normPrimary

        val normSecondary = normalizeSingleUrl(secondaryCandidate)
        if (normSecondary.isNotEmpty()) return normSecondary

        val cleanStream = streamUrl.trim()
        val isDemoBunnyStream = DEMO_BUNNY_STREAM_IDS.any { cleanStream.contains(it, ignoreCase = true) }
        if (cleanStream.contains("b-cdn.net", ignoreCase = true) && !isDemoBunnyStream) {
            val baseDir = cleanStream.substringBefore("?").substringBeforeLast("/")
            if (baseDir.startsWith("http", ignoreCase = true)) {
                return "$baseDir/thumbnail.jpg"
            }
        }

        val ytThumb = com.example.player.NeliEmbedPlayerHelper.buildYoutubeThumbnailUrl(cleanStream)
        if (ytThumb.isNotEmpty()) {
            return ytThumb
        }

        return ""
    }

    fun resolveFallbackCinemaArtUrl(
        seedKey: String = "",
        isBackdrop: Boolean = false
    ): String {
        // Never substitute another movie's poster — empty string triggers clean NeliPlay app logo placeholder
        return ""
    }

    private val ADULT_SUBSTRING_KEYWORDS = listOf(
        "adult",
        "adults",
        "18+",
        "18 plus",
        "xxx",
        "x video",
        "x videos",
        "xvideo",
        "xvideos",
        "x-video",
        "x-rated",
        "xrated",
        "porn",
        "porno",
        "pornography",
        "xnxx",
        "erotic",
        "erotica",
        "nsfw",
        "uncensored",
        "explicit",
        "hentai",
        "hardcore",
        "softcore",
        "redlight",
        "wakubwa",
        "ngono"
    )

    private val ADULT_TOKEN_SPLIT_REGEX = Regex("[\\s,/|•_-]+")

    /**
     * Recognizes all Adult names, aliases, and search terms such as:
     * "X", "xxx", "X video", "xvideos", "porn", "porno", "18+", "adult", "adults", "erotic", etc.
     */
    fun isAdultKeywordOrQuery(raw: String): Boolean {
        if (raw.isEmpty()) return false
        val clean = raw.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return false
        if (clean == "x") return true
        // Check standalone word "x" (e.g., "x video", "x movies", "x rated")
        if (clean.contains('x')) {
            val tokens = clean.split(ADULT_TOKEN_SPLIT_REGEX)
            if (tokens.any { it == "x" }) return true
        }
        return ADULT_SUBSTRING_KEYWORDS.any { clean.contains(it) }
    }

    /**
     * Extracts the specific genre or category of an Adult item (e.g., "X Video", "XXX", "Porn",
     * "Erotic Romance", "Sensual Drama", "Amateur", etc.) while preserving custom Firebase genres/categories.
     */
    fun extractAdultPrimaryGenreOrCategory(media: MediaContent): String {
        val genericAdultMeta = setOf(
            "adult",
            "adults",
            "adults 18+",
            "18+",
            "x",
            "all",
            "popular",
            "featured",
            "movies",
            "movie"
        )
        val candidates = buildList {
            media.genre.split(",", "/", "|", "•").forEach { part ->
                val clean = part.trim()
                if (clean.isNotEmpty()) add(clean)
            }
            media.subGenres.forEach { sub ->
                sub.split(",", "/", "|", "•").forEach { part ->
                    val clean = part.trim()
                    if (clean.isNotEmpty()) add(clean)
                }
            }
        }
        val specific = candidates.firstOrNull { c ->
            c.lowercase(Locale.US) !in genericAdultMeta
        }
        return specific ?: candidates.firstOrNull() ?: "Adults 18+"
    }

    /**
     * Returns all distinct Adult genres and categories from the catalog (including Firebase adult data)
     * so users can filter and browse Adult content by genre and category.
     */
    fun getAdultGenreAndCategoryFilters(catalog: List<MediaContent> = _mediaCatalog.value): List<String> {
        val adults = getAdultContentCatalog(catalog)
        val categories = LinkedHashSet<String>()
        categories.add("All")

        val genericMeta = setOf("adult", "adults", "18+", "all", "popular", "movies", "movie")
        adults.forEach { item ->
            val primary = extractAdultPrimaryGenreOrCategory(item)
            if (primary.isNotBlank() && primary.lowercase(Locale.US) !in genericMeta) {
                categories.add(primary)
            }
            item.subGenres.forEach { sub ->
                val clean = sub.trim()
                if (clean.isNotBlank() &&
                    clean.lowercase(Locale.US) !in genericMeta &&
                    !clean.equals("Adults 18+", ignoreCase = true) &&
                    !clean.equals("X", ignoreCase = true)
                ) {
                    categories.add(clean)
                }
            }
        }
        // Ensure standard adult aliases/categories are always available for quick filtering
        listOf("Mature Drama", "Erotic Romance", "Sensual Drama", "Midnight Series").forEach { std ->
            if (categories.none { it.equals(std, ignoreCase = true) }) {
                categories.add(std)
            }
        }
        return categories.toList()
    }

    /**
     * Organizes and groups Adult (18+) items by their Firebase genres and categories
     * (e.g., "X Video", "XXX", "Porn", "Erotic Romance", "Sensual Drama", etc.).
     */
    fun getAdultsGroupedByGenreAndCategory(
        catalog: List<MediaContent> = _mediaCatalog.value,
        selectedAdultCategory: String = "All"
    ): List<Pair<String, List<MediaContent>>> {
        val adults = getAdultContentCatalog(catalog)
        if (adults.isEmpty()) return emptyList()

        val filteredAdults = if (selectedAdultCategory.equals("All", ignoreCase = true)) {
            adults
        } else {
            adults.filter { item ->
                item.genre.equals(selectedAdultCategory, ignoreCase = true) ||
                    extractAdultPrimaryGenreOrCategory(item).equals(selectedAdultCategory, ignoreCase = true) ||
                    item.subGenres.any { it.equals(selectedAdultCategory, ignoreCase = true) || it.contains(selectedAdultCategory, ignoreCase = true) } ||
                    (isAdultKeywordOrQuery(selectedAdultCategory) && item.isAdultContent)
            }
        }
        if (filteredAdults.isEmpty()) return emptyList()

        // Group primarily by each adult item's primary genre/category
        val grouped = linkedMapOf<String, MutableList<MediaContent>>()
        for (item in filteredAdults) {
            val primaryCat = if (!selectedAdultCategory.equals("All", ignoreCase = true)) {
                selectedAdultCategory
            } else {
                extractAdultPrimaryGenreOrCategory(item)
            }
            val key = grouped.keys.firstOrNull { it.equals(primaryCat, ignoreCase = true) } ?: primaryCat
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }

        // Also include secondary category shelves when "All" is selected so multi-category Firebase adult data is browsable by all its categories
        if (selectedAdultCategory.equals("All", ignoreCase = true)) {
            val skipTags = setOf("adult", "adults", "adults 18+", "18+", "x", "all", "popular", "movies", "movie")
            for (item in filteredAdults) {
                for (sub in item.subGenres) {
                    val cleanSub = sub.trim()
                    if (cleanSub.isEmpty() || cleanSub.lowercase(Locale.US) in skipTags) continue
                    val existingKey = grouped.keys.firstOrNull { it.equals(cleanSub, ignoreCase = true) }
                    val targetKey = existingKey ?: cleanSub
                    val list = grouped.getOrPut(targetKey) { mutableListOf() }
                    if (list.none { it.id == item.id }) {
                        list.add(item)
                    }
                }
            }
        }

        return grouped.entries
            .filter { it.value.isNotEmpty() }
            .map { it.key to it.value.toList() }
    }

    /**
     * Comprehensive search matcher for Movies, Series, and Adults:
     * Matches title, originalTitle, genre, all subGenres/categories, synopsis, narrationLanguage,
     * and all Adult aliases ("X", "xxx", "X video", "porn", "18+", "adult", "erotic", etc.).
     */
    fun matchesMediaSearch(
        item: MediaContent,
        searchQuery: String,
        selectedCategory: String = "All"
    ): Boolean {
        val q = searchQuery.trim()
        val isAdultQuery = isAdultKeywordOrQuery(q)

        val matchesQuery = q.isEmpty() ||
            item.title.contains(q, ignoreCase = true) ||
            item.originalTitle.contains(q, ignoreCase = true) ||
            item.primaryGenre.contains(q, ignoreCase = true) ||
            item.genre.contains(q, ignoreCase = true) ||
            item.subGenres.any { it.contains(q, ignoreCase = true) } ||
            item.synopsis.contains(q, ignoreCase = true) ||
            item.narrationLanguage.contains(q, ignoreCase = true) ||
            (isAdultQuery && item.isAdultContent)

        val matchesCat = when {
            selectedCategory.equals("All", ignoreCase = true) -> true
            selectedCategory.equals("Movies", ignoreCase = true) -> item.isMovie && !item.isAdultContent
            selectedCategory.equals("Series", ignoreCase = true) -> item.isSeries && !item.isAdultContent
            selectedCategory.equals("Adults", ignoreCase = true) ||
                isAdultKeywordOrQuery(selectedCategory) -> item.isAdultContent
            selectedCategory.equals("Swahili", ignoreCase = true) -> item.narrated
            else -> item.primaryGenre.contains(selectedCategory, ignoreCase = true) ||
                item.genre.contains(selectedCategory, ignoreCase = true) ||
                item.subGenres.any { it.contains(selectedCategory, ignoreCase = true) }
        }

        return matchesQuery && matchesCat
    }

    /**
     * Extracts ONLY the FIRST real genre of a movie/media item so a movie with multiple genres
     * (e.g. Action, Animation, Drama) is placed exclusively under its first genre ("Action")
     * and is never duplicated across other genre rows.
     */
    fun extractPrimaryGenre(media: MediaContent): String {
        if (media.type.equals("adult", ignoreCase = true)) {
            return extractAdultPrimaryGenreOrCategory(media)
        }
        val excludedMetaTags = setOf(
            "popular",
            "movies",
            "movie",
            "series",
            "tv_show",
            "swahili",
            "all",
            "featured",
            "trending"
        )
        val rawCandidates = buildList {
            media.genre.split(",", "/", "|", "•").forEach { part ->
                val clean = part.trim()
                if (clean.isNotEmpty()) add(clean)
            }
            media.subGenres.forEach { sub ->
                sub.split(",", "/", "|", "•").forEach { part ->
                    val clean = part.trim()
                    if (clean.isNotEmpty()) add(clean)
                }
            }
        }
        val firstGenre = rawCandidates.firstOrNull { candidate ->
            candidate.lowercase(Locale.US) !in excludedMetaTags
        }
        return firstGenre ?: media.genre.trim().ifEmpty { "Action" }
    }

    /**
     * Returns all published Adult (18+) items with guaranteed non-blank poster and thumbnail URLs.
     */
    fun getAdultContentCatalog(catalog: List<MediaContent> = _mediaCatalog.value): List<MediaContent> {
        return catalog
            .filter {
                it.published &&
                    it.isAdult &&
                    it.classification != ContentClassification.EXCLUDED &&
                    it.classification != ContentClassification.REVIEW_REQUIRED
            }
            .distinctBy { it.id }
            .map { item ->
                val resolvedPoster = resolveMediaImageUrlForContent(item, isBackdrop = false)
                val resolvedBackdrop = resolveMediaImageUrlForContent(item, isBackdrop = true)
                item.copy(
                    posterUrl = resolvedPoster,
                    backdropUrl = resolvedBackdrop
                )
            }
    }

    /**
     * Alias for [getMoviesGroupedByPrimaryGenreOnly] used by Discovery tab to group movies strictly by their 1st genre only.
     */
    fun getMoviesStrictlyByFirstGenre(
        catalog: List<MediaContent> = _mediaCatalog.value,
        rotationSeed: Long = 0L
    ): List<Pair<String, List<MediaContent>>> = getMoviesGroupedByPrimaryGenreOnly(catalog, rotationSeed)

    /**
     * Groups Movies strictly by their FIRST genre only (`extractPrimaryGenre`) so that each movie
     * appears in AT MOST ONE genre row and is NEVER duplicated across multiple genres.
     * Example: If Movie A has genres ["Action", "Animation", "Drama"], it is placed ONLY in "Action".
     */
    fun getMoviesGroupedByPrimaryGenreOnly(
        catalog: List<MediaContent> = _mediaCatalog.value,
        rotationSeed: Long = 0L
    ): List<Pair<String, List<MediaContent>>> {
        val publishedMovies = catalog.filter { it.published && it.isMovie && !it.isAdult }
        if (publishedMovies.isEmpty()) return emptyList()

        val assignedMovieIds = mutableSetOf<String>()
        val genreMap = linkedMapOf<String, MutableList<MediaContent>>()

        for (movie in publishedMovies) {
            if (!assignedMovieIds.add(movie.id)) continue
            val firstGenre = extractPrimaryGenre(movie)
            val canonicalKey = genreMap.keys.firstOrNull { it.equals(firstGenre, ignoreCase = true) } ?: firstGenre
            val bucket = genreMap.getOrPut(canonicalKey) { mutableListOf() }
            bucket.add(movie)
        }

        val priorityOrder = listOf(
            "Action",
            "Action & Adventure",
            "Crime",
            "Thriller",
            "Drama",
            "Sci-Fi",
            "Science Fiction",
            "Mystery",
            "Adventure",
            "Comedy",
            "Horror",
            "Animation",
            "Family",
            "Romance"
        )

        val sortedGenres = genreMap.entries.sortedWith(
            compareBy<Map.Entry<String, MutableList<MediaContent>>> { entry ->
                val idx = priorityOrder.indexOfFirst { it.equals(entry.key, ignoreCase = true) }
                if (idx >= 0) idx else 100
            }.thenByDescending { it.value.size }
        )

        return sortedGenres.mapNotNull { (genreName, items) ->
            if (items.isNotEmpty()) {
                val ordered = if (rotationSeed != 0L) {
                    rotateMediaListForSeed(items, rotationSeed, "genre_$genreName")
                } else {
                    items
                }
                genreName to ordered
            } else null
        }
    }

    /**
     * Groups available non-adult Movies (and optional Series) strictly by their FIRST genre only
     * so no item is ever duplicated across multiple genre rows.
     */
    fun getMediaGroupedByGenre(catalog: List<MediaContent> = _mediaCatalog.value): List<Pair<String, List<MediaContent>>> {
        val published = catalog.filter { it.published && !it.isAdult }
        if (published.isEmpty()) return emptyList()

        val assignedMediaIds = mutableSetOf<String>()
        val genreMap = linkedMapOf<String, MutableList<MediaContent>>()

        for (media in published) {
            if (!assignedMediaIds.add(media.id)) continue
            val firstGenre = extractPrimaryGenre(media)
            val canonicalKey = genreMap.keys.firstOrNull { it.equals(firstGenre, ignoreCase = true) } ?: firstGenre
            val bucket = genreMap.getOrPut(canonicalKey) { mutableListOf() }
            bucket.add(media)
        }

        val priorityOrder = listOf(
            "Action",
            "Action & Adventure",
            "Crime",
            "Thriller",
            "Drama",
            "Mystery",
            "Sci-Fi",
            "Science Fiction",
            "Adventure",
            "Comedy",
            "Horror",
            "Animation",
            "Family"
        )

        val sortedGenres = genreMap.entries.sortedWith(
            compareBy<Map.Entry<String, MutableList<MediaContent>>> { entry ->
                val idx = priorityOrder.indexOfFirst { it.equals(entry.key, ignoreCase = true) }
                if (idx >= 0) idx else 100
            }.thenByDescending { it.value.size }
        )

        return sortedGenres.mapNotNull { (genreName, items) ->
            if (items.isNotEmpty()) genreName to items else null
        }
    }

    fun getComingSoon(): List<MediaContent> =
        _mediaCatalog.value.filter { it.isComingSoon }.ifEmpty { _mediaCatalog.value.take(4) }

    fun getBestForKids(): List<MediaContent> =
        _mediaCatalog.value.filter { it.isKids }.ifEmpty { _mediaCatalog.value.takeLast(3) }

    fun getRelatedMedia(currentId: String, currentGenre: String = ""): List<MediaContent> {
        val currentItem = _mediaCatalog.value.find { it.id == currentId }
        val targetGenre = currentGenre.ifBlank { currentItem?.genre.orEmpty() }
        val candidates = _mediaCatalog.value.filter { it.published && it.id != currentId && !it.isAdultContent }
        return candidates.sortedWith(
            compareByDescending<MediaContent> { item ->
                targetGenre.isNotBlank() &&
                    (item.genre.equals(targetGenre, ignoreCase = true) ||
                        item.subGenres.any { it.equals(targetGenre, ignoreCase = true) })
            }.thenByDescending { item ->
                currentItem != null && item.narrated == currentItem.narrated
            }.thenByDescending { item ->
                item.featured || item.isTrending
            }
        ).distinctBy { item ->
            when {
                item.tmdbId > 0L -> "tmdb_${item.tmdbId}_${item.isSeries}"
                else -> {
                    val norm = normalizeDedupTitleKey(item.title)
                    if (norm.isNotBlank()) "${norm}_${item.releaseYear}_${item.isSeries}" else item.id
                }
            }
        }.take(10)
    }

    // Production mode: no fake downloads pre-seeded
    fun defaultDownloadsSeed(): List<DownloadedItemEntity> = emptyList()

    /**
     * Compatibility entry point: Movies & Series are now strictly sourced from `movie.json` and `series.json`
     * with TMDB API enrichment (never overwritten or dropped by Firebase).
     */
    suspend fun syncFromFirebaseEndpoint(
        databaseUrl: String = DEFAULT_DATABASE_URL,
        apiKey: String = "",
        projectId: String = DEFAULT_PROJECT_ID,
        forceRefresh: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        catalogSyncMutex.withLock {
            try {
                enrichAllCatalogItemsWithTmdb()
                _hasSyncedRealFirebaseMovies.value = true
                _firebaseSyncStatus.value =
                    "Neliplay Catalog • ${_mediaCatalog.value.size} Titles Ready"
                Result.success(_mediaCatalog.value.size)
            } catch (e: Exception) {
                _firebaseSyncStatus.value = "Neliplay Catalog Ready"
                Result.failure(e)
            }
        }
    }

    /**
     * Fast batched Chinese-to-English title & cached synopsis translator for incoming items.
     */
    private suspend fun translateItemListTitlesToEnglish(
        items: List<MediaContent>,
        context: Context? = null
    ): List<MediaContent> {
        val preCached = items.map { applyCachedEnglishFields(it) }
        val cjkTitles = preCached.mapNotNull { item ->
            item.title.takeIf { TitleTranslationService.containsCjk(it) }
        }.distinct()
        val translatedMap = if (cjkTitles.isNotEmpty()) {
            TitleTranslationService.translateTitlesBatchToEnglish(cjkTitles, context)
        } else emptyMap()
        return preCached.map { item ->
            val eng = translatedMap[item.title.trim()]
            if (!eng.isNullOrBlank() && !TitleTranslationService.containsCjk(eng)) {
                item.copy(
                    title = eng,
                    originalTitle = item.originalTitle.ifBlank { item.title }
                )
            } else {
                item
            }
        }
    }

    /**
     * Automatically translates all remaining Chinese/CJK titles AND top synopses in `_mediaCatalog`
     * into crisp English persisted on disk, updating the UI live as each batch finishes.
     */
    suspend fun translateCatalogCjkTitlesToEnglish(
        context: Context? = null,
        targetIds: Set<String>? = null
    ) = coroutineScope {
        try {
            if (context != null) TitleTranslationService.initPersistentCache(context)
            // 1. Immediately apply already-persisted English titles & synopses from disk cache
            val beforeCache = _mediaCatalog.value
            val withDiskCache = beforeCache.map { applyCachedEnglishFields(it) }
            if (withDiskCache != beforeCache) {
                _mediaCatalog.value = withDiskCache
            }

            val snapshot = withDiskCache.filter { item ->
                (targetIds == null || item.id in targetIds) && TitleTranslationService.containsCjk(item.title)
            }
            // Accumulate title translations across larger batches (80 items) so UI doesn't recompose every 12 titles
            val accumulatedTitles = linkedMapOf<String, String>()
            for (group in snapshot.chunked(48)) {
                val jobs = group.chunked(16).map { subBatch ->
                    async(Dispatchers.IO) {
                        val rawTitles = subBatch.map { it.title }.distinct()
                        TitleTranslationService.translateTitlesBatchToEnglish(rawTitles, context)
                    }
                }
                jobs.forEach { accumulatedTitles.putAll(it.await()) }
                if (accumulatedTitles.size >= 80) {
                    applyTranslatedTitlesMap(accumulatedTitles)
                    accumulatedTitles.clear()
                }
            }
            if (accumulatedTitles.isNotEmpty()) {
                applyTranslatedTitlesMap(accumulatedTitles)
            }

            // 2. Translate top 20 CJK synopses and apply in ONE single emission (instead of 9 separate full-catalog emissions)
            val synopsisCandidates = _mediaCatalog.value.filter { item ->
                (targetIds == null || item.id in targetIds) &&
                    item.synopsis.isNotBlank() &&
                    TitleTranslationService.containsCjk(item.synopsis)
            }.take(20)

            val translatedSynById = linkedMapOf<String, String>()
            for (batch in synopsisCandidates.chunked(5)) {
                val synJobs = batch.map { item ->
                    async(Dispatchers.IO) {
                        val engSyn = TitleTranslationService.translateSynopsisToEnglish(item.synopsis, context)
                        if (engSyn.isNotBlank() && !TitleTranslationService.containsCjk(engSyn)) {
                            item.id to engSyn
                        } else null
                    }
                }
                synJobs.mapNotNull { it.await() }.forEach { (id, syn) ->
                    translatedSynById[id] = syn
                }
            }
            if (translatedSynById.isNotEmpty()) {
                _mediaCatalog.value = _mediaCatalog.value.map { item ->
                    val engSyn = translatedSynById[item.id]
                    if (engSyn != null) item.copy(synopsis = engSyn) else item
                }
            }
            deduplicateCatalogSafely()
        } catch (_: Exception) {
        }
    }

    private fun applyTranslatedTitlesMap(mergedMap: Map<String, String>) {
        if (mergedMap.isEmpty()) return
        var anyChanged = false
        val updatedList = _mediaCatalog.value.map { item ->
            val eng = mergedMap[item.title.trim()]
            if (!eng.isNullOrBlank() && !TitleTranslationService.containsCjk(eng)) {
                anyChanged = true
                item.copy(
                    title = eng,
                    originalTitle = item.originalTitle.ifBlank { item.title }
                )
            } else {
                item
            }
        }
        if (anyChanged) {
            _mediaCatalog.value = updatedList
        }
    }

    private val isProgressiveTmdbEnriching = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Gently enriches top visible non-adult catalog items missing an official `image.tmdb.org` poster
     * in batched background steps (capped at 60 items, 1 UI update per batch, no eager unopened-series
     * episode scraping) so the app stays fast, lightweight, and 60fps on every Android device.
     */
    fun launchProgressiveFullCatalogTmdbPosterSync(context: Context?) {
        if (!TmdbRepository.isTmdbProxyConfigured()) return
        if (!isProgressiveTmdbEnriching.compareAndSet(false, true)) return
        val appCtx = context?.applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Let Home screen settle for 5 seconds before running progressive TMDB background enrichment
                kotlinx.coroutines.delay(5_000L)
                enrichAllCatalogItemsWithTmdb(maxItems = 40, gentleBatchDelayMs = 1_500L, contextToPersist = appCtx)
            } finally {
                isProgressiveTmdbEnriching.set(false)
            }
        }
    }

    private fun persistTmdbPosterCache(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences("neli_tmdb_poster_cache_v2", Context.MODE_PRIVATE)
            val json = org.json.JSONObject()
            _mediaCatalog.value
                .filter { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                .take(400)
                .forEach { item ->
                    val key = item.providerId.ifBlank { item.id }
                    json.put(key, "${item.posterUrl}|${item.backdropUrl}|${item.tmdbId}")
                }
            prefs.edit().putString("posters_blob", json.toString()).apply()
        }
    }

    private suspend fun enrichAllCatalogItemsWithTmdb(
        maxItems: Int = 24,
        gentleBatchDelayMs: Long = 0L,
        contextToPersist: Context? = null
    ) = coroutineScope {
        try {
            if (!TmdbRepository.isTmdbProxyConfigured()) return@coroutineScope
            val candidates = _mediaCatalog.value
                .filter { item ->
                    !item.isAdult && item.published && (
                        item.tmdbMatchStatus != com.example.model.TmdbMatchStatus.MATCHED ||
                            item.tmdbId <= 0L ||
                            !item.posterUrl.contains("image.tmdb.org", ignoreCase = true)
                        )
                }
                .sortedWith(
                    compareByDescending<MediaContent> { !it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                        .thenByDescending { it.hasPlayableStream }
                        .thenByDescending { it.isMovie && !it.isSeries }
                        .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
                )
                .take(maxItems.coerceAtMost(60))

            var totalUpdated = 0
            // Accumulate into larger 18-item UI emissions so background poster enrichment NEVER triggers rapid recomposition storms
            val pendingUiBatch = mutableListOf<MediaContent>()
            for (batch in candidates.chunked(6)) {
                // Yield immediately to user interactive search so TMDB search gets 100% network & CPU priority
                while (TmdbRepository.isInteractiveSearchActive.get()) {
                    kotlinx.coroutines.delay(250L)
                }
                val jobs = batch.map { item ->
                    async(Dispatchers.IO) {
                        val enriched = runCatching {
                            TmdbRepository.enrichMediaContent(item, translateSynopsis = false)
                        }.getOrDefault(item)
                        if (enriched != item) enriched else null
                    }
                }
                val batchUpdated = jobs.mapNotNull { it.await() }
                if (batchUpdated.isNotEmpty()) {
                    pendingUiBatch.addAll(batchUpdated)
                    totalUpdated += batchUpdated.size
                }
                if (pendingUiBatch.size >= 18) {
                    updateEnrichedMediaBatch(pendingUiBatch.toList())
                    pendingUiBatch.clear()
                }
                if (gentleBatchDelayMs > 0L) {
                    kotlinx.coroutines.delay(gentleBatchDelayMs)
                }
            }
            if (pendingUiBatch.isNotEmpty()) {
                updateEnrichedMediaBatch(pendingUiBatch.toList())
                pendingUiBatch.clear()
            }
            if (contextToPersist != null && totalUpdated > 0) {
                persistTmdbPosterCache(contextToPersist)
                saveDiskCatalogSnapshot(contextToPersist, force = true)
                prefetchTopCatalogPostersToDisk(contextToPersist, maxPosters = 24, force = false)
            }
        } catch (_: Exception) {
        }
    }

    private fun extractProjectIdFromUrl(url: String): String {
        if (url.contains("/projects/")) {
            return url.substringAfter("/projects/").substringBefore("/")
        }
        if (url.contains(".firebaseio.com")) {
            return url.substringAfter("://")
                .substringBefore(".firebaseio.com")
                .removeSuffix("-default-rtdb")
        }
        return ""
    }

    private suspend fun syncFromCloudFirestore(projectId: String, apiKey: String): Result<Int> = coroutineScope {
        try {
            val baseFirestoreUrl = "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents"
            val keyParam = if (apiKey.isNotEmpty()) "&key=$apiKey" else ""

            // VOD collections only — Live TV streams and CDN tokens stay strictly in code + streamzone.fun (not Firebase)
            val moviesDeferred = async { fetchUrlText("$baseFirestoreUrl/movies?pageSize=300$keyParam") }
            val seriesDeferred = async { fetchUrlText("$baseFirestoreUrl/series?pageSize=200$keyParam") }
            val adultsDeferred = async { fetchUrlText("$baseFirestoreUrl/adults?pageSize=200$keyParam") }
            val adultSingularDeferred = async { fetchUrlText("$baseFirestoreUrl/adult?pageSize=200$keyParam") }
            val episodesDeferred = async { fetchUrlText("$baseFirestoreUrl/episodes?pageSize=300$keyParam") }

            val totalSynced = parseFirestoreCollections(
                moviesJson = moviesDeferred.await(),
                seriesJson = seriesDeferred.await(),
                episodesJson = episodesDeferred.await(),
                tvChannelsJson = null,
                adultsJson = adultsDeferred.await() ?: adultSingularDeferred.await()
            )
            Result.success(totalSynced)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Parses Firestore `config/azam_token` (either as a single document `{"fields": ...}` or a collection `{"documents": [...]}`).
     * Expiration dates (`exp`) are ignored/removed because Azam TV tokens are free and non-expiring.
     */
    fun parseFirestoreCdnTokenDocs(collectionOrDocJson: String?): Boolean {
        if (collectionOrDocJson.isNullOrBlank()) return false
        return try {
            val root = JSONObject(collectionOrDocJson)
            val docList = mutableListOf<JSONObject>()
            val docsArray = root.optJSONArray("documents")
            if (docsArray != null) {
                for (i in 0 until docsArray.length()) {
                    docsArray.optJSONObject(i)?.let { docList.add(it) }
                }
            } else if (root.has("fields")) {
                docList.add(root)
            }

            var updatedAny = false
            for (doc in docList) {
                val fields = doc.optJSONObject("fields") ?: continue
                val tokenVal = fields.fsString("token").ifEmpty { fields.fsString("cdntoken") }.trim()
                val cdnHostVal = fields.fsString("cdnHost", ChannelRepository.AZAM_CDN_HOST).trim()
                val sourceVal = fields.fsString("source", ChannelRepository.AZAM_CDN_SOURCE)
                val endpointUrl = fields.fsString("tokenEndpointUrl").ifEmpty { fields.fsString("apiUrl") }

                if (tokenVal.isNotBlank()) {
                    val tokenJson = JSONObject().apply {
                        put("token", tokenVal)
                        put("cdnHost", cdnHostVal)
                        put("source", sourceVal)
                        if (endpointUrl.isNotBlank()) {
                            put("tokenEndpointUrl", endpointUrl)
                        }
                    }
                    if (ChannelRepository.updateCdnAuthorizationToken(tokenJson.toString())) {
                        updatedAny = true
                    }
                }
                if (endpointUrl.startsWith("http", ignoreCase = true)) {
                    fetchUrlText(endpointUrl, forceRefresh = true)?.let { responseText ->
                        if (ChannelRepository.updateCdnAuthorizationToken(responseText, isAuthoritativeTokenApi = true)) {
                            updatedAny = true
                        }
                    }
                }
            }
            updatedAny
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Quickly fetches and applies the latest Azam TV CDN token from Firebase (Realtime Database `/cdn_token`, `/azam_token`,
     * `/config/azam_token`, Cloud Firestore `config/azam_token`, and `tokenEndpointUrl` `https://streamzone.fun/api/cdn-token`).
     */
    suspend fun syncCdnTokenFromFirebase(
        databaseUrl: String = DEFAULT_DATABASE_URL,
        apiKey: String = "",
        projectId: String = DEFAULT_PROJECT_ID
    ): Boolean = withContext(Dispatchers.IO) {
        tokenSyncMutex.withLock {
            return@withLock try {
                // Live streams & CDN tokens live strictly in code + streamzone.fun (no Firebase reads)
                val snapshot = StreamZoneBackendClient.syncBackendState(forceFreshToken = false)
                snapshot.tokenInfo.token.isNotBlank() || snapshot.channels.isNotEmpty()
            } catch (_: Exception) {
                false
            }
        }
    }

    /**
     * Synchronously refreshes the live CDN token (`https://streamzone.fun/api/cdn-token`)
     * and backup channels (`https://streamzone.fun/api/channels`) on a background I/O thread
     * so ExoPlayer's DataSource or error handler can immediately retry with a fresh token.
     */
    fun refreshLiveCdnTokenAndBackupBlocking(forceRefresh: Boolean = true): Boolean {
        var updated = false
        try {
            val tokenUrl = com.example.player.TokenManager.buildTokenApiUrl(
                baseUrl = ChannelRepository.AZAM_TOKEN_ENDPOINT_URL,
                forceRefresh = forceRefresh,
                excludeProvider = com.example.player.TokenManager.getActiveExcludedProvider()
            )
            fetchUrlText(tokenUrl, forceRefresh = forceRefresh)?.let { tokenBody ->
                if (tokenBody.contains("token", ignoreCase = true) || tokenBody.trim().startsWith("eyJ")) {
                    if (ChannelRepository.updateCdnAuthorizationToken(tokenBody, isAuthoritativeTokenApi = true)) {
                        updated = true
                    }
                }
            }
        } catch (_: Exception) {
        }
        try {
            if (forceRefresh || ChannelRepository.getCachedBackupApiChannels().isEmpty()) {
                fetchUrlText(ChannelRepository.CHANNELS_BACKUP_API_URL, forceRefresh = forceRefresh)?.let { channelsBody ->
                    if (ChannelRepository.parseBackupChannelsApiPayload(channelsBody).isNotEmpty()) {
                        updated = true
                    }
                }
            }
        } catch (_: Exception) {
        }
        return updated
    }

    /**
     * Fetches and merges all Live TV channels from the NeliTv App Server
     * (`https://nelitv.online/baynithalex/api/channels`, with automatic fallback to
     * `https://nelitv.online/api/v1/content` and `https://nelitv.online/baynithalex/api/app`).
     */
    suspend fun syncChannelsFromBackupApi(
        apiUrl: String = ChannelRepository.CHANNELS_BACKUP_API_URL
    ): List<LiveChannel> = withContext(Dispatchers.IO) {
        val candidates = listOf(
            apiUrl,
            ChannelRepository.NELITV_CONTENT_API_URL,
            ChannelRepository.NELITV_APP_SYNC_URL
        ).distinct()
        for (endpoint in candidates) {
            try {
                val json = fetchUrlText(endpoint, forceRefresh = true) ?: continue
                val parsed = ChannelRepository.parseBackupChannelsApiPayload(json)
                if (parsed.isNotEmpty()) {
                    return@withContext parsed
                }
            } catch (_: Exception) {
            }
        }
        emptyList()
    }

    private suspend fun syncFromRealtimeDatabase(cleanUrl: String, apiKey: String): Result<Int> = coroutineScope {
        try {
            val authQuery = if (apiKey.isNotBlank()) "?auth=$apiKey" else ""
            val rootEndpoint = if (cleanUrl.endsWith(".json")) {
                "$cleanUrl$authQuery"
            } else {
                "$cleanUrl/.json$authQuery"
            }

            val rootJson = fetchUrlText(rootEndpoint)
            if (!rootJson.isNullOrBlank() && rootJson.trim().startsWith("{")) {
                val count = parseFirebaseJsonPayload(rootJson)
                return@coroutineScope Result.success(count)
            }

            // Live TV channels, streams, and CDN tokens are managed strictly in code + streamzone.fun (not Firebase).
            Result.success(0)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchUrlText(urlStr: String, forceRefresh: Boolean = false): String? {
        val now = System.currentTimeMillis()
        val cached = edgeResponseCache[urlStr]
        if (!forceRefresh && cached != null && (now - cached.timestampMs) <= EDGE_CACHE_TTL_MS) {
            return cached.body
        }
        return try {
            val effectiveUrl = com.example.player.NeliLocalStreamEngine.appendNeliTvApiKeyIfNeeded(urlStr)
            val reqBuilder = Request.Builder()
                .url(effectiveUrl)
                .header("Accept", "application/json, text/plain, */*")
                .header("Connection", "keep-alive")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                )
            if (effectiveUrl.contains("nelitv.online", ignoreCase = true)) {
                reqBuilder.header("Referer", "${ChannelRepository.NELITV_SERVER_BASE_URL}/")
                reqBuilder.header("Origin", ChannelRepository.NELITV_SERVER_BASE_URL)
                val neliApiKey = com.example.player.NeliLocalStreamEngine.getConfiguredNeliTvApiKey()
                if (neliApiKey.isNotEmpty()) {
                    reqBuilder.header("X-API-Key", neliApiKey)
                    reqBuilder.header("Authorization", "Bearer $neliApiKey")
                }
            } else if (effectiveUrl.contains("streamzone.fun", ignoreCase = true)) {
                reqBuilder.header("Referer", "https://streamzone.fun/")
                reqBuilder.header("Origin", "https://streamzone.fun")
            }
            val request = reqBuilder.get().build()
            highScaleHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val text = response.body?.string()
                    if (!text.isNullOrBlank()) {
                        edgeResponseCache[urlStr] = CachedEdgePayload(text, now)
                    }
                    text
                } else {
                    cached?.body
                }
            }
        } catch (_: Exception) {
            cached?.body
        }
    }

    /**
     * Parses REST v1 JSON responses (`{"documents": [...]}`) for
     * `movies`, `series`, `episodes`, and `tvChannels`.
     */
    fun parseFirestoreCollections(
        moviesJson: String? = null,
        seriesJson: String? = null,
        episodesJson: String? = null,
        tvChannelsJson: String? = null,
        adultsJson: String? = null
    ): Int {
        val parsedMedia = mutableListOf<MediaContent>()
        val parsedEpisodes = mutableListOf<EpisodeItem>()
        val parsedChannels = mutableListOf<LiveChannel>()

        if (!episodesJson.isNullOrBlank()) {
            val docs = JSONObject(episodesJson).optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    parseFirestoreEpisodeDoc(doc)?.let { parsedEpisodes.add(it) }
                }
            }
        }

        if (parsedEpisodes.isNotEmpty()) {
            _episodesCatalog.value = parsedEpisodes + initialProductionEpisodes.filter { def ->
                parsedEpisodes.none { it.id == def.id }
            }
        }

        if (!moviesJson.isNullOrBlank()) {
            val docs = JSONObject(moviesJson).optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    parseFirestoreMovieDoc(doc, forceAdult = false)?.let { parsedMedia.add(it) }
                }
            }
        }

        if (!adultsJson.isNullOrBlank()) {
            val docs = JSONObject(adultsJson).optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    parseFirestoreMovieDoc(doc, forceAdult = true)?.let { parsedMedia.add(it) }
                }
            }
        }

        if (!seriesJson.isNullOrBlank()) {
            val docs = JSONObject(seriesJson).optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    parseFirestoreSeriesDoc(doc)?.let { parsedMedia.add(it) }
                }
            }
        }

        if (!tvChannelsJson.isNullOrBlank()) {
            val docs = JSONObject(tvChannelsJson).optJSONArray("documents")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val doc = docs.optJSONObject(i) ?: continue
                    parseFirestoreTvChannelDoc(doc)?.let { parsedChannels.add(it) }
                }
            }
        }

        if (parsedMedia.isNotEmpty()) {
            val enrichedMedia = parsedMedia.map { media ->
                if (media.isSeries && media.streamUrl.isBlank()) {
                    val firstEp = _episodesCatalog.value.firstOrNull { it.seriesId == media.id }
                    if (firstEp != null) {
                        media.copy(
                            streamUrl = firstEp.streamUrl,
                            streamFormat = if (firstEp.playbackType.equals("mp4", true)) "mp4" else "hls"
                        )
                    } else media
                } else media
            }
            mergeProviderRecordsSafely(
                incomingMedia = enrichedMedia,
                incomingEpisodes = parsedEpisodes.groupBy { it.seriesId },
                includeAdult = true
            )
        }

        if (parsedChannels.isNotEmpty()) {
            ChannelRepository.mergeFirebaseChannelsWithAzamPriority(parsedChannels)
        }

        return parsedMedia.size + parsedEpisodes.size + parsedChannels.size
    }

    private fun parseFirestoreMovieDoc(doc: JSONObject, forceAdult: Boolean = false): MediaContent? {
        val fields = doc.optJSONObject("fields") ?: return null
        val docId = doc.optString("name", "").substringAfterLast("/")
        val id = fields.fsString("id").ifEmpty { docId }
        val title = fields.fsString("title").ifEmpty { fields.fsString("name") }
        val rawYtId = fields.fsString("youtubeVideoId")
            .ifEmpty { fields.fsString("ytVideoId") }
            .ifEmpty { fields.fsString("ytId") }
            .ifEmpty { fields.fsString("videoId") }
            .trim()
        val rawYtUrl = fields.fsString("youtubeUrl")
            .ifEmpty { fields.fsString("ytUrl") }
            .ifEmpty { fields.fsString("youtubeLink") }
            .trim()
        val rawPlaybackType = fields.fsString("playbackType")
            .ifEmpty { fields.fsString("streamFormat") }
            .ifEmpty { fields.fsString("sourceType") }
            .ifEmpty { fields.fsString("playerType") }
            .trim()
        val rawStreamUrl = fields.fsString("streamUrl")
            .ifEmpty { fields.fsString("playbackUrl") }
            .ifEmpty { fields.fsString("videoUrl") }
            .ifEmpty { fields.fsString("url") }
            .ifEmpty { fields.fsString("embedUrl") }
            .ifEmpty { rawYtUrl }
            .ifEmpty { rawYtId }
            .trim()
        val rawDownloadUrl = fields.fsString("downloadUrl").trim()
        val published = fields.fsBoolean("published", true)
        if (!published || title.isEmpty() || rawStreamUrl.isEmpty()) return null

        val isYoutube = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliSource(
            streamUrl = rawStreamUrl,
            youtubeVideoId = rawYtId,
            youtubeUrl = rawYtUrl,
            playbackType = rawPlaybackType
        )
        val resolvedYtId = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId(
                rawYtId.ifBlank { rawYtUrl }.ifBlank { rawStreamUrl }
            )
        } else {
            ""
        }
        val effectiveStreamUrl = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(
                streamUrl = rawStreamUrl,
                youtubeVideoId = resolvedYtId,
                youtubeUrl = rawYtUrl
            )
        } else {
            rawStreamUrl
        }
        val effectiveYoutubeUrl = when {
            rawYtUrl.isNotBlank() -> rawYtUrl
            isYoutube && com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(rawStreamUrl) -> rawStreamUrl
            resolvedYtId.isNotBlank() -> "https://www.youtube.com/watch?v=$resolvedYtId"
            else -> ""
        }
        val channelAttribution = fields.fsString("channelName")
            .ifEmpty { fields.fsString("channelTitle") }
            .ifEmpty { fields.fsString("youtubeChannel") }
            .ifEmpty { fields.fsString("author") }
            .ifEmpty { fields.fsString("creator") }
            .trim()

        val rawGenres = buildList {
            addAll(fields.fsStringList("genres"))
            addAll(fields.fsStringList("categories"))
            addAll(fields.fsStringList("tags"))
            val singleGenre = fields.fsString("genre")
            if (singleGenre.isNotBlank()) add(singleGenre)
            val singleCategory = fields.fsString("category").ifEmpty { fields.fsString("subCategory") }
            if (singleCategory.isNotBlank()) add(singleCategory)
        }.flatMap { it.split(",", "/", "|") }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val isAdultDoc = forceAdult ||
            fields.fsBoolean("adult", false) ||
            fields.fsBoolean("isAdult", false) ||
            isAdultKeywordOrQuery(fields.fsString("type")) ||
            isAdultKeywordOrQuery(fields.fsString("category")) ||
            isAdultKeywordOrQuery(fields.fsString("genre")) ||
            rawGenres.any { isAdultKeywordOrQuery(it) }

        val effectiveGenres = rawGenres.ifEmpty {
            if (isAdultDoc) listOf("Mature Drama", "Erotic Romance", "Adults 18+") else listOf("Action")
        }

        // Preserve the real first genre/category from Firebase (even for Adult items!) so Adult items are organized by their genres & categories
        val primaryGenre = if (isAdultDoc) {
            effectiveGenres.firstOrNull {
                !it.equals("adult", ignoreCase = true) &&
                    !it.equals("adults", ignoreCase = true) &&
                    !it.equals("18+", ignoreCase = true)
            } ?: effectiveGenres.firstOrNull() ?: "Adults 18+"
        } else {
            effectiveGenres.firstOrNull() ?: "Action"
        }

        val narrated = fields.fsBoolean("narrated", false)
        val narrationLanguage = fields.fsString("narrationLanguage")
        val runtime = fields.fsInt("runtime", 120)
        val ratingVal = fields.fsDouble("rating", 8.0)
        val featured = fields.fsBoolean("featured", false)
        val year = fields.fsInt("year", 2025)

        val rawPosterCandidate = fields.fsString("posterPath")
            .ifEmpty { fields.fsString("posterUrl") }
            .ifEmpty { fields.fsString("poster") }
            .ifEmpty { fields.fsString("thumbnailUrl") }
            .ifEmpty { fields.fsString("thumbnail") }
            .ifEmpty { fields.fsString("thumb") }
            .ifEmpty { fields.fsString("imageUrl") }
            .ifEmpty { fields.fsString("image") }
            .ifEmpty { fields.fsString("coverUrl") }
            .ifEmpty { fields.fsString("cover") }
            .ifEmpty { fields.fsString("stillPath") }

        val rawBackdropCandidate = fields.fsString("backdropPath")
            .ifEmpty { fields.fsString("backdropUrl") }
            .ifEmpty { fields.fsString("thumbnailUrl") }
            .ifEmpty { fields.fsString("thumbnail") }
            .ifEmpty { rawPosterCandidate }

        val thumbResolveSource = effectiveYoutubeUrl.ifBlank { effectiveStreamUrl }
        val posterPath = resolveGuaranteedMediaImageUrl(
            primaryCandidate = rawPosterCandidate,
            secondaryCandidate = rawBackdropCandidate,
            streamUrl = thumbResolveSource,
            isBackdrop = false,
            allowGenericMovieFallback = !isAdultDoc
        )
        val backdropPath = resolveGuaranteedMediaImageUrl(
            primaryCandidate = rawBackdropCandidate,
            secondaryCandidate = posterPath,
            streamUrl = thumbResolveSource,
            isBackdrop = true,
            allowGenericMovieFallback = !isAdultDoc
        )

        val isEmbedUrl = isYoutube ||
            rawPlaybackType.equals("embedded", ignoreCase = true) ||
            rawPlaybackType.equals("embed", ignoreCase = true) ||
            effectiveStreamUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true)

        val format = when {
            isEmbedUrl -> "embedded"
            effectiveStreamUrl.substringBefore("?").endsWith(".mp4", ignoreCase = true) -> "mp4"
            effectiveStreamUrl.contains(".mpd", ignoreCase = true) -> "dash"
            else -> "hls"
        }

        // YouTube-embedded movies must NEVER have downloads enabled unless explicitly allowed in Studio.
        val explicitAllowDownload = fields.fsBooleanOrNull("allowDownload")
            ?: fields.fsBooleanOrNull("downloadAllowed")
            ?: fields.fsBooleanOrNull("isDownloadAllowed")
        val explicitDownloadEnabled = fields.fsBooleanOrNull("downloadEnabled")
        val resolvedDownloadEnabled = if (isYoutube) {
            (explicitAllowDownload == true) || (explicitDownloadEnabled == true && explicitAllowDownload != false)
        } else {
            explicitAllowDownload ?: explicitDownloadEnabled ?: true
        }

        val subGenres = buildList {
            if (featured && !isAdultDoc) add("Popular")
            add(primaryGenre)
            addAll(effectiveGenres)
            if (isAdultDoc) {
                add("Adults 18+")
                add("Mature Drama")
                add("Erotic Romance")
                add("Sensual Drama")
                add("18+")
            } else {
                add("Movies")
            }
            if (narrated && narrationLanguage.isNotBlank()) add(narrationLanguage)
        }.distinct()

        return MediaContent(
            id = id,
            title = title,
            originalTitle = fields.fsString("originalTitle"),
            originalLanguage = fields.fsString("originalLanguage", "en"),
            type = if (isAdultDoc) "adult" else "movie",
            posterUrl = posterPath,
            backdropUrl = backdropPath,
            streamUrl = effectiveStreamUrl,
            streamFormat = format,
            genre = primaryGenre,
            subGenres = subGenres,
            duration = formatRuntimeMinutes(runtime),
            rating = if (isAdultDoc) "18+" else String.format(Locale.US, "%.1f", ratingVal),
            production = fields.fsStringList("productionCountries").joinToString(" • ").ifEmpty { if (isAdultDoc) "18+ Cinema" else "Movies" },
            synopsis = fields.fsString("overview", "Watch $title streaming in HD on Nelitv."),
            cast = parseFirestoreCastList(
                fields = fields,
                mediaId = id,
                title = title,
                primaryGenre = primaryGenre,
                narrated = narrated,
                narrationLanguage = narrationLanguage,
                posterUrl = posterPath,
                backdropUrl = backdropPath
            ),
            isTrending = featured && !isAdultDoc,
            isKids = !isAdultDoc && rawGenres.any { it.contains("kid", true) || it.contains("animation", true) || it.contains("family", true) },
            releaseYear = year.toString(),
            narrated = narrated,
            narrationLanguage = narrationLanguage,
            downloadEnabled = resolvedDownloadEnabled,
            featured = featured,
            published = published,
            runtimeMinutes = runtime,
            tmdbId = fields.fsLong("tmdbId", 0L),
            viewsCount = fields.fsLong("viewsCount", 0L),
            voteCount = fields.fsLong("voteCount", 0L),
            watchlistsCount = fields.fsLong("watchlistsCount", 0L),
            productionCountries = fields.fsStringList("productionCountries"),
            downloadUrl = rawDownloadUrl.ifBlank { effectiveStreamUrl },
            allowDownload = resolvedDownloadEnabled,
            youtubeVideoId = resolvedYtId,
            youtubeUrl = effectiveYoutubeUrl,
            channelName = channelAttribution,
            qualityUrls = parseFirestoreQualityUrls(fields)
        )
    }

    private fun parseFirestoreQualityUrls(fields: JSONObject): Map<String, String> {
        val result = linkedMapOf<String, String>()
        listOf("qualityUrls", "qualities").forEach { fieldName ->
            val mapFields = fields.optJSONObject(fieldName)
                ?.optJSONObject("mapValue")
                ?.optJSONObject("fields")
            if (mapFields != null) {
                val keys = mapFields.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val url = mapFields.fsString(key).trim()
                    if (url.isNotBlank()) {
                        result[key] = url
                    }
                }
            }
        }
        listOf(
            "360p" to listOf("url_360p", "url360p"),
            "480p" to listOf("url_480p", "url480p"),
            "720p" to listOf("url_720p", "url720p"),
            "1080p" to listOf("url_1080p", "url1080p")
        ).forEach { (key, candidates) ->
            if (!result.containsKey(key)) {
                val matched = candidates.firstNotNullOfOrNull { f -> fields.fsString(f).trim().takeIf { it.isNotEmpty() } }
                if (matched != null) {
                    result[key] = matched
                }
            }
        }
        return result
    }

    private fun parseFirestoreSeriesDoc(doc: JSONObject): MediaContent? {
        val fields = doc.optJSONObject("fields") ?: return null
        val docId = doc.optString("name", "").substringAfterLast("/")
        val id = fields.fsString("id").ifEmpty { docId }
        val name = fields.fsString("name").ifEmpty { fields.fsString("title") }
        val published = fields.fsBoolean("published", true)
        if (!published || name.isEmpty()) return null

        val genres = fields.fsStringList("genres").ifEmpty { listOf("Series") }
        val primaryGenre = genres.firstOrNull() ?: "Series"
        val featured = fields.fsBoolean("featured", false)
        val narrated = fields.fsBoolean("narrated", true)
        val narrationLanguage = fields.fsString("narrationLanguage", "Swahili")
        val ratingVal = fields.fsDouble("rating", 8.5)
        val numSeasons = fields.fsInt("numberOfSeasons", 1)
        val numEpisodes = fields.fsInt("numberOfEpisodes", 1)
        val year = fields.fsInt("year", 2025)
        val posterPath = fields.fsString("posterPath")
        val backdropPath = fields.fsString("backdropPath").ifEmpty { posterPath }

        val seasonsList = mutableListOf<SeriesSeason>()
        val seasonsArray = fields.optJSONObject("seasons")
            ?.optJSONObject("arrayValue")
            ?.optJSONArray("values")
        if (seasonsArray != null) {
            for (i in 0 until seasonsArray.length()) {
                val mapFields = seasonsArray.optJSONObject(i)
                    ?.optJSONObject("mapValue")
                    ?.optJSONObject("fields") ?: continue
                seasonsList.add(
                    SeriesSeason(
                        seasonNumber = mapFields.fsInt("seasonNumber", i + 1),
                        name = mapFields.fsString("name", "Season ${i + 1}"),
                        episodeCount = mapFields.fsInt("episodeCount", 1),
                        airDate = mapFields.fsString("airDate"),
                        overview = mapFields.fsString("overview"),
                        posterPath = mapFields.fsString("posterPath", posterPath)
                    )
                )
            }
        }

        val matchingEp = _episodesCatalog.value.firstOrNull { it.seriesId == id }
        val fallbackStream = matchingEp?.streamUrl
            ?: "https://vz-1bb50f2e-8ea.b-cdn.net/9af12e30-1b3f-469f-9bfe-db895030c77a/playlist.m3u8"

        return MediaContent(
            id = id,
            title = name,
            originalTitle = fields.fsString("originalName"),
            originalLanguage = fields.fsString("originalLanguage", "en"),
            type = "series",
            posterUrl = posterPath,
            backdropUrl = backdropPath,
            streamUrl = fields.fsString("streamUrl").ifEmpty { fallbackStream },
            streamFormat = "hls",
            genre = primaryGenre,
            subGenres = buildList {
                if (featured) add("Popular")
                addAll(genres)
                add("Series")
                if (narrated && narrationLanguage.isNotBlank()) add(narrationLanguage)
            },
            duration = "$numSeasons Seasons • $numEpisodes Eps",
            rating = String.format(Locale.US, "%.1f", ratingVal),
            synopsis = fields.fsString("overview", "Watch $name all seasons on Neli TV."),
            cast = parseFirestoreCastList(
                fields = fields,
                mediaId = id,
                title = name,
                primaryGenre = primaryGenre,
                narrated = narrated,
                narrationLanguage = narrationLanguage,
                posterUrl = posterPath,
                backdropUrl = backdropPath
            ),
            isTrending = featured,
            releaseYear = year.toString(),
            narrated = narrated,
            narrationLanguage = narrationLanguage,
            featured = featured,
            published = published,
            tmdbId = fields.fsLong("tmdbId", 0L),
            viewsCount = fields.fsLong("viewsCount", 0L),
            voteCount = fields.fsLong("voteCount", 0L),
            watchlistsCount = fields.fsLong("watchlistsCount", 0L),
            numberOfSeasons = numSeasons,
            numberOfEpisodes = numEpisodes,
            firstAirDate = fields.fsString("firstAirDate"),
            lastAirDate = fields.fsString("lastAirDate"),
            seasons = seasonsList
        )
    }

    private fun parseFirestoreEpisodeDoc(doc: JSONObject): EpisodeItem? {
        val fields = doc.optJSONObject("fields") ?: return null
        val docId = doc.optString("name", "").substringAfterLast("/")
        val id = fields.fsString("id").ifEmpty { docId }
        val seriesId = fields.fsString("seriesId")
        val name = fields.fsString("name")
        val rawYtId = fields.fsString("youtubeVideoId")
            .ifEmpty { fields.fsString("ytVideoId") }
            .ifEmpty { fields.fsString("ytId") }
            .ifEmpty { fields.fsString("videoId") }
            .trim()
        val rawYtUrl = fields.fsString("youtubeUrl")
            .ifEmpty { fields.fsString("ytUrl") }
            .ifEmpty { fields.fsString("youtubeLink") }
            .trim()
        val rawPlaybackType = fields.fsString("playbackType", "m3u8")
            .ifEmpty { fields.fsString("streamFormat") }
            .trim()
        val rawStreamUrl = fields.fsString("streamUrl")
            .ifEmpty { fields.fsString("playbackUrl") }
            .ifEmpty { fields.fsString("videoUrl") }
            .ifEmpty { fields.fsString("url") }
            .ifEmpty { fields.fsString("embedUrl") }
            .ifEmpty { rawYtUrl }
            .ifEmpty { rawYtId }
            .trim()
        val rawDownloadUrl = fields.fsString("downloadUrl").trim()
        val published = fields.fsBoolean("published", true)
        if (!published || seriesId.isEmpty() || rawStreamUrl.isEmpty()) return null

        val isYoutube = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliSource(
            streamUrl = rawStreamUrl,
            youtubeVideoId = rawYtId,
            youtubeUrl = rawYtUrl,
            playbackType = rawPlaybackType
        )
        val resolvedYtId = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId(
                rawYtId.ifBlank { rawYtUrl }.ifBlank { rawStreamUrl }
            )
        } else {
            ""
        }
        val effectiveStreamUrl = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(
                streamUrl = rawStreamUrl,
                youtubeVideoId = resolvedYtId,
                youtubeUrl = rawYtUrl
            )
        } else {
            rawStreamUrl
        }
        val effectivePlaybackType = when {
            isYoutube || rawPlaybackType.equals("embedded", true) || rawPlaybackType.equals("embed", true) ||
                effectiveStreamUrl.contains("baynith-tv.base44.app/embed", true) -> "embedded"
            else -> rawPlaybackType
        }
        val explicitAllowDownload = fields.fsBooleanOrNull("allowDownload")
            ?: fields.fsBooleanOrNull("downloadAllowed")
            ?: fields.fsBooleanOrNull("isDownloadAllowed")
        val explicitDownloadEnabled = fields.fsBooleanOrNull("downloadEnabled")
        val resolvedDownloadEnabled = if (isYoutube) {
            (explicitAllowDownload == true) || (explicitDownloadEnabled == true && explicitAllowDownload != false)
        } else {
            explicitAllowDownload ?: explicitDownloadEnabled ?: true
        }
        val channelAttribution = fields.fsString("channelName")
            .ifEmpty { fields.fsString("channelTitle") }
            .ifEmpty { fields.fsString("youtubeChannel") }
            .trim()

        val rawStill = fields.fsString("stillPath")
            .ifEmpty { if (resolvedYtId.isNotBlank()) com.example.player.NeliEmbedPlayerHelper.buildYoutubeThumbnailUrl(resolvedYtId) else "" }

        return EpisodeItem(
            id = id,
            seriesId = seriesId,
            seasonNumber = fields.fsInt("seasonNumber", 1),
            episodeNumber = fields.fsInt("episodeNumber", 1),
            name = name.ifEmpty { "Episode ${fields.fsInt("episodeNumber", 1)}" },
            overview = fields.fsString("overview"),
            stillPath = rawStill,
            streamUrl = effectiveStreamUrl,
            playbackType = effectivePlaybackType,
            runtime = fields.fsInt("runtime", 45),
            airDate = fields.fsString("airDate"),
            narrated = fields.fsBoolean("narrated", false),
            narrationLanguage = fields.fsString("narrationLanguage"),
            downloadEnabled = resolvedDownloadEnabled,
            published = published,
            viewsCount = fields.fsLong("viewsCount", 0L),
            downloadUrl = rawDownloadUrl.ifBlank { effectiveStreamUrl },
            allowDownload = resolvedDownloadEnabled,
            youtubeVideoId = resolvedYtId,
            youtubeUrl = rawYtUrl.ifBlank { if (isYoutube) rawStreamUrl else "" },
            channelName = channelAttribution,
            qualityUrls = parseFirestoreQualityUrls(fields)
        )
    }

    private fun parseFirestoreTvChannelDoc(doc: JSONObject): LiveChannel? {
        val fields = doc.optJSONObject("fields") ?: return null
        val docId = doc.optString("name", "").substringAfterLast("/")
        val id = fields.fsString("id").ifEmpty { docId }
        val name = fields.fsString("name")
        val rawUrl = fields.fsString("streamUrl")
        val enabled = fields.fsBoolean("enabled", true)
        val published = fields.fsBoolean("published", true)
        if (!enabled || !published || name.isEmpty() || rawUrl.isEmpty()) return null

        val isYtOrEmbed = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(rawUrl) ||
            rawUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true) ||
            fields.fsString("streamFormat").equals("embedded", ignoreCase = true)
        val normalizedUrl = if (isYtOrEmbed) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(streamUrl = rawUrl)
        } else {
            ChannelRepository.normalizeDashStreamUrl(rawUrl)
        }
        val category = fields.fsString("category", "Entertainment")
        val country = fields.fsString("country", "")
        val featured = fields.fsBoolean("featured", false)
        val logo = extractFirestoreChannelLogo(fields)

        val categoriesList = buildList {
            addAll(fields.fsStringList("categories").map { it.lowercase() })
            if (category.isNotBlank()) add(category.lowercase())
            if (country.equals("Tanzania", ignoreCase = true)) {
                add("tanzania")
            }
        }.distinct()

        val isMp4 = !isYtOrEmbed && normalizedUrl.substringBefore("?").endsWith(".mp4", ignoreCase = true)
        val isDash = !isYtOrEmbed && !isMp4 && (
            normalizedUrl.contains(".mpd", ignoreCase = true) ||
                normalizedUrl.contains("/live/eds/", ignoreCase = true)
            )
        val isYtEmbed = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(rawUrl) ||
            normalizedUrl.contains("/embed-neli/", ignoreCase = true)
        val fsClearKeys = mutableMapOf<String, String>()
        val directColonKey = fields.fsString("clearKey").ifEmpty { fields.fsString("drmKey") }.trim()
        if (directColonKey.contains(":")) {
            val kId = directColonKey.substringBefore(":").trim()
            val kVal = directColonKey.substringAfter(":").trim()
            if (kId.isNotEmpty() && kVal.isNotEmpty()) fsClearKeys[kId] = kVal
        } else {
            val kId = fields.fsString("clearKeyId").ifEmpty { fields.fsString("kid") }.trim()
            val kVal = fields.fsString("clearKey").ifEmpty { fields.fsString("key") }.trim()
            if (kId.isNotEmpty() && kVal.isNotEmpty()) fsClearKeys[kId] = kVal
        }
        val clearKeysMapFields = fields.optJSONObject("clearKeys")
            ?.optJSONObject("mapValue")
            ?.optJSONObject("fields")
        if (clearKeysMapFields != null) {
            val keysIter = clearKeysMapFields.keys()
            while (keysIter.hasNext()) {
                val k = keysIter.next()
                val v = clearKeysMapFields.fsString(k).trim()
                if (k.isNotBlank() && v.isNotBlank()) fsClearKeys[k] = v
            }
        }

        val provisionalChannel = LiveChannel(
            id = id,
            name = name,
            description = if (country.isNotBlank()) "$category • $country" else category,
            streamUrl = normalizedUrl,
            streamFormat = when {
                isYtOrEmbed -> "embedded"
                isMp4 -> "mp4"
                isDash -> "dash"
                else -> "hls"
            },
            thumbnailUrl = logo,
            categories = categoriesList,
            language = if (country.equals("Tanzania", ignoreCase = true)) "sw" else "en",
            encryptionType = if (!isYtOrEmbed && (fsClearKeys.isNotEmpty() || isDash)) "clearkey" else "none",
            clearKeys = fsClearKeys,
            isLiveBroadcast = fields.fsBoolean("isLive", true),
            country = country,
            featured = featured,
            enabled = enabled,
            published = published,
            embeddedHtml = if (isYtEmbed) com.example.player.NeliEmbedPlayerHelper.buildNeliEmbedHtml(normalizedUrl) else "",
            allowPip = !isYtEmbed,
            isYoutubeEmbedded = isYtEmbed
        )
        val resolvedKeys = ChannelRepository.resolveClearKeysForChannel(provisionalChannel)
        return provisionalChannel.copy(
            clearKeys = resolvedKeys,
            encryptionType = if (resolvedKeys.isNotEmpty()) "clearkey" else provisionalChannel.encryptionType,
            thumbnailUrl = ChannelRepository.resolveGuaranteedChannelLogoUrl(provisionalChannel)
        )
    }

    private fun JSONObject.fsString(key: String, default: String = ""): String {
        val field = optJSONObject(key) ?: return default
        return field.optString("stringValue", default)
    }

    private fun JSONObject.fsBoolean(key: String, default: Boolean = false): Boolean {
        val field = optJSONObject(key) ?: return default
        return if (field.has("booleanValue")) field.optBoolean("booleanValue", default) else default
    }

    private fun JSONObject.fsBooleanOrNull(key: String): Boolean? {
        val field = optJSONObject(key) ?: return null
        return if (field.has("booleanValue")) field.optBoolean("booleanValue") else null
    }

    private fun JSONObject.fsInt(key: String, default: Int = 0): Int {
        val field = optJSONObject(key) ?: return default
        if (field.has("integerValue")) {
            return field.optString("integerValue", default.toString()).toIntOrNull() ?: default
        }
        if (field.has("doubleValue")) {
            return field.optDouble("doubleValue", default.toDouble()).toInt()
        }
        return default
    }

    private fun JSONObject.fsLong(key: String, default: Long = 0L): Long {
        val field = optJSONObject(key) ?: return default
        if (field.has("integerValue")) {
            return field.optString("integerValue", default.toString()).toLongOrNull() ?: default
        }
        return default
    }

    private fun JSONObject.fsDouble(key: String, default: Double = 0.0): Double {
        val field = optJSONObject(key) ?: return default
        if (field.has("doubleValue")) {
            return field.optDouble("doubleValue", default)
        }
        if (field.has("integerValue")) {
            return field.optString("integerValue", default.toString()).toDoubleOrNull() ?: default
        }
        return default
    }

    private fun JSONObject.fsStringList(key: String): List<String> {
        val values = optJSONObject(key)
            ?.optJSONObject("arrayValue")
            ?.optJSONArray("values") ?: return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until values.length()) {
            val str = values.optJSONObject(i)?.optString("stringValue", "")?.trim().orEmpty()
            if (str.isNotEmpty()) result.add(str)
        }
        return result
    }

    private fun parseFirestoreCastList(
        fields: JSONObject,
        mediaId: String,
        title: String,
        primaryGenre: String,
        narrated: Boolean,
        narrationLanguage: String,
        posterUrl: String,
        backdropUrl: String
    ): List<CastMember> {
        val parsed = mutableListOf<CastMember>()
        val castArray = fields.optJSONObject("cast")
            ?.optJSONObject("arrayValue")
            ?.optJSONArray("values")
            ?: fields.optJSONObject("actors")
                ?.optJSONObject("arrayValue")
                ?.optJSONArray("values")

        if (castArray != null) {
            for (i in 0 until castArray.length()) {
                val itemObj = castArray.optJSONObject(i) ?: continue
                val mapFields = itemObj.optJSONObject("mapValue")?.optJSONObject("fields")
                if (mapFields != null) {
                    val actorName = mapFields.fsString("name").ifEmpty { mapFields.fsString("actor") }
                    if (actorName.isNotBlank()) {
                        parsed.add(
                            CastMember(
                                id = "${mediaId}_cast_$i",
                                name = actorName,
                                role = mapFields.fsString("character", mapFields.fsString("role", "Lead Cast")),
                                avatarUrl = mapFields.fsString("profilePath", mapFields.fsString("avatarUrl", posterUrl))
                            )
                        )
                    }
                } else {
                    val strName = itemObj.optString("stringValue", "").trim()
                    if (strName.isNotEmpty()) {
                        parsed.add(
                            CastMember(
                                id = "${mediaId}_cast_$i",
                                name = strName,
                                role = "Starring",
                                avatarUrl = posterUrl
                            )
                        )
                    }
                }
            }
        }

        if (parsed.isNotEmpty()) return parsed

        val directorName = fields.fsString("director").ifBlank { "$primaryGenre Ensemble" }
        val countryLead = fields.fsStringList("productionCountries").firstOrNull() ?: "International"
        return buildList {
            add(
                CastMember(
                    id = "${mediaId}_lead_1",
                    name = "$title Lead Cast",
                    role = "Main Protagonist",
                    avatarUrl = posterUrl
                )
            )
            add(
                CastMember(
                    id = "${mediaId}_lead_2",
                    name = directorName,
                    role = "Director & Featured Star",
                    avatarUrl = backdropUrl.ifBlank { posterUrl }
                )
            )
            if (narrated && narrationLanguage.isNotBlank()) {
                add(
                    CastMember(
                        id = "${mediaId}_narrator",
                        name = "$narrationLanguage Cinema Narrator",
                        role = "Voice Narration ($narrationLanguage)",
                        avatarUrl = posterUrl
                    )
                )
            } else {
                add(
                    CastMember(
                        id = "${mediaId}_lead_3",
                        name = "$countryLead Cinema Cast",
                        role = "Supporting Cast",
                        avatarUrl = backdropUrl.ifBlank { posterUrl }
                    )
                )
            }
        }
    }

    private fun formatRuntimeMinutes(minutes: Int): String {
        if (minutes <= 0) return "2h 00m"
        val hrs = minutes / 60
        val mins = minutes % 60
        return if (hrs > 0) "${hrs}h ${mins.toString().padStart(2, '0')}m" else "${mins}m"
    }

    fun parseFirebaseJsonPayload(jsonStr: String): Int {
        val root = JSONObject(jsonStr)
        val parsedMedia = mutableListOf<MediaContent>()
        val parsedEpisodes = mutableListOf<EpisodeItem>()
        val parsedChannels = mutableListOf<LiveChannel>()

        if (root.has("token") && root.optString("token").isNotBlank()) {
            ChannelRepository.updateCdnAuthorizationToken(root.toString())
        } else {
            listOf("cdnToken", "cdn_token", "cdn_auth", "azamToken").forEach { tokenKey ->
                root.optJSONObject(tokenKey)?.let { tokenObj ->
                    ChannelRepository.updateCdnAuthorizationToken(tokenObj.toString())
                }
            }
        }

        listOf("movies", "series", "adults", "adult", "xxx", "xvideos", "porn", "content", "items").forEach { key ->
            if (root.has(key)) {
                val node = root.get(key)
                val defaultType = when (key.lowercase(Locale.US)) {
                    "series" -> "series"
                    "adults", "adult", "xxx", "xvideos", "porn" -> "adult"
                    else -> "movie"
                }
                extractMediaNodes(node, defaultType = defaultType, out = parsedMedia)
            }
        }

        if (root.has("episodes")) {
            extractEpisodeNodes(root.get("episodes"), parsedEpisodes)
        }

        listOf("tvChannels", "channels", "live_streams", "live_tv", "livetv", "tv").forEach { key ->
            if (root.has(key)) {
                val node = root.get(key)
                extractLiveChannelNodes(node, out = parsedChannels)
            }
        }

        if (parsedMedia.isNotEmpty() || parsedEpisodes.isNotEmpty()) {
            mergeProviderRecordsSafely(
                incomingMedia = parsedMedia,
                incomingEpisodes = parsedEpisodes.groupBy { it.seriesId },
                includeAdult = true
            )
        }

        if (parsedChannels.isNotEmpty()) {
            ChannelRepository.mergeFirebaseChannelsWithAzamPriority(parsedChannels)
        }

        return parsedMedia.size + parsedEpisodes.size + parsedChannels.size
    }

    private fun extractMediaNodes(node: Any, defaultType: String, out: MutableList<MediaContent>) {
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val obj = node.optJSONObject(i) ?: continue
                    parseSingleMediaObject(obj, "media_${defaultType}_$i", defaultType)?.let { out.add(it) }
                }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = node.optJSONObject(k) ?: continue
                    parseSingleMediaObject(obj, k, defaultType)?.let { out.add(it) }
                }
            }
        }
    }

    private fun extractEpisodeNodes(node: Any, out: MutableList<EpisodeItem>) {
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val obj = node.optJSONObject(i) ?: continue
                    parseSingleEpisodeObject(obj, "ep_$i")?.let { out.add(it) }
                }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = node.optJSONObject(k) ?: continue
                    parseSingleEpisodeObject(obj, k)?.let { out.add(it) }
                }
            }
        }
    }

    private fun parseSingleEpisodeObject(obj: JSONObject, fallbackId: String): EpisodeItem? {
        val seriesId = obj.optString("seriesId", "").trim()
        val rawYtId = obj.optString("youtubeVideoId", obj.optString("ytVideoId", obj.optString("videoId", ""))).trim()
        val rawYtUrl = obj.optString("youtubeUrl", obj.optString("ytUrl", "")).trim()
        val rawPlaybackType = obj.optString("playbackType", obj.optString("streamFormat", "m3u8")).trim()
        val rawStreamUrl = obj.optString(
            "streamUrl",
            obj.optString("playbackUrl", obj.optString("videoUrl", obj.optString("url", rawYtUrl)))
        ).trim().ifEmpty { rawYtId }
        if (seriesId.isEmpty() || rawStreamUrl.isEmpty()) return null

        val isYoutube = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliSource(
            streamUrl = rawStreamUrl,
            youtubeVideoId = rawYtId,
            youtubeUrl = rawYtUrl,
            playbackType = rawPlaybackType
        )
        val resolvedYtId = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId(
                rawYtId.ifBlank { rawYtUrl }.ifBlank { rawStreamUrl }
            )
        } else ""
        val effectiveStreamUrl = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(rawStreamUrl, resolvedYtId, rawYtUrl)
        } else rawStreamUrl
        val resolvedDownload = if (isYoutube) {
            val allowDl = if (obj.has("allowDownload")) obj.optBoolean("allowDownload", false) else null
            val dlEnabled = if (obj.has("downloadEnabled")) obj.optBoolean("downloadEnabled", false) else null
            (allowDl == true) || (dlEnabled == true && allowDl != false)
        } else {
            if (obj.has("allowDownload")) obj.optBoolean("allowDownload", true) else obj.optBoolean("downloadEnabled", true)
        }
        return EpisodeItem(
            id = obj.optString("id", fallbackId),
            seriesId = seriesId,
            seasonNumber = obj.optInt("seasonNumber", 1),
            episodeNumber = obj.optInt("episodeNumber", 1),
            name = obj.optString("name", "Episode"),
            overview = obj.optString("overview", ""),
            stillPath = obj.optString("stillPath", "").ifEmpty {
                if (resolvedYtId.isNotBlank()) com.example.player.NeliEmbedPlayerHelper.buildYoutubeThumbnailUrl(resolvedYtId) else ""
            },
            streamUrl = effectiveStreamUrl,
            playbackType = if (isYoutube) "embedded" else rawPlaybackType,
            runtime = obj.optInt("runtime", 45),
            airDate = obj.optString("airDate", ""),
            narrated = obj.optBoolean("narrated", false),
            narrationLanguage = obj.optString("narrationLanguage", ""),
            downloadEnabled = resolvedDownload,
            published = obj.optBoolean("published", true),
            downloadUrl = obj.optString("downloadUrl", "").ifBlank { effectiveStreamUrl },
            allowDownload = resolvedDownload,
            youtubeVideoId = resolvedYtId,
            youtubeUrl = rawYtUrl.ifBlank { if (isYoutube) rawStreamUrl else "" },
            channelName = obj.optString("channelName", obj.optString("channelTitle", "")).trim()
        )
    }

    private fun parseSingleMediaObject(obj: JSONObject, fallbackId: String, defaultType: String): MediaContent? {
        val title = obj.optString("title", obj.optString("name", "")).trim()
        val rawYtId = obj.optString("youtubeVideoId", obj.optString("ytVideoId", obj.optString("videoId", ""))).trim()
        val rawYtUrl = obj.optString("youtubeUrl", obj.optString("ytUrl", obj.optString("youtubeLink", ""))).trim()
        val rawPlaybackType = obj.optString("playbackType", obj.optString("streamFormat", "")).trim()
        val rawStreamUrl = obj.optString(
            "streamUrl",
            obj.optString("playbackUrl", obj.optString("url", obj.optString("videoUrl", obj.optString("embedUrl", rawYtUrl))))
        ).trim().ifEmpty { rawYtId }

        val isYoutube = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliSource(
            streamUrl = rawStreamUrl,
            youtubeVideoId = rawYtId,
            youtubeUrl = rawYtUrl,
            playbackType = rawPlaybackType
        )
        val resolvedYtId = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId(
                rawYtId.ifBlank { rawYtUrl }.ifBlank { rawStreamUrl }
            )
        } else ""
        val effectiveStreamUrl = if (isYoutube) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(rawStreamUrl, resolvedYtId, rawYtUrl)
        } else rawStreamUrl

        val genresList = mutableListOf<String>()
        listOf("genres", "categories", "tags").forEach { arrayKey ->
            val arr = obj.optJSONArray(arrayKey)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val g = arr.optString(i, "").trim()
                    if (g.isNotEmpty()) genresList.add(g)
                }
            }
        }
        val singleGenre = obj.optString("genre", "").trim()
        if (singleGenre.isNotEmpty()) genresList.add(singleGenre)
        val singleCategory = obj.optString("category", obj.optString("subCategory", "")).trim()
        if (singleCategory.isNotEmpty()) genresList.add(singleCategory)

        val allParsedGenres = genresList
            .flatMap { it.split(",", "/", "|") }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        val isAdult = defaultType.equals("adult", ignoreCase = true) ||
                isAdultKeywordOrQuery(obj.optString("type", "")) ||
                obj.optBoolean("adult", false) ||
                obj.optBoolean("isAdult", false) ||
                isAdultKeywordOrQuery(singleGenre) ||
                isAdultKeywordOrQuery(singleCategory) ||
                allParsedGenres.any { isAdultKeywordOrQuery(it) }

        val isSeries = !isAdult && (obj.optString("type", defaultType).equals("series", ignoreCase = true) ||
                obj.has("numberOfSeasons") || obj.has("seasons"))
        if (title.isEmpty() || (!isSeries && effectiveStreamUrl.isEmpty())) return null

        val rawPoster = obj.optString(
            "posterPath",
            obj.optString(
                "posterUrl",
                obj.optString(
                    "poster",
                    obj.optString(
                        "thumbnailUrl",
                        obj.optString(
                            "thumbnail",
                            obj.optString("thumb", obj.optString("imageUrl", obj.optString("image", obj.optString("coverUrl", ""))))
                        )
                    )
                )
            )
        )
        val rawBackdrop = obj.optString(
            "backdropPath",
            obj.optString("backdropUrl", obj.optString("thumbnailUrl", obj.optString("thumbnail", rawPoster)))
        )
        val thumbSource = rawYtUrl.ifBlank { effectiveStreamUrl }
        val poster = resolveGuaranteedMediaImageUrl(
            primaryCandidate = rawPoster,
            secondaryCandidate = rawBackdrop,
            streamUrl = thumbSource,
            isBackdrop = false,
            allowGenericMovieFallback = !isAdult
        )
        val backdrop = resolveGuaranteedMediaImageUrl(
            primaryCandidate = rawBackdrop,
            secondaryCandidate = poster,
            streamUrl = thumbSource,
            isBackdrop = true,
            allowGenericMovieFallback = !isAdult
        )

        val genre = if (isAdult) {
            allParsedGenres.firstOrNull {
                !it.equals("adult", ignoreCase = true) &&
                    !it.equals("adults", ignoreCase = true) &&
                    !it.equals("18+", ignoreCase = true)
            } ?: allParsedGenres.firstOrNull() ?: "Adults 18+"
        } else {
            allParsedGenres.firstOrNull() ?: "Action"
        }
        val runtime = obj.optInt("runtime", 120)
        val duration = if (isSeries) {
            val sCount = obj.optInt("numberOfSeasons", 1)
            val eCount = obj.optInt("numberOfEpisodes", 8)
            "$sCount Seasons • $eCount Eps"
        } else {
            obj.optString("duration", formatRuntimeMinutes(runtime))
        }
        val rating = if (isAdult) "18+" else obj.optString("rating", "8.5")
        val synopsis = obj.optString("overview", obj.optString("synopsis", obj.optString("description", "Watch $title streaming on Nelitv.")))
        val narrated = obj.optBoolean("narrated", false)
        val narrationLanguage = obj.optString("narrationLanguage", "")

        val format = when {
            isYoutube || rawPlaybackType.equals("embedded", true) || rawPlaybackType.equals("embed", true) ||
                effectiveStreamUrl.contains("baynith-tv.base44.app/embed", true) -> "embedded"
            effectiveStreamUrl.substringBefore("?").endsWith(".mp4", ignoreCase = true) -> "mp4"
            effectiveStreamUrl.contains(".mpd", ignoreCase = true) -> "dash"
            else -> "hls"
        }

        val resolvedDownload = if (isYoutube) {
            val allowDl = if (obj.has("allowDownload")) obj.optBoolean("allowDownload", false) else null
            val dlEnabled = if (obj.has("downloadEnabled")) obj.optBoolean("downloadEnabled", false) else null
            (allowDl == true) || (dlEnabled == true && allowDl != false)
        } else {
            if (obj.has("allowDownload")) obj.optBoolean("allowDownload", true) else obj.optBoolean("downloadEnabled", true)
        }
        val channelAttribution = obj.optString(
            "channelName",
            obj.optString("channelTitle", obj.optString("youtubeChannel", obj.optString("author", "")))
        ).trim()

        return MediaContent(
            id = obj.optString("id", fallbackId),
            title = title,
            type = when {
                isAdult -> "adult"
                isSeries -> "series"
                else -> "movie"
            },
            posterUrl = poster,
            backdropUrl = backdrop,
            streamUrl = effectiveStreamUrl.ifEmpty { "https://vz-1bb50f2e-8ea.b-cdn.net/9af12e30-1b3f-469f-9bfe-db895030c77a/playlist.m3u8" },
            streamFormat = format,
            genre = genre,
            subGenres = buildList {
                if (!isAdult) add("Popular")
                add(genre)
                addAll(allParsedGenres)
                if (isAdult) {
                    add("Adults 18+")
                    add("Mature Drama")
                    add("Erotic Romance")
                    add("Sensual Drama")
                    add("18+")
                } else if (isSeries) {
                    add("Series")
                } else {
                    add("Movies")
                }
                if (narrated && narrationLanguage.isNotBlank()) add(narrationLanguage)
            }.distinct(),
            duration = duration,
            rating = rating,
            synopsis = synopsis,
            isTrending = !isAdult && obj.optBoolean("featured", obj.optBoolean("isTrending", true)),
            narrated = narrated,
            narrationLanguage = narrationLanguage,
            downloadEnabled = resolvedDownload,
            featured = obj.optBoolean("featured", false),
            published = obj.optBoolean("published", true),
            releaseYear = obj.optString("year", "2025"),
            downloadUrl = obj.optString("downloadUrl", "").ifBlank { effectiveStreamUrl },
            allowDownload = resolvedDownload,
            youtubeVideoId = resolvedYtId,
            youtubeUrl = rawYtUrl.ifBlank { if (isYoutube) rawStreamUrl else "" },
            channelName = channelAttribution
        )
    }

    private fun extractLiveChannelNodes(node: Any, out: MutableList<LiveChannel>) {
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val obj = node.optJSONObject(i) ?: continue
                    parseSingleChannelObject(obj, "ch_$i")?.let { out.add(it) }
                }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = node.optJSONObject(k) ?: continue
                    parseSingleChannelObject(obj, k)?.let { out.add(it) }
                }
            }
        }
    }

    private fun parseSingleChannelObject(obj: JSONObject, fallbackId: String): LiveChannel? {
        val name = obj.optString("name", obj.optString("title", "")).trim()
        val rawUrl = obj.optString("streamUrl", obj.optString("url", "")).trim()
        val enabled = obj.optBoolean("enabled", true)
        val published = obj.optBoolean("published", true)
        if (!enabled || !published || name.isEmpty() || rawUrl.isEmpty()) return null

        val isYtOrEmbed = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(rawUrl) ||
            rawUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true) ||
            obj.optString("streamFormat").equals("embedded", ignoreCase = true)
        val normalizedUrl = if (isYtOrEmbed) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(streamUrl = rawUrl)
        } else {
            ChannelRepository.normalizeDashStreamUrl(rawUrl)
        }
        val isMp4 = !isYtOrEmbed && normalizedUrl.substringBefore("?").endsWith(".mp4", ignoreCase = true)
        val isDash = !isYtOrEmbed && !isMp4 && (normalizedUrl.contains(".mpd", ignoreCase = true) ||
                obj.optString("streamFormat").equals("dash", ignoreCase = true))
        val isYtEmbed = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(rawUrl) ||
            normalizedUrl.contains("/embed-video/", ignoreCase = true) ||
            normalizedUrl.contains("/embed-neli/", ignoreCase = true)

        val category = obj.optString("category", "entertainment")
        val country = obj.optString("country", "")
        val featured = obj.optBoolean("featured", false)

        val clearKeysMap = mutableMapOf<String, String>()
        if (isDash) {
            val clearKeysObj = obj.optJSONObject("clearKeys")
            if (clearKeysObj != null) {
                val kIter = clearKeysObj.keys()
                while (kIter.hasNext()) {
                    val kid = kIter.next()
                    clearKeysMap[kid] = clearKeysObj.optString(kid, "")
                }
            } else {
                val kid = obj.optString("clearKeyId", obj.optString("kid", ""))
                val key = obj.optString("clearKey", obj.optString("key", ""))
                if (kid.isNotEmpty() && key.isNotEmpty()) {
                    clearKeysMap[kid] = key
                }
            }
        }

        val rawLogo = extractJsonChannelLogo(obj)

        val parsedChannel = LiveChannel(
            id = obj.optString("id", fallbackId),
            name = name,
            description = if (country.isNotBlank()) "$category • $country" else obj.optString("description", category),
            streamUrl = normalizedUrl,
            streamFormat = when {
                isYtOrEmbed -> "embedded"
                isMp4 -> "mp4"
                isDash -> "dash"
                else -> "hls"
            },
            thumbnailUrl = rawLogo,
            categories = buildList {
                add(category.lowercase())
                if (country.equals("Tanzania", ignoreCase = true)) add("tanzania")
            },
            language = if (country.equals("Tanzania", ignoreCase = true)) "sw" else obj.optString("language", "en"),
            encryptionType = if (!isYtOrEmbed && clearKeysMap.isNotEmpty()) "clearkey" else "none",
            clearKeys = clearKeysMap,
            isLiveBroadcast = obj.optBoolean("isLive", true),
            country = country,
            featured = featured,
            enabled = enabled,
            published = published,
            embeddedHtml = if (isYtEmbed) com.example.player.NeliEmbedPlayerHelper.buildNeliEmbedHtml(normalizedUrl) else "",
            allowPip = !isYtEmbed,
            isYoutubeEmbedded = isYtEmbed
        )
        return parsedChannel.copy(
            thumbnailUrl = ChannelRepository.resolveGuaranteedChannelLogoUrl(parsedChannel)
        )
    }

    private val CHANNEL_LOGO_FIELD_CANDIDATES = listOf(
        "logo",
        "logoUrl",
        "logo_url",
        "channelLogo",
        "channel_logo",
        "thumbnailUrl",
        "thumbnail_url",
        "thumbnail",
        "thumb",
        "icon",
        "iconUrl",
        "icon_url",
        "imageUrl",
        "image_url",
        "image",
        "img",
        "posterUrl",
        "posterPath",
        "poster",
        "backdropUrl",
        "backdropPath",
        "tvgLogo",
        "tvg_logo",
        "tvg-logo",
        "avatar",
        "avatarUrl",
        "coverUrl",
        "cover",
        "photoUrl",
        "photo",
        "picture"
    )

    private fun extractFirestoreChannelLogo(fields: JSONObject): String {
        for (candidateKey in CHANNEL_LOGO_FIELD_CANDIDATES) {
            val direct = fields.fsString(candidateKey).trim()
            if (direct.isNotEmpty()) return direct
            val nestedMap = fields.optJSONObject(candidateKey)
                ?.optJSONObject("mapValue")
                ?.optJSONObject("fields")
            if (nestedMap != null) {
                val nestedUrl = nestedMap.fsString("url")
                    .ifEmpty { nestedMap.fsString("src") }
                    .ifEmpty { nestedMap.fsString("link") }
                    .trim()
                if (nestedUrl.isNotEmpty()) return nestedUrl
            }
        }
        val keys = fields.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val lower = k.lowercase()
            if (lower.contains("logo") ||
                lower.contains("thumb") ||
                lower.contains("icon") ||
                lower.contains("image") ||
                lower.contains("img") ||
                lower.contains("poster") ||
                lower.contains("avatar") ||
                lower.contains("pic")
            ) {
                val v = fields.fsString(k).trim()
                if (v.startsWith("http", ignoreCase = true) ||
                    v.startsWith("//") ||
                    v.startsWith("data:image/", ignoreCase = true)
                ) {
                    return v
                }
            }
        }
        return ""
    }

    private fun extractJsonChannelLogo(obj: JSONObject): String {
        for (candidateKey in CHANNEL_LOGO_FIELD_CANDIDATES) {
            val direct = obj.optString(candidateKey, "").trim()
            if (direct.isNotEmpty() && !direct.startsWith("{")) return direct
            val nestedObj = obj.optJSONObject(candidateKey)
            if (nestedObj != null) {
                val nestedUrl = nestedObj.optString("url", nestedObj.optString("src", "")).trim()
                if (nestedUrl.isNotEmpty()) return nestedUrl
            }
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val lower = k.lowercase()
            if (lower.contains("logo") ||
                lower.contains("thumb") ||
                lower.contains("icon") ||
                lower.contains("image") ||
                lower.contains("img") ||
                lower.contains("poster") ||
                lower.contains("avatar") ||
                lower.contains("pic")
            ) {
                val v = obj.optString(k, "").trim()
                if (v.startsWith("http", ignoreCase = true) ||
                    v.startsWith("//") ||
                    v.startsWith("data:image/", ignoreCase = true)
                ) {
                    return v
                }
            }
        }
        return ""
    }

    data class CategoryCastProfile(
        val id: String,
        val name: String,
        val categoryLabel: String,
        val avatarUrl: String,
        val tmdbPersonId: Int = 0,
        val inAppPlayableCount: Int = 0
    )

    private val WESTERN_FLAGSHIP_CAST = listOf(
        Triple("Tom Holland", 1136406, "https://image.tmdb.org/t/p/w185/bBRlrpJm9XkNSg0YT5LCaxqoFMX.jpg"),
        Triple("Zendaya", 505710, "https://image.tmdb.org/t/p/w185/3WdOloHpjtjL96uVOhFRRCcYSwq.jpg"),
        Triple("Keanu Reeves", 6384, "https://image.tmdb.org/t/p/w185/4D0PpNI0kmP58hgrwGC3wCjxhnm.jpg"),
        Triple("Scarlett Johansson", 1245, "https://image.tmdb.org/t/p/w185/6NsMbJXRlDZuDzatN2akFdGuTvx.jpg"),
        Triple("Tom Cruise", 500, "https://image.tmdb.org/t/p/w185/eOh4ubpOm2I2g0O1V8jG06cU8k.jpg"),
        Triple("Robert Downey Jr.", 3223, "https://image.tmdb.org/t/p/w185/5qHNjhtjMD4YWH3UP0rm4tKwxCL.jpg"),
        Triple("Denzel Washington", 5292, "https://image.tmdb.org/t/p/w185/cEU2ARj8r3dE7bE1b7eE6x3rG9B.jpg"),
        Triple("Jason Statham", 976, "https://image.tmdb.org/t/p/w185/whNwkEQYWLFJA8ij0WyOOAD5xhQ.jpg"),
        Triple("Dwayne Johnson", 18918, "https://image.tmdb.org/t/p/w185/cgoy7t5Ve075naBPcewZrc08qGw.jpg"),
        Triple("Leonardo DiCaprio", 6193, "https://image.tmdb.org/t/p/w185/wo2hJpn04vbtmh0B9utCFdsQhxM.jpg")
    )

    private val CHINESE_FLAGSHIP_CAST = listOf(
        Triple("Jackie Chan", 18897, "https://image.tmdb.org/t/p/w185/nraZoTzwJQPHspAVsKfgl3RXKKa.jpg"),
        Triple("Donnie Yen", 1341, "https://image.tmdb.org/t/p/w185/hTlhrrZMj8hZYNK4h2w3kO08M7v.jpg"),
        Triple("Jet Li", 1336, "https://image.tmdb.org/t/p/w185/5h4tM2hI7o4Z4zJ3f3pL4e1iA3E.jpg"),
        Triple("Tony Leung", 1337, "https://image.tmdb.org/t/p/w185/n6i3B0W2l5Q8k3S2H4g0J1E6M2A.jpg"),
        Triple("Andy Lau", 25251, "https://image.tmdb.org/t/p/w185/5a7oN6lG8wK8b9xZ9b0B8hF4oF.jpg"),
        Triple("Wu Jing", 78871, "https://image.tmdb.org/t/p/w185/6q4c2Q6B3eQ3S6W6Z5r6d5K9xN.jpg"),
        Triple("Zhang Ziyi", 1339, "https://image.tmdb.org/t/p/w185/3C9zN8M6hJ8Q5G5m3vG3uH2F9V.jpg"),
        Triple("Stephen Chow", 57607, "https://image.tmdb.org/t/p/w185/s4h5mG2kP5J8u3L8v3T8W7V5D9.jpg"),
        Triple("Xiao Zhan", 2158711, ""),
        Triple("Yang Mi", 1252936, "")
    )

    private val KOREAN_FLAGSHIP_CAST = listOf(
        Triple("Ma Dong-seok", 1094801, "https://image.tmdb.org/t/p/w185/zt2X8B9g9C2p8t8yK0M4f0J7x3.jpg"),
        Triple("Lee Jung-jae", 73249, "https://image.tmdb.org/t/p/w185/3h2d5c4e2k4K6D9Y4n8r2t1x9C.jpg"),
        Triple("Song Kang-ho", 20738, "https://image.tmdb.org/t/p/w185/3o0yV9G2o6R9X1c5M9v0K8Z2gL.jpg"),
        Triple("Hyun Bin", 544106, "")
    )

    private fun isWesternCatalogItem(item: MediaContent): Boolean {
        val meta = "${item.production} ${item.productionCountries.joinToString(" ")} ${item.originalLanguage}".lowercase(Locale.US)
        return item.originalLanguage.equals("en", ignoreCase = true) ||
            listOf("united states", "usa", "uk", "united kingdom", "canada", "australia", "france", "germany", "spain", "italy", "europe")
                .any { meta.contains(it) }
    }

    private fun isChineseCatalogItem(item: MediaContent): Boolean {
        val meta = "${item.production} ${item.productionCountries.joinToString(" ")} ${item.originalLanguage} ${item.genre}".lowercase(Locale.US)
        return item.originalLanguage.equals("zh", ignoreCase = true) ||
            item.originalLanguage.equals("cn", ignoreCase = true) ||
            item.originalLanguage.equals("yue", ignoreCase = true) ||
            listOf("china", "hong kong", "taiwan", "c-drama", "mandarin", "cantonese", "wuxia").any { meta.contains(it) }
    }

    fun getCategoryCastProfiles(
        categoryKey: String,
        catalog: List<MediaContent> = _mediaCatalog.value,
        limit: Int = 18
    ): List<CategoryCastProfile> {
        val normCat = categoryKey.trim().lowercase(Locale.US)
        val filteredCatalog = when {
            normCat.contains("western") || normCat == "movie" || normCat == "trending" || normCat == "hollywood" ->
                catalog.filter { !it.isAdult && isWesternCatalogItem(it) }.ifEmpty { catalog.filter { !it.isAdult } }
            normCat.contains("chinese") || normCat.contains("c-drama") || normCat == "shorttv" || normCat == "tv" ->
                catalog.filter { !it.isAdult && isChineseCatalogItem(it) }.ifEmpty { catalog.filter { !it.isAdult } }
            normCat.contains("korean") || normCat.contains("k-drama") ->
                catalog.filter { !it.isAdult && (it.originalLanguage.equals("ko", true) || it.production.contains("Korea", true)) }
            normCat.contains("anime") ->
                catalog.filter { !it.isAdult && it.isAnime }
            normCat.contains("swahili") ->
                catalog.filter { it.narrated || it.isSwahiliNarratedMovie || it.originalLanguage.equals("sw", true) }
            normCat.contains("midnight") ->
                catalog.filter { it.isAdult || it.contentTypeTag == "mature_romance" }
            else -> catalog.filter { !it.isAdult }
        }

        val aggregated = linkedMapOf<String, CategoryCastProfile>()

        // 1. Collect real cast members appearing in this category's catalog items
        filteredCatalog.forEach { media ->
            val playableBoost = if (media.hasPlayableStream) 1 else 0
            media.cast.forEach { member ->
                val cleanName = member.name.trim()
                if (cleanName.length < 2 || cleanName.equals("Cast", true)) return@forEach
                val key = cleanName.lowercase(Locale.US)
                val tmdbPersonId = member.id.removePrefix("tmdb_cast_").toIntOrNull() ?: 0
                val existing = aggregated[key]
                if (existing == null) {
                    aggregated[key] = CategoryCastProfile(
                        id = key,
                        name = cleanName,
                        categoryLabel = categoryKey,
                        avatarUrl = member.avatarUrl,
                        tmdbPersonId = tmdbPersonId,
                        inAppPlayableCount = playableBoost
                    )
                } else {
                    aggregated[key] = existing.copy(
                        avatarUrl = existing.avatarUrl.ifBlank { member.avatarUrl },
                        tmdbPersonId = if (existing.tmdbPersonId > 0) existing.tmdbPersonId else tmdbPersonId,
                        inAppPlayableCount = existing.inAppPlayableCount + playableBoost
                    )
                }
            }
        }

        // 2. Ensure prominent category-specific flagship stars appear neatly under Western / Chinese / Korean tabs
        val flagshipList = when {
            normCat.contains("chinese") || normCat.contains("c-drama") || normCat == "shorttv" -> CHINESE_FLAGSHIP_CAST
            normCat.contains("korean") || normCat.contains("k-drama") -> KOREAN_FLAGSHIP_CAST
            normCat.contains("western") || normCat == "hollywood" || normCat == "movie" || normCat == "trending" -> WESTERN_FLAGSHIP_CAST
            normCat == "all" || normCat == "all stars" -> (WESTERN_FLAGSHIP_CAST.take(6) + CHINESE_FLAGSHIP_CAST.take(6))
            else -> emptyList()
        }

        flagshipList.forEach { (starName, starTmdbId, starAvatar) ->
            val key = starName.lowercase(Locale.US)
            val existing = aggregated[key]
            if (existing == null) {
                aggregated[key] = CategoryCastProfile(
                    id = key,
                    name = starName,
                    categoryLabel = categoryKey,
                    avatarUrl = starAvatar,
                    tmdbPersonId = starTmdbId,
                    inAppPlayableCount = 0
                )
            } else {
                aggregated[key] = existing.copy(
                    avatarUrl = existing.avatarUrl.ifBlank { starAvatar },
                    tmdbPersonId = if (existing.tmdbPersonId > 0) existing.tmdbPersonId else starTmdbId
                )
            }
        }

        return aggregated.values
            .sortedWith(
                compareByDescending<CategoryCastProfile> { it.inAppPlayableCount > 0 }
                    .thenByDescending { it.inAppPlayableCount }
                    .thenByDescending { it.avatarUrl.isNotBlank() }
            )
            .take(limit)
    }

    fun findPlayableCatalogMoviesByPerson(
        personName: String,
        catalog: List<MediaContent> = _mediaCatalog.value
    ): List<MediaContent> {
        val clean = personName.trim()
        if (clean.length < 2) return emptyList()
        return catalog.filter { media ->
            media.published &&
                (media.cast.any { it.name.contains(clean, ignoreCase = true) } ||
                    media.director.contains(clean, ignoreCase = true))
        }.sortedWith(
            compareByDescending<MediaContent> { it.hasPlayableStream }
                .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
        )
    }

    fun findCatalogMatchForCastCredit(
        tmdbId: Long,
        title: String,
        isSeries: Boolean,
        catalog: List<MediaContent> = _mediaCatalog.value
    ): MediaContent? {
        if (tmdbId > 0L) {
            val byId = catalog.firstOrNull {
                it.published && it.tmdbId == tmdbId && it.hasPlayableStream
            }
            if (byId != null) return byId
        }
        val normTarget = normalizeDedupTitleKey(title)
        if (normTarget.length < 2) return null
        return catalog.firstOrNull { media ->
            media.published && media.hasPlayableStream && (
                normalizeDedupTitleKey(media.title) == normTarget ||
                    normalizeDedupTitleKey(media.originalTitle) == normTarget ||
                    normalizeDedupTitleKey(media.alternativeTitle) == normTarget
                )
        }
    }
}
