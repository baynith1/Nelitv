package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import com.example.BuildConfig
import com.example.data.NeliAdminManager
import com.example.data.NeliFreeForeverAccountsManager
import com.example.data.NeliSubscriptionManager
import com.example.ui.tv.NeliTvDetector
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * NeliPlay Ad Placement Policy & Controls (Unity Ads SDK 4.22.0).
 * - Game ID: 800534255
 * - Organization Core ID: 11270749429576
 * - Placements: BP_Banner_Android, BP_Interstitial_Android, BP_Rewarded_Android
 * - Zero ads on Android TV, Midnight (18+), VIP, and Admin sessions.
 * - Banners collapse cleanly to 0dp before load and on no-fill.
 */
data class AdPlacementConfig(
    val homepageBannerEnabled: Boolean = true,
    val homepageNativeEnabled: Boolean = true,
    val searchNativeInterval: Int = 7,
    val movieDetailsMrecEnabled: Boolean = true,
    val seriesDetailsAdEnabled: Boolean = true,
    val playerPortraitBannerEnabled: Boolean = true,
    val exitInterstitialCooldownMs: Long = 30 * 60 * 1_000L, // 30-minute cooldown
    val shortsFeedNativeEnabled: Boolean = true,
    val shortsPlayerBannerEnabled: Boolean = true,
    val optionalRewardedEnabled: Boolean = true
)

data class UnityAdsDiagnosticsState(
    val sdkInitialized: Boolean = false,
    val isSdkReady: Boolean = false,
    val isTestModeEnabled: Boolean = BuildConfig.DEBUG,
    val gameId: String = NeliAdManager.UNITY_GAME_ID,
    val orgCoreId: String = NeliAdManager.UNITY_ORG_CORE_ID,
    val lastBannerStatus: String = "Idle",
    val lastInterstitialStatus: String = "Idle",
    val lastRewardedStatus: String = "Idle",
    val lastErrorReason: String = "",
    val isMidnightSuppressed: Boolean = false,
    val isInventoryPaused: Boolean = false,
    val cooldownRemainingMs: Long = 0L,
    val dailyInterstitialsShown: Int = 0,
    val dailyInterstitialCap: Int = NeliAdManager.DAILY_INTERSTITIAL_CAP
)

enum class DownloadQuotaDecision {
    ALLOWED_FREE,
    ALLOWED_RETRY_FREE,
    ALLOWED_REWARD_TOKEN,
    REQUIRES_REWARDED_AD,
    DAILY_CAP_REACHED
}

object NeliAdManager {

    private const val TAG = "NeliUnityAds"

    const val UNITY_GAME_ID: String = "800534255"
    const val UNITY_ORG_CORE_ID: String = "11270749429576"
    const val PLACEMENT_BANNER: String = "BP_Banner_Android"
    const val PLACEMENT_INTERSTITIAL: String = "BP_Interstitial_Android"
    const val PLACEMENT_REWARDED: String = "BP_Rewarded_Android"
    const val APP_ADS_TXT_LINE: String = "unityads.com, 11270749429576, DIRECT"

    // Test Ads enabled so user can visually verify every Unity Ads placement across mobile pages (0 ads on Android TV)
    const val IS_TEST_MODE_ENABLED: Boolean = true

    // Frequency & Quota Policies
    const val DAILY_INTERSTITIAL_CAP: Int = 5
    const val INTERSTITIAL_COOLDOWN_MS: Long = 30 * 60 * 1_000L // 30 minutes
    const val CONTENT_UNLOCK_DURATION_MS: Long = 24 * 60 * 60 * 1_000L // 24 hours
    const val FREE_MOVIES_PER_DAY: Int = 3
    const val FREE_SERIES_PER_DAY: Int = 2
    const val MAX_EXTRA_DOWNLOAD_TOKENS_PER_DAY: Int = 5

    private const val NO_FILL_COOLDOWN_MS: Long = 30_000L
    private const val INLINE_SERIAL_GAP_MS: Long = 350L
    private const val PREFS_NAME = "neli_unity_ads_quota_prefs"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sdkInitialized = AtomicBoolean(false)
    private val isInterstitialLoading = AtomicBoolean(false)
    private val isRewardedLoading = AtomicBoolean(false)
    private val inlineAdFailedAtByTag = ConcurrentHashMap<String, Long>()
    private val unlockedContentUntilMs = ConcurrentHashMap<String, Long>()
    private val activeEpisodeGraceMediaIds = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var isInterstitialReady: Boolean = false

    @Volatile
    private var isRewardedReady: Boolean = false

    @Volatile
    private var lastInterstitialShownAtMs: Long = 0L

    @Volatile
    private var globalNoFillPausedUntilMs: Long = 0L

    @Volatile
    private var nextInlineSlotWindowAtMs: Long = 0L

    @Volatile
    private var lastBannerFailedAtMs: Long = 0L

    @Volatile
    private var currentQuotaDayKey: String = todayDayKey()

    @Volatile
    private var dailyInterstitialCount: Int = 0

    @Volatile
    private var dailyMovieDownloadsUsed: Int = 0

    @Volatile
    private var dailySeriesDownloadsUsed: Int = 0

    @Volatile
    private var dailyRewardTokensEarned: Int = 0

    @Volatile
    private var dailyRewardTokensAvailable: Int = 0

    @Volatile
    private var isKidsAgeRestricted: Boolean = false

    private val _placementConfig = MutableStateFlow(AdPlacementConfig())
    val placementConfig: StateFlow<AdPlacementConfig> = _placementConfig.asStateFlow()

    private val _isCatalogLoadingOrError = MutableStateFlow(false)
    val isCatalogLoadingOrError: StateFlow<Boolean> = _isCatalogLoadingOrError.asStateFlow()

    private val _isSdkReady = MutableStateFlow(false)
    val isSdkReady: StateFlow<Boolean> = _isSdkReady.asStateFlow()

    private val _isAdCurrentlyDisplaying = MutableStateFlow(false)
    val isAdCurrentlyDisplaying: StateFlow<Boolean> = _isAdCurrentlyDisplaying.asStateFlow()

    private val _isInventoryPaused = MutableStateFlow(false)
    val isInventoryPaused: StateFlow<Boolean> = _isInventoryPaused.asStateFlow()

    private val _isMidnightContentActive = MutableStateFlow(false)
    val isMidnightContentActive: StateFlow<Boolean> = _isMidnightContentActive.asStateFlow()

    private val _diagnosticsState = MutableStateFlow(
        UnityAdsDiagnosticsState(
            sdkInitialized = false,
            isSdkReady = false,
            isTestModeEnabled = IS_TEST_MODE_ENABLED,
            gameId = UNITY_GAME_ID,
            orgCoreId = UNITY_ORG_CORE_ID
        )
    )
    val diagnosticsState: StateFlow<UnityAdsDiagnosticsState> = _diagnosticsState.asStateFlow()

    private fun todayDayKey(nowMs: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
    }

    @Synchronized
    private fun ensureQuotaDayFresh(context: Context? = null, nowMs: Long = System.currentTimeMillis()) {
        val today = todayDayKey(nowMs)
        if (context != null) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedDay = prefs.getString("day_key", "")
            if (savedDay == today) {
                currentQuotaDayKey = today
                dailyInterstitialCount = prefs.getInt("interstitial_count", dailyInterstitialCount)
                dailyMovieDownloadsUsed = prefs.getInt("movie_dl_count", dailyMovieDownloadsUsed)
                dailySeriesDownloadsUsed = prefs.getInt("series_dl_count", dailySeriesDownloadsUsed)
                dailyRewardTokensEarned = prefs.getInt("reward_tokens_earned", dailyRewardTokensEarned)
                dailyRewardTokensAvailable = prefs.getInt("reward_tokens_avail", dailyRewardTokensAvailable)
                lastInterstitialShownAtMs = prefs.getLong("last_interstitial_ms", lastInterstitialShownAtMs)
                return
            }
        }
        if (currentQuotaDayKey != today) {
            currentQuotaDayKey = today
            dailyInterstitialCount = 0
            dailyMovieDownloadsUsed = 0
            dailySeriesDownloadsUsed = 0
            dailyRewardTokensEarned = 0
            dailyRewardTokensAvailable = 0
            persistQuotas(context)
        }
    }

    private fun persistQuotas(context: Context?) {
        if (context == null) return
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("day_key", currentQuotaDayKey)
                .putInt("interstitial_count", dailyInterstitialCount)
                .putInt("movie_dl_count", dailyMovieDownloadsUsed)
                .putInt("series_dl_count", dailySeriesDownloadsUsed)
                .putInt("reward_tokens_earned", dailyRewardTokensEarned)
                .putInt("reward_tokens_avail", dailyRewardTokensAvailable)
                .putLong("last_interstitial_ms", lastInterstitialShownAtMs)
                .apply()
        }
    }

    fun setPlacementConfig(config: AdPlacementConfig) {
        _placementConfig.value = config
    }

    fun setCatalogLoadingOrErrorState(isLoading: Boolean, hasError: Boolean) {
        _isCatalogLoadingOrError.value = isLoading || hasError
    }

    fun setMidnightContentActive(active: Boolean) {
        _isMidnightContentActive.value = active
        _diagnosticsState.value = _diagnosticsState.value.copy(isMidnightSuppressed = active)
    }

    fun updateAgeRestrictedForKidsContent(isKids: Boolean) {
        isKidsAgeRestricted = isKids
    }

    fun isNoFillOrEmptyError(message: String?): Boolean {
        val lower = message.orEmpty().lowercase(Locale.US)
        return lower.contains("no_fill") ||
            lower.contains("no fill") ||
            lower.contains("empty") ||
            lower.contains("no_ads") ||
            lower.contains("internal_error")
    }

    fun refreshDiagnosticsSnapshot(nowMs: Long = System.currentTimeMillis()): UnityAdsDiagnosticsState {
        ensureQuotaDayFresh(null, nowMs)
        val cooldownLeft = (globalNoFillPausedUntilMs - nowMs).coerceAtLeast(0L)
        val updated = _diagnosticsState.value.copy(
            sdkInitialized = sdkInitialized.get(),
            isSdkReady = _isSdkReady.value,
            isTestModeEnabled = IS_TEST_MODE_ENABLED,
            isMidnightSuppressed = false,
            isInventoryPaused = _isInventoryPaused.value || cooldownLeft > 0L,
            cooldownRemainingMs = cooldownLeft,
            dailyInterstitialsShown = dailyInterstitialCount
        )
        _diagnosticsState.value = updated
        return updated
    }

    fun isAdsAllowed(context: Context): Boolean {
        if (NeliTvDetector.isTelevision(context)) return false
        val subState = NeliSubscriptionManager.subscriptionState.value
        val activeEmail = subState.linkedUserEmail
        if (subState.isActiveNow) return false
        if (NeliFreeForeverAccountsManager.isAdFreeVipEmail(activeEmail)) return false
        if (NeliAdminManager.isAdminSessionActive.value) return false
        return true
    }

    fun isDeviceOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    fun isRunningInRobolectricTest(): Boolean {
        return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
    }

    internal fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        ensureQuotaDayFresh(appContext)
        if (NeliTvDetector.isTelevision(appContext) || isRunningInRobolectricTest()) {
            _isSdkReady.value = false
            return
        }
        if (!isAdsAllowed(appContext)) return
        if (sdkInitialized.getAndSet(true)) {
            if (_isSdkReady.value) {
                preloadInterstitialAd(appContext)
                preloadRewardedVideoAd(appContext)
            }
            return
        }

        mainHandler.post {
            try {
                UnityAds.initialize(
                    appContext,
                    UNITY_GAME_ID,
                    IS_TEST_MODE_ENABLED,
                    object : IUnityAdsInitializationListener {
                        override fun onInitializationComplete() {
                            _isSdkReady.value = true
                            _isInventoryPaused.value = false
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                sdkInitialized = true,
                                isSdkReady = true,
                                lastErrorReason = ""
                            )
                            preloadInterstitialAd(appContext)
                            preloadRewardedVideoAd(appContext)
                        }

                        override fun onInitializationFailed(
                            error: UnityAds.UnityAdsInitializationError?,
                            message: String?
                        ) {
                            sdkInitialized.set(false)
                            _isSdkReady.value = false
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                sdkInitialized = false,
                                isSdkReady = false,
                                lastErrorReason = "${error?.name.orEmpty()}: ${message.orEmpty()}"
                            )
                            Log.w(TAG, "Unity Ads init failed: $error $message")
                        }
                    }
                )
            } catch (e: Throwable) {
                sdkInitialized.set(false)
                _isSdkReady.value = false
                Log.w(TAG, "Unity Ads init exception: ${e.message}")
            }
        }
    }

    fun onNetworkRestored(context: Context) {
        val appContext = context.applicationContext
        if (NeliTvDetector.isTelevision(appContext) || !isAdsAllowed(appContext)) return
        globalNoFillPausedUntilMs = 0L
        lastBannerFailedAtMs = 0L
        inlineAdFailedAtByTag.clear()
        _isInventoryPaused.value = false
        if (!sdkInitialized.get()) {
            initialize(appContext)
        } else if (_isSdkReady.value) {
            preloadInterstitialAd(appContext)
            preloadRewardedVideoAd(appContext)
        }
    }

    fun canRequestInlineAd(tag: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs < globalNoFillPausedUntilMs) return false
        val failedAt = inlineAdFailedAtByTag[tag] ?: 0L
        if (failedAt > 0L && nowMs - failedAt < NO_FILL_COOLDOWN_MS) return false
        return true
    }

    fun recordInlineAdFailure(tag: String, reason: String = "NO_FILL", nowMs: Long = System.currentTimeMillis()) {
        inlineAdFailedAtByTag[tag] = nowMs
        _diagnosticsState.value = _diagnosticsState.value.copy(
            lastBannerStatus = "No Fill / Hidden ($reason)",
            lastErrorReason = reason
        )
    }

    fun clearInlineAdFailure(tag: String) {
        inlineAdFailedAtByTag.remove(tag)
        _diagnosticsState.value = _diagnosticsState.value.copy(
            lastBannerStatus = "Loaded",
            lastErrorReason = ""
        )
    }

    @Volatile
    private var activeBannerLoadTag: String? = null

    @Volatile
    private var activeBannerLoadStartedAtMs: Long = 0L

    private const val BANNER_LOAD_SLOT_TTL_MS: Long = 6_000L

    @Synchronized
    fun tryAcquireBannerLoadSlot(tag: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val current = activeBannerLoadTag
        if (current == null || current == tag || (nowMs - activeBannerLoadStartedAtMs) >= BANNER_LOAD_SLOT_TTL_MS) {
            activeBannerLoadTag = tag
            activeBannerLoadStartedAtMs = nowMs
            return true
        }
        return false
    }

    @Synchronized
    fun releaseBannerLoadSlot(tag: String) {
        if (activeBannerLoadTag == tag) {
            activeBannerLoadTag = null
            activeBannerLoadStartedAtMs = 0L
        }
    }

    @Synchronized
    fun reserveInlineRequestDelayMs(nowMs: Long = System.currentTimeMillis()): Long {
        val startAt = maxOf(nowMs, nextInlineSlotWindowAtMs)
        nextInlineSlotWindowAtMs = startAt + INLINE_SERIAL_GAP_MS
        return (startAt - nowMs).coerceAtLeast(0L)
    }

    fun hasReadyInterstitialAd(): Boolean = isInterstitialReady

    fun hasReadyRewardedAd(): Boolean = isRewardedReady

    fun canShowInterstitialNow(nowMs: Long = System.currentTimeMillis()): Boolean {
        ensureQuotaDayFresh(null, nowMs)
        if (dailyInterstitialCount >= DAILY_INTERSTITIAL_CAP) return false
        val cooldown = _placementConfig.value.exitInterstitialCooldownMs.coerceAtLeast(INTERSTITIAL_COOLDOWN_MS)
        return lastInterstitialShownAtMs == 0L || (nowMs - lastInterstitialShownAtMs) >= cooldown
    }

    internal fun resetInterstitialCooldownForTest() {
        lastInterstitialShownAtMs = 0L
        dailyInterstitialCount = 0
        globalNoFillPausedUntilMs = 0L
        lastBannerFailedAtMs = 0L
        inlineAdFailedAtByTag.clear()
        unlockedContentUntilMs.clear()
        activeEpisodeGraceMediaIds.clear()
        dailyMovieDownloadsUsed = 0
        dailySeriesDownloadsUsed = 0
        dailyRewardTokensEarned = 0
        dailyRewardTokensAvailable = 0
    }

    // 24h Rewarded Unlock & Active Episode Grace
    fun grantContent24hUnlock(mediaId: String, nowMs: Long = System.currentTimeMillis()) {
        val key = mediaId.trim()
        if (key.isBlank()) return
        unlockedContentUntilMs[key] = nowMs + CONTENT_UNLOCK_DURATION_MS
        activeEpisodeGraceMediaIds.add(key)
    }

    fun hasActiveContent24hUnlock(mediaId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = mediaId.trim()
        if (key.isBlank()) return false
        val expiry = unlockedContentUntilMs[key] ?: return false
        return nowMs < expiry || activeEpisodeGraceMediaIds.contains(key)
    }

    fun markActiveEpisodeStarted(mediaId: String) {
        val key = mediaId.trim()
        if (key.isNotBlank()) activeEpisodeGraceMediaIds.add(key)
    }

    fun markActiveEpisodeEnded(mediaId: String) {
        activeEpisodeGraceMediaIds.remove(mediaId.trim())
    }

    // Download Quota Policy: 3 free movies + 2 free series/day, retries = 0, +1 token via rewarded ad up to 5/day
    @Synchronized
    fun evaluateDownloadQuota(
        context: Context?,
        isSeries: Boolean,
        isRetry: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): DownloadQuotaDecision {
        ensureQuotaDayFresh(context, nowMs)
        if (isRetry) return DownloadQuotaDecision.ALLOWED_RETRY_FREE
        if (context != null && !isAdsAllowed(context)) return DownloadQuotaDecision.ALLOWED_FREE
        if (isSeries) {
            if (dailySeriesDownloadsUsed < FREE_SERIES_PER_DAY) return DownloadQuotaDecision.ALLOWED_FREE
        } else {
            if (dailyMovieDownloadsUsed < FREE_MOVIES_PER_DAY) return DownloadQuotaDecision.ALLOWED_FREE
        }
        if (dailyRewardTokensAvailable > 0) return DownloadQuotaDecision.ALLOWED_REWARD_TOKEN
        if (dailyRewardTokensEarned < MAX_EXTRA_DOWNLOAD_TOKENS_PER_DAY) {
            return DownloadQuotaDecision.REQUIRES_REWARDED_AD
        }
        return DownloadQuotaDecision.DAILY_CAP_REACHED
    }

    @Synchronized
    fun recordDownloadStarted(
        context: Context?,
        isSeries: Boolean,
        isRetry: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ) {
        ensureQuotaDayFresh(context, nowMs)
        if (isRetry) return
        if (isSeries) {
            if (dailySeriesDownloadsUsed < FREE_SERIES_PER_DAY) {
                dailySeriesDownloadsUsed += 1
            } else if (dailyRewardTokensAvailable > 0) {
                dailyRewardTokensAvailable -= 1
            }
        } else {
            if (dailyMovieDownloadsUsed < FREE_MOVIES_PER_DAY) {
                dailyMovieDownloadsUsed += 1
            } else if (dailyRewardTokensAvailable > 0) {
                dailyRewardTokensAvailable -= 1
            }
        }
        persistQuotas(context)
    }

    @Synchronized
    fun grantExtraDownloadToken(context: Context?, nowMs: Long = System.currentTimeMillis()): Boolean {
        ensureQuotaDayFresh(context, nowMs)
        if (dailyRewardTokensEarned >= MAX_EXTRA_DOWNLOAD_TOKENS_PER_DAY) return false
        dailyRewardTokensEarned += 1
        dailyRewardTokensAvailable += 1
        persistQuotas(context)
        return true
    }

    fun preloadInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        if (!_isSdkReady.value || isInterstitialReady || !isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isRunningInRobolectricTest()) return
        if (!isInterstitialLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                UnityAds.load(
                    PLACEMENT_INTERSTITIAL,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(placementId: String?) {
                            isInterstitialLoading.set(false)
                            isInterstitialReady = true
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastInterstitialStatus = "Ready ($PLACEMENT_INTERSTITIAL)"
                            )
                        }

                        override fun onUnityAdsFailedToLoad(
                            placementId: String?,
                            error: UnityAds.UnityAdsLoadError?,
                            message: String?
                        ) {
                            isInterstitialLoading.set(false)
                            isInterstitialReady = false
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastInterstitialStatus = "Failed (${error?.name.orEmpty()})",
                                lastErrorReason = message.orEmpty()
                            )
                        }
                    }
                )
            } catch (e: Throwable) {
                isInterstitialLoading.set(false)
                Log.w(TAG, "Interstitial preload error: ${e.message}")
            }
        }
    }

    fun preloadRewardedVideoAd(context: Context) {
        val appContext = context.applicationContext
        if (!_isSdkReady.value || isRewardedReady || !isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isRunningInRobolectricTest()) return
        if (!isRewardedLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                UnityAds.load(
                    PLACEMENT_REWARDED,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(placementId: String?) {
                            isRewardedLoading.set(false)
                            isRewardedReady = true
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = "Ready ($PLACEMENT_REWARDED)"
                            )
                        }

                        override fun onUnityAdsFailedToLoad(
                            placementId: String?,
                            error: UnityAds.UnityAdsLoadError?,
                            message: String?
                        ) {
                            isRewardedLoading.set(false)
                            isRewardedReady = false
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = "Failed (${error?.name.orEmpty()})",
                                lastErrorReason = message.orEmpty()
                            )
                        }
                    }
                )
            } catch (e: Throwable) {
                isRewardedLoading.set(false)
                Log.w(TAG, "Rewarded preload error: ${e.message}")
            }
        }
    }

    fun showAppOpenAdIfAvailable(activity: Activity, onComplete: () -> Unit = {}) {
        // Respect user playback & strict frequency caps: never block cold launch with forced interstitials
        if (isAdsAllowed(activity) && _isSdkReady.value && !isInterstitialReady) {
            preloadInterstitialAd(activity.applicationContext)
        }
        onComplete()
    }

    fun showChannelOpeningAd(
        activity: Activity?,
        channelName: String,
        channelId: String,
        onProceed: () -> Unit
    ) {
        // Active video playback start MUST NEVER be interrupted by a blocking interstitial.
        onProceed()
    }

    fun showExitToCatalogInterstitial(
        activity: Activity?,
        placementTag: String = "player_exit_catalog",
        nowMs: Long = System.currentTimeMillis(),
        onProceed: () -> Unit = {}
    ) {
        if (activity == null || isRunningInRobolectricTest() || activity.isFinishing || activity.isDestroyed) {
            onProceed()
            return
        }
        ensureQuotaDayFresh(activity, nowMs)
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity) || _isCatalogLoadingOrError.value || _isAdCurrentlyDisplaying.value) {
            onProceed()
            return
        }
        if (!canShowInterstitialNow(nowMs)) {
            if (!isInterstitialReady) preloadInterstitialAd(activity)
            onProceed()
            return
        }
        if (!isInterstitialReady) {
            preloadInterstitialAd(activity)
            onProceed()
            return
        }

        isInterstitialReady = false
        val finished = AtomicBoolean(false)
        val safeProceed = {
            if (finished.compareAndSet(false, true)) {
                _isAdCurrentlyDisplaying.value = false
                mainHandler.post { onProceed() }
            }
        }

        mainHandler.post {
            try {
                _isAdCurrentlyDisplaying.value = true
                UnityAds.show(
                    activity,
                    PLACEMENT_INTERSTITIAL,
                    UnityAdsShowOptions(),
                    object : IUnityAdsShowListener {
                        override fun onUnityAdsShowFailure(
                            placementId: String?,
                            error: UnityAds.UnityAdsShowError?,
                            message: String?
                        ) {
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastInterstitialStatus = "Show Failed (${error?.name.orEmpty()})",
                                lastErrorReason = message.orEmpty()
                            )
                            preloadInterstitialAd(activity.applicationContext)
                            safeProceed()
                        }

                        override fun onUnityAdsShowStart(placementId: String?) {
                            val shownAt = System.currentTimeMillis()
                            ensureQuotaDayFresh(activity, shownAt)
                            dailyInterstitialCount += 1
                            lastInterstitialShownAtMs = shownAt
                            persistQuotas(activity)
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastInterstitialStatus = "Displayed ($placementTag)",
                                dailyInterstitialsShown = dailyInterstitialCount
                            )
                        }

                        override fun onUnityAdsShowClick(placementId: String?) = Unit

                        override fun onUnityAdsShowComplete(
                            placementId: String?,
                            state: UnityAds.UnityAdsShowCompletionState?
                        ) {
                            preloadInterstitialAd(activity.applicationContext)
                            safeProceed()
                        }
                    }
                )
            } catch (e: Throwable) {
                Log.w(TAG, "Interstitial show exception: ${e.message}")
                safeProceed()
            }
        }
    }

    fun offerOptionalRewardedAd(
        activity: Activity?,
        onRewardEarned: () -> Unit,
        onSkippedOrUnavailable: () -> Unit = {}
    ) {
        if (!_placementConfig.value.optionalRewardedEnabled ||
            _isMidnightContentActive.value ||
            activity == null ||
            isRunningInRobolectricTest() ||
            activity.isFinishing ||
            activity.isDestroyed
        ) {
            onSkippedOrUnavailable()
            return
        }
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity) || _isAdCurrentlyDisplaying.value) {
            onSkippedOrUnavailable()
            return
        }
        if (!isRewardedReady) {
            preloadRewardedVideoAd(activity)
            onSkippedOrUnavailable()
            return
        }

        isRewardedReady = false
        val finished = AtomicBoolean(false)
        val finishWithResult: (Boolean) -> Unit = { rewarded ->
            if (finished.compareAndSet(false, true)) {
                _isAdCurrentlyDisplaying.value = false
                mainHandler.post {
                    if (rewarded) onRewardEarned() else onSkippedOrUnavailable()
                }
            }
        }

        mainHandler.post {
            try {
                _isAdCurrentlyDisplaying.value = true
                UnityAds.show(
                    activity,
                    PLACEMENT_REWARDED,
                    UnityAdsShowOptions(),
                    object : IUnityAdsShowListener {
                        override fun onUnityAdsShowFailure(
                            placementId: String?,
                            error: UnityAds.UnityAdsShowError?,
                            message: String?
                        ) {
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = "Show Failed (${error?.name.orEmpty()})",
                                lastErrorReason = message.orEmpty()
                            )
                            preloadRewardedVideoAd(activity.applicationContext)
                            finishWithResult(false)
                        }

                        override fun onUnityAdsShowStart(placementId: String?) {
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = "Playing ($PLACEMENT_REWARDED)"
                            )
                        }

                        override fun onUnityAdsShowClick(placementId: String?) = Unit

                        override fun onUnityAdsShowComplete(
                            placementId: String?,
                            state: UnityAds.UnityAdsShowCompletionState?
                        ) {
                            preloadRewardedVideoAd(activity.applicationContext)
                            val completed = state == UnityAds.UnityAdsShowCompletionState.COMPLETED
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = if (completed) "Completed" else "Skipped"
                            )
                            finishWithResult(completed)
                        }
                    }
                )
            } catch (e: Throwable) {
                Log.w(TAG, "Rewarded show exception: ${e.message}")
                finishWithResult(false)
            }
        }
    }

    /**
     * Shows a Unity Rewarded Video when download quota needs an extra token.
     * Graceful no-ad fallback: if no ad is filled/ready, allows the download to proceed cleanly.
     */
    fun showDownloadRewardedAd(
        activity: Activity?,
        isSeries: Boolean = false,
        isRetry: Boolean = false,
        onProceed: () -> Unit
    ) {
        val decision = evaluateDownloadQuota(activity, isSeries = isSeries, isRetry = isRetry)
        if (decision == DownloadQuotaDecision.ALLOWED_FREE ||
            decision == DownloadQuotaDecision.ALLOWED_RETRY_FREE ||
            decision == DownloadQuotaDecision.ALLOWED_REWARD_TOKEN
        ) {
            recordDownloadStarted(activity, isSeries = isSeries, isRetry = isRetry)
            onProceed()
            return
        }
        if (activity == null || isRunningInRobolectricTest() || activity.isFinishing || activity.isDestroyed) {
            onProceed()
            return
        }
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity) || _isAdCurrentlyDisplaying.value) {
            onProceed()
            return
        }
        if (!isRewardedReady) {
            preloadRewardedVideoAd(activity)
            // No-ad fallback: never block user download when inventory has no fill
            onProceed()
            return
        }

        offerOptionalRewardedAd(
            activity = activity,
            onRewardEarned = {
                grantExtraDownloadToken(activity)
                recordDownloadStarted(activity, isSeries = isSeries, isRetry = false)
                onProceed()
            },
            onSkippedOrUnavailable = {
                // Graceful fallback if Unity fails mid-show
                onProceed()
            }
        )
    }
}

/**
 * Production Unity Ads Banner Composable (`BP_Banner_Android`, 320x50).
 * - Zero ads on Android TV, Midnight (18+), VIP, and Admin sessions.
 * - Strictly collapses to 0dp before load and on no-fill / error.
 */
@Composable
fun NeliUnityBannerAd(
    adTag: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    val isAdminSession by NeliAdminManager.isAdminSessionActive.collectAsState()
    val isSdkReady by NeliAdManager.isSdkReady.collectAsState()
    val isInventoryPaused by NeliAdManager.isInventoryPaused.collectAsState()
    val isCatalogBlocked by NeliAdManager.isCatalogLoadingOrError.collectAsState()
    val isMidnightActive by NeliAdManager.isMidnightContentActive.collectAsState()
    val placementCfg by NeliAdManager.placementConfig.collectAsState()

    val isEnabledByConfig = when {
        adTag.contains("home", ignoreCase = true) -> placementCfg.homepageBannerEnabled
        adTag.contains("short", ignoreCase = true) -> placementCfg.shortsPlayerBannerEnabled
        adTag.contains("player", ignoreCase = true) -> placementCfg.playerPortraitBannerEnabled
        else -> true
    }

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (!isEnabledByConfig ||
        isVipAdFree ||
        isCatalogBlocked ||
        NeliTvDetector.isTelevision(context) ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    val bannerKey = "banner_$adTag"
    var isAdLoaded by remember(adTag) { mutableStateOf(false) }
    var isFailed by remember(adTag) { mutableStateOf(!NeliAdManager.canRequestInlineAd(bannerKey)) }
    var slotTurnGranted by remember(adTag) { mutableStateOf(false) }

    LaunchedEffect(adTag, isSdkReady, isInventoryPaused) {
        NeliAdManager.initialize(context.applicationContext)
        if (isSdkReady && !isInventoryPaused && NeliAdManager.canRequestInlineAd(bannerKey) && !slotTurnGranted) {
            val waitMs = NeliAdManager.reserveInlineRequestDelayMs()
            if (waitMs > 0L) delay(waitMs)
            // Serialize BP_Banner_Android loads so Unity Ads never hits concurrent show timeouts
            var attempts = 0
            while (!NeliAdManager.tryAcquireBannerLoadSlot(bannerKey) && attempts < 20) {
                delay(350L)
                attempts++
            }
            if (NeliAdManager.canRequestInlineAd(bannerKey) && NeliAdManager.tryAcquireBannerLoadSlot(bannerKey)) {
                slotTurnGranted = true
            } else {
                NeliAdManager.releaseBannerLoadSlot(bannerKey)
                isFailed = true
            }
        }
    }

    if (!isSdkReady || !slotTurnGranted || isFailed || (!isAdLoaded && (isInventoryPaused || !NeliAdManager.canRequestInlineAd(bannerKey)))) {
        return
    }

    val activity = remember(context) { NeliAdManager.findActivity(context) } ?: return
    val bannerHolder = remember(adTag) { arrayOfNulls<BannerView>(1) }

    DisposableEffect(adTag) {
        onDispose {
            NeliAdManager.releaseBannerLoadSlot(bannerKey)
            runCatching { bannerHolder[0]?.destroy() }
            bannerHolder[0] = null
        }
    }

    // Measure inner Unity BannerView at full 320x50dp so its WebView renders/shows without timeout,
    // while reporting 0px height to the parent container until onBannerLoaded fires (zero blank space).
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val bannerHeightPx = 50.dp.roundToPx()
                val placeable = measurable.measure(
                    constraints.copy(minHeight = bannerHeightPx, maxHeight = bannerHeightPx)
                )
                val reportedHeight = if (isAdLoaded) bannerHeightPx else 0
                layout(placeable.width, reportedHeight) {
                    placeable.placeRelative(0, 0)
                }
            }
            .alpha(if (isAdLoaded) 1f else 0f)
            .testTag("unity_banner_$adTag"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                val density = ctx.resources.displayMetrics.density
                val bannerWidthPx = (320f * density).roundToInt()
                val bannerHeightPx = (50f * density).roundToInt()

                val container = FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        bannerHeightPx
                    )
                }
                try {
                    val bannerView = BannerView(
                        activity,
                        NeliAdManager.PLACEMENT_BANNER,
                        UnityBannerSize(320, 50)
                    )
                    bannerView.listener = object : BannerView.IListener {
                        override fun onBannerLoaded(bannerAdView: BannerView?) {
                            NeliAdManager.releaseBannerLoadSlot(bannerKey)
                            isAdLoaded = true
                            isFailed = false
                            NeliAdManager.clearInlineAdFailure(bannerKey)
                        }

                        override fun onBannerShown(bannerAdView: BannerView?) {
                            NeliAdManager.releaseBannerLoadSlot(bannerKey)
                            isAdLoaded = true
                            isFailed = false
                        }

                        override fun onBannerClick(bannerAdView: BannerView?) = Unit

                        override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                            NeliAdManager.releaseBannerLoadSlot(bannerKey)
                            isAdLoaded = false
                            isFailed = true
                            runCatching { bannerAdView?.destroy() }
                            bannerHolder[0] = null
                            NeliAdManager.recordInlineAdFailure(
                                tag = bannerKey,
                                reason = errorInfo?.errorMessage ?: "NO_FILL"
                            )
                        }

                        override fun onBannerLeftApplication(bannerView: BannerView?) = Unit
                    }
                    bannerHolder[0] = bannerView
                    val lp = FrameLayout.LayoutParams(
                        bannerWidthPx,
                        bannerHeightPx,
                        Gravity.CENTER
                    )
                    container.addView(bannerView, lp)

                    // Trigger Unity BannerView.load() only once attached & laid out on the Activity window
                    val triggerLoad = {
                        if (!activity.isFinishing && !activity.isDestroyed && bannerHolder[0] === bannerView) {
                            runCatching { bannerView.load() }.onFailure { err ->
                                NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                isAdLoaded = false
                                isFailed = true
                                NeliAdManager.recordInlineAdFailure(bannerKey, err.message ?: "LOAD_EXCEPTION")
                            }
                        }
                    }
                    if (container.isAttachedToWindow) {
                        container.post { triggerLoad() }
                    } else {
                        container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: View) {
                                v.removeOnAttachStateChangeListener(this)
                                v.post { triggerLoad() }
                            }

                            override fun onViewDetachedFromWindow(v: View) = Unit
                        })
                    }
                } catch (e: Throwable) {
                    NeliAdManager.releaseBannerLoadSlot(bannerKey)
                    isAdLoaded = false
                    isFailed = true
                    NeliAdManager.recordInlineAdFailure(bannerKey, e.message ?: "LOAD_EXCEPTION")
                }
                container
            }
        )
    }
}
