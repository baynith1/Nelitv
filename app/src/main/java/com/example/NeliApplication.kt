package com.example

import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.example.ads.NeliAdManager
import com.example.player.NativeLogSuppressor
import com.example.ui.theme.NeliThemeManager
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Application class for Neli TV.
 *
 * - Provides a high-performance singleton Coil [ImageLoader] with browser User-Agent headers
 *   and memory/disk caching so all Live TV channel logos, Movie posters, Series, and Adult
 *   thumbnails load reliably and quickly.
 * - Ensures Unity Ads fullscreen interstitial & rewarded activities stay strictly inside clickable
 *   Android 15/16 safe insets with zero overlay or touch interference.
 */
class NeliApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        NativeLogSuppressor.suppressNonFatalNativeLogs()
        installAutoCrashCatcher()
        super.onCreate()
        NeliThemeManager.initialize(this)
        com.example.data.NeliPosterRecoveryBus.initialize(this)
        registerUnityFullscreenAdTouchFix()
        val appCtx = applicationContext
        // Immediately kick off unified splash sync & auto-cache hydration at t=0ms
        com.example.data.NeliStartupSyncManager.startSyncIfNeeded(appCtx)

        // Offload secondary non-critical warmups AFTER splash & first Home frame settle cleanly
        // at background priority so low/mid-range phones stay silky smooth on very first launch.
        Thread({
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            } catch (_: Throwable) {
            }
            try {
                com.example.data.NeliSubscriptionManager.initialize(appCtx)
            } catch (_: Throwable) {
            }
            try {
                com.example.data.NeliAdminManager.initialize(appCtx)
            } catch (_: Throwable) {
            }
            try {
                Thread.sleep(1_800L)
            } catch (_: InterruptedException) {
            }
            try {
                com.example.player.TokenManager.initializeVault(appCtx)
            } catch (_: Throwable) {
            }
            ensureWebViewCacheDir()
            if (!com.example.data.ChannelRepository.USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM) {
                try {
                    com.example.player.NeliLocalStreamEngine.warmUpAzamCdnAndTokenAsync()
                } catch (_: Throwable) {
                }
                try {
                    com.example.data.AzamResolverRepository.init(appCtx)
                } catch (_: Throwable) {
                }
            }
            try {
                com.example.data.NeliCatalogBackgroundSyncJobService.schedulePeriodicSync(appCtx)
            } catch (_: Throwable) {
            }
            try {
                Thread.sleep(1_200L)
            } catch (_: InterruptedException) {
            }
            try {
                com.example.data.local.NeliDatabase.getInstance(appCtx)
            } catch (_: Throwable) {
            }
        }, "NeliAppStartupWarmup").start()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runCatching {
            val isAggressive = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
            if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                coil.Coil.imageLoader(this).memoryCache?.trimMemory(level)
            }
            com.example.data.TmdbRepository.trimMemoryCaches(aggressive = isAggressive)
        }
    }

    /**
     * Global auto-catch safety net for non-fatal background thread exceptions (e.g., third-party
     * SDKs, transient network/decoder worker crashes) so the TV & Mobile UI stays smooth and alive.
     */
    private fun installAutoCrashCatcher() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val isMainThread = thread.id == android.os.Looper.getMainLooper().thread.id
            if (!isMainThread && throwable !is OutOfMemoryError && throwable !is VirtualMachineError) {
                android.util.Log.e(
                    "NeliAutoCatch",
                    "Caught non-fatal background crash on ${thread.name}: ${throwable.message}",
                    throwable
                )
            } else {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    /**
     * Fixes Unity Ads 4.22.0 fullscreen Interstitial & Rewarded clickability on Android 15/16 (targetSdk 36):
     * - Pads `android.R.id.content` by systemBars + displayCutout insets so Close/Skip/Install/CTA buttons
     *   NEVER render underneath the status bar, camera cutout, or navigation bar.
     * - Clears any non-touchable window flags and re-enables interactive WebView descendants.
     * - Stops any floating overlay service while the fullscreen ad is active.
     */
    private fun registerUnityFullscreenAdTouchFix() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private fun isUnityFullscreenAdActivity(activity: Activity): Boolean {
                val name = activity.javaClass.name
                return name.startsWith("com.unity3d.")
            }

            private fun ensureInteractiveWebViews(view: View) {
                if (view is WebView) {
                    view.isEnabled = true
                    view.isClickable = true
                    view.isFocusable = true
                    view.isFocusableInTouchMode = true
                } else if (view is ViewGroup) {
                    for (i in 0 until view.childCount) {
                        ensureInteractiveWebViews(view.getChildAt(i))
                    }
                }
            }

            private fun applySafeInsetsAndTouchability(activity: Activity) {
                runCatching {
                    activity.window?.clearFlags(
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    )
                    val contentView = activity.findViewById<View>(android.R.id.content) ?: return
                    contentView.setBackgroundColor(Color.BLACK)
                    ViewCompat.setOnApplyWindowInsetsListener(contentView) { v, windowInsets ->
                        val safe = windowInsets.getInsets(
                            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                        )
                        v.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                        ensureInteractiveWebViews(v)
                        windowInsets
                    }
                    ViewCompat.requestApplyInsets(contentView)
                    contentView.post {
                        ensureInteractiveWebViews(contentView)
                        contentView.requestLayout()
                    }
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                if (isUnityFullscreenAdActivity(activity)) {
                    runCatching { com.example.ai.NeliAiSystemOverlayService.stop(activity) }
                    applySafeInsetsAndTouchability(activity)
                }
            }

            override fun onActivityStarted(activity: Activity) {
                if (isUnityFullscreenAdActivity(activity)) {
                    applySafeInsetsAndTouchability(activity)
                }
            }

            override fun onActivityResumed(activity: Activity) {
                if (isUnityFullscreenAdActivity(activity)) {
                    applySafeInsetsAndTouchability(activity)
                }
            }

            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) {
                if (isUnityFullscreenAdActivity(activity)) {
                    NeliAdManager.onFullscreenAdActivityDestroyed()
                }
            }
        })
    }

    private fun ensureWebViewCacheDir() {
        try {
            val webViewCacheDir = java.io.File(cacheDir, "WebView/Default/HTTP Cache/Code Cache/js")
            if (!webViewCacheDir.exists()) {
                webViewCacheDir.mkdirs()
            }
            // Clear empty or corrupt unsigned WebView Finch variations seed files if present
            val webViewDataDir = getDir("webview", MODE_PRIVATE)
            listOf("variations_seed", "variations_seed_new").forEach { seedName ->
                val seedFile = java.io.File(webViewDataDir, seedName)
                if (seedFile.exists() && seedFile.length() == 0L) {
                    runCatching { seedFile.delete() }
                }
            }
            // Keep WebView HTTP cache lean so repeated embedded playback never bloats device storage
            // (strictly touches HTTP Cache only — never cookies, localStorage, or login state).
            val httpCacheRoot = java.io.File(cacheDir, "WebView/Default/HTTP Cache")
            if (httpCacheRoot.exists() && httpCacheRoot.isDirectory) {
                val maxWebViewCacheBytes = 25L * 1024L * 1024L
                val cacheFiles = httpCacheRoot.walkTopDown().filter { it.isFile }.toList()
                var totalBytes = cacheFiles.sumOf { it.length() }
                if (totalBytes > maxWebViewCacheBytes) {
                    val targetBytes = 15L * 1024L * 1024L
                    for (file in cacheFiles.sortedBy { it.lastModified() }) {
                        if (totalBytes <= targetBytes) break
                        val len = file.length()
                        if (runCatching { file.delete() }.getOrDefault(false)) {
                            totalBytes -= len
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun isLowRamPhone(): Boolean {
        return runCatching {
            val am = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager
            am != null && (am.isLowRamDevice || am.memoryClass <= 192)
        }.getOrDefault(false)
    }

    override fun newImageLoader(): ImageLoader {
        val lowRam = isLowRamPhone()
        val imageDispatcher = Dispatcher().apply {
            maxRequests = if (lowRam) 12 else 28
            maxRequestsPerHost = if (lowRam) 6 else 12
        }
        val imageHttpClient = OkHttpClient.Builder()
            .dispatcher(imageDispatcher)
            .connectionPool(ConnectionPool(if (lowRam) 6 else 12, 3, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val original = chain.request()
                val reqBuilder = original.newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    .header(
                        "Accept",
                        "image/avif,image/webp,image/apng,image/png,image/jpeg,image/*;q=0.8,*/*;q=0.5"
                    )
                if (original.header("Referer").isNullOrBlank()) {
                    val host = original.url.host
                    val scheme = original.url.scheme
                    if (host.isNotBlank() && !host.contains("tmdb.org", ignoreCase = true)) {
                        reqBuilder.header("Referer", "$scheme://$host/")
                    }
                }
                chain.proceed(reqBuilder.build())
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (lowRam) 0.10 else 0.14)
                    .build()
            }
            .diskCachePolicy(CachePolicy.ENABLED)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("neli_image_cache"))
                    .maxSizeBytes(if (lowRam) 20L * 1024L * 1024L else 35L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
