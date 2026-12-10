package com.example.ads

import android.app.Activity
import android.content.Context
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.NeliAdminManager
import com.example.data.NeliFreeForeverAccountsManager
import com.example.data.NeliSubscriptionManager
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.tv.NeliTvDetector
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.ads.banner.BannerListener
import com.startapp.sdk.ads.banner.Mrec
import com.startapp.sdk.ads.nativead.NativeAdDetails
import com.startapp.sdk.ads.nativead.NativeAdPreferences
import com.startapp.sdk.ads.nativead.StartAppNativeAd
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production Start.io (SDK 5.x) Monetization Manager for Neliplay.
 *
 * Strictly Production Mode (`IS_TEST_MODE_ENABLED = false`):
 * - App Name: `Neliplay`
 * - Real Start.io App ID: `211775983`
 * - Publisher app-ads.txt: `start.io, 161782875, DIRECT`
 * - All Google AdMob code & dependencies have been completely removed.
 *
 * Ad Formats Supported on Mobile & Tablet (Strictly ZERO Ads on Android Smart TV / VIP / Admin):
 * 1. App Open / Return Interstitial (`StartAppAd` AUTOMATIC / FULLPAGE)
 * 2. Opening Movie / Live TV Channel Interstitial & Video (`StartAppAd` VIDEO / AUTOMATIC)
 * 3. Rewarded Video for Downloads (`StartAppAd` REWARDED_VIDEO with `setVideoListener`)
 * 4. Standard Inline Banners (`com.startapp.sdk.ads.banner.Banner`)
 * 5. MREC 300x250 Rich Display / Video Units (`com.startapp.sdk.ads.banner.Mrec`)
 * 6. Native Feed Cards (`com.startapp.sdk.ads.nativead.StartAppNativeAd`)
 */
object NeliAdManager {

    private const val TAG = "NeliStartIoAds"

    const val IS_TEST_MODE_ENABLED: Boolean = false
    const val START_IO_APP_NAME: String = "Neliplay"
    const val START_IO_APP_ID: String = "211775983"
    const val START_IO_PUBLISHER_ID: String = "161782875"
    const val APP_ADS_TXT_LINE: String = "start.io, 161782875, DIRECT"

    private const val APP_OPEN_MIN_INTERVAL_MS: Long = 35_000L
    private const val INTERSTITIAL_COOLDOWN_MS: Long = 22_000L
    private const val NATIVE_RELOAD_INTERVAL_MS: Long = 90_000L
    private const val MAX_AD_RETRY_ATTEMPTS: Int = 4
    private const val AD_SHOW_WATCHDOG_MS: Long = 2_800L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sdkInitialized = AtomicBoolean(false)
    private val isInterstitialLoading = AtomicBoolean(false)
    private val isVideoInterstitialLoading = AtomicBoolean(false)
    private val isRewardedVideoLoading = AtomicBoolean(false)
    private val isNativeLoading = AtomicBoolean(false)

    private val _isSdkReady = MutableStateFlow(false)
    val isSdkReady: StateFlow<Boolean> = _isSdkReady.asStateFlow()

    private val _isAdCurrentlyDisplaying = MutableStateFlow(false)
    val isAdCurrentlyDisplaying: StateFlow<Boolean> = _isAdCurrentlyDisplaying.asStateFlow()

    private val _nativeAdsList = MutableStateFlow<List<NativeAdDetails>>(emptyList())
    val nativeAdsList: StateFlow<List<NativeAdDetails>> = _nativeAdsList.asStateFlow()

    @Volatile
    private var cachedInterstitialAd: StartAppAd? = null

    @Volatile
    private var isInterstitialReady: Boolean = false

    @Volatile
    private var cachedVideoInterstitialAd: StartAppAd? = null

    @Volatile
    private var isVideoInterstitialReady: Boolean = false

    @Volatile
    private var cachedRewardedVideoAd: StartAppAd? = null

    @Volatile
    private var isRewardedVideoReady: Boolean = false

    @Volatile
    private var lastAppOpenShownAtMs: Long = 0L

    @Volatile
    private var lastInterstitialShownAtMs: Long = 0L

    @Volatile
    private var lastNativeLoadedAtMs: Long = 0L

    @Volatile
    private var isKidsContentActive: Boolean = false

    @Volatile
    private var interstitialRetryCount: Int = 0

    @Volatile
    private var videoRetryCount: Int = 0

    @Volatile
    private var rewardedRetryCount: Int = 0

    @Volatile
    private var nativeRetryCount: Int = 0

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (NeliTvDetector.isHardwareTelevision(appContext) || NeliTvDetector.isTelevision(appContext)) {
            return
        }
        if (isRunningInRobolectricTest()) {
            sdkInitialized.set(true)
            _isSdkReady.value = true
            return
        }
        if (sdkInitialized.compareAndSet(false, true)) {
            mainHandler.post {
                try {
                    // Strictly Production Mode — NEVER enable Start.io test ads
                    StartAppSDK.setTestAdsEnabled(false)
                    StartAppSDK.setUserConsent(
                        appContext,
                        "pas",
                        System.currentTimeMillis(),
                        true
                    )
                    StartAppAd.disableSplash()

                    StartAppSDK.initParams(appContext, START_IO_APP_ID)
                        .setReturnAdsEnabled(false)
                        .setCallback {
                            _isSdkReady.value = true
                            if (isAdsAllowed(appContext) && isDeviceOnline(appContext)) {
                                mainHandler.postDelayed({ preloadInterstitialAd(appContext) }, 300L)
                                mainHandler.postDelayed({ preloadVideoInterstitialAd(appContext) }, 900L)
                                mainHandler.postDelayed({ preloadRewardedVideoAd(appContext) }, 1_500L)
                                mainHandler.postDelayed({ preloadNativeAds(appContext) }, 2_000L)
                            }
                        }
                        .init()

                    // Also ensure ready flag flips on SDKs that complete init synchronously
                    _isSdkReady.value = true
                    if (isAdsAllowed(appContext) && isDeviceOnline(appContext)) {
                        mainHandler.postDelayed({ preloadInterstitialAd(appContext) }, 600L)
                        mainHandler.postDelayed({ preloadVideoInterstitialAd(appContext) }, 1_200L)
                        mainHandler.postDelayed({ preloadRewardedVideoAd(appContext) }, 1_800L)
                        mainHandler.postDelayed({ preloadNativeAds(appContext) }, 2_400L)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Start.io production init error: ${e.message}")
                    sdkInitialized.set(false)
                }
            }
        } else if (_isSdkReady.value && isAdsAllowed(appContext) && isDeviceOnline(appContext)) {
            mainHandler.post {
                if (!isInterstitialReady) preloadInterstitialAd(appContext)
                if (!isVideoInterstitialReady) preloadVideoInterstitialAd(appContext)
                if (!isRewardedVideoReady) preloadRewardedVideoAd(appContext)
                if (_nativeAdsList.value.isEmpty()) preloadNativeAds(appContext)
            }
        }
    }

    fun onNetworkRestored(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest()) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        interstitialRetryCount = 0
        videoRetryCount = 0
        rewardedRetryCount = 0
        nativeRetryCount = 0
        if (!sdkInitialized.get()) {
            initialize(appContext)
        } else {
            preloadInterstitialAd(appContext)
            preloadVideoInterstitialAd(appContext)
            preloadRewardedVideoAd(appContext)
            preloadNativeAds(appContext, forceReload = true)
        }
    }

    fun updateAgeRestrictedForKidsContent(isKids: Boolean) {
        isKidsContentActive = isKids
    }

    fun isAdsAllowed(context: Context): Boolean {
        val subState = NeliSubscriptionManager.subscriptionState.value
        val activeEmail = subState.linkedUserEmail
        if (subState.isActiveNow) return false
        if (NeliFreeForeverAccountsManager.isAdFreeVipEmail(activeEmail)) return false
        if (NeliAdminManager.isAdminSessionActive.value) return false
        if (NeliTvDetector.isHardwareTelevision(context) || NeliTvDetector.isTelevision(context)) return false
        return true
    }

    fun isDeviceOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            true
        }
    }

    // =========================================================================
    // 1. INTERSTITIAL (FULLPAGE / AUTOMATIC) — App Open & Content Navigation
    // =========================================================================

    fun preloadInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest()) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isInterstitialReady && cachedInterstitialAd != null) return
        if (!isInterstitialLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val ad = StartAppAd(appContext)
                ad.loadAd(StartAppAd.AdMode.AUTOMATIC, object : AdEventListener {
                    override fun onReceiveAd(receivedAd: Ad) {
                        cachedInterstitialAd = ad
                        isInterstitialReady = true
                        interstitialRetryCount = 0
                        isInterstitialLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(failedAd: Ad?) {
                        isInterstitialReady = false
                        isInterstitialLoading.set(false)
                        Log.w(TAG, "Start.io Interstitial load failed: ${failedAd?.errorMessage}")
                        if (interstitialRetryCount < MAX_AD_RETRY_ATTEMPTS &&
                            isAdsAllowed(appContext) && isDeviceOnline(appContext)
                        ) {
                            val delayMs = 20_000L * (1L shl interstitialRetryCount)
                            interstitialRetryCount++
                            mainHandler.postDelayed({ preloadInterstitialAd(appContext) }, delayMs)
                        }
                    }
                })
            } catch (e: Throwable) {
                isInterstitialReady = false
                isInterstitialLoading.set(false)
                Log.w(TAG, "Start.io Interstitial load exception: ${e.message}")
            }
        }
    }

    // =========================================================================
    // 2. VIDEO INTERSTITIAL — Opening Movies / Series / Live TV Channels
    // =========================================================================

    fun preloadVideoInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest()) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isVideoInterstitialReady && cachedVideoInterstitialAd != null) return
        if (!isVideoInterstitialLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val ad = StartAppAd(appContext)
                ad.loadAd(StartAppAd.AdMode.VIDEO, object : AdEventListener {
                    override fun onReceiveAd(receivedAd: Ad) {
                        cachedVideoInterstitialAd = ad
                        isVideoInterstitialReady = true
                        videoRetryCount = 0
                        isVideoInterstitialLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(failedAd: Ad?) {
                        isVideoInterstitialReady = false
                        isVideoInterstitialLoading.set(false)
                        Log.w(TAG, "Start.io Video Interstitial load failed: ${failedAd?.errorMessage}")
                        if (videoRetryCount < MAX_AD_RETRY_ATTEMPTS &&
                            isAdsAllowed(appContext) && isDeviceOnline(appContext)
                        ) {
                            val delayMs = 25_000L * (1L shl videoRetryCount)
                            videoRetryCount++
                            mainHandler.postDelayed({ preloadVideoInterstitialAd(appContext) }, delayMs)
                        }
                    }
                })
            } catch (e: Throwable) {
                isVideoInterstitialReady = false
                isVideoInterstitialLoading.set(false)
                Log.w(TAG, "Start.io Video Interstitial exception: ${e.message}")
            }
        }
    }

    // =========================================================================
    // 3. REWARDED VIDEO — Movie & Episode Downloads
    // =========================================================================

    fun preloadRewardedVideoAd(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest()) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isRewardedVideoReady && cachedRewardedVideoAd != null) return
        if (!isRewardedVideoLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val ad = StartAppAd(appContext)
                ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, object : AdEventListener {
                    override fun onReceiveAd(receivedAd: Ad) {
                        cachedRewardedVideoAd = ad
                        isRewardedVideoReady = true
                        rewardedRetryCount = 0
                        isRewardedVideoLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(failedAd: Ad?) {
                        isRewardedVideoReady = false
                        isRewardedVideoLoading.set(false)
                        Log.w(TAG, "Start.io Rewarded Video load failed: ${failedAd?.errorMessage}")
                        if (rewardedRetryCount < MAX_AD_RETRY_ATTEMPTS &&
                            isAdsAllowed(appContext) && isDeviceOnline(appContext)
                        ) {
                            val delayMs = 25_000L * (1L shl rewardedRetryCount)
                            rewardedRetryCount++
                            mainHandler.postDelayed({ preloadRewardedVideoAd(appContext) }, delayMs)
                        }
                    }
                })
            } catch (e: Throwable) {
                isRewardedVideoReady = false
                isRewardedVideoLoading.set(false)
                Log.w(TAG, "Start.io Rewarded Video exception: ${e.message}")
            }
        }
    }

    // =========================================================================
    // SHOW FLOWS (Non-blocking with watchdog, strictly 0 ads on Smart TV / VIP)
    // =========================================================================

    fun showAppOpenAdIfAvailable(activity: Activity, onComplete: () -> Unit = {}) {
        if (isRunningInRobolectricTest() || activity.isFinishing || activity.isDestroyed) {
            onComplete()
            return
        }
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity)) {
            onComplete()
            return
        }
        if (_isAdCurrentlyDisplaying.value) {
            onComplete()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastAppOpenShownAtMs < APP_OPEN_MIN_INTERVAL_MS) {
            onComplete()
            return
        }

        val adToShow = when {
            isInterstitialReady && cachedInterstitialAd != null -> {
                isInterstitialReady = false
                cachedInterstitialAd.also { cachedInterstitialAd = null }
            }
            isVideoInterstitialReady && cachedVideoInterstitialAd != null -> {
                isVideoInterstitialReady = false
                cachedVideoInterstitialAd.also { cachedVideoInterstitialAd = null }
            }
            else -> null
        }

        if (adToShow == null) {
            preloadInterstitialAd(activity)
            preloadVideoInterstitialAd(activity)
            onComplete()
            return
        }

        lastAppOpenShownAtMs = now
        displayStartAppAdSafely(
            activity = activity,
            ad = adToShow,
            isRewarded = false,
            placementTag = "app_open",
            onReloadNext = {
                preloadInterstitialAd(activity.applicationContext)
                preloadVideoInterstitialAd(activity.applicationContext)
            },
            onComplete = onComplete
        )
    }

    fun showChannelOpeningAd(
        activity: Activity?,
        channelName: String,
        channelId: String,
        onProceed: () -> Unit
    ) {
        if (activity == null || isRunningInRobolectricTest() || activity.isFinishing || activity.isDestroyed) {
            onProceed()
            return
        }
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity)) {
            onProceed()
            return
        }
        if (_isAdCurrentlyDisplaying.value) {
            onProceed()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastInterstitialShownAtMs < INTERSTITIAL_COOLDOWN_MS) {
            if (!isVideoInterstitialReady) preloadVideoInterstitialAd(activity)
            if (!isInterstitialReady) preloadInterstitialAd(activity)
            onProceed()
            return
        }

        // Prefer Video Interstitial when opening Movies/Channels, falling back to Automatic Interstitial
        val adToShow = when {
            isVideoInterstitialReady && cachedVideoInterstitialAd != null -> {
                isVideoInterstitialReady = false
                cachedVideoInterstitialAd.also { cachedVideoInterstitialAd = null }
            }
            isInterstitialReady && cachedInterstitialAd != null -> {
                isInterstitialReady = false
                cachedInterstitialAd.also { cachedInterstitialAd = null }
            }
            else -> null
        }

        if (adToShow == null) {
            preloadVideoInterstitialAd(activity)
            preloadInterstitialAd(activity)
            onProceed()
            return
        }

        lastInterstitialShownAtMs = now
        displayStartAppAdSafely(
            activity = activity,
            ad = adToShow,
            isRewarded = false,
            placementTag = "play_$channelId",
            onReloadNext = {
                preloadVideoInterstitialAd(activity.applicationContext)
                preloadInterstitialAd(activity.applicationContext)
            },
            onComplete = onProceed
        )
    }

    fun showDownloadRewardedAd(
        activity: Activity?,
        onProceed: () -> Unit
    ) {
        if (activity == null || isRunningInRobolectricTest() || activity.isFinishing || activity.isDestroyed) {
            onProceed()
            return
        }
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity)) {
            onProceed()
            return
        }
        if (_isAdCurrentlyDisplaying.value) {
            onProceed()
            return
        }

        val (adToShow, isRewarded) = when {
            isRewardedVideoReady && cachedRewardedVideoAd != null -> {
                isRewardedVideoReady = false
                cachedRewardedVideoAd.also { cachedRewardedVideoAd = null } to true
            }
            isVideoInterstitialReady && cachedVideoInterstitialAd != null -> {
                isVideoInterstitialReady = false
                cachedVideoInterstitialAd.also { cachedVideoInterstitialAd = null } to false
            }
            isInterstitialReady && cachedInterstitialAd != null -> {
                isInterstitialReady = false
                cachedInterstitialAd.also { cachedInterstitialAd = null } to false
            }
            else -> null to false
        }

        if (adToShow == null) {
            preloadRewardedVideoAd(activity)
            preloadVideoInterstitialAd(activity)
            onProceed()
            return
        }

        lastInterstitialShownAtMs = System.currentTimeMillis()
        displayStartAppAdSafely(
            activity = activity,
            ad = adToShow,
            isRewarded = isRewarded,
            placementTag = "download_action",
            onReloadNext = {
                preloadRewardedVideoAd(activity.applicationContext)
                preloadVideoInterstitialAd(activity.applicationContext)
            },
            onComplete = onProceed
        )
    }

    private fun displayStartAppAdSafely(
        activity: Activity,
        ad: StartAppAd,
        isRewarded: Boolean,
        placementTag: String,
        onReloadNext: () -> Unit,
        onComplete: () -> Unit
    ) {
        val finished = AtomicBoolean(false)
        val safeFinish = {
            if (finished.compareAndSet(false, true)) {
                _isAdCurrentlyDisplaying.value = false
                onReloadNext()
                mainHandler.post { onComplete() }
            }
        }

        mainHandler.post {
            if (activity.isFinishing || activity.isDestroyed) {
                safeFinish()
                return@post
            }
            _isAdCurrentlyDisplaying.value = true
            val didDisplay = AtomicBoolean(false)
            val watchdog = Runnable {
                if (!didDisplay.get()) {
                    Log.w(TAG, "Start.io ($placementTag) watchdog triggered — proceeding cleanly")
                    safeFinish()
                }
            }
            mainHandler.postDelayed(watchdog, AD_SHOW_WATCHDOG_MS)

            try {
                if (isRewarded) {
                    ad.setVideoListener {
                        // Video reward completed; onComplete fires cleanly once ad dismisses in adHidden
                    }
                }
                val shown = ad.showAd(object : AdDisplayListener {
                    override fun adHidden(hiddenAd: Ad) {
                        mainHandler.removeCallbacks(watchdog)
                        safeFinish()
                    }

                    override fun adDisplayed(displayedAd: Ad) {
                        didDisplay.set(true)
                        mainHandler.removeCallbacks(watchdog)
                        _isAdCurrentlyDisplaying.value = true
                    }

                    override fun adClicked(clickedAd: Ad) {
                        didDisplay.set(true)
                    }

                    override fun adNotDisplayed(notDisplayedAd: Ad) {
                        mainHandler.removeCallbacks(watchdog)
                        Log.w(TAG, "Start.io ($placementTag) not displayed: ${notDisplayedAd.errorMessage}")
                        safeFinish()
                    }
                })
                if (!shown) {
                    mainHandler.removeCallbacks(watchdog)
                    safeFinish()
                }
            } catch (e: Throwable) {
                mainHandler.removeCallbacks(watchdog)
                Log.w(TAG, "Start.io ($placementTag) show exception: ${e.message}")
                safeFinish()
            }
        }
    }

    // =========================================================================
    // 4. NATIVE ADS (StartAppNativeAd)
    // =========================================================================

    fun preloadNativeAds(context: Context, forceReload: Boolean = false) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest()) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        val now = System.currentTimeMillis()
        if (!forceReload && _nativeAdsList.value.isNotEmpty() && (now - lastNativeLoadedAtMs < NATIVE_RELOAD_INTERVAL_MS)) {
            return
        }
        if (!isNativeLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val nativeAd = StartAppNativeAd(appContext)
                val prefs = NativeAdPreferences()
                    .setAdsNumber(3)
                    .setAutoBitmapDownload(false)
                    .setPrimaryImageSize(4)
                nativeAd.loadAd(prefs, object : AdEventListener {
                    override fun onReceiveAd(ad: Ad) {
                        val list = nativeAd.nativeAds?.filterNotNull().orEmpty()
                        if (list.isNotEmpty()) {
                            _nativeAdsList.value = list
                            lastNativeLoadedAtMs = System.currentTimeMillis()
                            nativeRetryCount = 0
                        }
                        isNativeLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(ad: Ad?) {
                        isNativeLoading.set(false)
                        Log.w(TAG, "Start.io Native load failed: ${ad?.errorMessage}")
                        if (nativeRetryCount < MAX_AD_RETRY_ATTEMPTS &&
                            isAdsAllowed(appContext) && isDeviceOnline(appContext)
                        ) {
                            val delayMs = 25_000L * (1L shl nativeRetryCount)
                            nativeRetryCount++
                            mainHandler.postDelayed({ preloadNativeAds(appContext, forceReload = true) }, delayMs)
                        }
                    }
                })
            } catch (e: Throwable) {
                isNativeLoading.set(false)
                Log.w(TAG, "Start.io Native load exception: ${e.message}")
            }
        }
    }

    fun isRunningInRobolectricTest(): Boolean {
        return Build.FINGERPRINT.equals("robolectric", ignoreCase = true) ||
            Build.HARDWARE.equals("robolectric", ignoreCase = true) ||
            System.getProperty("robolectric.logging") != null
    }
}

/**
 * Production Start.io Adaptive Banner Composable (320x50).
 * Keeps non-zero container height while loading so Start.io Banner SDK always measures & displays reliably.
 * Strictly renders nothing (0dp) on Smart TV, VIP/Ad-Free users, or offline mode.
 */
@Composable
fun StartIoBannerAd(
    adTag: String = "banner_default",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    val isAdminSession by NeliAdminManager.isAdminSessionActive.collectAsState()
    val isSdkReady by NeliAdManager.isSdkReady.collectAsState()

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (isVipAdFree ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    var isFailed by remember(adTag) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        NeliAdManager.initialize(context.applicationContext)
    }

    // Retry silently after 35s if transient no-fill occurred
    LaunchedEffect(isFailed, isSdkReady) {
        if (isFailed && isSdkReady) {
            delay(35_000L)
            if (NeliAdManager.isAdsAllowed(context) && NeliAdManager.isDeviceOnline(context)) {
                isFailed = false
            }
        }
    }

    if (!isSdkReady || isFailed) return

    val bannerHolder = remember(adTag) { arrayOfNulls<Banner>(1) }
    DisposableEffect(adTag) {
        onDispose {
            try {
                bannerHolder[0]?.hideBanner()
                bannerHolder[0] = null
            } catch (_: Throwable) {
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("startio_banner_$adTag"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .heightIn(min = 50.dp),
            factory = { ctx ->
                val container = FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                try {
                    val banner = Banner(ctx, object : BannerListener {
                        override fun onReceiveAd(bannerView: View?) {
                            isFailed = false
                        }

                        override fun onFailedToReceiveAd(bannerView: View?) {
                            isFailed = true
                        }

                        override fun onImpression(bannerView: View?) = Unit
                        override fun onClick(bannerView: View?) = Unit
                    })
                    bannerHolder[0] = banner
                    container.addView(
                        banner,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                    banner.loadAd()
                } catch (_: Throwable) {
                    isFailed = true
                }
                container
            }
        )
    }
}

/**
 * Production Start.io MREC (300x250 Medium Rectangle / Rich Video Display) Ad Composable.
 * Ideal between Home categories, in Search/Discovery, and in Movie Details on Mobile & Tablet.
 * Strictly hidden (0dp) on Smart TV, VIP/Ad-Free accounts, or offline mode.
 */
@Composable
fun StartIoMrecAd(
    adTag: String = "mrec_default",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    val isAdminSession by NeliAdminManager.isAdminSessionActive.collectAsState()
    val isSdkReady by NeliAdManager.isSdkReady.collectAsState()

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (isVipAdFree ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    var isFailed by remember(adTag) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        NeliAdManager.initialize(context.applicationContext)
    }

    LaunchedEffect(isFailed, isSdkReady) {
        if (isFailed && isSdkReady) {
            delay(35_000L)
            if (NeliAdManager.isAdsAllowed(context) && NeliAdManager.isDeviceOnline(context)) {
                isFailed = false
            }
        }
    }

    if (!isSdkReady || isFailed) return

    val mrecHolder = remember(adTag) { arrayOfNulls<Mrec>(1) }
    DisposableEffect(adTag) {
        onDispose {
            try {
                mrecHolder[0]?.hideBanner()
                mrecHolder[0] = null
            } catch (_: Throwable) {
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("startio_mrec_$adTag"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier
                .width(300.dp)
                .height(250.dp),
            factory = { ctx ->
                val container = FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                try {
                    val mrec = Mrec(ctx, object : BannerListener {
                        override fun onReceiveAd(bannerView: View?) {
                            isFailed = false
                        }

                        override fun onFailedToReceiveAd(bannerView: View?) {
                            isFailed = true
                        }

                        override fun onImpression(bannerView: View?) = Unit
                        override fun onClick(bannerView: View?) = Unit
                    })
                    mrecHolder[0] = mrec
                    container.addView(
                        mrec,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                    mrec.loadAd()
                } catch (_: Throwable) {
                    isFailed = true
                }
                container
            }
        )
    }
}

/**
 * Production Start.io Native Feed Card Ad Composable (`StartAppNativeAd`).
 * Renders a sleek NeliPlay-styled card with icon/banner, "Ad" badge, title, description,
 * and CTA button, registered via `details.registerViewForInteraction` for real Start.io tracking.
 * Strictly hidden on Smart TV, VIP/Ad-Free users, or offline mode.
 */
@Composable
fun StartIoNativeCardAd(
    adTag: String = "native_default",
    slotIndex: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    val isAdminSession by NeliAdminManager.isAdminSessionActive.collectAsState()
    val nativeAds by NeliAdManager.nativeAdsList.collectAsState()
    val isLightMode = NeliThemeManager.isLightMode

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (isVipAdFree ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    LaunchedEffect(adTag) {
        NeliAdManager.initialize(context.applicationContext)
        NeliAdManager.preloadNativeAds(context.applicationContext)
    }

    val details = nativeAds.getOrNull(slotIndex % nativeAds.size.coerceAtLeast(1)) ?: return
    val trackerViewRef = remember(details) { arrayOfNulls<View>(1) }

    val cardBg = if (isLightMode) Color(0xFFFDF2F6) else Color(0xFF14141D)
    val cardBorder = Color(0x44FF2E7E)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
            .clickable {
                runCatching { trackerViewRef[0]?.performClick() }
            }
            .padding(12.dp)
            .testTag("startio_native_$adTag")
    ) {
        // Real Android view registered with Start.io SDK for verified impression & click attribution
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                View(ctx).also { v ->
                    trackerViewRef[0] = v
                    runCatching { details.registerViewForInteraction(v) }
                }
            },
            update = { v ->
                trackerViewRef[0] = v
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val iconUrl = details.secondaryImageUrl?.takeIf { it.isNotBlank() }
                ?: details.imageUrl.orEmpty()
            if (iconUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(iconUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = details.title ?: "Sponsored",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1E1E28))
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(NeliMagenta)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "Ad",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Text(
                        text = details.title?.takeIf { it.isNotBlank() } ?: "Sponsored",
                        color = NeliTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val desc = details.description.orEmpty()
                if (desc.isNotBlank()) {
                    Text(
                        text = desc,
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(NeliLogoButtonBrush)
                    .clickable {
                        runCatching { trackerViewRef[0]?.performClick() }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = details.callToAction?.takeIf { it.isNotBlank() } ?: "Open",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}
