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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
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
import com.startapp.sdk.adsbase.model.AdPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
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
data class AdPlacementConfig(
    val homepageBannerEnabled: Boolean = true,
    val homepageNativeEnabled: Boolean = true,
    val searchNativeInterval: Int = 7,
    val movieDetailsMrecEnabled: Boolean = true,
    val seriesDetailsAdEnabled: Boolean = true,
    val playerPortraitBannerEnabled: Boolean = true,
    val exitInterstitialCooldownMs: Long = 600_000L, // Minimum 10 minutes between full-screen interstitials
    val shortsFeedNativeEnabled: Boolean = true,
    val shortsPlayerBannerEnabled: Boolean = true,
    val optionalRewardedEnabled: Boolean = true
)

data class StartIoDiagnosticsState(
    val sdkInitialized: Boolean = false,
    val isSdkReady: Boolean = false,
    val isTestModeEnabled: Boolean = false,
    val appId: String = NeliAdManager.START_IO_APP_ID,
    val publisherId: String = NeliAdManager.START_IO_PUBLISHER_ID,
    val lastBannerStatus: String = "Idle",
    val lastMrecStatus: String = "Idle",
    val lastNativeStatus: String = "Idle",
    val lastInterstitialStatus: String = "Idle",
    val lastRewardedStatus: String = "Idle",
    val lastErrorReason: String = "",
    val isMidnightSuppressed: Boolean = false,
    val isInventoryPaused: Boolean = false,
    val cooldownRemainingMs: Long = 0L
)

object NeliAdManager {

    private const val TAG = "NeliStartIoAds"

    const val IS_TEST_MODE_ENABLED: Boolean = false
    const val START_IO_APP_NAME: String = "Neliplay"
    const val START_IO_APP_ID: String = "211775983"
    const val START_IO_PUBLISHER_ID: String = "161782875"
    const val APP_ADS_TXT_LINE: String = "start.io, 161782875, DIRECT"

    private const val APP_OPEN_MIN_INTERVAL_MS: Long = 600_000L
    const val INTERSTITIAL_COOLDOWN_MS: Long = 600_000L // Strictly >= 10 minutes between interstitials
    private const val NATIVE_RELOAD_INTERVAL_MS: Long = 180_000L
    private const val NO_FILL_COOLDOWN_MS: Long = 90_000L
    private const val TRANSIENT_RETRY_DELAY_MS: Long = 45_000L
    private const val AD_SHOW_WATCHDOG_MS: Long = 2_800L
    private const val INLINE_SERIAL_GAP_MS: Long = 1_400L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sdkInitialized = AtomicBoolean(false)
    private val sdkCallbackCompleted = AtomicBoolean(false)
    private val isInterstitialLoading = AtomicBoolean(false)
    private val isVideoInterstitialLoading = AtomicBoolean(false)
    private val isRewardedVideoLoading = AtomicBoolean(false)
    private val isNativeLoading = AtomicBoolean(false)
    private val inlineAdFailedAtByTag = ConcurrentHashMap<String, Long>()

    @Volatile
    private var nextInlineSlotWindowAtMs: Long = 0L

    private val _placementConfig = MutableStateFlow(AdPlacementConfig())
    val placementConfig: StateFlow<AdPlacementConfig> = _placementConfig.asStateFlow()

    private val _isCatalogLoadingOrError = MutableStateFlow(false)
    val isCatalogLoadingOrError: StateFlow<Boolean> = _isCatalogLoadingOrError.asStateFlow()

    private val _isSdkReady = MutableStateFlow(false)
    val isSdkReady: StateFlow<Boolean> = _isSdkReady.asStateFlow()

    private val _isAdCurrentlyDisplaying = MutableStateFlow(false)
    val isAdCurrentlyDisplaying: StateFlow<Boolean> = _isAdCurrentlyDisplaying.asStateFlow()

    private val _nativeAdsList = MutableStateFlow<List<NativeAdDetails>>(emptyList())
    val nativeAdsList: StateFlow<List<NativeAdDetails>> = _nativeAdsList.asStateFlow()

    private val _isInventoryPaused = MutableStateFlow(false)
    val isInventoryPaused: StateFlow<Boolean> = _isInventoryPaused.asStateFlow()

    private val _isMidnightContentActive = MutableStateFlow(false)
    val isMidnightContentActive: StateFlow<Boolean> = _isMidnightContentActive.asStateFlow()

    private val _diagnosticsState = MutableStateFlow(
        StartIoDiagnosticsState(
            sdkInitialized = false,
            isSdkReady = false,
            isTestModeEnabled = IS_TEST_MODE_ENABLED,
            appId = START_IO_APP_ID,
            publisherId = START_IO_PUBLISHER_ID
        )
    )
    val diagnosticsState: StateFlow<StartIoDiagnosticsState> = _diagnosticsState.asStateFlow()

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

    fun refreshDiagnosticsSnapshot(nowMs: Long = System.currentTimeMillis()): StartIoDiagnosticsState {
        val cooldownLeft = (globalNoFillPausedUntilMs - nowMs).coerceAtLeast(0L)
        val updated = _diagnosticsState.value.copy(
            sdkInitialized = sdkInitialized.get(),
            isSdkReady = _isSdkReady.value,
            isTestModeEnabled = IS_TEST_MODE_ENABLED,
            appId = START_IO_APP_ID,
            publisherId = START_IO_PUBLISHER_ID,
            isMidnightSuppressed = _isMidnightContentActive.value,
            isInventoryPaused = isInGlobalNoFillPause(nowMs),
            cooldownRemainingMs = cooldownLeft
        )
        _diagnosticsState.value = updated
        return updated
    }

    private fun updateDiagnosticFormatStatus(format: String, status: String, errorReason: String? = null) {
        val cur = _diagnosticsState.value
        val cooldownLeft = (globalNoFillPausedUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)
        _diagnosticsState.value = when (format) {
            "banner" -> cur.copy(lastBannerStatus = status)
            "mrec" -> cur.copy(lastMrecStatus = status)
            "native" -> cur.copy(lastNativeStatus = status)
            "interstitial", "video" -> cur.copy(lastInterstitialStatus = status)
            "rewarded" -> cur.copy(lastRewardedStatus = status)
            else -> cur
        }.copy(
            sdkInitialized = sdkInitialized.get(),
            isSdkReady = _isSdkReady.value,
            isMidnightSuppressed = _isMidnightContentActive.value,
            isInventoryPaused = _isInventoryPaused.value,
            cooldownRemainingMs = cooldownLeft,
            lastErrorReason = errorReason ?: cur.lastErrorReason
        )
    }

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
    private var lastInterstitialFailedAtMs: Long = 0L

    @Volatile
    private var lastVideoFailedAtMs: Long = 0L

    @Volatile
    private var lastRewardedFailedAtMs: Long = 0L

    @Volatile
    private var lastNativeFailedAtMs: Long = 0L

    @Volatile
    private var lastBannerFailedAtMs: Long = 0L

    @Volatile
    private var lastMrecFailedAtMs: Long = 0L

    @Volatile
    private var consecutiveNoFillCount: Int = 0

    @Volatile
    private var noFillBackoffLevel: Int = 0

    @Volatile
    private var globalNoFillPausedUntilMs: Long = 0L

    @Volatile
    private var lastAnyFormatNoFillAtMs: Long = 0L

    @Volatile
    private var isKidsContentActive: Boolean = false

    @Volatile
    private var interstitialTransientRetryUsed: Boolean = false

    @Volatile
    private var videoTransientRetryUsed: Boolean = false

    @Volatile
    private var rewardedTransientRetryUsed: Boolean = false

    @Volatile
    private var nativeTransientRetryUsed: Boolean = false

    internal fun isNoFillOrEmptyError(message: String?): Boolean {
        val m = message?.trim().orEmpty()
        if (m.isBlank()) return true
        return m.contains("NO FILL", ignoreCase = true) ||
            m.contains("NO_FILL", ignoreCase = true) ||
            m.contains("Empty Response", ignoreCase = true) ||
            m.contains("204", ignoreCase = true)
    }

    internal fun isInGlobalNoFillPause(nowMs: Long = System.currentTimeMillis()): Boolean {
        val pausedUntil = globalNoFillPausedUntilMs
        if (pausedUntil <= 0L) return false
        if (nowMs >= pausedUntil) {
            // Lift the pause window WITHOUT erasing consecutiveNoFillCount / noFillBackoffLevel
            // so a subsequent NO FILL escalates backoff instead of looping every 90 seconds.
            globalNoFillPausedUntilMs = 0L
            _isInventoryPaused.value = false
            return false
        }
        return true
    }

    internal fun recordAdFillSuccess() {
        consecutiveNoFillCount = 0
        noFillBackoffLevel = 0
        globalNoFillPausedUntilMs = 0L
        lastAnyFormatNoFillAtMs = 0L
        _isInventoryPaused.value = false
        refreshDiagnosticsSnapshot()
    }

    private fun currentFormatCooldownMs(): Long {
        return when {
            noFillBackoffLevel >= 2 -> 1_800_000L // 30 minutes after repeated failed waves
            noFillBackoffLevel == 1 -> 600_000L   // 10 minutes after 2nd failed wave
            else -> NO_FILL_COOLDOWN_MS           // 90 seconds initial format cooldown
        }
    }

    internal fun recordFormatNoFill(format: String, nowMs: Long = System.currentTimeMillis()) {
        when (format) {
            "banner" -> lastBannerFailedAtMs = nowMs
            "mrec" -> lastMrecFailedAtMs = nowMs
            "native" -> lastNativeFailedAtMs = nowMs
            "interstitial" -> lastInterstitialFailedAtMs = nowMs
            "video" -> lastVideoFailedAtMs = nowMs
            "rewarded" -> lastRewardedFailedAtMs = nowMs
        }
        lastAnyFormatNoFillAtMs = nowMs
        val count = consecutiveNoFillCount + 1
        consecutiveNoFillCount = count
        if (count >= 2) {
            val pauseDurationMs = when (noFillBackoffLevel) {
                0 -> 180_000L     // 3 minutes on first global NO_FILL threshold
                1 -> 600_000L     // 10 minutes on 2nd consecutive NO_FILL wave
                else -> 1_800_000L // 30 minutes on persistent NO_FILL waves
            }
            noFillBackoffLevel = (noFillBackoffLevel + 1).coerceAtMost(4)
            globalNoFillPausedUntilMs = nowMs + pauseDurationMs
            _isInventoryPaused.value = true
        }
        updateDiagnosticFormatStatus(format, "No Fill / Cooldown", "NO_FILL ($format)")
    }

    internal fun resetNoFillState() {
        lastInterstitialFailedAtMs = 0L
        lastVideoFailedAtMs = 0L
        lastRewardedFailedAtMs = 0L
        lastNativeFailedAtMs = 0L
        lastBannerFailedAtMs = 0L
        lastMrecFailedAtMs = 0L
        lastAnyFormatNoFillAtMs = 0L
        consecutiveNoFillCount = 0
        noFillBackoffLevel = 0
        globalNoFillPausedUntilMs = 0L
        _isInventoryPaused.value = false
        interstitialTransientRetryUsed = false
        videoTransientRetryUsed = false
        rewardedTransientRetryUsed = false
        nativeTransientRetryUsed = false
        inlineAdFailedAtByTag.clear()
        refreshDiagnosticsSnapshot()
    }

    internal fun canRequestInlineAd(adTag: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (isInGlobalNoFillPause(nowMs)) return false
        val formatCooldown = currentFormatCooldownMs()
        if (adTag.startsWith("banner_") && lastBannerFailedAtMs > 0L && (nowMs - lastBannerFailedAtMs) < formatCooldown) {
            return false
        }
        if (adTag.startsWith("mrec_") && lastMrecFailedAtMs > 0L && (nowMs - lastMrecFailedAtMs) < formatCooldown) {
            return false
        }
        val failedAt = inlineAdFailedAtByTag[adTag] ?: return true
        return (nowMs - failedAt) >= formatCooldown
    }

    internal fun recordInlineAdFailure(adTag: String, nowMs: Long = System.currentTimeMillis()) {
        inlineAdFailedAtByTag[adTag] = nowMs
        val format = when {
            adTag.startsWith("mrec_") -> "mrec"
            adTag.startsWith("banner_") -> "banner"
            else -> "inline"
        }
        recordFormatNoFill(format, nowMs)
    }

    internal fun clearInlineAdFailure(adTag: String) {
        inlineAdFailedAtByTag.remove(adTag)
        val fmt = when {
            adTag.startsWith("mrec_") -> {
                lastMrecFailedAtMs = 0L
                "mrec"
            }
            adTag.startsWith("banner_") -> {
                lastBannerFailedAtMs = 0L
                "banner"
            }
            else -> "banner"
        }
        recordAdFillSuccess()
        updateDiagnosticFormatStatus(fmt, "Ready ($adTag)", "")
    }

    internal fun reserveInlineRequestDelayMs(nowMs: Long = System.currentTimeMillis()): Long {
        val scheduledAt = maxOf(nowMs, nextInlineSlotWindowAtMs)
        nextInlineSlotWindowAtMs = scheduledAt + INLINE_SERIAL_GAP_MS
        return (scheduledAt - nowMs).coerceAtLeast(0L)
    }

    internal fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun hasReadyInterstitialAd(): Boolean {
        return (isInterstitialReady && cachedInterstitialAd != null) ||
            (isVideoInterstitialReady && cachedVideoInterstitialAd != null)
    }

    fun canShowInterstitialNow(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (_isCatalogLoadingOrError.value || _isAdCurrentlyDisplaying.value) return false
        val cooldown = _placementConfig.value.exitInterstitialCooldownMs.coerceAtLeast(INTERSTITIAL_COOLDOWN_MS)
        return lastInterstitialShownAtMs == 0L || (nowMs - lastInterstitialShownAtMs) >= cooldown
    }

    internal fun resetInterstitialCooldownForTest() {
        lastInterstitialShownAtMs = 0L
        lastAppOpenShownAtMs = 0L
    }

    private fun onSdkInitCompleted(appContext: Context) {
        if (!sdkCallbackCompleted.compareAndSet(false, true)) return
        _isSdkReady.value = true
        refreshDiagnosticsSnapshot()
        if (isAdsAllowed(appContext) && isDeviceOnline(appContext) && !_isCatalogLoadingOrError.value) {
            mainHandler.postDelayed({ preloadNativeAds(appContext) }, 2_400L)
            mainHandler.postDelayed({ preloadInterstitialAd(appContext) }, 4_500L)
        }
    }

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (NeliTvDetector.isHardwareTelevision(appContext) || NeliTvDetector.isTelevision(appContext)) {
            return
        }
        if (isRunningInRobolectricTest()) {
            sdkInitialized.set(true)
            sdkCallbackCompleted.set(true)
            _isSdkReady.value = true
            refreshDiagnosticsSnapshot()
            return
        }
        // Production Start.io ads only fill legitimately on real physical Android devices;
        // skipping SDK network requests on emulators eliminates NO FILL / Empty Response errors.
        if (isRunningOnEmulator()) {
            _diagnosticsState.value = _diagnosticsState.value.copy(
                sdkInitialized = false,
                isSdkReady = false,
                lastBannerStatus = "Paused (Emulator)",
                lastMrecStatus = "Paused (Emulator)",
                lastNativeStatus = "Paused (Emulator)",
                lastInterstitialStatus = "Paused (Emulator)",
                lastRewardedStatus = "Paused (Emulator)",
                lastErrorReason = ""
            )
            return
        }
        if (sdkInitialized.compareAndSet(false, true)) {
            refreshDiagnosticsSnapshot()
            mainHandler.post {
                try {
                    // Strictly Production Mode — NEVER enable Start.io test ads
                    StartAppSDK.setTestAdsEnabled(false)
                    StartAppSDK.enableReturnAds(false)
                    StartAppAd.disableSplash()
                    StartAppSDK.setUserConsent(
                        appContext,
                        "pas",
                        System.currentTimeMillis(),
                        true
                    )

                    StartAppSDK.initParams(appContext, START_IO_APP_ID)
                        .setAccountId(START_IO_PUBLISHER_ID)
                        .setReturnAdsEnabled(false)
                        .setCallback {
                            onSdkInitCompleted(appContext)
                        }
                        .init()

                    // Safety fallback only if SDK init callback does not fire within 3.5s
                    mainHandler.postDelayed({
                        onSdkInitCompleted(appContext)
                    }, 3_500L)
                } catch (e: Throwable) {
                    Log.w(TAG, "Start.io production init error: ${e.message}")
                    sdkInitialized.set(false)
                    _diagnosticsState.value = _diagnosticsState.value.copy(
                        sdkInitialized = false,
                        lastErrorReason = e.message.orEmpty()
                    )
                }
            }
        }
    }

    fun onNetworkRestored(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest()) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        val now = System.currentTimeMillis()
        // Prevent brief connectivity flickers from wiping active NO_FILL backoff & triggering ad storms
        if (lastAnyFormatNoFillAtMs > 0L && (now - lastAnyFormatNoFillAtMs) < NO_FILL_COOLDOWN_MS) {
            return
        }
        if (isInGlobalNoFillPause(now)) return
        resetNoFillState()
        if (!sdkInitialized.get()) {
            initialize(appContext)
        } else if (_isSdkReady.value) {
            mainHandler.postDelayed({ preloadInterstitialAd(appContext) }, 1_200L)
            mainHandler.postDelayed({ preloadNativeAds(appContext, forceReload = true) }, 3_600L)
        }
    }

    fun updateAgeRestrictedForKidsContent(isKids: Boolean) {
        isKidsContentActive = isKids
    }

    fun isAdsAllowed(context: Context): Boolean {
        if (isRunningOnEmulator()) return false
        if (_isMidnightContentActive.value) return false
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
        if (isRunningInRobolectricTest() || !_isSdkReady.value) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isInterstitialReady && cachedInterstitialAd != null) return
        val now = System.currentTimeMillis()
        if (isInGlobalNoFillPause(now)) return
        if (lastInterstitialFailedAtMs > 0L && (now - lastInterstitialFailedAtMs < currentFormatCooldownMs())) return
        if (!isInterstitialLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val ad = StartAppAd(appContext)
                val prefs = AdPreferences().setAdTag("main_interstitial")
                ad.loadAd(StartAppAd.AdMode.AUTOMATIC, prefs, object : AdEventListener {
                    override fun onReceiveAd(receivedAd: Ad) {
                        cachedInterstitialAd = ad
                        isInterstitialReady = true
                        interstitialTransientRetryUsed = false
                        lastInterstitialFailedAtMs = 0L
                        recordAdFillSuccess()
                        updateDiagnosticFormatStatus("interstitial", "Ready", "")
                        isInterstitialLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(failedAd: Ad?) {
                        isInterstitialReady = false
                        isInterstitialLoading.set(false)
                        val err = failedAd?.errorMessage
                        val failedNow = System.currentTimeMillis()
                        if (isNoFillOrEmptyError(err)) {
                            recordFormatNoFill("interstitial", failedNow)
                        } else {
                            lastInterstitialFailedAtMs = failedNow
                            if (!interstitialTransientRetryUsed &&
                                isAdsAllowed(appContext) && isDeviceOnline(appContext)
                            ) {
                                interstitialTransientRetryUsed = true
                                lastInterstitialFailedAtMs = 0L
                                mainHandler.postDelayed({ preloadInterstitialAd(appContext) }, TRANSIENT_RETRY_DELAY_MS)
                            }
                        }
                    }
                })
            } catch (e: Throwable) {
                isInterstitialReady = false
                isInterstitialLoading.set(false)
                lastInterstitialFailedAtMs = System.currentTimeMillis()
                Log.d(TAG, "Start.io Interstitial load exception: ${e.message}")
            }
        }
    }

    // =========================================================================
    // 2. VIDEO INTERSTITIAL — Opening Movies / Series / Live TV Channels
    // =========================================================================

    fun preloadVideoInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest() || !_isSdkReady.value) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isVideoInterstitialReady && cachedVideoInterstitialAd != null) return
        val now = System.currentTimeMillis()
        if (isInGlobalNoFillPause(now)) return
        if (lastVideoFailedAtMs > 0L && (now - lastVideoFailedAtMs < currentFormatCooldownMs())) return
        if (!isVideoInterstitialLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val ad = StartAppAd(appContext)
                val prefs = AdPreferences().setAdTag("video_interstitial")
                ad.loadAd(StartAppAd.AdMode.VIDEO, prefs, object : AdEventListener {
                    override fun onReceiveAd(receivedAd: Ad) {
                        cachedVideoInterstitialAd = ad
                        isVideoInterstitialReady = true
                        videoTransientRetryUsed = false
                        lastVideoFailedAtMs = 0L
                        recordAdFillSuccess()
                        isVideoInterstitialLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(failedAd: Ad?) {
                        isVideoInterstitialReady = false
                        isVideoInterstitialLoading.set(false)
                        val err = failedAd?.errorMessage
                        val failedNow = System.currentTimeMillis()
                        if (isNoFillOrEmptyError(err)) {
                            recordFormatNoFill("video", failedNow)
                        } else {
                            lastVideoFailedAtMs = failedNow
                            if (!videoTransientRetryUsed &&
                                isAdsAllowed(appContext) && isDeviceOnline(appContext)
                            ) {
                                videoTransientRetryUsed = true
                                lastVideoFailedAtMs = 0L
                                mainHandler.postDelayed({ preloadVideoInterstitialAd(appContext) }, TRANSIENT_RETRY_DELAY_MS)
                            }
                        }
                    }
                })
            } catch (e: Throwable) {
                isVideoInterstitialReady = false
                isVideoInterstitialLoading.set(false)
                lastVideoFailedAtMs = System.currentTimeMillis()
                Log.d(TAG, "Start.io Video Interstitial exception: ${e.message}")
            }
        }
    }

    // =========================================================================
    // 3. REWARDED VIDEO — Movie & Episode Downloads
    // =========================================================================

    fun preloadRewardedVideoAd(context: Context) {
        val appContext = context.applicationContext
        if (isRunningInRobolectricTest() || !_isSdkReady.value) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        if (isRewardedVideoReady && cachedRewardedVideoAd != null) return
        val now = System.currentTimeMillis()
        if (isInGlobalNoFillPause(now)) return
        if (lastRewardedFailedAtMs > 0L && (now - lastRewardedFailedAtMs < currentFormatCooldownMs())) return
        if (!isRewardedVideoLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val ad = StartAppAd(appContext)
                val prefs = AdPreferences().setAdTag("download_rewarded")
                ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, prefs, object : AdEventListener {
                    override fun onReceiveAd(receivedAd: Ad) {
                        cachedRewardedVideoAd = ad
                        isRewardedVideoReady = true
                        rewardedTransientRetryUsed = false
                        lastRewardedFailedAtMs = 0L
                        recordAdFillSuccess()
                        updateDiagnosticFormatStatus("rewarded", "Ready", "")
                        isRewardedVideoLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(failedAd: Ad?) {
                        isRewardedVideoReady = false
                        isRewardedVideoLoading.set(false)
                        val err = failedAd?.errorMessage
                        val failedNow = System.currentTimeMillis()
                        if (isNoFillOrEmptyError(err)) {
                            recordFormatNoFill("rewarded", failedNow)
                        } else {
                            lastRewardedFailedAtMs = failedNow
                            if (!rewardedTransientRetryUsed &&
                                isAdsAllowed(appContext) && isDeviceOnline(appContext)
                            ) {
                                rewardedTransientRetryUsed = true
                                lastRewardedFailedAtMs = 0L
                                mainHandler.postDelayed({ preloadRewardedVideoAd(appContext) }, TRANSIENT_RETRY_DELAY_MS)
                            }
                        }
                    }
                })
            } catch (e: Throwable) {
                isRewardedVideoReady = false
                isRewardedVideoLoading.set(false)
                lastRewardedFailedAtMs = System.currentTimeMillis()
                Log.d(TAG, "Start.io Rewarded Video exception: ${e.message}")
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
            if (_isSdkReady.value) {
                preloadInterstitialAd(activity)
            }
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
        // Active video playback start MUST NEVER be interrupted by a blocking interstitial.
        onProceed()
    }

    /**
     * Rule E: Optional exit interstitial shown strictly when leaving a natural playback session
     * back to the catalog/browse screen, never interrupting active playback and strictly capped at >= 10 minutes.
     */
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
        if (!isAdsAllowed(activity) || !isDeviceOnline(activity) || _isCatalogLoadingOrError.value) {
            onProceed()
            return
        }
        if (!canShowInterstitialNow(nowMs)) {
            if (!hasReadyInterstitialAd()) preloadInterstitialAd(activity)
            onProceed()
            return
        }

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
            preloadInterstitialAd(activity)
            onProceed()
            return
        }

        lastInterstitialShownAtMs = nowMs
        displayStartAppAdSafely(
            activity = activity,
            ad = adToShow,
            isRewarded = false,
            placementTag = placementTag,
            onReloadNext = {
                preloadInterstitialAd(activity.applicationContext)
            },
            onComplete = onProceed
        )
    }

    /**
     * Rule F: Strictly optional user-initiated rewarded ad (opt-in only; never blocks free movies or downloads).
     */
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
        val adToShow = if (isRewardedVideoReady && cachedRewardedVideoAd != null) {
            isRewardedVideoReady = false
            cachedRewardedVideoAd.also { cachedRewardedVideoAd = null }
        } else {
            preloadRewardedVideoAd(activity)
            null
        }
        if (adToShow == null) {
            onSkippedOrUnavailable()
            return
        }
        displayStartAppAdSafely(
            activity = activity,
            ad = adToShow,
            isRewarded = true,
            placementTag = "optional_rewarded",
            onReloadNext = { preloadRewardedVideoAd(activity.applicationContext) },
            onComplete = onRewardEarned,
            onSkippedBeforeReward = onSkippedOrUnavailable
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
        onComplete: () -> Unit,
        onSkippedBeforeReward: (() -> Unit)? = null
    ) {
        val finished = AtomicBoolean(false)
        val rewardEarned = AtomicBoolean(!isRewarded)
        val safeFinish = {
            if (finished.compareAndSet(false, true)) {
                _isAdCurrentlyDisplaying.value = false
                onReloadNext()
                mainHandler.post {
                    if (isRewarded && !rewardEarned.get() && onSkippedBeforeReward != null) {
                        onSkippedBeforeReward()
                    } else {
                        onComplete()
                    }
                }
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
                        rewardEarned.set(true)
                        updateDiagnosticFormatStatus("rewarded", "Reward Earned", "")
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
                        updateDiagnosticFormatStatus(
                            if (isRewarded) "rewarded" else "interstitial",
                            "Not Displayed",
                            notDisplayedAd.errorMessage.orEmpty()
                        )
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
        if (isRunningInRobolectricTest() || !_isSdkReady.value) return
        if (!isAdsAllowed(appContext) || !isDeviceOnline(appContext)) return
        val now = System.currentTimeMillis()
        if (isInGlobalNoFillPause(now)) return
        if (!forceReload && _nativeAdsList.value.isNotEmpty() && (now - lastNativeLoadedAtMs < NATIVE_RELOAD_INTERVAL_MS)) {
            return
        }
        if (lastNativeFailedAtMs > 0L && (now - lastNativeFailedAtMs < currentFormatCooldownMs())) {
            return
        }
        // Space out native preload if another format just hit NO_FILL seconds ago
        if (lastAnyFormatNoFillAtMs > 0L && (now - lastAnyFormatNoFillAtMs) < 12_000L) {
            return
        }
        if (!isNativeLoading.compareAndSet(false, true)) return

        mainHandler.post {
            try {
                val nativeAd = StartAppNativeAd(appContext)
                val prefs = NativeAdPreferences()
                    .setAdsNumber(1)
                    .setAutoBitmapDownload(false)
                    .setPrimaryImageSize(3)
                prefs.setAdTag("feed_native")
                nativeAd.loadAd(prefs, object : AdEventListener {
                    override fun onReceiveAd(ad: Ad) {
                        val list = nativeAd.nativeAds?.filterNotNull().orEmpty()
                        if (list.isNotEmpty()) {
                            _nativeAdsList.value = list
                            lastNativeLoadedAtMs = System.currentTimeMillis()
                            lastNativeFailedAtMs = 0L
                            nativeTransientRetryUsed = false
                            recordAdFillSuccess()
                            updateDiagnosticFormatStatus("native", "Ready (${list.size})", "")
                        }
                        isNativeLoading.set(false)
                    }

                    override fun onFailedToReceiveAd(ad: Ad?) {
                        isNativeLoading.set(false)
                        val err = ad?.errorMessage
                        val failedNow = System.currentTimeMillis()
                        if (isNoFillOrEmptyError(err)) {
                            recordFormatNoFill("native", failedNow)
                        } else {
                            lastNativeFailedAtMs = failedNow
                            if (!nativeTransientRetryUsed &&
                                isAdsAllowed(appContext) && isDeviceOnline(appContext)
                            ) {
                                nativeTransientRetryUsed = true
                                lastNativeFailedAtMs = 0L
                                mainHandler.postDelayed({ preloadNativeAds(appContext, forceReload = true) }, TRANSIENT_RETRY_DELAY_MS)
                            }
                        }
                    }
                })
            } catch (e: Throwable) {
                isNativeLoading.set(false)
                lastNativeFailedAtMs = System.currentTimeMillis()
                Log.d(TAG, "Start.io Native load exception: ${e.message}")
            }
        }
    }

    fun isRunningInRobolectricTest(): Boolean {
        return Build.FINGERPRINT.equals("robolectric", ignoreCase = true) ||
            Build.HARDWARE.equals("robolectric", ignoreCase = true) ||
            System.getProperty("robolectric.logging") != null
    }

    fun isRunningOnEmulator(): Boolean {
        if (isRunningInRobolectricTest()) return false
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val model = Build.MODEL.orEmpty()
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val device = Build.DEVICE.orEmpty()
        val product = Build.PRODUCT.orEmpty()
        val hardware = Build.HARDWARE.orEmpty()
        return fingerprint.startsWith("generic", ignoreCase = true) ||
            fingerprint.startsWith("unknown", ignoreCase = true) ||
            fingerprint.contains("emulator", ignoreCase = true) ||
            model.contains("google_sdk", ignoreCase = true) ||
            model.contains("Emulator", ignoreCase = true) ||
            model.contains("Android SDK built for", ignoreCase = true) ||
            manufacturer.contains("Genymotion", ignoreCase = true) ||
            (brand.startsWith("generic", ignoreCase = true) && device.startsWith("generic", ignoreCase = true)) ||
            hardware.equals("goldfish", ignoreCase = true) ||
            hardware.equals("ranchu", ignoreCase = true) ||
            hardware.contains("vbox", ignoreCase = true) ||
            product.equals("google_sdk", ignoreCase = true) ||
            product.equals("sdk", ignoreCase = true) ||
            product.equals("sdk_x86", ignoreCase = true) ||
            product.contains("sdk_gphone", ignoreCase = true) ||
            product.contains("emulator", ignoreCase = true) ||
            product.equals("vbox86p", ignoreCase = true)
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
    val isInventoryPaused by NeliAdManager.isInventoryPaused.collectAsState()
    val isCatalogBlocked by NeliAdManager.isCatalogLoadingOrError.collectAsState()
    val isMidnightActive by NeliAdManager.isMidnightContentActive.collectAsState()
    val placementCfg by NeliAdManager.placementConfig.collectAsState()

    val isEnabledByConfig = when {
        adTag.startsWith("home_") -> placementCfg.homepageBannerEnabled
        adTag.startsWith("player_portrait") -> placementCfg.playerPortraitBannerEnabled
        adTag.startsWith("shorts_") -> placementCfg.shortsPlayerBannerEnabled
        else -> true
    }

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (!isEnabledByConfig ||
        isMidnightActive ||
        isVipAdFree ||
        isCatalogBlocked ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    var isAdReceived by remember(adTag) { mutableStateOf(false) }
    var isFailed by remember(adTag) {
        mutableStateOf(!NeliAdManager.canRequestInlineAd("banner_$adTag"))
    }
    var slotTurnGranted by remember(adTag) { mutableStateOf(false) }

    LaunchedEffect(adTag, isSdkReady, isCatalogBlocked, isInventoryPaused) {
        NeliAdManager.initialize(context.applicationContext)
        if (isSdkReady &&
            !isCatalogBlocked &&
            !isInventoryPaused &&
            NeliAdManager.canRequestInlineAd("banner_$adTag") &&
            !slotTurnGranted
        ) {
            val waitMs = NeliAdManager.reserveInlineRequestDelayMs()
            if (waitMs > 0L) kotlinx.coroutines.delay(waitMs)
            if (NeliAdManager.canRequestInlineAd("banner_$adTag")) {
                slotTurnGranted = true
            } else {
                isFailed = true
            }
        }
    }

    if (!isSdkReady || !slotTurnGranted || isFailed || (!isAdReceived && (isInventoryPaused || !NeliAdManager.canRequestInlineAd("banner_$adTag")))) {
        return
    }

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
            .heightIn(min = 50.dp)
            .testTag("startio_banner_$adTag"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 720.dp)
                .height(50.dp),
            factory = { ctx ->
                val hostContext = NeliAdManager.findActivity(ctx) ?: ctx
                val container = FrameLayout(hostContext).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                try {
                    val prefs = AdPreferences().setAdTag(adTag)
                    var bannerRef: Banner? = null
                    val banner = Banner(hostContext, prefs, object : BannerListener {
                        override fun onReceiveAd(bannerView: View?) {
                            container.post {
                                NeliAdManager.clearInlineAdFailure("banner_$adTag")
                                isFailed = false
                                isAdReceived = true
                                runCatching { bannerRef?.showBanner() }
                            }
                        }

                        override fun onFailedToReceiveAd(bannerView: View?) {
                            NeliAdManager.recordInlineAdFailure("banner_$adTag")
                            container.post {
                                isAdReceived = false
                                isFailed = true
                                runCatching {
                                    bannerRef?.hideBanner()
                                    container.removeAllViews()
                                }
                            }
                        }

                        override fun onImpression(bannerView: View?) = Unit
                        override fun onClick(bannerView: View?) = Unit
                    })
                    bannerRef = banner
                    bannerHolder[0] = banner
                    container.addView(
                        banner,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                } catch (_: Throwable) {
                    NeliAdManager.recordInlineAdFailure("banner_$adTag")
                    isAdReceived = false
                    isFailed = true
                }
                container
            }
        )
    }
}

/**
 * Production Start.io MREC (300x250 Medium Rectangle / Rich Video Display) Ad Composable.
 * Auto-hides (collapses cleanly) until Start.io delivers an ad, and displays directly once loaded.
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
    val isInventoryPaused by NeliAdManager.isInventoryPaused.collectAsState()
    val isCatalogBlocked by NeliAdManager.isCatalogLoadingOrError.collectAsState()
    val isMidnightActive by NeliAdManager.isMidnightContentActive.collectAsState()
    val placementCfg by NeliAdManager.placementConfig.collectAsState()

    val isEnabledByConfig = when {
        adTag.startsWith("movie_detail") -> placementCfg.movieDetailsMrecEnabled
        else -> true
    }

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (!isEnabledByConfig ||
        isMidnightActive ||
        isVipAdFree ||
        isCatalogBlocked ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    var isAdReceived by remember(adTag) { mutableStateOf(false) }
    var isFailed by remember(adTag) {
        mutableStateOf(!NeliAdManager.canRequestInlineAd("mrec_$adTag"))
    }
    var staggerReady by remember(adTag) { mutableStateOf(false) }

    LaunchedEffect(adTag, isSdkReady, isCatalogBlocked, isInventoryPaused) {
        NeliAdManager.initialize(context.applicationContext)
        if (isSdkReady &&
            !isCatalogBlocked &&
            !isInventoryPaused &&
            NeliAdManager.canRequestInlineAd("mrec_$adTag") &&
            !staggerReady
        ) {
            val waitMs = NeliAdManager.reserveInlineRequestDelayMs().coerceAtLeast(1_200L)
            kotlinx.coroutines.delay(waitMs)
            if (NeliAdManager.canRequestInlineAd("mrec_$adTag")) {
                staggerReady = true
            } else {
                isFailed = true
            }
        }
    }

    if (!isSdkReady || !staggerReady || isFailed || (!isAdReceived && (isInventoryPaused || !NeliAdManager.canRequestInlineAd("mrec_$adTag")))) {
        return
    }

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
            .heightIn(min = 250.dp)
            .testTag("startio_mrec_$adTag"),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier
                .width(300.dp)
                .height(250.dp),
            factory = { ctx ->
                val hostContext = NeliAdManager.findActivity(ctx) ?: ctx
                val container = FrameLayout(hostContext).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                try {
                    val prefs = AdPreferences().setAdTag(adTag)
                    var mrecRef: Mrec? = null
                    val mrec = Mrec(hostContext, prefs, object : BannerListener {
                        override fun onReceiveAd(bannerView: View?) {
                            container.post {
                                NeliAdManager.clearInlineAdFailure("mrec_$adTag")
                                isFailed = false
                                isAdReceived = true
                                runCatching { mrecRef?.showBanner() }
                            }
                        }

                        override fun onFailedToReceiveAd(bannerView: View?) {
                            NeliAdManager.recordInlineAdFailure("mrec_$adTag")
                            container.post {
                                isAdReceived = false
                                isFailed = true
                                runCatching {
                                    mrecRef?.hideBanner()
                                    container.removeAllViews()
                                }
                            }
                        }

                        override fun onImpression(bannerView: View?) = Unit
                        override fun onClick(bannerView: View?) = Unit
                    })
                    mrecRef = mrec
                    mrecHolder[0] = mrec
                    container.addView(
                        mrec,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                    )
                } catch (_: Throwable) {
                    NeliAdManager.recordInlineAdFailure("mrec_$adTag")
                    isAdReceived = false
                    isFailed = true
                }
                container
            }
        )
    }
}

/**
 * Production Start.io Native Feed Card Ad Composable (`StartAppNativeAd`).
 * Renders a sleek NeliPlay-styled card with icon/banner, "Sponsored" badge, title, description,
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
    val isCatalogBlocked by NeliAdManager.isCatalogLoadingOrError.collectAsState()
    val isMidnightActive by NeliAdManager.isMidnightContentActive.collectAsState()
    val placementCfg by NeliAdManager.placementConfig.collectAsState()
    val isLightMode = NeliThemeManager.isLightMode

    val isEnabledByConfig = when {
        adTag.startsWith("home_") -> placementCfg.homepageNativeEnabled
        adTag.startsWith("series_detail") -> placementCfg.seriesDetailsAdEnabled
        adTag.startsWith("shorts_") -> placementCfg.shortsFeedNativeEnabled
        adTag.startsWith("search_") -> placementCfg.searchNativeInterval > 0
        else -> true
    }

    val isVipAdFree = subState.isActiveNow ||
        NeliFreeForeverAccountsManager.isAdFreeVipEmail(subState.linkedUserEmail) ||
        isAdminSession

    if (!isEnabledByConfig ||
        isMidnightActive ||
        isVipAdFree ||
        isCatalogBlocked ||
        !NeliAdManager.isAdsAllowed(context) ||
        !NeliAdManager.isDeviceOnline(context) ||
        NeliAdManager.isRunningInRobolectricTest()
    ) {
        return
    }

    LaunchedEffect(Unit) {
        NeliAdManager.initialize(context.applicationContext)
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
                            text = "Sponsored",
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
