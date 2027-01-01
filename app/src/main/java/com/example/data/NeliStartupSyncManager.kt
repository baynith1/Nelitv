package com.example.data

import android.content.Context
import android.util.Log
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.ads.NeliDirectAdsManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Unified Startup Sync & Auto-Cache Coordinator for Mobile, Tablet & Android TV:
 * - Starts at Application.onCreate (t=0ms) and runs during the Splash Screen so users NEVER enter
 *   Home seeing empty gaps on Phone, Tablet, or Android TV.
 * - Phase 1 (<60ms): Hydrates persistent disk auto-cache (up to 1,200 balanced titles + episodes)
 *   plus bundled fallback bootstrap, region cache, and Live TV channels.
 * - Phase 2 (during Splash on cold start, silent in background when already cached): Auto-pulls
 *   Cloudflare CDN `catalog.json`, resolves authoritative GeoIP region (for TZ-only Azam TV filtering),
 *   syncs Live TV & TMDB trending, saves the updated disk snapshot, and prefetches top posters into Coil cache.
 */
object NeliStartupSyncManager {
    private const val TAG = "NeliStartupSync"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hasStarted = AtomicBoolean(false)

    @Volatile
    private var syncDeferred: CompletableDeferred<Boolean> = CompletableDeferred()

    @Volatile
    private var hadRichDiskCacheOnLaunch: Boolean = false

    private val _syncStatusLabel = MutableStateFlow("Preparing movies, series & Live TV...")
    val syncStatusLabel: StateFlow<String> = _syncStatusLabel.asStateFlow()

    private val _syncProgress = MutableStateFlow(0.15f)
    val syncProgress: StateFlow<Float> = _syncProgress.asStateFlow()

    @Volatile
    private var phase1Deferred: CompletableDeferred<Boolean> = CompletableDeferred()

    private val _isPhase1CatalogHydrated = MutableStateFlow(false)
    val isPhase1CatalogHydrated: StateFlow<Boolean> = _isPhase1CatalogHydrated.asStateFlow()

    private val _isInitialSyncCompleted = MutableStateFlow(false)
    val isInitialSyncCompleted: StateFlow<Boolean> = _isInitialSyncCompleted.asStateFlow()

    /**
     * Returns true when the device already has a saved catalog snapshot on disk (or in RAM),
     * allowing instant zero-splash resume with cached movies, series, and Live TV ready immediately.
     */
    fun hasWarmDiskCache(context: Context): Boolean {
        if (MediaContentRepository.mediaCatalog.value.size >= 12) return true
        return try {
            val appCtx = context.applicationContext ?: context
            val diskSnapshotFile = java.io.File(appCtx.filesDir, MediaContentRepository.DISK_CATALOG_SNAPSHOT_FILE)
            diskSnapshotFile.exists() && diskSnapshotFile.length() > 2_000L
        } catch (_: Exception) {
            false
        }
    }

    fun startSyncIfNeeded(context: Context) {
        if (!hasStarted.compareAndSet(false, true)) return
        val appCtx = context.applicationContext ?: context
        val deferred = CompletableDeferred<Boolean>()
        syncDeferred = deferred
        val p1Deferred = CompletableDeferred<Boolean>()
        phase1Deferred = p1Deferred

        scope.launch {
            try {
                // Phase 1 (<60ms): Hydrate persistent disk auto-cache + bundled 320-title bootstrap FIRST
                // so Home ALWAYS has real Trending, Movie, TV, Anime, Kids & ShortTV titles on Frame 1.
                _syncStatusLabel.value = "Loading cached library..."
                _syncProgress.value = 0.35f
                runCatching { MediaContentRepository.initializeAndPrewarmFromCache(appCtx) }
                _isPhase1CatalogHydrated.value = true
                if (!p1Deferred.isCompleted) p1Deferred.complete(true)

                runCatching { UserLocationManager.initialize(appCtx) }
                runCatching { ChannelRepository.refreshLiveChannels() }
                if (NeliDirectAdsManager.DIRECT_ADS_ENABLED) {
                    runCatching { NeliDirectAdsManager.initialize(appCtx) }
                }
                runCatching { NeliAppUpdateManager.initialize(appCtx) }
                runCatching { TmdbRepository.initSearchDiskCache(appCtx) }

                // Check if user already has a saved disk snapshot from a prior session (or is offline)
                val diskSnapshotFile = java.io.File(appCtx.filesDir, MediaContentRepository.DISK_CATALOG_SNAPSHOT_FILE)
                val hasSavedDiskSnapshot = diskSnapshotFile.exists() && diskSnapshotFile.length() > 2_000L
                val isOnline = runCatching { OfflineDownloadManager.isDeviceOnline(appCtx) }.getOrDefault(true)
                val safePreloadedCount = MediaContentRepository.mediaCatalog.value.count { it.published && !it.isAdult }
                hadRichDiskCacheOnLaunch = (hasSavedDiskSnapshot && safePreloadedCount >= 12) || safePreloadedCount >= 40

                if ((!isOnline && safePreloadedCount >= 12) || hadRichDiskCacheOnLaunch) {
                    // Instant cached launch: release Splash immediately with full cached/bundled catalog;
                    // network refresh continues silently in the background without blocking the user!
                    _syncProgress.value = 1.0f
                    _syncStatusLabel.value = if (isOnline) "Ready" else "Ready (Offline)"
                    _isInitialSyncCompleted.value = true
                    if (!deferred.isCompleted) deferred.complete(true)
                    if (!isOnline) return@launch
                } else {
                    // Even on very first cold install, bundled bootstrap already gives playable titles:
                    // release UI swiftly once Phase 1 is hydrated so fresh installs NEVER feel heavy or frozen!
                    _syncStatusLabel.value = "Syncing movies, series & Live TV..."
                    _syncProgress.value = 0.72f
                    if (safePreloadedCount >= 12) {
                        _isInitialSyncCompleted.value = true
                        if (!deferred.isCompleted) deferred.complete(true)
                    }
                }

                // Staggered background auto-pull (keeps CPU, disk & RAM light on first-install launch!)
                scope.launch {
                    try {
                        // Yield generously when Phase 1 bundled/cached titles are already visible so
                        // Compose Frame 1 and immediate tab taps run at locked 60/120fps on fresh installs.
                        delay(if (safePreloadedCount >= 12) 1_100L else 350L)
                        coroutineScope {
                            val geoJob = async {
                                withTimeoutOrNull(2_200L) {
                                    runCatching { UserLocationManager.resolveRegionSyncForSplash(appCtx) }
                                }
                            }
                            val cdnAndCatalogJob = async {
                                withTimeoutOrNull(18_000L) {
                                    runCatching {
                                        MediaContentRepository.syncCdnCatalogSnapshot(appCtx, forceRefresh = false)
                                    }
                                    val playableAfterCdn = MediaContentRepository.mediaCatalog.value.count {
                                        it.published && !it.isAdult && it.hasPlayableStream
                                    }
                                    // Ensure fresh installs pull the full movies, series, anime, shorts, kids & Swahili library
                                    if (playableAfterCdn < 350) {
                                        delay(1_200L)
                                        runCatching {
                                            MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                                                context = appCtx,
                                                forceRefresh = false
                                            )
                                        }
                                    }
                                }
                            }
                            val tmdbTrendingJob = async {
                                delay(900L)
                                withTimeoutOrNull(2_400L) {
                                    runCatching { TmdbRepository.refreshTmdbTrendingAndLatest(force = false) }
                                }
                            }
                            val backendAndLiveJob = async {
                                delay(600L)
                                withTimeoutOrNull(2_600L) {
                                    runCatching {
                                        NeliTvRepository.fetchAppBootstrap(forceRefresh = false)
                                    }
                                    runCatching {
                                        NeliWebBackendClient.initializeAndSync(appCtx)
                                        ChannelRepository.refreshLiveChannels()
                                    }
                                }
                            }

                            geoJob.await()
                            runCatching { ChannelRepository.refreshLiveChannels() }
                            cdnAndCatalogJob.await()
                            tmdbTrendingJob.await()
                            backendAndLiveJob.await()

                            _syncProgress.value = 1.0f
                            _syncStatusLabel.value = "Ready"
                            if (!deferred.isCompleted) {
                                _isInitialSyncCompleted.value = true
                                deferred.complete(true)
                            }

                            // Persist snapshot & warm a tiny batch of top posters once after user browsing settles
                            delay(2_200L)
                            runCatching { MediaContentRepository.saveDiskCatalogSnapshot(appCtx, force = true) }
                            delay(1_500L)
                            prefetchTopPostersIntoAutoCache(appCtx)
                            runCatching { TmdbRepository.prewarmSearchConnection() }

                            // Defer GitHub update check + installed-APK SHA-256 check well past first-install browsing
                            // so fresh installs NEVER hash an 80MB APK while the user is switching tabs!
                            delay(8_500L)
                            withTimeoutOrNull(8_000L) {
                                runCatching {
                                    NeliAppUpdateManager.checkForUpdates(appCtx, triggeredByUser = false)
                                }
                            }
                        }
                    } finally {
                        if (!deferred.isCompleted) {
                            _syncProgress.value = 1.0f
                            _syncStatusLabel.value = "Ready"
                            _isInitialSyncCompleted.value = true
                            deferred.complete(true)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Startup sync finished with non-fatal error: ${t.message}")
                _isPhase1CatalogHydrated.value = true
                if (!p1Deferred.isCompleted) p1Deferred.complete(false)
                _syncProgress.value = 1.0f
                _syncStatusLabel.value = "Ready"
                _isInitialSyncCompleted.value = true
                if (!deferred.isCompleted) {
                    deferred.complete(false)
                }
            }
        }
    }

    /**
     * Awaits startup sync cleanly during the Splash Screen.
     * - Guarantees at least [minDisplayMs] for smooth branding.
     * - Always ensures Phase 1 disk/bundled catalog hydration completes so Home NEVER opens empty.
     * - If the user already has a rich disk cache (returning user), exits promptly within [cachedMaxWaitMs].
     * - On first cold install (no rich disk cache yet), waits up to [coldStartMaxWaitMs] while Cloudflare CDN
     *   auto-pulls fresh movies, series, Live TV, and region data so Home NEVER opens with empty gaps.
     */
    suspend fun awaitStartupSyncForSplash(
        context: Context,
        minDisplayMs: Long,
        cachedMaxWaitMs: Long,
        coldStartMaxWaitMs: Long
    ) {
        startSyncIfNeeded(context)
        val startedAt = System.currentTimeMillis()
        val deferred = syncDeferred
        val p1 = phase1Deferred

        val firstWaitDone = withTimeoutOrNull(minDisplayMs) {
            deferred.await()
            true
        } ?: false

        // Always make sure Phase 1 bundled/disk hydration finished before leaving Splash
        if (!p1.isCompleted) {
            withTimeoutOrNull(1_500L) { p1.await() }
        }

        val elapsedAfterMin = System.currentTimeMillis() - startedAt
        if (elapsedAfterMin < minDisplayMs) {
            delay(minDisplayMs - elapsedAfterMin)
        }

        if (firstWaitDone || deferred.isCompleted) return

        val currentCatalog = MediaContentRepository.mediaCatalog.value
        val nonSwahiliCount = currentCatalog.count {
            it.published && !it.isAdultContent && !it.isSwahiliNarratedMovie && !it.narrated
        }
        val targetMaxWait = if (hadRichDiskCacheOnLaunch && nonSwahiliCount >= 80) {
            cachedMaxWaitMs
        } else {
            coldStartMaxWaitMs
        }
        val remainingBudget = (targetMaxWait - (System.currentTimeMillis() - startedAt)).coerceAtLeast(0L)
        if (remainingBudget > 0L) {
            withTimeoutOrNull(remainingBudget) {
                deferred.await()
            }
        }
    }

    private fun prefetchTopPostersIntoAutoCache(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val isLowRam = am != null && (am.isLowRamDevice || am.memoryClass <= 192)
            val maxItems = if (isLowRam) 4 else 8

            val loader = context.imageLoader
            val catalog = MediaContentRepository.mediaCatalog.value
                .filter { it.published && !it.isAdultContent }
                .sortedWith(
                    compareByDescending<com.example.model.MediaContent> { !it.isSwahiliNarratedMovie }
                        .thenByDescending { it.hasPlayableStream }
                        .thenByDescending { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                )
            val seen = HashSet<String>(maxItems * 2)
            catalog.take(maxItems).forEachIndexed { idx, item ->
                // Downsample aggressively so Splash/Home startup NEVER causes bitmap OOM or GC pauses
                if (idx < 3 && item.backdropUrl.startsWith("http", ignoreCase = true) && seen.add(item.backdropUrl)) {
                    val req = ImageRequest.Builder(context)
                        .data(item.backdropUrl)
                        .size(720, 405)
                        .allowHardware(true)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                    loader.enqueue(req)
                }
                if (item.posterUrl.startsWith("http", ignoreCase = true) && seen.add(item.posterUrl)) {
                    val req = ImageRequest.Builder(context)
                        .data(item.posterUrl)
                        .size(240, 360)
                        .allowHardware(true)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                    loader.enqueue(req)
                }
            }
        }
    }
}
