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
                // Phase 1: Instant persistent auto-cache hydration (disk snapshots, TMDB disk cache, channels, region)
                _syncStatusLabel.value = "Loading cached library..."
                _syncProgress.value = 0.20f
                runCatching { UserLocationManager.initialize(appCtx) }
                runCatching { NeliDirectAdsManager.initialize(appCtx) }
                runCatching { NeliAppUpdateManager.initialize(appCtx) }
                runCatching {
                    TmdbRepository.initSearchDiskCache(appCtx)
                    TmdbRepository.prewarmSearchConnection()
                }
                runCatching { MediaContentRepository.initializeAndPrewarmFromCache(appCtx) }
                runCatching { ChannelRepository.refreshLiveChannels() }

                _syncProgress.value = 0.42f
                _syncStatusLabel.value = "Syncing movies, series & Live TV..."

                // Phase 2: Parallel network syncs during splash so Home opens fully populated on TV & Mobile
                coroutineScope {
                    val localCatalogJob = async {
                        withTimeoutOrNull(4_500L) {
                            runCatching {
                                MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                                    context = appCtx,
                                    forceRefresh = false
                                )
                            }
                        }
                    }
                    val dailyFreshJob = async {
                        withTimeoutOrNull(5_200L) {
                            runCatching {
                                MediaContentRepository.syncDailyFreshCatalog(
                                    context = appCtx,
                                    force = false
                                )
                            }
                        }
                    }
                    val tmdbSpotlightJob = async {
                        withTimeoutOrNull(4_000L) {
                            runCatching {
                                TmdbRepository.refreshTmdbTrendingAndLatest(force = false)
                            }
                        }
                    }
                    val backendAndLiveJob = async {
                        withTimeoutOrNull(4_200L) {
                            runCatching {
                                NeliWebBackendClient.initializeAndSync(appCtx)
                                ChannelRepository.refreshLiveChannels()
                            }
                        }
                    }
                    val updateCheckJob = async {
                        withTimeoutOrNull(4_000L) {
                            runCatching {
                                NeliAppUpdateManager.checkForUpdates(appCtx, triggeredByUser = false)
                            }
                        }
                    }

                    localCatalogJob.await()
                    _syncProgress.value = 0.65f
                    dailyFreshJob.await()
                    _syncProgress.value = 0.80f
                    tmdbSpotlightJob.await()
                    backendAndLiveJob.await()
                    updateCheckJob.await()
                }

                // Complete splash transition immediately once catalog + channels + update check are ready;
                // persist disk snapshot & gentle poster prefetch silently afterward so UI never stutters.
                _syncProgress.value = 1.0f
                _syncStatusLabel.value = "Ready"
                _isInitialSyncCompleted.value = true
                deferred.complete(true)

                scope.launch {
                    delay(900L)
                    runCatching { MediaContentRepository.saveDiskCatalogSnapshot(appCtx, force = true) }
                    prefetchTopPostersIntoAutoCache(appCtx)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Startup sync finished with non-fatal error: ${t.message}")
                _syncProgress.value = 1.0f
                _syncStatusLabel.value = "Ready"
                _isInitialSyncCompleted.value = true
                deferred.complete(false)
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
