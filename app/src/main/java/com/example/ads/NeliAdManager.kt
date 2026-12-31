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
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs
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
    val exitInterstitialCooldownMs: Long = 2 * 60 * 1_000L, // 2-minute production cooldown
    val shortsFeedNativeEnabled: Boolean = true,
    val shortsPlayerBannerEnabled: Boolean = true,
    val optionalRewardedEnabled: Boolean = true
)

data class UnityAdsDiagnosticsState(
    val sdkInitialized: Boolean = false,
    val isSdkReady: Boolean = false,
    val isTestModeEnabled: Boolean = NeliAdManager.IS_TEST_MODE_ENABLED,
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

    // PRODUCTION MODE: Live Unity Ads ready for end users (0 ads on Android TV, Free-forever VIP emails, Admin, and VIP)
    const val IS_TEST_MODE_ENABLED: Boolean = false

    // Frequency & Quota Policies
    const val DAILY_INTERSTITIAL_CAP: Int = 18
    const val INTERSTITIAL_COOLDOWN_MS: Long = 2 * 60 * 1_000L // 2 minutes
    const val USAGE_REWARDED_AD_INTERVAL_MS: Long = 20 * 60 * 1_000L // 20 minutes active use
    const val CONTENT_UNLOCK_DURATION_MS: Long = 24 * 60 * 60 * 1_000L // 24 hours
    const val DOWNLOAD_QUOTA_WINDOW_MS: Long = 24 * 60 * 60 * 1_000L // 24-hour rolling reset
    const val FREE_DOWNLOADS_PER_24H: Int = 5 // 5 total content downloads (any mix of movies/series/episodes) per 24h
    const val FREE_MOVIES_PER_DAY: Int = 5
    const val FREE_SERIES_PER_DAY: Int = 5
    const val MAX_EXTRA_DOWNLOAD_TOKENS_PER_DAY: Int = 50 // Unlimited extra downloads via 1 rewarded ad each

    private const val NO_FILL_COOLDOWN_MS: Long = 15_000L // 15-second per-slot cooldown on transient NO_FILL
    private const val MAX_NO_FILL_COOLDOWN_MS: Long = 45_000L // 45-second max backoff
    private const val INLINE_SERIAL_GAP_MS: Long = 250L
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
    private var interstitialNoFillUntilMs: Long = 0L

    @Volatile
    private var interstitialConsecutiveNoFillCount: Int = 0

    @Volatile
    private var rewardedNoFillUntilMs: Long = 0L

    @Volatile
    private var rewardedConsecutiveNoFillCount: Int = 0

    @Volatile
    private var consecutiveBannerNoFillCount: Int = 0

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
    private var windowDownloadsUsed: Int = 0

    @Volatile
    private var downloadWindowStartMs: Long = 0L

    @Volatile
    private var activeUsageAccumulatedMs: Long = 0L

    @Volatile
    private var dailyRewardTokensEarned: Int = 0

    @Volatile
    private var dailyRewardTokensAvailable: Int = 0

    @Volatile
    private var isKidsAgeRestricted: Boolean = false

    private val _currentSignedInEmail = MutableStateFlow("")
    val currentSignedInEmail: StateFlow<String> = _currentSignedInEmail.asStateFlow()

    private val _isUsageContinueAdRequired = MutableStateFlow(false)
    val isUsageContinueAdRequired: StateFlow<Boolean> = _isUsageContinueAdRequired.asStateFlow()

    data class PendingDownloadAdGate(
        val contentTitle: String,
        val isSeries: Boolean,
        val usedCount: Int,
        val limitCount: Int,
        val resetCountdownLabel: String,
        val onProceedDownload: () -> Unit
    )

    private val _pendingDownloadGate = MutableStateFlow<PendingDownloadAdGate?>(null)
    val pendingDownloadGate: StateFlow<PendingDownloadAdGate?> = _pendingDownloadGate.asStateFlow()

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

    private val _isOfflineContentActive = MutableStateFlow(false)
    val isOfflineContentActive: StateFlow<Boolean> = _isOfflineContentActive.asStateFlow()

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

    fun setCurrentUserEmail(email: String?) {
        val clean = email?.trim().orEmpty()
        _currentSignedInEmail.value = clean
        if (isEmailExemptFromAdsAndLimits(clean)) {
            _isUsageContinueAdRequired.value = false
            _pendingDownloadGate.value = null
        }
    }

    fun isEmailExemptFromAdsAndLimits(email: String?): Boolean {
        val clean = email?.trim().orEmpty()
        if (clean.isBlank()) return false
        return NeliFreeForeverAccountsManager.isAdFreeVipEmail(clean) ||
            NeliAdminManager.isAdminEmail(clean)
    }

    private fun todayDayKey(nowMs: Long = System.currentTimeMillis()): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
    }

    @Synchronized
    private fun ensureQuotaDayFresh(context: Context? = null, nowMs: Long = System.currentTimeMillis()) {
        val today = todayDayKey(nowMs)
        if (context != null) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedWindowStart = prefs.getLong("dl_window_start_ms", downloadWindowStartMs)
            val savedWindowUsed = prefs.getInt("dl_window_used", windowDownloadsUsed)
            if (savedWindowStart > 0L) {
                downloadWindowStartMs = savedWindowStart
                windowDownloadsUsed = savedWindowUsed
            }
            val savedDay = prefs.getString("day_key", "")
            if (savedDay == today) {
                currentQuotaDayKey = today
                dailyInterstitialCount = prefs.getInt("interstitial_count", dailyInterstitialCount)
                dailyMovieDownloadsUsed = prefs.getInt("movie_dl_count", dailyMovieDownloadsUsed)
                dailySeriesDownloadsUsed = prefs.getInt("series_dl_count", dailySeriesDownloadsUsed)
                dailyRewardTokensEarned = prefs.getInt("reward_tokens_earned", dailyRewardTokensEarned)
                dailyRewardTokensAvailable = prefs.getInt("reward_tokens_avail", dailyRewardTokensAvailable)
                lastInterstitialShownAtMs = prefs.getLong("last_interstitial_ms", lastInterstitialShownAtMs)
            }
        }
        // Reset rolling 24-hour download window once 24 hours have elapsed
        if (downloadWindowStartMs > 0L && (nowMs - downloadWindowStartMs) >= DOWNLOAD_QUOTA_WINDOW_MS) {
            downloadWindowStartMs = 0L
            windowDownloadsUsed = 0
            dailyMovieDownloadsUsed = 0
            dailySeriesDownloadsUsed = 0
            persistQuotas(context)
        }
        if (currentQuotaDayKey != today) {
            currentQuotaDayKey = today
            dailyInterstitialCount = 0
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
                .putInt("dl_window_used", windowDownloadsUsed)
                .putLong("dl_window_start_ms", downloadWindowStartMs)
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

    fun setOfflineContentActive(active: Boolean) {
        _isOfflineContentActive.value = active
    }

    fun isOfflineOrDownloadedSource(channelId: String, streamUrl: String): Boolean {
        val idLower = channelId.trim().lowercase(Locale.US)
        val urlLower = streamUrl.trim().lowercase(Locale.US)
        return idLower.startsWith("dl_") ||
            urlLower.startsWith("file://") ||
            urlLower.startsWith("content://") ||
            urlLower.startsWith("/")
    }

    fun updateAgeRestrictedForKidsContent(isKids: Boolean) {
        isKidsAgeRestricted = isKids
    }

    fun isNoFillOrEmptyError(message: String?): Boolean {
        val lower = message.orEmpty().lowercase(Locale.US)
        return lower.contains("no_fill") ||
            lower.contains("no fill") ||
            lower.contains("no ad fill") ||
            lower.contains("no_ad_fill") ||
            lower.contains("load_no_fill") ||
            lower.contains("no ads") ||
            lower.contains("no_ads") ||
            lower.contains("empty") ||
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
        NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
        val subState = NeliSubscriptionManager.subscriptionState.value
        val activeEmail = subState.linkedUserEmail.ifBlank { _currentSignedInEmail.value }
        if (subState.isActiveNow) return false
        if (isEmailExemptFromAdsAndLimits(activeEmail)) return false
        if (isEmailExemptFromAdsAndLimits(_currentSignedInEmail.value)) return false
        if (NeliAdminManager.isAdminSessionActive.value) return false
        if (!sdkInitialized.get() && !isRunningOnEmulator() && !isRunningInRobolectricTest()) {
            runCatching { initialize(context.applicationContext) }
        }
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

    /**
     * Detects genuine Android Emulators (e.g., Cuttlefish/Goldfish/Ranchu/AVD) without false positives
     * on real phones, tablets, or Android TVs. Unity Ads production placements reject emulator traffic
     * with PUBLIC_ERROR_CODE_LOAD_NO_FILL, so live ad requests are skipped on emulators.
     */
    fun isRunningOnEmulator(): Boolean {
        if (isRunningInRobolectricTest()) return false
        val fingerprint = Build.FINGERPRINT.orEmpty().lowercase(Locale.US)
        val model = Build.MODEL.orEmpty().lowercase(Locale.US)
        val product = Build.PRODUCT.orEmpty().lowercase(Locale.US)
        val hardware = Build.HARDWARE.orEmpty().lowercase(Locale.US)
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase(Locale.US)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.US)
        val device = Build.DEVICE.orEmpty().lowercase(Locale.US)
        return hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            hardware.contains("cutf") ||
            hardware.contains("vsoc") ||
            product.contains("sdk_gphone") ||
            product.contains("emulator") ||
            product.contains("simulator") ||
            product.contains("vbox86") ||
            product.contains("cf_x86") ||
            product.contains("cf_arm") ||
            product.contains("aosp_cf") ||
            model.contains("emulator") ||
            model.contains("android sdk built for") ||
            model.contains("cuttlefish") ||
            fingerprint.contains("emulator") ||
            manufacturer.contains("genymotion") ||
            (brand.startsWith("generic") && device.startsWith("generic") && product.contains("sdk"))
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
        if (NeliTvDetector.isTelevision(appContext) || isRunningInRobolectricTest() || isRunningOnEmulator()) {
            _isSdkReady.value = false
            return
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            ensureQuotaDayFresh(appContext)
        }
        if (!isAdsAllowed(appContext)) return
        if (sdkInitialized.getAndSet(true)) {
            if (_isSdkReady.value) {
                preloadInterstitialAd(appContext)
            }
            return
        }

        mainHandler.post {
            try {
                // Production mode strictly enforced (IS_TEST_MODE_ENABLED = false)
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
        if (NeliTvDetector.isTelevision(appContext) || isRunningOnEmulator() || !isAdsAllowed(appContext)) return
        globalNoFillPausedUntilMs = 0L
        interstitialNoFillUntilMs = 0L
        interstitialConsecutiveNoFillCount = 0
        rewardedNoFillUntilMs = 0L
        rewardedConsecutiveNoFillCount = 0
        consecutiveBannerNoFillCount = 0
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
        if (_isInventoryPaused.value && nowMs >= globalNoFillPausedUntilMs) {
            _isInventoryPaused.value = false
        }
        val failedAt = inlineAdFailedAtByTag[tag] ?: 0L
        if (failedAt > 0L && nowMs - failedAt < NO_FILL_COOLDOWN_MS) return false
        return true
    }

    fun recordInlineAdFailure(tag: String, reason: String = "NO_FILL", nowMs: Long = System.currentTimeMillis()) {
        inlineAdFailedAtByTag[tag] = nowMs
        lastBannerFailedAtMs = nowMs
        if (isNoFillOrEmptyError(reason)) {
            consecutiveBannerNoFillCount = (consecutiveBannerNoFillCount + 1).coerceAtMost(5)
            // Only apply a brief global pause after 4+ consecutive banner NO_FILLs so a single transient
            // miss on one screen NEVER hides Unity banners across the rest of the app!
            if (consecutiveBannerNoFillCount >= 4) {
                val backoffMs = 20_000L
                globalNoFillPausedUntilMs = nowMs + backoffMs
                _isInventoryPaused.value = true
                mainHandler.postDelayed({
                    if (System.currentTimeMillis() >= globalNoFillPausedUntilMs) {
                        consecutiveBannerNoFillCount = 0
                        _isInventoryPaused.value = false
                    }
                }, backoffMs + 250L)
            }
        }
        _diagnosticsState.value = _diagnosticsState.value.copy(
            lastBannerStatus = "No Fill / Retry ($reason)",
            lastErrorReason = reason,
            isInventoryPaused = _isInventoryPaused.value,
            cooldownRemainingMs = (globalNoFillPausedUntilMs - nowMs).coerceAtLeast(0L)
        )
    }

    fun clearInlineAdFailure(tag: String) {
        inlineAdFailedAtByTag.remove(tag)
        consecutiveBannerNoFillCount = 0
        globalNoFillPausedUntilMs = 0L
        _isInventoryPaused.value = false
        _diagnosticsState.value = _diagnosticsState.value.copy(
            lastBannerStatus = "Loaded",
            lastErrorReason = "",
            isInventoryPaused = false,
            cooldownRemainingMs = 0L
        )
    }

    fun recordBannerClicked(tag: String) {
        Log.d(TAG, "Unity banner clicked: $tag")
        _diagnosticsState.value = _diagnosticsState.value.copy(
            lastBannerStatus = "Clicked ($tag)"
        )
    }

    @Volatile
    private var activeBannerLoadTag: String? = null

    @Volatile
    private var activeBannerLoadStartedAtMs: Long = 0L

    private const val BANNER_LOAD_SLOT_TTL_MS: Long = 12_000L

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
        interstitialNoFillUntilMs = 0L
        interstitialConsecutiveNoFillCount = 0
        rewardedNoFillUntilMs = 0L
        rewardedConsecutiveNoFillCount = 0
        consecutiveBannerNoFillCount = 0
        lastBannerFailedAtMs = 0L
        _isInventoryPaused.value = false
        inlineAdFailedAtByTag.clear()
        unlockedContentUntilMs.clear()
        activeEpisodeGraceMediaIds.clear()
        dailyMovieDownloadsUsed = 0
        dailySeriesDownloadsUsed = 0
        windowDownloadsUsed = 0
        downloadWindowStartMs = 0L
        activeUsageAccumulatedMs = 0L
        _isUsageContinueAdRequired.value = false
        _pendingDownloadGate.value = null
        dailyRewardTokensEarned = 0
        dailyRewardTokensAvailable = 0
    }

    // Mid-playback 20-minute watching ad gate disabled for clean playback UX
    // (Shorts scroll episode unlock rewarded ads remain active via showContinueWatchingRewardedAd).
    fun recordActiveAppUsageTick(context: Context, deltaMs: Long) {
        activeUsageAccumulatedMs = 0L
        _isUsageContinueAdRequired.value = false
    }

    fun reset20MinUsageTimer() {
        activeUsageAccumulatedMs = 0L
        _isUsageContinueAdRequired.value = false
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

    // Unified 5-Content / 24-Hour Rolling Download Quota Policy:
    // - 5 free downloads per 24h across ANY combination of movies/series/episodes.
    // - After 5 downloads, each additional download requires watching 1 rewarded ad.
    // - Resets automatically to 5 free downloads after 24 hours.
    // - Free-forever emails, Admin, VIP, and Android TV have ZERO download limits and ZERO ads.
    @Synchronized
    fun getRemainingFreeDownloads(context: Context?, nowMs: Long = System.currentTimeMillis()): Int {
        ensureQuotaDayFresh(context, nowMs)
        if (context != null && !isAdsAllowed(context)) return Int.MAX_VALUE
        return (FREE_DOWNLOADS_PER_24H - windowDownloadsUsed).coerceAtLeast(0)
    }

    @Synchronized
    fun formatResetCountdown(context: Context?, nowMs: Long = System.currentTimeMillis()): String {
        ensureQuotaDayFresh(context, nowMs)
        if (downloadWindowStartMs <= 0L) return "24h 0m"
        val remainingMs = (downloadWindowStartMs + DOWNLOAD_QUOTA_WINDOW_MS - nowMs).coerceAtLeast(0L)
        val totalMinutes = (remainingMs / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return "${hours}h ${mins}m"
    }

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
        if (windowDownloadsUsed < FREE_DOWNLOADS_PER_24H) return DownloadQuotaDecision.ALLOWED_FREE
        if (dailyRewardTokensAvailable > 0) return DownloadQuotaDecision.ALLOWED_REWARD_TOKEN
        return DownloadQuotaDecision.REQUIRES_REWARDED_AD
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
        if (context != null && !isAdsAllowed(context)) return
        if (downloadWindowStartMs == 0L) {
            downloadWindowStartMs = nowMs
        }
        if (windowDownloadsUsed < FREE_DOWNLOADS_PER_24H) {
            windowDownloadsUsed += 1
            if (isSeries) dailySeriesDownloadsUsed += 1 else dailyMovieDownloadsUsed += 1
        } else if (dailyRewardTokensAvailable > 0) {
            dailyRewardTokensAvailable -= 1
            windowDownloadsUsed += 1
            if (isSeries) dailySeriesDownloadsUsed += 1 else dailyMovieDownloadsUsed += 1
        }
        persistQuotas(context)
    }

    @Synchronized
    fun grantExtraDownloadToken(context: Context?, nowMs: Long = System.currentTimeMillis()): Boolean {
        ensureQuotaDayFresh(context, nowMs)
        dailyRewardTokensEarned += 1
        dailyRewardTokensAvailable += 1
        persistQuotas(context)
        return true
    }

    fun requestDownloadWithQuotaGate(
        context: Context,
        contentTitle: String,
        isSeries: Boolean = false,
        isRetry: Boolean = false,
        onProceedDownload: () -> Unit
    ) {
        val decision = evaluateDownloadQuota(context, isSeries = isSeries, isRetry = isRetry)
        if (decision == DownloadQuotaDecision.ALLOWED_FREE ||
            decision == DownloadQuotaDecision.ALLOWED_RETRY_FREE ||
            decision == DownloadQuotaDecision.ALLOWED_REWARD_TOKEN
        ) {
            recordDownloadStarted(context, isSeries = isSeries, isRetry = isRetry)
            onProceedDownload()
            return
        }
        if (!isRewardedReady) preloadRewardedVideoAd(context.applicationContext)
        _pendingDownloadGate.value = PendingDownloadAdGate(
            contentTitle = contentTitle.ifBlank { "this title" },
            isSeries = isSeries,
            usedCount = windowDownloadsUsed.coerceAtLeast(FREE_DOWNLOADS_PER_24H),
            limitCount = FREE_DOWNLOADS_PER_24H,
            resetCountdownLabel = formatResetCountdown(context),
            onProceedDownload = onProceedDownload
        )
    }

    fun clearPendingDownloadGate() {
        _pendingDownloadGate.value = null
    }

    fun preloadInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        val nowMs = System.currentTimeMillis()
        if (!_isSdkReady.value || isInterstitialReady || !isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isRunningInRobolectricTest() || isRunningOnEmulator()) return
        if (nowMs < interstitialNoFillUntilMs) return
        if (!isInterstitialLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                UnityAds.load(
                    PLACEMENT_INTERSTITIAL,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(placementId: String?) {
                            isInterstitialLoading.set(false)
                            isInterstitialReady = true
                            interstitialConsecutiveNoFillCount = 0
                            interstitialNoFillUntilMs = 0L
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
                            val isNoFill = error == UnityAds.UnityAdsLoadError.NO_FILL || isNoFillOrEmptyError(message)
                            if (isNoFill) {
                                interstitialConsecutiveNoFillCount = (interstitialConsecutiveNoFillCount + 1).coerceAtMost(3)
                                val backoffMs = (NO_FILL_COOLDOWN_MS * interstitialConsecutiveNoFillCount).coerceAtMost(MAX_NO_FILL_COOLDOWN_MS)
                                interstitialNoFillUntilMs = System.currentTimeMillis() + backoffMs
                                mainHandler.postDelayed({
                                    if (!isInterstitialReady && _isSdkReady.value && isAdsAllowed(appContext)) {
                                        preloadInterstitialAd(appContext)
                                    }
                                }, backoffMs + 500L)
                            }
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastInterstitialStatus = if (isNoFill) "No Fill (Retry queued)" else "Failed (${error?.name.orEmpty()})",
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
        val nowMs = System.currentTimeMillis()
        if (!_isSdkReady.value || isRewardedReady || !isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isRunningInRobolectricTest() || isRunningOnEmulator()) return
        if (nowMs < rewardedNoFillUntilMs) return
        if (!isRewardedLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                UnityAds.load(
                    PLACEMENT_REWARDED,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(placementId: String?) {
                            isRewardedLoading.set(false)
                            isRewardedReady = true
                            rewardedConsecutiveNoFillCount = 0
                            rewardedNoFillUntilMs = 0L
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
                            val isNoFill = error == UnityAds.UnityAdsLoadError.NO_FILL || isNoFillOrEmptyError(message)
                            if (isNoFill) {
                                rewardedConsecutiveNoFillCount = (rewardedConsecutiveNoFillCount + 1).coerceAtMost(3)
                                val backoffMs = (NO_FILL_COOLDOWN_MS * rewardedConsecutiveNoFillCount).coerceAtMost(MAX_NO_FILL_COOLDOWN_MS)
                                rewardedNoFillUntilMs = System.currentTimeMillis() + backoffMs
                                mainHandler.postDelayed({
                                    if (!isRewardedReady && _isSdkReady.value && isAdsAllowed(appContext)) {
                                        preloadRewardedVideoAd(appContext)
                                    }
                                }, backoffMs + 500L)
                            }
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = if (isNoFill) "No Fill (Retry queued)" else "Failed (${error?.name.orEmpty()})",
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
        if (activity == null || isRunningInRobolectricTest() || isRunningOnEmulator() || activity.isFinishing || activity.isDestroyed) {
            onProceed()
            return
        }
        ensureQuotaDayFresh(activity, nowMs)
        if (!isAdsAllowed(activity) ||
            !isDeviceOnline(activity) ||
            _isOfflineContentActive.value ||
            _isMidnightContentActive.value ||
            _isCatalogLoadingOrError.value ||
            _isAdCurrentlyDisplaying.value ||
            NeliDirectAdsManager.isDirectPopupVisible.value
        ) {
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
                if (activity.isFinishing || activity.isDestroyed) {
                    safeProceed()
                    return@post
                }
                runCatching {
                    activity.window?.clearFlags(
                        android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    )
                }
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

                        override fun onUnityAdsShowClick(placementId: String?) {
                            Log.d(TAG, "Unity interstitial clicked: $placementId")
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastInterstitialStatus = "Clicked ($placementTag)"
                            )
                        }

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
            isRunningOnEmulator() ||
            activity.isFinishing ||
            activity.isDestroyed
        ) {
            onSkippedOrUnavailable()
            return
        }
        if (!isAdsAllowed(activity) ||
            !isDeviceOnline(activity) ||
            _isOfflineContentActive.value ||
            _isMidnightContentActive.value ||
            _isAdCurrentlyDisplaying.value
        ) {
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
                if (activity.isFinishing || activity.isDestroyed) {
                    finishWithResult(false)
                    return@post
                }
                runCatching {
                    activity.window?.clearFlags(
                        android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    )
                }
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

                        override fun onUnityAdsShowClick(placementId: String?) {
                            Log.d(TAG, "Unity rewarded clicked: $placementId")
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                lastRewardedStatus = "Clicked ($PLACEMENT_REWARDED)"
                            )
                        }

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

    internal fun onFullscreenAdActivityDestroyed() {
        mainHandler.postDelayed({
            if (_isAdCurrentlyDisplaying.value) {
                _isAdCurrentlyDisplaying.value = false
            }
        }, 400L)
    }

    /**
     * Shows a Unity Rewarded Video for "Watch an ad to continue watching" (20-min usage gate or next Short TV episode).
     * Exempts Free-forever emails, Admin, VIP, and Android TV immediately.
     */
    fun showContinueWatchingRewardedAd(
        activity: Activity?,
        onContinueGranted: () -> Unit,
        onAdSkipped: () -> Unit = {}
    ) {
        if (activity == null ||
            isRunningInRobolectricTest() ||
            isRunningOnEmulator() ||
            activity.isFinishing ||
            activity.isDestroyed ||
            !isAdsAllowed(activity)
        ) {
            onContinueGranted()
            return
        }
        if (!isDeviceOnline(activity) || _isAdCurrentlyDisplaying.value) {
            onContinueGranted()
            return
        }
        if (!isRewardedReady) {
            preloadRewardedVideoAd(activity.applicationContext)
            // Graceful no-fill fallback so users are never permanently locked out if Unity has no fill
            onContinueGranted()
            return
        }
        offerOptionalRewardedAd(
            activity = activity,
            onRewardEarned = { onContinueGranted() },
            onSkippedOrUnavailable = { onAdSkipped() }
        )
    }

    /**
     * Shows a Unity Rewarded Video when download quota needs an extra token (after 5 free downloads/24h).
     */
    fun showDownloadRewardedAd(
        activity: Activity?,
        isSeries: Boolean = false,
        isRetry: Boolean = false,
        onProceed: () -> Unit,
        onSkipped: () -> Unit = {}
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
        if (activity == null || isRunningInRobolectricTest() || isRunningOnEmulator() || activity.isFinishing || activity.isDestroyed) {
            onProceed()
            return
        }
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity) || _isAdCurrentlyDisplaying.value) {
            onProceed()
            return
        }
        if (!isRewardedReady) {
            preloadRewardedVideoAd(activity.applicationContext)
            // Graceful fallback when Unity has no fill so download still works
            grantExtraDownloadToken(activity)
            recordDownloadStarted(activity, isSeries = isSeries, isRetry = false)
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
                onSkipped()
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
    val signedInEmail by NeliAdManager.currentSignedInEmail.collectAsState()
    val isAdminSession by NeliAdminManager.isAdminSessionActive.collectAsState()
    val isSdkReady by NeliAdManager.isSdkReady.collectAsState()
    val isInventoryPaused by NeliAdManager.isInventoryPaused.collectAsState()
    val isCatalogBlocked by NeliAdManager.isCatalogLoadingOrError.collectAsState()
    val isMidnightActive by NeliAdManager.isMidnightContentActive.collectAsState()
    val isOfflineContentActive by NeliAdManager.isOfflineContentActive.collectAsState()
    val placementCfg by NeliAdManager.placementConfig.collectAsState()

    val isEnabledByConfig = when {
        adTag.contains("home", ignoreCase = true) -> placementCfg.homepageBannerEnabled
        adTag.contains("short", ignoreCase = true) -> placementCfg.shortsPlayerBannerEnabled
        adTag.contains("player", ignoreCase = true) -> placementCfg.playerPortraitBannerEnabled
        else -> true
    }

    val isVipAdFree = subState.isActiveNow ||
        NeliAdManager.isEmailExemptFromAdsAndLimits(subState.linkedUserEmail) ||
        NeliAdManager.isEmailExemptFromAdsAndLimits(signedInEmail) ||
        isAdminSession

    val bannerKey = "banner_$adTag"
    var hasLoadedOnce by remember(adTag) { mutableStateOf(false) }
    var isFailed by remember(adTag) { mutableStateOf(false) }
    var slotTurnGranted by remember(adTag) { mutableStateOf(false) }
    var retryAttempt by remember(adTag) { mutableStateOf(0) }

    if (!isEnabledByConfig ||
        isVipAdFree ||
        isMidnightActive ||
        isOfflineContentActive ||
        NeliTvDetector.isTelevision(context) ||
        !NeliAdManager.isAdsAllowed(context) ||
        NeliAdManager.isRunningInRobolectricTest() ||
        NeliAdManager.isRunningOnEmulator() ||
        (!hasLoadedOnce && !NeliAdManager.isDeviceOnline(context))
    ) {
        return
    }

    // Warm up Unity Ads SDK even if the catalog is still finishing initial sync so banners appear right away
    LaunchedEffect(isSdkReady) {
        if (!isSdkReady) {
            NeliAdManager.initialize(context)
        }
    }

    if (!hasLoadedOnce && isCatalogBlocked) {
        return
    }

    val isPriorityBanner = adTag.contains("shorts_player", ignoreCase = true) ||
        adTag.contains("shorts_below", ignoreCase = true) ||
        adTag.contains("shorts_above", ignoreCase = true) ||
        adTag.contains("player_portrait", ignoreCase = true)

    LaunchedEffect(adTag, isSdkReady, isInventoryPaused, retryAttempt) {
        if (!isSdkReady) {
            NeliAdManager.initialize(context)
            return@LaunchedEffect
        }
        if (!hasLoadedOnce && isFailed && !isInventoryPaused) {
            if (!NeliAdManager.canRequestInlineAd(bannerKey)) {
                delay(15_500L)
            }
            if (!isInventoryPaused && NeliAdManager.canRequestInlineAd(bannerKey)) {
                isFailed = false
                slotTurnGranted = false
                retryAttempt += 1
            }
            return@LaunchedEffect
        }
        if (!hasLoadedOnce && isSdkReady && !isInventoryPaused && !slotTurnGranted && !isFailed) {
            if (!NeliAdManager.canRequestInlineAd(bannerKey)) {
                isFailed = true
                return@LaunchedEffect
            }
            // Brief settle delay so fast scroll flings don't waste requests while normal viewing loads promptly
            if (!isPriorityBanner) {
                delay(250L)
            }
            if (NeliAdManager.isInventoryPaused.value || !NeliAdManager.canRequestInlineAd(bannerKey)) {
                isFailed = true
                return@LaunchedEffect
            }
            val waitMs = NeliAdManager.reserveInlineRequestDelayMs()
            if (waitMs > 0L) delay(waitMs)
            var attempts = 0
            while (!NeliAdManager.tryAcquireBannerLoadSlot(bannerKey) && attempts < 20) {
                if (NeliAdManager.isInventoryPaused.value || !NeliAdManager.canRequestInlineAd(bannerKey)) {
                    isFailed = true
                    return@LaunchedEffect
                }
                delay(250L)
                attempts++
            }
            if (NeliAdManager.isInventoryPaused.value || !NeliAdManager.canRequestInlineAd(bannerKey)) {
                NeliAdManager.releaseBannerLoadSlot(bannerKey)
                isFailed = true
                return@LaunchedEffect
            }
            if (NeliAdManager.tryAcquireBannerLoadSlot(bannerKey)) {
                slotTurnGranted = true
            } else {
                NeliAdManager.releaseBannerLoadSlot(bannerKey)
                isFailed = true
            }
        }
    }

    if (!hasLoadedOnce && (!isSdkReady || !slotTurnGranted || isFailed || isInventoryPaused || !NeliAdManager.canRequestInlineAd(bannerKey))) {
        return
    }

    val activity = remember(context) { NeliAdManager.findActivity(context) } ?: return
    val bannerHolder = remember(adTag, retryAttempt) { arrayOfNulls<BannerView>(1) }
    val loadedFlag = remember(adTag, retryAttempt) { AtomicBoolean(false) }
    var bannerLayoutVersion by remember(adTag, retryAttempt) { mutableStateOf(0) }

    DisposableEffect(adTag, retryAttempt) {
        onDispose {
            NeliAdManager.releaseBannerLoadSlot(bannerKey)
            runCatching { bannerHolder[0]?.destroy() }
            bannerHolder[0] = null
        }
    }

    // Unity Ads 4.22.0 requires BannerView to have a real visible non-zero height and alpha = 1f
    // during load()+show(); once loaded (`hasLoadedOnce = true`), the BannerView stays mounted
    // permanently and is never torn down by subsequent Unity background auto-refresh hiccups.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("unity_banner_$adTag"),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.runtime.key(adTag, retryAttempt) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                factory = { ctx ->
                    val density = ctx.resources.displayMetrics.density
                    val bannerWidthPx = (320f * density).roundToInt()
                    val bannerHeightPx = (50f * density).roundToInt()

                    val container = BannerTouchFrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            bannerHeightPx
                        )
                        visibility = View.VISIBLE
                    }
                    try {
                        val bannerView = BannerView(
                            activity,
                            NeliAdManager.PLACEMENT_BANNER,
                            UnityBannerSize(320, 50)
                        ).apply {
                            visibility = View.VISIBLE
                            isEnabled = true
                            isClickable = true
                            isFocusable = true
                            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                        }
                        bannerView.listener = object : BannerView.IListener {
                            override fun onBannerLoaded(bannerAdView: BannerView?) {
                                loadedFlag.set(true)
                                container.post {
                                    hasLoadedOnce = true
                                    isFailed = false
                                    bannerLayoutVersion += 1
                                    container.forceRelayoutBannerChildren()
                                    NeliAdManager.clearInlineAdFailure(bannerKey)
                                }
                                // Allow brief window for Unity's internal show() to finish before next banner starts
                                container.postDelayed({
                                    container.forceRelayoutBannerChildren()
                                    NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                }, 600L)
                            }

                            override fun onBannerShown(bannerAdView: BannerView?) {
                                loadedFlag.set(true)
                                container.post {
                                    hasLoadedOnce = true
                                    isFailed = false
                                    bannerLayoutVersion += 1
                                    container.forceRelayoutBannerChildren()
                                    NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                }
                            }

                            override fun onBannerClick(bannerAdView: BannerView?) {
                                NeliAdManager.recordBannerClicked(bannerKey)
                            }

                            override fun onBannerFailedToLoad(bannerAdView: BannerView?, errorInfo: BannerErrorInfo?) {
                                // CRITICAL: If this banner already loaded and is displaying on screen,
                                // NEVER destroy or hide it on a later background auto-refresh no-fill!
                                if (loadedFlag.get() || hasLoadedOnce) {
                                    NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                    container.post {
                                        bannerView.visibility = View.VISIBLE
                                        container.forceRelayoutBannerChildren()
                                    }
                                    return
                                }
                                val reason = listOfNotNull(
                                    errorInfo?.errorCode?.name,
                                    errorInfo?.errorMessage
                                ).joinToString(": ").ifBlank { "NO_FILL" }
                                // Record global NO_FILL pause SYNCHRONOUSLY BEFORE releasing the slot
                                // so queued banners never slip through and trigger back-to-back NO_FILL errors.
                                NeliAdManager.recordInlineAdFailure(
                                    tag = bannerKey,
                                    reason = reason
                                )
                                NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                container.post {
                                    isFailed = true
                                    runCatching { bannerAdView?.destroy() }
                                    bannerHolder[0] = null
                                }
                            }

                            override fun onBannerLeftApplication(bannerView: BannerView?) {
                                NeliAdManager.recordBannerClicked(bannerKey)
                            }
                        }
                        bannerHolder[0] = bannerView
                        val lp = FrameLayout.LayoutParams(
                            bannerWidthPx,
                            bannerHeightPx,
                            Gravity.CENTER
                        )
                        container.addView(bannerView, lp)

                        // Trigger Unity BannerView.load() only once attached, laid out with real size, visible, and not paused
                        var loadDispatched = false
                        val triggerLoad = {
                            if (!loadDispatched &&
                                !activity.isFinishing &&
                                !activity.isDestroyed &&
                                bannerHolder[0] === bannerView &&
                                container.isAttachedToWindow &&
                                container.width > 0 &&
                                container.height > 0
                            ) {
                                if (!loadedFlag.get() && !hasLoadedOnce &&
                                    (NeliAdManager.isInventoryPaused.value || !NeliAdManager.canRequestInlineAd(bannerKey))
                                ) {
                                    loadDispatched = true
                                    NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                    isFailed = true
                                    runCatching { bannerView.destroy() }
                                    bannerHolder[0] = null
                                } else {
                                    loadDispatched = true
                                    runCatching { bannerView.load() }.onFailure { err ->
                                        NeliAdManager.releaseBannerLoadSlot(bannerKey)
                                        if (!loadedFlag.get() && !hasLoadedOnce) {
                                            isFailed = true
                                            NeliAdManager.recordInlineAdFailure(bannerKey, err.message ?: "LOAD_EXCEPTION")
                                        }
                                    }
                                }
                            }
                        }

                        container.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            if (!loadDispatched && container.width > 0 && container.height > 0) {
                                container.post { triggerLoad() }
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
                        if (!loadedFlag.get() && !hasLoadedOnce) {
                            isFailed = true
                            NeliAdManager.recordInlineAdFailure(bannerKey, e.message ?: "LOAD_EXCEPTION")
                        }
                    }
                    container
                },
                update = { container ->
                    // Re-measure & lay out Unity's dynamically added WebView ONLY when load/show
                    // version actually advances — NEVER on every Compose scroll/recomposition!
                    if (bannerLayoutVersion > 0 && container.lastRelayoutVersion != bannerLayoutVersion) {
                        container.lastRelayoutVersion = bannerLayoutVersion
                        container.post { container.forceRelayoutBannerChildren() }
                    }
                },
                onRelease = { container ->
                    NeliAdManager.releaseBannerLoadSlot(bannerKey)
                    runCatching { bannerHolder[0]?.destroy() }
                    bannerHolder[0] = null
                    runCatching { container.removeAllViews() }
                }
            )
        }
    }
}

/**
 * Custom FrameLayout host for Unity Ads [BannerView] inside Jetpack Compose scrollable containers
 * (`LazyColumn`, `PullToRefreshBox`, `VerticalPager`).
 *
 * - Prevents parent Compose scrollables from swallowing taps on the embedded Unity WebView while
 *   releasing interception once a vertical scroll drag exceeds `scaledTouchSlop`.
 * - Forces a synchronous Android measure+layout pass on dynamically added Unity WebView children
 *   after async `onBannerLoaded` / `onBannerShown` callbacks so hit-testing bounds stay accurate.
 */
private class BannerTouchFrameLayout(context: Context) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    var lastRelayoutVersion: Int = -1

    init {
        isClickable = false
        isFocusable = false
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (dy > touchSlop && dy > dx) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
        }
        val handled = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    fun forceRelayoutBannerChildren() {
        if (!isAttachedToWindow) return
        val w = width
        val h = height
        if (w > 0 && h > 0) {
            measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            )
            layout(left, top, right, bottom)
        }
        enableInteractiveDescendants(this)
    }

    private fun enableInteractiveDescendants(view: View) {
        if (view !== this && !view.isEnabled) {
            view.isEnabled = true
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                enableInteractiveDescendants(view.getChildAt(i))
            }
        }
    }
}
