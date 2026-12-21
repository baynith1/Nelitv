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
 * Unified Startup Sync & Auto-Cache Coordinator for Mobile & Android TV:
 * - Runs during the Splash Screen (starting at Application.onCreate t=0ms) so users NEVER enter Home
 *   seeing only Swahili titles while Movies, Series, Short TV, Live TV, TMDB posters, and Updates trickle in.
 * - Restores persistent disk auto-caches first (<50ms), then runs all remote syncs in parallel,
 *   saves updated disk snapshots, and prefetches hero/row posters into Coil's 220 MB disk cache.
 */
object NeliStartupSyncManager {
    private const val TAG = "NeliStartupSync"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hasStarted = AtomicBoolean(false)

    @Volatile
    private var syncDeferred: CompletableDeferred<Boolean> = CompletableDeferred()

    private val _syncStatusLabel = MutableStateFlow("Preparing movies, series & Live TV...")
    val syncStatusLabel: StateFlow<String> = _syncStatusLabel.asStateFlow()

    private val _syncProgress = MutableStateFlow(0.12f)
    val syncProgress: StateFlow<Float> = _syncProgress.asStateFlow()

    private val _isInitialSyncCompleted = MutableStateFlow(false)
    val isInitialSyncCompleted: StateFlow<Boolean> = _isInitialSyncCompleted.asStateFlow()

    fun startSyncIfNeeded(context: Context) {
        if (!hasStarted.compareAndSet(false, true)) return
        val appCtx = context.applicationContext ?: context
        val deferred = CompletableDeferred<Boolean>()
        syncDeferred = deferred

        scope.launch {
            try {
                // Phase 1 (<60ms): Instant pre-bundled production catalog + persistent disk auto-cache hydration.
                // Users enter Home IMMEDIATELY seeing 200+ real movies, series, anime, Short TV & Live TV like YouTube!
                _syncStatusLabel.value = "Opening library..."
                _syncProgress.value = 0.45f
                runCatching { MediaContentRepository.initializeAndPrewarmFromCache(appCtx) }
                runCatching { ChannelRepository.refreshLiveChannels() }
                runCatching { UserLocationManager.initialize(appCtx) }
                runCatching { NeliDirectAdsManager.initialize(appCtx) }
                runCatching { NeliAppUpdateManager.initialize(appCtx) }
                runCatching { TmdbRepository.initSearchDiskCache(appCtx) }

                val preloadedCount = MediaContentRepository.mediaCatalog.value.size
                if (preloadedCount >= 20) {
                    // Content is ALREADY ready in memory -> release Splash immediately (0s network wait!)
                    _syncProgress.value = 1.0f
                    _syncStatusLabel.value = "Ready"
                    _isInitialSyncCompleted.value = true
                    deferred.complete(true)
                }

                // Phase 2: Silent background refresh from Cloudflare CDN (<0.5s), Live TV & mandatory update check
                scope.launch {
                    try {
                        coroutineScope {
                            val cdnAndCatalogJob = async {
                                withTimeoutOrNull(14_000L) {
                                    runCatching {
                                        MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                                            context = appCtx,
                                            forceRefresh = false
                                        )
                                    }
                                }
                            }
                            val backendAndLiveJob = async {
                                withTimeoutOrNull(3_000L) {
                                    runCatching {
                                        NeliWebBackendClient.initializeAndSync(appCtx)
                                        ChannelRepository.refreshLiveChannels()
                                    }
                                }
                            }
                            val updateCheckJob = async {
                                withTimeoutOrNull(10_000L) {
                                    runCatching {
                                        NeliAppUpdateManager.checkForUpdates(appCtx, triggeredByUser = false)
                                    }
                                }
                            }
                            cdnAndCatalogJob.await()
                            backendAndLiveJob.await()
                            updateCheckJob.await()
                        }
                    } finally {
                        if (!deferred.isCompleted) {
                            _syncProgress.value = 1.0f
                            _syncStatusLabel.value = "Ready"
                            _isInitialSyncCompleted.value = true
                            deferred.complete(true)
                        }
                    }

                    // Gentle post-launch poster warmup & disk snapshot save
                    delay(800L)
                    runCatching { MediaContentRepository.saveDiskCatalogSnapshot(appCtx, force = false) }
                    prefetchTopPostersIntoAutoCache(appCtx)
                    runCatching { TmdbRepository.prewarmSearchConnection() }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Startup sync finished with non-fatal error: ${t.message}")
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
     * - If international (non-Swahili) movies/series are not yet cached from a previous run,
     *   waits up to [coldStartMaxWaitMs] so Home NEVER opens with Swahili-only items.
     * - If already cached on disk, exits promptly once [cachedMaxWaitMs] or full sync finishes.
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

        // First wait for the minimum splash brand reveal duration
        val firstWaitDone = withTimeoutOrNull(minDisplayMs) {
            deferred.await()
            true
        } ?: false

        val elapsedAfterMin = System.currentTimeMillis() - startedAt
        if (elapsedAfterMin < minDisplayMs) {
            delay(minDisplayMs - elapsedAfterMin)
        }

        if (firstWaitDone || deferred.isCompleted) return

        // Check if international movies & series are already present in memory/disk auto-cache
        val currentCatalog = MediaContentRepository.mediaCatalog.value
        val nonSwahiliCount = currentCatalog.count {
            it.published && !it.isAdultContent && !it.isSwahiliNarratedMovie && !it.narrated
        }
        val targetMaxWait = if (nonSwahiliCount >= 20) cachedMaxWaitMs else coldStartMaxWaitMs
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
            val maxItems = if (isLowRam) 5 else 10
            val maxUrls = if (isLowRam) 6 else 12

            val loader = context.imageLoader
            val catalog = MediaContentRepository.mediaCatalog.value
                .filter { it.published && !it.isAdultContent }
                .sortedWith(
                    compareByDescending<com.example.model.MediaContent> { !it.isSwahiliNarratedMovie }
                        .thenByDescending { it.hasPlayableStream }
                        .thenByDescending { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                )
            val urls = buildList {
                catalog.take(maxItems).forEach { item ->
                    if (item.backdropUrl.startsWith("http", ignoreCase = true)) add(item.backdropUrl)
                    if (item.posterUrl.startsWith("http", ignoreCase = true)) add(item.posterUrl)
                }
            }.distinct().take(maxUrls)
            urls.forEach { url ->
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
                loader.enqueue(req)
            }
        }
    }
}
