package com.example

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.data.NeliDeepLinkManager
import com.example.data.NeliDeepLinkRoute
import com.example.model.LiveChannel
import com.example.notifications.NeliNotificationScheduler
import com.example.player.LivePlayerController
import com.example.player.NativeLogSuppressor
import com.example.ads.NeliAdManager
import com.example.ui.NeliViewModel
import com.example.ui.components.BottomNavTab
import com.example.ui.components.FloatingPipPlayerOverlay
import com.example.ui.components.MandatoryGoogleSignInDialog
import com.example.ui.components.NeliHomepageAutoUpdatePopupDialog
import com.example.ui.components.requiresMandatoryGoogleSignIn
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.theme.NeliTVTheme
import com.example.ui.theme.NeliThemeManager
import com.example.widget.NeliHomeWidgetProvider

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_LAUNCH_CHANNEL_ID = "extra_launch_channel_id"
        const val EXTRA_LAUNCH_MEDIA_ID = "extra_launch_media_id"
        const val EXTRA_DOWNLOAD_MEDIA_ID = "extra_download_media_id"
        const val EXTRA_LAUNCH_TAB = "extra_launch_tab"
        const val EXTRA_INSTALL_DOWNLOADED_UPDATE = "extra_install_downloaded_update"
        const val ACTION_PIP_TOGGLE_PLAY_PAUSE = "com.nelitv.app.ACTION_PIP_TOGGLE_PLAY_PAUSE"
        const val ACTION_PIP_NEXT_EPISODE = "com.nelitv.app.ACTION_PIP_NEXT_EPISODE"
        @Volatile
        private var hasShownSplashThisProcess: Boolean = false
        @Volatile
        private var lastResumeBackgroundSyncRealtimeMs: Long = 0L
        private const val RESUME_SYNC_THROTTLE_MS = 90_000L
    }

    init {
        NativeLogSuppressor.suppressNonFatalNativeLogs()
    }

    private var isSystemInPipMode by mutableStateOf(false)
    private var hasActivePlaybackForPip by mutableStateOf(false)
    private var isPlaybackPlayingForPip by mutableStateOf(true)
    private var isVerticalShortForPip by mutableStateOf(false)
    private var wasInBackground by mutableStateOf(false)
    private var pendingLaunchChannelId by mutableStateOf<String?>(null)
    private var pendingLaunchMovieId by mutableStateOf<String?>(null)
    private var pendingDownloadMovieId by mutableStateOf<String?>(null)
    private var pendingLaunchTab by mutableStateOf<String?>(null)
    private var pendingDeepLinkUri by mutableStateOf<String?>(null)
    private var pendingVoiceCommandLaunch by mutableStateOf(false)
    private var pendingExternalLocalVideoUris by mutableStateOf<List<android.net.Uri>>(emptyList())
    private var tvRemoteVoiceSearchTick by mutableStateOf(0)
    private var isHardwareTv by mutableStateOf(false)
    private var isTvEnvironment by mutableStateOf(false)
    // Increments on cold launch (value=1) and whenever returning to app after >= 4 hours even without closing
    private var recommendedOverlayTriggerTick by mutableStateOf(1)

    @Volatile
    private var activePipPlayPauseCallback: (() -> Unit)? = null
    @Volatile
    private var activePipNextEpisodeCallback: (() -> Unit)? = null
    private var isPipReceiverRegistered: Boolean = false
    private val pipActionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_TOGGLE_PLAY_PAUSE -> activePipPlayPauseCallback?.invoke()
                ACTION_PIP_NEXT_EPISODE -> activePipNextEpisodeCallback?.invoke()
            }
        }
    }

    private var isTabletDevice: Boolean = false
    private var isFullScreenPlayerActive: Boolean = false
    private var isYoutubeEmbedActive: Boolean = false
    private var systemBarsHiddenForPlayer: Boolean = false

    private fun configureBrowseWindowSystemBars(forceShowSystemBars: Boolean = false) {
        try {
            if (isFinishing || isDestroyed) return
            val decor = window.decorView
            if (!decor.isAttachedToWindow) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                if (attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                    attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = attrs
                }
            }
            val shouldHideBars = !forceShowSystemBars
            WindowCompat.getInsetsController(window, decor).apply {
                if (shouldHideBars) {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                } else {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                }
                val isLight = NeliThemeManager.isLightMode
                if (isAppearanceLightStatusBars != isLight) {
                    isAppearanceLightStatusBars = isLight
                }
                if (isAppearanceLightNavigationBars != isLight) {
                    isAppearanceLightNavigationBars = isLight
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.post {
                if (!isFinishing && !isDestroyed && window.decorView.isAttachedToWindow) {
                    configureBrowseWindowSystemBars(forceShowSystemBars = false)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val launchInstallFromNotification = intent?.getBooleanExtra(EXTRA_INSTALL_DOWNLOADED_UPDATE, false) == true
        if (launchInstallFromNotification) {
            intent?.removeExtra(EXTRA_INSTALL_DOWNLOADED_UPDATE)
        }
        // Always run unthrottled update reconciliation & auto-install prompt on every resume
        // so cancelling Android's installer or returning after a background download never bypasses the update.
        com.example.data.NeliAppUpdateManager.onActivityResumed(
            activity = this,
            launchInstallImmediately = launchInstallFromNotification
        )
        val nowRealtime = android.os.SystemClock.elapsedRealtime()
        if (com.example.data.NeliLifecycleResumeGuard.shouldRunForegroundSync(nowRealtime)) {
            val appCtx = applicationContext
            lifecycleScope.launch(Dispatchers.IO) {
                // Brief yield so Activity resume & Compose first frames stay locked at 60/120fps
                kotlinx.coroutines.delay(1_800L)
                runCatching { com.example.data.NeliMatchAlertsManager.startContinuousAutoSync(appCtx) }
                if (!com.example.data.ChannelRepository.USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM) {
                    runCatching { com.example.data.AzamResolverRepository.syncResolverAsync() }
                }
                runCatching { com.example.data.BaynithLiveChannelsClient.preconnectToStreamHosts() }
                runCatching { com.example.data.BaynithLiveChannelsClient.prewarmPriorityChannelsAsync() }
                runCatching { com.example.data.BaynithLiveChannelsClient.syncAsync() }
                runCatching { com.example.data.NeliSubscriptionManager.expireSubscriptionIfNeeded(appCtx) }
                runCatching { com.example.security.NeliMidnightSecurityManager.checkAndRefreshSession(appCtx) }
            }
        }
        // Expanding PiP back to full screen reaches onResume(); clear any pending PiP-exit timestamp
        lastExitedPipAtRealtimeMs = 0L
        window.decorView.post {
            if (!isFinishing && !isDestroyed && window.decorView.isAttachedToWindow) {
                configureBrowseWindowSystemBars(forceShowSystemBars = false)
            }
        }
    }

    override fun onPause() {
        com.example.data.NeliAppUpdateManager.onActivityPaused(this)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        NativeLogSuppressor.suppressNonFatalNativeLogs()
        super.onCreate(savedInstanceState)
        if (!isPipReceiverRegistered) {
            try {
                val pipFilter = android.content.IntentFilter().apply {
                    addAction(ACTION_PIP_TOGGLE_PLAY_PAUSE)
                    addAction(ACTION_PIP_NEXT_EPISODE)
                }
                ContextCompat.registerReceiver(
                    this,
                    pipActionReceiver,
                    pipFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isPipReceiverRegistered = true
            } catch (_: Throwable) {
            }
        }
        // Start NeliTv's built-in local server & preload bootstrap cache gently off Frame 1
        // so first-install launch renders smoothly without CPU/network contention.
        com.example.player.NeliMediaSessionManager.initialize(this)
        // Evaluate active holiday/New Year theme immediately on IO (<5ms) so Frame 1 shows festive theme & logo
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { com.example.celebration.NeliCelebrationEngine.initialize(this@MainActivity) }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(450L)
            com.example.data.BaynithLiveChannelsClient.initialize(this@MainActivity)
        }
        lifecycleScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(750L)
            com.example.data.NeliInAppLocalServer.ensureStarted(this@MainActivity)
            com.example.data.NeliTvRepository.preloadOnStartup(this@MainActivity)
            kotlinx.coroutines.delay(650L)
            com.example.data.NeliTmdbCatalogLinker.initialize(this@MainActivity)
            if (!com.example.data.ChannelRepository.USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM) {
                com.example.data.AzamResolverRepository.init(this@MainActivity)
            }
        }
        NeliThemeManager.initialize(this)
        val initialLightMode = NeliThemeManager.isLightMode
        val barStyle = if (initialLightMode) {
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.decorView.post {
            configureBrowseWindowSystemBars(forceShowSystemBars = false)
            updateSystemPipParams(false, false)
        }

        // Check for android.hardware.type.television and Tablet form factor to dynamically adjust layout & orientation
        val pm = packageManager
        isHardwareTv = pm.hasSystemFeature("android.hardware.type.television") ||
            @Suppress("DEPRECATION")
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            pm.hasSystemFeature("android.software.leanback") ||
            (getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        isTvEnvironment = isHardwareTv
        isTabletDevice = resources.configuration.smallestScreenWidthDp >= 600

        if (isTvEnvironment) {
            try {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE &&
                    requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                ) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            } catch (_: Exception) {
            }
        } else {
            // Defer orientation lock until after initial SurfaceSyncGroup commits so onCreate never triggers
            // an extra synchronous wmsSync-VRI[MainActivity] relayout transaction on launch.
            val targetOrientation = if (isTabletDevice) {
                ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            window.decorView.post {
                try {
                    if (!isFinishing && !isDestroyed && !isFullScreenPlayerActive) {
                        if (requestedOrientation != targetOrientation) {
                            requestedOrientation = targetOrientation
                        }
                        configureBrowseWindowSystemBars(forceShowSystemBars = false)
                    }
                } catch (_: Exception) {
                }
            }
        }

        extractDeepLinkFromIntent(intent)

        // Ensure unified splash sync is already running immediately at launch (0ms delay)
        com.example.data.NeliStartupSyncManager.startSyncIfNeeded(this@MainActivity)

        lifecycleScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(350L)
            com.example.data.NeliWatchProgressManager.initialize(this@MainActivity)
            com.example.data.UserLocationManager.initialize(this@MainActivity)
            com.example.data.NeliMatchAlertsManager.startContinuousAutoSync(this@MainActivity)
        }
        if (!isTvEnvironment) {
            lifecycleScope.launch(Dispatchers.IO) {
                // Defer Unity Ads WebView/SDK init past first-install browse settles so launch never stutters
                kotlinx.coroutines.delay(3_200L)
                NeliAdManager.initialize(this@MainActivity)
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            // Stagger non-urgent background maintenance gently so CPU & IO stay light while browsing
            kotlinx.coroutines.delay(4_500L)
            runCatching { com.example.data.NeliFirebaseSyncManager.initialize(this@MainActivity) }
            kotlinx.coroutines.delay(1_500L)
            runCatching { NeliNotificationScheduler.scheduleAllDailyNotifications(this@MainActivity) }
            runCatching { NeliNotificationScheduler.showOrRotateOngoingSpotlightBar(this@MainActivity, advanceIndex = false) }
            kotlinx.coroutines.delay(1_500L)
            runCatching { NeliHomeWidgetProvider.ensureWidgetAutomaticallyPinnedAndUpdated(this@MainActivity) }
            runCatching { com.example.data.MediaContentRepository.startContinuousAutoPull(this@MainActivity) }
            runCatching {
                NeliNotificationScheduler.notifyNewCatalogReleases(
                    context = this@MainActivity,
                    freshItems = com.example.data.MediaContentRepository.mediaCatalog.value
                )
            }
        }

        setContent {
            val isLightMode = NeliThemeManager.isLightMode
            val isMidnightSensitiveActive by com.example.security.NeliMidnightSecurityManager
                .isMidnightSensitiveUiActive.collectAsState()
            val tvConfig = remember(isHardwareTv) {
                com.example.ui.tv.NeliTvDetector.resolveConfiguration(this@MainActivity)
            }

            val isAdCurrentlyDisplaying by NeliAdManager.isAdCurrentlyDisplaying.collectAsState()
            LaunchedEffect(isAdCurrentlyDisplaying) {
                updateSystemPipParams(
                    isActive = hasActivePlaybackForPip && !isAdCurrentlyDisplaying,
                    isPlaying = isPlaybackPlayingForPip && !isAdCurrentlyDisplaying,
                    isVerticalShort = isVerticalShortForPip
                )
            }

            LaunchedEffect(isMidnightSensitiveActive) {
                try {
                    if (isMidnightSensitiveActive) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            setRecentsScreenshotEnabled(false)
                        }
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            setRecentsScreenshotEnabled(true)
                        }
                    }
                } catch (_: Throwable) {
                }
            }

            val shouldSkipSplashImmediately = hasShownSplashThisProcess ||
                com.example.data.NeliStartupSyncManager.isInitialSyncCompleted.value ||
                com.example.data.NeliStartupSyncManager.hasWarmDiskCache(this@MainActivity)
            if (shouldSkipSplashImmediately) {
                hasShownSplashThisProcess = true
            }
            var showSplash by rememberSaveable {
                mutableStateOf(!shouldSkipSplashImmediately)
            }

            LaunchedEffect(tvConfig.isTelevision) {
                if (tvConfig.isTelevision) {
                    try {
                        if (requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        }
                        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } catch (_: Exception) {
                    }
                }
            }

            var lastAppliedLightMode by remember { mutableStateOf(initialLightMode) }
            LaunchedEffect(isLightMode) {
                if (isLightMode != lastAppliedLightMode) {
                    lastAppliedLightMode = isLightMode
                    configureBrowseWindowSystemBars(forceShowSystemBars = false)
                }
            }

            androidx.compose.runtime.CompositionLocalProvider(
                com.example.ui.tv.LocalTvConfiguration provides tvConfig
            ) {
                NeliTVTheme {
                    if (showSplash &&
                        !hasShownSplashThisProcess &&
                        pendingExternalLocalVideoUris.isEmpty() &&
                        pendingDeepLinkUri.isNullOrBlank() &&
                        !pendingVoiceCommandLaunch &&
                        !com.example.voice.NeliVoiceCommandRouter.hasPendingEvents()
                    ) {
                        com.example.ui.screens.NeliAnimatedSplashScreen(
                            onSplashFinished = {
                                hasShownSplashThisProcess = true
                                showSplash = false
                            }
                        )
                    } else {
                        NeliApp(
                            isSystemInPipMode = isSystemInPipMode,
                            pendingChannelId = pendingLaunchChannelId,
                            pendingMovieId = pendingLaunchMovieId,
                            pendingDownloadMovieId = pendingDownloadMovieId,
                            pendingTab = pendingLaunchTab,
                            pendingDeepLinkUri = pendingDeepLinkUri,
                            onConsumeWebDeepLink = {
                                pendingDeepLinkUri = null
                            },
                            pendingExternalLocalVideoUris = pendingExternalLocalVideoUris,
                            onConsumeExternalLocalVideos = {
                                pendingExternalLocalVideoUris = emptyList()
                            },
                            tvRemoteVoiceSearchTick = tvRemoteVoiceSearchTick,
                            recommendedOverlayTriggerTick = recommendedOverlayTriggerTick,
                            onConsumeDeepLink = {
                                pendingLaunchChannelId = null
                                pendingLaunchMovieId = null
                                pendingDownloadMovieId = null
                                pendingLaunchTab = null
                            },
                            onActivePlaybackChanged = { isActive, isVerticalShort ->
                                hasActivePlaybackForPip = isActive
                                isVerticalShortForPip = isVerticalShort
                                updateSystemPipParams(isActive, isPlaybackPlayingForPip, isVerticalShort)
                            },
                            onPlaybackPlayingStateChanged = { isPlayingNow ->
                                isPlaybackPlayingForPip = isPlayingNow
                                if (hasActivePlaybackForPip && !isYoutubeEmbedActive) {
                                    updateSystemPipParams(true, isPlayingNow, isVerticalShortForPip)
                                }
                            },
                            onRegisterPipPlayPauseToggle = { callback ->
                                activePipPlayPauseCallback = callback
                            },
                            onRegisterPipNextEpisode = { callback ->
                                activePipNextEpisodeCallback = callback
                            },
                            onFullScreenPlayerStateChanged = { inPlayer ->
                                val wasInPlayer = isFullScreenPlayerActive
                                isFullScreenPlayerActive = inPlayer
                                if (inPlayer) {
                                    systemBarsHiddenForPlayer = true
                                } else if (wasInPlayer || systemBarsHiddenForPlayer) {
                                    systemBarsHiddenForPlayer = false
                                    window.decorView.post {
                                        if (!isFullScreenPlayerActive) {
                                            configureBrowseWindowSystemBars(forceShowSystemBars = false)
                                        }
                                    }
                                }
                            },
                            onYoutubeEmbedStateChanged = { isYtActive ->
                                isYoutubeEmbedActive = isYtActive
                                if (isYtActive) {
                                    hasActivePlaybackForPip = false
                                    updateSystemPipParams(false, false)
                                }
                            },
                            onRequestSystemPipOutsideApp = {
                                if (!isYoutubeEmbedActive && hasActivePlaybackForPip) {
                                    enterSystemPipIfSupported()
                                }
                            },
                            onClosePipAndApp = {
                                closeAppAfterPipDismissed()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (wasInBackground) {
            wasInBackground = false
            // Never show ads or recommended overlay on top of a mandatory update screen or YouTube player
            if (!isYoutubeEmbedActive && !com.example.data.NeliAppUpdateManager.isMandatoryUpdateBlocking()) {
                if (com.example.ui.components.NeliRecommendedEntryManager.shouldTriggerAfterResume(this)) {
                    recommendedOverlayTriggerTick += 1
                }
                if (!isTvEnvironment && !com.example.ui.tv.NeliTvDetector.isTelevision(this)) {
                    NeliAdManager.showAppOpenAdIfAvailable(this)
                }
            }
        }
    }

    private fun closeAppAfterPipDismissed() {
        wasInPipMode = false
        isSystemInPipMode = false
        hasActivePlaybackForPip = false
        lastExitedPipAtRealtimeMs = 0L
        updateSystemPipParams(false)
        NeliPlaybackReleaseHook.onReleaseActivePlayback?.invoke()
        if (!isFinishing && !isDestroyed) {
            try {
                finishAndRemoveTask()
            } catch (_: Exception) {
                try {
                    finish()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val powerManager = getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        val isScreenInteractive = powerManager?.isInteractive != false
        val exitedPipJustNow = lastExitedPipAtRealtimeMs > 0L &&
            (android.os.SystemClock.elapsedRealtime() - lastExitedPipAtRealtimeMs) < 1_500L
        val dismissedFromPip = !isChangingConfigurations &&
            (wasInPipMode || isSystemInPipMode || exitedPipJustNow)

        if (dismissedFromPip) {
            if (isScreenInteractive) {
                // User tapped the X button or swiped away the PiP window:
                // stop & release the player immediately and close the app automatically.
                closeAppAfterPipDismissed()
                return
            } else {
                // Screen turned off while in PiP: release playback so audio doesn't keep playing silently in pocket
                NeliPlaybackReleaseHook.onReleaseActivePlayback?.invoke()
            }
        }

        if (!isChangingConfigurations && !isInPictureInPictureMode) {
            wasInBackground = true
            // Persist synced movies/series snapshot only if catalog changed or 5+ minutes elapsed
            // so rapid app switching never blocks storage I/O or spikes CPU on every backgrounding.
            val catalogCount = MediaContentRepository.mediaCatalog.value.size
            val nowRealtime = android.os.SystemClock.elapsedRealtime()
            if (com.example.data.NeliLifecycleResumeGuard.shouldPersistCatalogSnapshotOnStop(nowRealtime, catalogCount)) {
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching {
                        MediaContentRepository.saveDiskCatalogSnapshot(applicationContext, force = false)
                    }
                }
            }
        }
        if (isFinishing) {
            wasInPipMode = false
            hasActivePlaybackForPip = false
            NeliPlaybackReleaseHook.onReleaseActivePlayback?.invoke()
        }
    }

    override fun onDestroy() {
        wasInPipMode = false
        hasActivePlaybackForPip = false
        lastExitedPipAtRealtimeMs = 0L
        activePipPlayPauseCallback = null
        activePipNextEpisodeCallback = null
        if (isPipReceiverRegistered) {
            try {
                unregisterReceiver(pipActionReceiver)
            } catch (_: Throwable) {
            }
            isPipReceiverRegistered = false
        }
        com.example.player.NeliMediaSessionManager.release()
        NeliPlaybackReleaseHook.onReleaseActivePlayback?.invoke()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_INSTALL_DOWNLOADED_UPDATE, false)) {
            intent.removeExtra(EXTRA_INSTALL_DOWNLOADED_UPDATE)
            com.example.data.NeliAppUpdateManager.onActivityResumed(
                activity = this,
                launchInstallImmediately = true
            )
            return
        }
        extractDeepLinkFromIntent(intent)
    }

    override fun onGetDirectActions(
        cancellationSignal: android.os.CancellationSignal,
        callback: java.util.function.Consumer<List<android.app.DirectAction>>
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            super.onGetDirectActions(cancellationSignal, callback)
            return
        }
        val directActionIds = listOf(
            "sign_in",
            "sign_in_google",
            "sign_up",
            "sign_out",
            "open_premium",
            "open_home",
            "open_live_tv",
            "open_section",
            "search_content",
            "play_content",
            "pause_playback",
            "resume_playback",
            "stop_playback",
            "next_episode",
            "previous_episode",
            "seek_forward",
            "seek_backward",
            "download_content",
            "delete_download",
            "delete_all_downloads",
            "play_downloaded",
            "add_to_watchlist",
            "remove_from_watchlist",
            "mute_audio",
            "unmute_audio",
            "volume_up",
            "volume_down",
            "go_back",
            "natural_command"
        )
        val actions = directActionIds.map { id ->
            android.app.DirectAction.Builder(id).build()
        }
        callback.accept(actions)
    }

    override fun onPerformDirectAction(
        actionId: String,
        arguments: Bundle,
        cancellationSignal: android.os.CancellationSignal,
        resultListener: java.util.function.Consumer<Bundle>
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            super.onPerformDirectAction(actionId, arguments, cancellationSignal, resultListener)
            return
        }
        val cmd = com.example.voice.NeliAndroidVoiceIntentAdapter.translateDirectAction(actionId, arguments)
        val handled = if (cmd != null) {
            com.example.voice.NeliVoiceCommandRouter.routeCommand(
                context = this,
                rawCommand = cmd,
                isTvDevice = isTvEnvironment
            )
        } else {
            false
        }
        val result = Bundle().apply {
            putBoolean("handled", handled)
            putString("action", cmd?.action?.name ?: actionId)
        }
        resultListener.accept(result)
    }

    private fun extractDeepLinkFromIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action.orEmpty()
        val hasAppActionFeature = !intent.getStringExtra("neliplay_feature").isNullOrBlank() ||
            !intent.getStringExtra("feature").isNullOrBlank()
        if (com.example.voice.NeliAndroidVoiceIntentAdapter.isSupportedExternalAiAction(action) ||
            hasAppActionFeature
        ) {
            val dispatched = com.example.voice.NeliVoiceCommandRouter.dispatchIntent(
                context = this,
                intent = intent,
                isTvDevice = isTvEnvironment
            )
            if (dispatched) {
                pendingVoiceCommandLaunch = true
                return
            }
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val dataUri = intent.data
            val rawUri = dataUri?.toString().orEmpty()
            // 1. NeliPlay HTTPS App Links (`https://neliplay.ai.studio/...`) and custom scheme (`neliplay://...`)
            if (NeliDeepLinkManager.isNeliPlayDeepLinkUri(rawUri)) {
                pendingDeepLinkUri = rawUri
                return
            }

            // 2. Local phone video intents (`content://` or `file://`) offline without broad storage permission
            val scheme = dataUri?.scheme?.lowercase().orEmpty()
            val mime = intent.type.orEmpty()
            val uris = buildList {
                if (dataUri != null &&
                    (scheme == "content" || scheme == "file") &&
                    (mime.startsWith("video/", true) || mime.isBlank())
                ) {
                    add(dataUri)
                }
                val clip = intent.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { u ->
                            val clipScheme = u.scheme?.lowercase().orEmpty()
                            if ((clipScheme == "content" || clipScheme == "file") && u !in this) {
                                add(u)
                            }
                        }
                    }
                }
            }
            if (uris.isNotEmpty()) {
                pendingExternalLocalVideoUris = uris
                return
            }
        }
        val channelId = intent.getStringExtra(EXTRA_LAUNCH_CHANNEL_ID)
            ?.takeIf { it.isNotBlank() }
        val movieId = intent.getStringExtra(EXTRA_LAUNCH_MEDIA_ID)
            ?.takeIf { it.isNotBlank() }
        val downloadMovieId = intent.getStringExtra(EXTRA_DOWNLOAD_MEDIA_ID)
            ?.takeIf { it.isNotBlank() }
        val tab = intent.getStringExtra(EXTRA_LAUNCH_TAB)
            ?.takeIf { it.isNotBlank() }

        if (channelId != null) pendingLaunchChannelId = channelId
        if (movieId != null) pendingLaunchMovieId = movieId
        if (downloadMovieId != null) pendingDownloadMovieId = downloadMovieId
        if (tab != null) pendingLaunchTab = tab
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        val isTvNow = isTvEnvironment || com.example.ui.tv.NeliTvDetector.isTelevision(this)
        if (isTvNow) {
            if (!com.example.ui.tv.NeliTvRemoteNumberController.isSearchInputActive) {
                val digit = com.example.ui.tv.NeliTvRemoteNumberController.keyCodeToDigit(keyCode)
                if (digit != null) {
                    com.example.ui.tv.NeliTvRemoteNumberController.onDigitPressed(digit)
                    return true
                }
            }
            if (com.example.ui.tv.NeliTvRemoteNumberController.state.value.isActive) {
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER,
                    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        if (com.example.ui.tv.NeliTvRemoteNumberController.commitNowIfActive()) {
                            return true
                        }
                    }
                    android.view.KeyEvent.KEYCODE_BACK,
                    android.view.KeyEvent.KEYCODE_ESCAPE -> {
                        if (com.example.ui.tv.NeliTvRemoteNumberController.cancelIfActive()) {
                            return true
                        }
                    }
                }
            }
            if (keyCode == android.view.KeyEvent.KEYCODE_SEARCH ||
                keyCode == android.view.KeyEvent.KEYCODE_VOICE_ASSIST ||
                keyCode == android.view.KeyEvent.KEYCODE_ASSIST
            ) {
                pendingLaunchTab = BottomNavTab.SEARCH.name
                tvRemoteVoiceSearchTick += 1
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun buildPipActions(
        isPlaying: Boolean,
        isVerticalShort: Boolean = isVerticalShortForPip
    ): List<android.app.RemoteAction> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return emptyList()
        val actions = mutableListOf<android.app.RemoteAction>()

        val toggleIntent = Intent(ACTION_PIP_TOGGLE_PLAY_PAUSE).setPackage(packageName)
        val togglePendingIntent = android.app.PendingIntent.getBroadcast(
            this,
            1001,
            toggleIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val iconRes = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val label = if (isPlaying) "Pause" else "Play"
        val description = if (isPlaying) "Pause playback" else "Resume playback"
        actions.add(
            android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(this, iconRes),
                label,
                description,
                togglePendingIntent
            )
        )

        if (isVerticalShort) {
            val nextIntent = Intent(ACTION_PIP_NEXT_EPISODE).setPackage(packageName)
            val nextPendingIntent = android.app.PendingIntent.getBroadcast(
                this,
                1002,
                nextIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            actions.add(
                android.app.RemoteAction(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    "Next",
                    "Play next short episode",
                    nextPendingIntent
                )
            )
        }
        return actions
    }

    private fun updateSystemPipParams(
        isActive: Boolean,
        isPlaying: Boolean = isPlaybackPlayingForPip,
        isVerticalShort: Boolean = isVerticalShortForPip
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                // PiP is automatic across Movies, Live TV, and 9:16 Short TV whenever video is playing,
                // EXCEPT while a fullscreen Unity Interstitial/Rewarded ad is active (so PiP never steals ad focus/clicks).
                val allowAutoPip = isActive && !isYoutubeEmbedActive && !NeliAdManager.isAdCurrentlyDisplaying.value
                val actions = if (allowAutoPip) buildPipActions(isPlaying, isVerticalShort) else emptyList()
                val aspectRatio = if (isVerticalShort) Rational(9, 16) else Rational(16, 9)
                val builder = PictureInPictureParams.Builder()
                    .setAspectRatio(aspectRatio)
                    .setActions(actions)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    builder.setAutoEnterEnabled(allowAutoPip)
                    builder.setSeamlessResizeEnabled(true)
                }
                setPictureInPictureParams(builder.build())
            } catch (_: Exception) {
            }
        }
    }

    private fun enterSystemPipIfSupported(): Boolean {
        if (isYoutubeEmbedActive || NeliAdManager.isAdCurrentlyDisplaying.value) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return try {
                val actions = buildPipActions(isPlaybackPlayingForPip, isVerticalShortForPip)
                val aspectRatio = if (isVerticalShortForPip) Rational(9, 16) else Rational(16, 9)
                val builder = PictureInPictureParams.Builder()
                    .setAspectRatio(aspectRatio)
                    .setActions(actions)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    builder.setAutoEnterEnabled(true)
                    builder.setSeamlessResizeEnabled(true)
                }
                enterPictureInPictureMode(builder.build())
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Automatically enter OS Picture-in-Picture (16:9 for Movies/Live TV, 9:16 for Short TV)
        // whenever user leaves the app via Home or switches to another app — NEVER while a fullscreen ad is showing.
        if (!isYoutubeEmbedActive &&
            !NeliAdManager.isAdCurrentlyDisplaying.value &&
            hasActivePlaybackForPip &&
            !isInPictureInPictureMode &&
            !isFinishing
        ) {
            enterSystemPipIfSupported()
        }
    }

    private var wasInPipMode = false
    private var lastExitedPipAtRealtimeMs = 0L

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val previouslyInPip = wasInPipMode || isSystemInPipMode
        isSystemInPipMode = isInPictureInPictureMode
        wasInPipMode = isInPictureInPictureMode

        if (isInPictureInPictureMode) {
            lastExitedPipAtRealtimeMs = 0L
        } else if (previouslyInPip) {
            lastExitedPipAtRealtimeMs = android.os.SystemClock.elapsedRealtime()
            // On Android 12+, tapping X on the PiP window moves lifecycle to CREATED before invoking
            // onPictureInPictureModeChanged(false). Expanding PiP stays STARTED/RESUMED.
            if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                closeAppAfterPipDismissed()
            }
        }
    }

    override fun onMultiWindowModeChanged(
        isInMultiWindowMode: Boolean,
        newConfig: Configuration
    ) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (!isInMultiWindowMode && !isInPictureInPictureMode) {
            val supported = com.example.notifications.NeliSplitScreenNotifier.isSplitScreenSupported(this)
            if (!supported) {
                com.example.notifications.NeliSplitScreenNotifier.showUnsupportedSplitScreenToast(this)
            }
        }
    }

}

object NeliPlaybackReleaseHook {
    var onReleaseActivePlayback: (() -> Unit)? = null
}

@Composable
fun NeliApp(
    isSystemInPipMode: Boolean = false,
    pendingChannelId: String? = null,
    pendingMovieId: String? = null,
    pendingDownloadMovieId: String? = null,
    pendingTab: String? = null,
    pendingDeepLinkUri: String? = null,
    onConsumeWebDeepLink: () -> Unit = {},
    pendingExternalLocalVideoUris: List<android.net.Uri> = emptyList(),
    onConsumeExternalLocalVideos: () -> Unit = {},
    tvRemoteVoiceSearchTick: Int = 0,
    recommendedOverlayTriggerTick: Int = 1,
    onConsumeDeepLink: () -> Unit = {},
    onActivePlaybackChanged: (Boolean, Boolean) -> Unit = { _, _ -> },
    onPlaybackPlayingStateChanged: (Boolean) -> Unit = {},
    onRegisterPipPlayPauseToggle: ((() -> Unit)?) -> Unit = {},
    onRegisterPipNextEpisode: ((() -> Unit)?) -> Unit = {},
    onFullScreenPlayerStateChanged: (Boolean) -> Unit = {},
    onYoutubeEmbedStateChanged: (Boolean) -> Unit = {},
    onRequestSystemPipOutsideApp: () -> Unit = {},
    onClosePipAndApp: () -> Unit = {},
    neliViewModel: NeliViewModel = viewModel()
) {
    val context = LocalContext.current
    var activeLocalVideoUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    LaunchedEffect(pendingExternalLocalVideoUris) {
        if (pendingExternalLocalVideoUris.isNotEmpty()) {
            activeLocalVideoUris = pendingExternalLocalVideoUris
            onConsumeExternalLocalVideos()
        }
    }

    // Request least-privilege coarse location (for country-based slider & TZ/KE Swahili personalization)
    // and Android 13+ notification permission cleanly via Compose runtime launcher.
    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            com.example.data.UserLocationManager.refreshLocation(context)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            grants[Manifest.permission.POST_NOTIFICATIONS] == true
        ) {
            NeliNotificationScheduler.scheduleAllDailyNotifications(context)
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching { com.example.data.UserLocationManager.initialize(context) }
        }
        val isTv = com.example.ui.tv.NeliTvDetector.isTelevision(context)
        val permissionsToAsk = buildList {
            if (!isTv && ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (permissionsToAsk.isNotEmpty()) {
            // Wait until the user has settled into Home so first-install browsing isn't interrupted
            kotlinx.coroutines.delay(4_500L)
            runCatching { runtimePermissionsLauncher.launch(permissionsToAsk.toTypedArray()) }
        }
    }

    // Active channel currently playing in full-screen PlayerScreen or outside-app OS PiP
    var activeChannel by remember { mutableStateOf<LiveChannel?>(null) }

    // Shared LivePlayerController persists across Full-Screen PlayerScreen and Outside-App System PiP
    var sharedPlayerController by remember { mutableStateOf<LivePlayerController?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            sharedPlayerController?.release()
            sharedPlayerController = null
        }
    }

    val sharedControllerChan = sharedPlayerController?.currentChannel?.collectAsState()?.value
    val sharedPlaybackInfo = sharedPlayerController?.playbackInfo?.collectAsState()?.value
    val activePipMedia = remember(activeChannel?.seriesId, activeChannel?.id, sharedControllerChan?.seriesId, sharedControllerChan?.id) {
        val current = activeChannel ?: sharedControllerChan
        val lookup = current?.seriesId?.takeIf { it.isNotBlank() }
            ?: current?.id?.removePrefix("ep_")?.removePrefix("dl_").orEmpty()
        if (lookup.isNotBlank()) MediaContentRepository.getMediaById(lookup) else null
    }
    val isCurrentPipVerticalShort = remember(activeChannel, sharedControllerChan, activePipMedia) {
        val current = activeChannel ?: sharedControllerChan
        current != null && (current.isShortDramaChannel || activePipMedia?.isVerticalShortDrama == true)
    }

    val advanceShortDramaEpisodeInPip: () -> Unit = {
        val ctrl = sharedPlayerController
        val cur = ctrl?.currentChannel?.value ?: activeChannel
        if (ctrl != null && cur != null) {
            val seriesLookupId = cur.seriesId.ifBlank { cur.id.removePrefix("ep_").removePrefix("dl_") }
            val media = MediaContentRepository.getMediaById(seriesLookupId)
            val allEps = MediaContentRepository.getEpisodesForSeries(seriesLookupId)
                .sortedWith(compareBy<com.example.model.EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
            val curEpId = cur.episodeId.ifBlank { cur.id.removePrefix("ep_") }
            val curIdx = allEps.indexOfFirst { it.id == curEpId }
            val nextEp = when {
                curIdx in 0 until allEps.lastIndex -> allEps[curIdx + 1]
                curIdx < 0 && allEps.size > 1 -> allEps[1]
                else -> null
            }
            if (nextEp != null) {
                val nextChannel = nextEp.toPlayableChannel(media?.title ?: cur.name.substringBefore(" •"))
                ctrl.switchChannel(nextChannel)
                activeChannel = nextChannel
            } else {
                // Switch to another Short TV drama if current short series finished in PiP
                val otherShort = MediaContentRepository.mediaCatalog.value.firstOrNull {
                    it.published && !it.isAdultContent && it.isVerticalShortDrama && it.id != seriesLookupId && it.hasPlayableStream
                }
                if (otherShort != null) {
                    val nextChannel = otherShort.toPlayableChannel()
                    ctrl.switchChannel(nextChannel)
                    activeChannel = nextChannel
                }
            }
        }
    }

    LaunchedEffect(activeChannel, sharedPlayerController, sharedControllerChan, isCurrentPipVerticalShort) {
        val current = activeChannel ?: sharedControllerChan
        val isPipBlockedNow = current != null && (
            current.isLiveBroadcast ||
                current.isYoutubeEmbedded ||
                !current.isPipAllowedForChannel
            )
        onYoutubeEmbedStateChanged(isPipBlockedNow)
        val hasActiveStream = current != null &&
            !current.isLiveBroadcast &&
            current.isPipAllowedForChannel &&
            (sharedPlayerController != null || current.isEmbedded)
        onActivePlaybackChanged(hasActiveStream && !isPipBlockedNow, isCurrentPipVerticalShort)
    }

    LaunchedEffect(sharedPlaybackInfo?.isPlaying) {
        onPlaybackPlayingStateChanged(sharedPlaybackInfo?.isPlaying == true)
    }

    DisposableEffect(sharedPlayerController, isCurrentPipVerticalShort) {
        val ctrl = sharedPlayerController
        if (ctrl != null) {
            onRegisterPipPlayPauseToggle {
                ctrl.togglePlayPause()
            }
            onRegisterPipNextEpisode(
                if (isCurrentPipVerticalShort) advanceShortDramaEpisodeInPip else null
            )
        } else {
            onRegisterPipPlayPauseToggle(null)
            onRegisterPipNextEpisode(null)
        }
        onDispose {
            onRegisterPipPlayPauseToggle(null)
            onRegisterPipNextEpisode(null)
        }
    }

    LaunchedEffect(isSystemInPipMode, sharedPlayerController) {
        sharedPlayerController?.setBackgroundLoadingState(
            isBackgroundLoading = false,
            isPictureInPicture = isSystemInPipMode
        )
    }

    val selectedMediaId by neliViewModel.selectedMediaId.collectAsState()

    val startOrSwitchChannel: (LiveChannel) -> Unit = { selected ->
        val resolvedSelected = if (selected.isLiveBroadcast && !com.example.data.ChannelRepository.USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM) {
            val overlaid = com.example.data.AzamResolverRepository
                .overlayManagedAzamChannels(listOf(selected))
                .firstOrNull() ?: selected
            if (overlaid.isAzamPriority || com.example.data.AzamResolverRepository.findResolverItemForChannel(overlaid) != null) {
                com.example.data.AzamResolverRepository.syncResolverAsync()
            }
            overlaid
        } else {
            selected
        }
        val existing = sharedPlayerController
        activeChannel = resolvedSelected
        if (existing == null) {
            sharedPlayerController = LivePlayerController(context, resolvedSelected)
        } else {
            val currentCh = existing.currentChannel.value
            val isSameStream = currentCh.id == resolvedSelected.id &&
                currentCh.streamUrl == resolvedSelected.streamUrl &&
                existing.getPlayer() != null
            if (!isSameStream) {
                existing.switchChannel(resolvedSelected)
            }
        }
    }

    val isSamePlayableTarget: (LiveChannel, LiveChannel) -> Boolean = { currentCh, selected ->
        val cleanCurId = currentCh.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
        val cleanSelId = selected.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
        val cleanCurEp = currentCh.episodeId.ifBlank { currentCh.id.removePrefix("ep_").removePrefix("dl_") }
        val cleanSelEp = selected.episodeId.ifBlank { selected.id.removePrefix("ep_").removePrefix("dl_") }
        val sameEpisode = selected.episodeId.isNotBlank() &&
            (currentCh.episodeId == selected.episodeId || cleanCurEp == cleanSelEp)
        val sameMovieId = selected.episodeId.isBlank() &&
            currentCh.episodeId.isBlank() &&
            cleanCurId.isNotBlank() &&
            cleanCurId == cleanSelId
        val sameUrl = selected.streamUrl.isNotBlank() && (
            currentCh.streamUrl == selected.streamUrl ||
                (currentCh.backupStreamUrl.isNotBlank() && currentCh.backupStreamUrl == selected.streamUrl) ||
                (currentCh.proxyStreamUrl.isNotBlank() && currentCh.proxyStreamUrl == selected.streamUrl) ||
                (selected.backupStreamUrl.isNotBlank() && currentCh.streamUrl == selected.backupStreamUrl)
            )
        currentCh.id == selected.id || sameEpisode || sameMovieId || sameUrl
    }

    val acquireInlinePortraitPlayer: (LiveChannel) -> LivePlayerController = { selected ->
        val existing = sharedPlayerController
        if (existing != null) {
            val currentCh = existing.currentChannel.value
            val isSameStream = isSamePlayableTarget(currentCh, selected) ||
                (selected.seriesId.isNotBlank() && currentCh.seriesId == selected.seriesId && existing.playbackInfo.value.currentPosition > 0L)
            if (!isSameStream) {
                existing.switchChannel(selected)
            }
            existing
        } else {
            val created = LivePlayerController(context, selected)
            sharedPlayerController = created
            created
        }
    }

    val expandInlineToFullscreen: (LiveChannel) -> Unit = { selected ->
        val resolvedSelected = if (selected.isLiveBroadcast && !com.example.data.ChannelRepository.USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM) {
            com.example.data.AzamResolverRepository
                .overlayManagedAzamChannels(listOf(selected))
                .firstOrNull() ?: selected
        } else {
            selected
        }
        val existing = sharedPlayerController
        if (existing == null) {
            sharedPlayerController = LivePlayerController(context, resolvedSelected)
        } else {
            val currentCh = existing.currentChannel.value
            if (!isSamePlayableTarget(currentCh, resolvedSelected)) {
                existing.switchChannel(resolvedSelected)
            }
        }
        activeChannel = resolvedSelected
    }

    val restoreBrowseOrientationImmediately: () -> Unit = {
        val act = context as? Activity
        if (act != null && !act.isFinishing && !act.isDestroyed) {
            try {
                val isTv = com.example.ui.tv.NeliTvDetector.isTelevision(context)
                val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
                val desiredOrientation = when {
                    isTv -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    isTablet -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                if (act.requestedOrientation != desiredOrientation) {
                    act.requestedOrientation = desiredOrientation
                }
            } catch (_: Exception) {
            }
        }
    }

    val closeAndReleasePlayback: () -> Unit = {
        // Detach UI state FIRST on the exact tap/Back frame for instant <1-frame return to previous screen
        val controllerToRelease = sharedPlayerController
        sharedPlayerController = null
        activeChannel = null
        // Immediately disable system PiP auto-enter and restore portrait orientation with zero blocking
        onActivePlaybackChanged(false, false)
        restoreBrowseOrientationImmediately()
        val decorView = (context as? Activity)?.window?.decorView
        if (controllerToRelease != null) {
            runCatching { controllerToRelease.pause() }
            if (decorView != null) {
                decorView.post {
                    try {
                        controllerToRelease.release()
                    } catch (_: Exception) {
                    }
                }
            } else {
                controllerToRelease.release()
            }
        }
    }

    DisposableEffect(closeAndReleasePlayback) {
        NeliPlaybackReleaseHook.onReleaseActivePlayback = closeAndReleasePlayback
        onDispose {
            NeliPlaybackReleaseHook.onReleaseActivePlayback = null
        }
    }

    // Automatically release shared player whenever neither Fullscreen Player nor Portrait Details is open
    LaunchedEffect(activeChannel, selectedMediaId) {
        if (activeChannel == null && selectedMediaId == null && sharedPlayerController != null) {
            closeAndReleasePlayback()
        }
    }

    // Handle deep links from Home Screen Widget or Daily Notification taps (Play or Background Download)
    LaunchedEffect(pendingChannelId, pendingMovieId, pendingDownloadMovieId, pendingTab) {
        if (!pendingTab.isNullOrBlank()) {
            if (pendingTab.equals("Matches", ignoreCase = true) || pendingTab.equals("LiveMatches", ignoreCase = true)) {
                neliViewModel.selectTab(BottomNavTab.HOME)
                neliViewModel.selectHomeTopTab("Matches")
            } else {
                val matchedTab = BottomNavTab.entries.find {
                    it.name.equals(pendingTab, ignoreCase = true) ||
                        it.label.equals(pendingTab, ignoreCase = true)
                }
                if (matchedTab != null) {
                    neliViewModel.selectTab(matchedTab)
                }
            }
            if (pendingChannelId.isNullOrBlank() && pendingMovieId.isNullOrBlank() && pendingDownloadMovieId.isNullOrBlank()) {
                onConsumeDeepLink()
            }
        }
        if (!pendingDownloadMovieId.isNullOrBlank()) {
            val targetMovie = MediaContentRepository.getMediaById(pendingDownloadMovieId)
                ?: MediaContentRepository.getLatest2026NonAdultMovies(3).firstOrNull()
            onConsumeDeepLink()
            if (targetMovie != null) {
                neliViewModel.selectTab(BottomNavTab.LIBRARY)
                Toast.makeText(
                    context,
                    "Downloading ${targetMovie.title} in background...",
                    Toast.LENGTH_SHORT
                ).show()
                NeliAdManager.requestDownloadWithQuotaGate(
                    context = context,
                    contentTitle = targetMovie.title,
                    isSeries = targetMovie.isSeries
                ) {
                    neliViewModel.addDownload(targetMovie)
                }
            }
        } else if (!pendingChannelId.isNullOrBlank()) {
            val allLive = (ChannelRepository.liveChannelsFlow.value + ChannelRepository.getPrioritizedAllChannels())
                .distinctBy { it.id }
            val matchedChannel = ChannelRepository.getChannelById(pendingChannelId)
                ?: com.example.data.NeliMatchAlertsManager
                    .findMatchByChannelOrId(pendingChannelId)
                    ?.let { com.example.data.NeliMatchAlertsManager.resolvePlayableChannelForMatch(allLive, it) }
                ?: com.example.data.NeliMatchAlertsManager.findMatchingChannelByNameOrId(
                    channels = allLive,
                    channelName = pendingChannelId,
                    channelId = pendingChannelId
                )
                ?: allLive.firstOrNull { ch ->
                    ch.id.equals(pendingChannelId, ignoreCase = true) ||
                        ch.slug.equals(pendingChannelId, ignoreCase = true) ||
                        ch.name.contains(pendingChannelId.replace("-", " "), ignoreCase = true)
                }
            if (matchedChannel != null) {
                startOrSwitchChannel(matchedChannel)
                onConsumeDeepLink()
            }
        } else if (!pendingMovieId.isNullOrBlank()) {
            val matchedMovie = MediaContentRepository.getMediaById(pendingMovieId)
                ?: MediaContentRepository.getLatest2026NonAdultMovies(3).firstOrNull()
            if (matchedMovie != null && matchedMovie.hasPlayableStream) {
                startOrSwitchChannel(matchedMovie.toPlayableChannel())
                onConsumeDeepLink()
            } else if (matchedMovie != null) {
                neliViewModel.openGenreFilter(null)
                neliViewModel.openMediaDetails(matchedMovie.id)
                onConsumeDeepLink()
            }
        }
    }

    // Handle bi-directional HTTPS App Links (`https://neliplay.ai.studio/...`) and `neliplay://` deep links
    var isResolvingDeepLink by remember { mutableStateOf(false) }
    var deepLinkInitialSeekMs by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(pendingDeepLinkUri) {
        val rawUri = pendingDeepLinkUri?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val parsedRoute = NeliDeepLinkManager.parseUri(rawUri)
        onConsumeWebDeepLink()

        when (parsedRoute) {
            is NeliDeepLinkRoute.Watch -> {
                isResolvingDeepLink = true
                val resolved = try {
                    NeliDeepLinkManager.resolveWatchItem(
                        token = parsedRoute.token,
                        shareId = parsedRoute.shareId,
                        fallbackTitle = parsedRoute.fallbackTitle
                    )
                } finally {
                    isResolvingDeepLink = false
                }
                if (resolved != null) {
                    val media = resolved.media
                    val allEpisodes = resolved.episodes.ifEmpty {
                        MediaContentRepository.getEpisodesForSeries(media.id)
                    }
                    val targetEpisode = if (parsedRoute.episodeNumber != null && allEpisodes.isNotEmpty()) {
                        allEpisodes.firstOrNull { ep ->
                            (parsedRoute.seasonNumber == null || ep.seasonNumber == parsedRoute.seasonNumber) &&
                                ep.episodeNumber == parsedRoute.episodeNumber
                        } ?: allEpisodes.firstOrNull { it.episodeNumber == parsedRoute.episodeNumber }
                            ?: allEpisodes.firstOrNull()
                    } else {
                        null
                    }
                    val shouldJumpDirectlyIntoPlayer =
                        parsedRoute.episodeNumber != null || parsedRoute.resumeSeconds != null

                    neliViewModel.openGenreFilter(null)
                    neliViewModel.openMediaDetails(media.id)

                    if (shouldJumpDirectlyIntoPlayer) {
                        val playable = targetEpisode?.toPlayableChannel(media.title)
                            ?: media.toPlayableChannel()
                        if (playable.streamUrl.isNotBlank()) {
                            deepLinkInitialSeekMs = parsedRoute.resumeSeconds?.takeIf { it > 0L }?.times(1_000L)
                            startOrSwitchChannel(playable)
                        }
                    } else if (activeChannel != null) {
                        closeAndReleasePlayback()
                    }
                } else {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.selectTab(BottomNavTab.HOME)
                    Toast.makeText(
                        context,
                        "Content not found — returning to NeliPlay Home",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            is NeliDeepLinkRoute.Live -> {
                val matched = NeliDeepLinkManager.resolveLiveChannel(parsedRoute.token)
                if (matched != null) {
                    deepLinkInitialSeekMs = null
                    startOrSwitchChannel(matched)
                } else {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                    Toast.makeText(
                        context,
                        "Live channel not found — showing Live TV",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            is NeliDeepLinkRoute.CatalogTab -> {
                if (activeChannel != null) closeAndReleasePlayback()
                if (parsedRoute.tabSlug == "live") {
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                } else {
                    neliViewModel.selectTab(BottomNavTab.HOME)
                    neliViewModel.openGenreFilter(
                        NeliDeepLinkManager.mapCatalogTabToGenreTitle(parsedRoute.tabSlug)
                    )
                }
            }

            is NeliDeepLinkRoute.Search -> {
                if (activeChannel != null) closeAndReleasePlayback()
                neliViewModel.openGenreFilter(null)
                neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                neliViewModel.updateDiscoverySearchQuery(parsedRoute.query)
            }

            is NeliDeepLinkRoute.Filter -> {
                if (activeChannel != null) closeAndReleasePlayback()
                neliViewModel.selectTab(BottomNavTab.HOME)
                neliViewModel.openGenreFilter(
                    NeliDeepLinkManager.mapFilterToGenreTitle(parsedRoute.filterType, parsedRoute.value)
                )
            }

            is NeliDeepLinkRoute.Section -> {
                if (activeChannel != null) closeAndReleasePlayback()
                neliViewModel.openGenreFilter(null)
                when (parsedRoute.sectionSlug) {
                    "live-tv", "livetv", "live" -> neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                    "downloads" -> {
                        neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.DOWNLOADS)
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    }
                    "watch-history", "history" -> {
                        neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.WATCHED)
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    }
                    "library", "my-list" -> {
                        neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.MY_LIST)
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    }
                    "account", "settings" -> {
                        neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                    }
                    "coming-soon" -> {
                        neliViewModel.selectTab(BottomNavTab.HOME)
                        neliViewModel.selectHomeTopTab("Trending")
                    }
                    "search" -> neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                    "movies" -> {
                        neliViewModel.selectTab(BottomNavTab.HOME)
                        neliViewModel.selectHomeTopTab("Movie")
                    }
                    "series" -> {
                        neliViewModel.selectTab(BottomNavTab.HOME)
                        neliViewModel.selectHomeTopTab("TV")
                    }
                    "short-tv", "shorttv", "short-drama", "short-dramas" -> {
                        neliViewModel.selectTab(BottomNavTab.HOME)
                        neliViewModel.selectHomeTopTab("ShortTV")
                    }
                    "midnight" -> {
                        neliViewModel.selectTab(BottomNavTab.HOME)
                        if (com.example.security.NeliMidnightSecurityManager.isMidnightUnlocked.value) {
                            neliViewModel.selectHomeTopTab("Midnight")
                        } else {
                            Toast.makeText(
                                context,
                                "Unlock Midnight (18+) with your PIN or biometric first",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    else -> neliViewModel.selectTab(BottomNavTab.HOME)
                }
            }

            is NeliDeepLinkRoute.AiAction -> {
                val cmd = com.example.voice.NeliAndroidVoiceIntentAdapter.translateDeepLinkUri(rawUri)
                if (cmd != null) {
                    com.example.voice.NeliVoiceCommandRouter.routeCommand(
                        context = context,
                        rawCommand = cmd,
                        isTvDevice = false
                    )
                }
            }

            NeliDeepLinkRoute.Home, null -> {
                if (activeChannel != null) closeAndReleasePlayback()
                neliViewModel.openGenreFilter(null)
                neliViewModel.selectTab(BottomNavTab.HOME)
            }
        }
    }

    var openPremiumAfterPlayerExit by remember { mutableStateOf(false) }
    var externalAuthAction by remember { mutableStateOf<String?>(null) }
    var externalAuthEmailHint by remember { mutableStateOf("") }
    var externalAuthTick by remember { mutableStateOf(0) }

    val navigateSeriesOrShortEpisode: (Int) -> Unit = { delta ->
        val ctrl = sharedPlayerController
        val cur = ctrl?.currentChannel?.value ?: activeChannel
        if (ctrl != null && cur != null) {
            val seriesLookupId = cur.seriesId.ifBlank { cur.id.removePrefix("ep_").removePrefix("dl_") }
            val media = MediaContentRepository.getMediaById(seriesLookupId)
            val allEps = MediaContentRepository.getEpisodesForSeries(seriesLookupId)
                .sortedWith(compareBy<com.example.model.EpisodeItem> { it.seasonNumber }.thenBy { it.episodeNumber })
            val curEpId = cur.episodeId.ifBlank { cur.id.removePrefix("ep_") }
            val curIdx = allEps.indexOfFirst { it.id == curEpId }
            val targetIdx = when {
                curIdx >= 0 -> curIdx + delta
                delta > 0 && allEps.size > 1 -> 1
                else -> -1
            }
            if (targetIdx in allEps.indices) {
                val targetEp = allEps[targetIdx]
                val nextChannel = targetEp.toPlayableChannel(media?.title ?: cur.name.substringBefore(" •"))
                ctrl.switchChannel(nextChannel)
                activeChannel = nextChannel
            } else if (delta > 0 && isCurrentPipVerticalShort) {
                advanceShortDramaEpisodeInPip()
            } else if (delta < 0) {
                ctrl.seekTo(0L)
            }
        }
    }

    val isMobileVoiceCollector = !com.example.ui.tv.NeliTvDetector.isTelevision(context)
    val voiceRouterScope = androidx.compose.runtime.rememberCoroutineScope()

    DisposableEffect(isMobileVoiceCollector) {
        if (isMobileVoiceCollector) {
            com.example.voice.NeliVoiceCommandRouter.setUiCollectorActive(true)
        }
        onDispose {
            if (isMobileVoiceCollector) {
                com.example.voice.NeliVoiceCommandRouter.setUiCollectorActive(false)
            }
        }
    }

    // Unified External Android Voice Assistant, Media3 MediaSession & App Actions command collector (Mobile/Tablet)
    LaunchedEffect(isMobileVoiceCollector) {
        if (!isMobileVoiceCollector) return@LaunchedEffect
        com.example.voice.NeliVoiceCommandRouter.setUiCollectorActive(true)
        com.example.voice.NeliVoiceCommandRouter.events.collect { event ->
            when (event) {
                is com.example.voice.NeliVoiceNavigationEvent.OpenSection -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    when (event.section) {
                        com.example.voice.NeliAppSection.HOME -> {
                            neliViewModel.selectTab(BottomNavTab.HOME)
                            neliViewModel.selectHomeTopTab("Trending")
                        }
                        com.example.voice.NeliAppSection.MOVIES -> {
                            neliViewModel.selectTab(BottomNavTab.HOME)
                            neliViewModel.selectHomeTopTab("Movie")
                        }
                        com.example.voice.NeliAppSection.SERIES -> {
                            neliViewModel.selectTab(BottomNavTab.HOME)
                            neliViewModel.selectHomeTopTab("TV")
                        }
                        com.example.voice.NeliAppSection.SHORT_TV -> {
                            neliViewModel.selectTab(BottomNavTab.HOME)
                            neliViewModel.selectHomeTopTab("ShortTV")
                        }
                        com.example.voice.NeliAppSection.LIVE_TV -> {
                            neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                        }
                        com.example.voice.NeliAppSection.MIDNIGHT -> {
                            neliViewModel.selectTab(BottomNavTab.HOME)
                            if (com.example.security.NeliMidnightSecurityManager.isMidnightUnlocked.value) {
                                neliViewModel.selectHomeTopTab("Midnight")
                            } else {
                                Toast.makeText(
                                    context,
                                    "Unlock Midnight (18+) with your PIN or biometric first",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        com.example.voice.NeliAppSection.SEARCH -> {
                            neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                        }
                        com.example.voice.NeliAppSection.LIBRARY,
                        com.example.voice.NeliAppSection.MY_LIST -> {
                            neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.MY_LIST)
                            neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        }
                        com.example.voice.NeliAppSection.DOWNLOADS -> {
                            neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.DOWNLOADS)
                            neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        }
                        com.example.voice.NeliAppSection.WATCH_HISTORY -> {
                            neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.WATCHED)
                            neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        }
                        com.example.voice.NeliAppSection.ACCOUNT,
                        com.example.voice.NeliAppSection.SETTINGS -> {
                            neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                        }
                        com.example.voice.NeliAppSection.COMING_SOON -> {
                            neliViewModel.selectTab(BottomNavTab.HOME)
                            neliViewModel.selectHomeTopTab("Trending")
                        }
                        com.example.voice.NeliAppSection.PREMIUM -> {
                            openPremiumAfterPlayerExit = true
                        }
                        com.example.voice.NeliAppSection.SIGN_IN -> {
                            val userNow = neliViewModel.currentUser.value
                            if (userNow == null || userNow.email.isBlank()) {
                                externalAuthAction = "SIGN_IN"
                                externalAuthEmailHint = ""
                                externalAuthTick += 1
                            }
                            neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                        }
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.OpenSearch -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                    neliViewModel.updateDiscoverySearchQuery(event.query)
                }

                is com.example.voice.NeliVoiceNavigationEvent.OpenMediaDetails -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.openMediaDetails(event.mediaId)
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlayMedia -> {
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.openMediaDetails(event.media.id)
                    val playable = event.episode?.toPlayableChannel(event.media.title)
                        ?: event.media.toPlayableChannel()
                    if (playable.streamUrl.isNotBlank()) {
                        startOrSwitchChannel(playable)
                    } else {
                        Toast.makeText(
                            context,
                            "Opened ${event.media.cleanDisplayTitle}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlayLiveChannel -> {
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                    startOrSwitchChannel(event.channel)
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequireSubscription -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    if (event.lockedChannel != null) {
                        neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                        neliViewModel.requestLockedChannelPrompt(event.lockedChannel)
                    } else {
                        openPremiumAfterPlayerExit = true
                    }
                    Toast.makeText(
                        context,
                        "VIP subscription required to watch ${event.title}",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequireMidnightAuth -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.openGenreFilter(null)
                    neliViewModel.selectTab(BottomNavTab.HOME)
                    Toast.makeText(
                        context,
                        "Unlock Midnight (18+) with your PIN or biometric first",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                is com.example.voice.NeliVoiceNavigationEvent.ShowNotice -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }

                is com.example.voice.NeliVoiceNavigationEvent.DownloadContent -> {
                    val catalog = MediaContentRepository.mediaCatalog.value
                    val q = event.query.trim()
                    val target = event.contentId.takeIf { it.isNotBlank() }?.let { MediaContentRepository.getMediaById(it) }
                        ?: catalog.firstOrNull { it.cleanDisplayTitle.equals(q, ignoreCase = true) || it.title.equals(q, ignoreCase = true) }
                        ?: catalog.firstOrNull { q.isNotBlank() && (it.cleanDisplayTitle.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true)) }
                    if (target != null) {
                        neliViewModel.addDownload(target)
                        neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.DOWNLOADS)
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        Toast.makeText(context, "Downloading ${target.cleanDisplayTitle}", Toast.LENGTH_SHORT).show()
                    } else {
                        neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                        if (q.isNotBlank()) neliViewModel.updateDiscoverySearchQuery(q)
                        Toast.makeText(context, "No downloadable title matched \"$q\"", Toast.LENGTH_SHORT).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.DeleteDownload -> {
                    val q = event.query.trim()
                    val cid = event.contentId.trim()
                    val currentDownloads = neliViewModel.downloads.value
                    val matched = currentDownloads.filter { item ->
                        (cid.isNotBlank() && (item.id.equals(cid, ignoreCase = true) || item.id.contains(cid, ignoreCase = true))) ||
                            (q.isNotBlank() && (item.title.equals(q, ignoreCase = true) || item.title.contains(q, ignoreCase = true)))
                    }
                    neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.DOWNLOADS)
                    neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    if (matched.isNotEmpty()) {
                        matched.forEach { neliViewModel.deleteDownload(it.id) }
                        val label = if (matched.size == 1) matched.first().title else "${matched.size} downloaded items matching \"${q.ifBlank { cid }}\""
                        Toast.makeText(context, "Deleted $label from Downloads", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "No downloaded movie or series found for \"${q.ifBlank { cid }}\"", Toast.LENGTH_SHORT).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.DeleteAllDownloads -> {
                    neliViewModel.deleteAllDownloads()
                    neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.DOWNLOADS)
                    neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    Toast.makeText(context, "Deleted all downloaded movies and episodes", Toast.LENGTH_SHORT).show()
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlayDownloaded -> {
                    val q = event.query.trim()
                    val cid = event.contentId.trim()
                    val matched = neliViewModel.downloads.value.firstOrNull { item ->
                        item.downloadStatus == "COMPLETED" && (
                            (cid.isNotBlank() && item.id.equals(cid, ignoreCase = true)) ||
                                (q.isNotBlank() && (item.title.equals(q, ignoreCase = true) || item.title.contains(q, ignoreCase = true)))
                            )
                    }
                    if (matched != null) {
                        val resolvedUri = com.example.data.OfflineDownloadManager.resolvePlayableUriForDownloadedEntity(context, matched)
                        val offlineChannel = com.example.model.LiveChannel(
                            id = "dl_${matched.id}",
                            name = matched.title,
                            description = matched.genre.ifBlank { "Offline Download" },
                            streamUrl = resolvedUri,
                            streamFormat = if (resolvedUri.endsWith(".m3u8", ignoreCase = true)) "hls" else "mp4",
                            thumbnailUrl = matched.posterUrl.ifBlank { matched.backdropUrl },
                            categories = listOf(if (matched.type.equals("series", ignoreCase = true)) "Series" else "Movies"),
                            isLiveBroadcast = false
                        )
                        startOrSwitchChannel(offlineChannel)
                    } else {
                        neliViewModel.requestLibrarySection(com.example.ui.screens.LibrarySectionTab.DOWNLOADS)
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        Toast.makeText(context, "Downloaded video \"${q.ifBlank { cid }}\" not found", Toast.LENGTH_SHORT).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.UpdateWatchlist -> {
                    val catalog = MediaContentRepository.mediaCatalog.value
                    val q = event.query.trim()
                    val target = event.contentId.takeIf { it.isNotBlank() }?.let { MediaContentRepository.getMediaById(it) }
                        ?: catalog.firstOrNull { it.cleanDisplayTitle.equals(q, ignoreCase = true) || it.title.equals(q, ignoreCase = true) }
                        ?: catalog.firstOrNull { q.isNotBlank() && (it.cleanDisplayTitle.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true)) }
                    if (target != null) {
                        val inList = target.id in neliViewModel.watchlistIds.value
                        if (event.add && !inList) {
                            neliViewModel.toggleWatchlist(target)
                        } else if (!event.add && inList) {
                            neliViewModel.removeWatchlistById(target.id)
                        }
                        val msg = if (event.add) "Added ${target.cleanDisplayTitle} to My List" else "Removed ${target.cleanDisplayTitle} from My List"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Could not find \"$q\" in catalog", Toast.LENGTH_SHORT).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.ClearWatchHistory -> {
                    com.example.data.NeliWatchProgressManager.clearAllWatchHistory(context)
                    Toast.makeText(context, "Cleared watch history", Toast.LENGTH_SHORT).show()
                }

                is com.example.voice.NeliVoiceNavigationEvent.SetComingSoonReminder -> {
                    val catalog = MediaContentRepository.mediaCatalog.value
                    val q = event.query.trim()
                    val target = event.contentId.takeIf { it.isNotBlank() }?.let { MediaContentRepository.getMediaById(it) }
                        ?: catalog.firstOrNull { it.cleanDisplayTitle.equals(q, ignoreCase = true) || it.title.equals(q, ignoreCase = true) }
                        ?: catalog.firstOrNull { q.isNotBlank() && (it.cleanDisplayTitle.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true)) }
                    if (target != null) {
                        val enabled = com.example.data.ComingSoonReminderManager.toggleReminder(context, target)
                        val msg = if (enabled) "Reminder set for ${target.cleanDisplayTitle}" else "Reminder removed for ${target.cleanDisplayTitle}"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Could not find \"$q\" to set reminder", Toast.LENGTH_SHORT).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.AudioControl -> {
                    val audioMgr = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                    when (event.action) {
                        com.example.voice.NeliVoiceAction.MUTE_AUDIO -> {
                            sharedPlayerController?.setVolume(0f)
                            com.example.player.LivePlayerController.savePersistedMute(context, true)
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_MUTE,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                            Toast.makeText(context, "Audio muted", Toast.LENGTH_SHORT).show()
                        }
                        com.example.voice.NeliVoiceAction.UNMUTE_AUDIO -> {
                            sharedPlayerController?.setVolume(1f)
                            com.example.player.LivePlayerController.savePersistedMute(context, false)
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_UNMUTE,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                            Toast.makeText(context, "Audio unmuted", Toast.LENGTH_SHORT).show()
                        }
                        com.example.voice.NeliVoiceAction.VOLUME_UP -> {
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_RAISE,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                        }
                        com.example.voice.NeliVoiceAction.VOLUME_DOWN -> {
                            audioMgr?.adjustStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                android.media.AudioManager.ADJUST_LOWER,
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                        }
                        com.example.voice.NeliVoiceAction.SWITCH_AUDIO_LANGUAGE -> {
                            val lang = if (event.languageCode.equals("en", ignoreCase = true)) "en" else "sw"
                            val applied = sharedPlayerController?.switchAzamAudioLanguage(lang) ?: lang
                            val label = if (applied == "en") "English" else "Kiswahili"
                            Toast.makeText(context, "Audio language: $label", Toast.LENGTH_SHORT).show()
                        }
                        else -> Unit
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequestSignIn -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    val userNow = neliViewModel.currentUser.value
                    val isSignedOut = userNow == null || userNow.email.isBlank()
                    if (event.preferGoogle) {
                        if (isSignedOut) {
                            externalAuthAction = "SIGN_IN_GOOGLE"
                            externalAuthEmailHint = event.emailHint
                            externalAuthTick += 1
                            neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                            neliViewModel.signInWithGoogle(context)
                        } else {
                            neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                            Toast.makeText(
                                context,
                                "Signed in as ${userNow?.realName?.ifBlank { userNow.email }.orEmpty()}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else if (isSignedOut) {
                        externalAuthAction = if (event.openSignUp) "SIGN_UP" else "SIGN_IN"
                        externalAuthEmailHint = event.emailHint
                        externalAuthTick += 1
                        neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                    } else {
                        neliViewModel.selectTab(BottomNavTab.ACCOUNT)
                        Toast.makeText(
                            context,
                            "Already signed in on NeliPlay",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.RequestSignOut -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    neliViewModel.signOutUser()
                    Toast.makeText(context, "Signed out of NeliPlay", Toast.LENGTH_SHORT).show()
                }

                is com.example.voice.NeliVoiceNavigationEvent.OpenPremium -> {
                    if (activeChannel != null) closeAndReleasePlayback()
                    openPremiumAfterPlayerExit = true
                }

                is com.example.voice.NeliVoiceNavigationEvent.NavigateBack -> {
                    when {
                        activeChannel != null -> closeAndReleasePlayback()
                        neliViewModel.selectedMediaId.value != null -> neliViewModel.navigateBackFromMediaDetails()
                        neliViewModel.activeGenrePage.value != null -> neliViewModel.closeGenrePage()
                        openPremiumAfterPlayerExit -> openPremiumAfterPlayerExit = false
                        neliViewModel.selectedTab.value != BottomNavTab.HOME -> neliViewModel.selectTab(BottomNavTab.HOME)
                        else -> (context as? androidx.activity.ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.DeferredContentCommand -> {
                    voiceRouterScope.launch {
                        val deadlineMs = System.currentTimeMillis() + 4_500L
                        while (
                            MediaContentRepository.mediaCatalog.value.isEmpty() &&
                            !com.example.data.NeliStartupSyncManager.isInitialSyncCompleted.value &&
                            System.currentTimeMillis() < deadlineMs
                        ) {
                            kotlinx.coroutines.delay(250L)
                        }
                        com.example.voice.NeliVoiceCommandRouter.routeCommand(
                            context = context,
                            rawCommand = event.command,
                            isTvDevice = false
                        )
                    }
                }

                is com.example.voice.NeliVoiceNavigationEvent.PlaybackControl -> {
                    when (event.action) {
                        com.example.voice.NeliVoiceAction.RESUME_PLAYBACK -> {
                            sharedPlayerController?.play()
                        }
                        com.example.voice.NeliVoiceAction.PAUSE_PLAYBACK -> {
                            sharedPlayerController?.pause()
                        }
                        com.example.voice.NeliVoiceAction.STOP_PLAYBACK -> {
                            if (activeChannel != null) {
                                closeAndReleasePlayback()
                            }
                            com.example.player.NeliMediaSessionManager.updateStoppedState()
                        }
                        com.example.voice.NeliVoiceAction.NEXT_EPISODE -> {
                            navigateSeriesOrShortEpisode(+1)
                        }
                        com.example.voice.NeliVoiceAction.PREVIOUS_EPISODE -> {
                            navigateSeriesOrShortEpisode(-1)
                        }
                        com.example.voice.NeliVoiceAction.SEEK_FORWARD -> {
                            val explicitPos = event.seekPositionMs
                            if (explicitPos != null) {
                                sharedPlayerController?.seekTo(explicitPos)
                            } else {
                                sharedPlayerController?.seekRelative(event.seekDeltaMs)
                            }
                        }
                        com.example.voice.NeliVoiceAction.SEEK_BACKWARD -> {
                            val explicitPos = event.seekPositionMs
                            if (explicitPos != null) {
                                sharedPlayerController?.seekTo(explicitPos)
                            } else {
                                sharedPlayerController?.seekRelative(-event.seekDeltaMs)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    // Keep Android MediaSession & Media3 MediaLibraryService metadata synced with active Mobile Live TV / VOD playback
    LaunchedEffect(activeChannel?.id, sharedPlayerController) {
        val ch = activeChannel
        if (ch == null) {
            if (isMobileVoiceCollector) {
                com.example.player.NeliMediaSessionManager.updateStoppedState()
            }
        } else {
            com.example.player.NeliMediaSessionManager.updatePlaybackState(
                title = ch.name,
                subtitle = if (ch.isLiveBroadcast) "NeliPlay Live TV" else "NeliPlay",
                isPlaying = true,
                artworkUrl = ch.thumbnailUrl,
                isLive = ch.isLiveBroadcast
            )
            sharedPlayerController?.playbackInfo?.collect { info ->
                com.example.player.NeliMediaSessionManager.updatePlaybackState(
                    title = ch.name,
                    subtitle = if (ch.isLiveBroadcast) "NeliPlay Live TV" else "NeliPlay",
                    isPlaying = info.isPlaying,
                    isBuffering = false,
                    positionMs = info.currentPosition,
                    durationMs = info.duration,
                    artworkUrl = ch.thumbnailUrl,
                    isLive = ch.isLiveBroadcast
                )
            }
        }
    }

    // PiP is strictly ONLY supported OUTSIDE the app via Android System PiP (when user presses Home or switches to SMS/WhatsApp).
    // Never render a floating PiP overlay inside the NeliPlay app UI!
    val controller = sharedPlayerController
    val pipChannel = activeChannel ?: controller?.currentChannel?.collectAsState()?.value
    if (isSystemInPipMode && pipChannel != null && pipChannel.isPipAllowedForChannel && !pipChannel.isLiveBroadcast) {
        val closePipAndFinishApp: () -> Unit = {
            closeAndReleasePlayback()
            onClosePipAndApp()
        }
        if (pipChannel.isEmbedded) {
            // Keep embedded channel playing smoothly inside system PiP window without black screen
            com.example.ui.screens.EmbeddedChannelWebViewPlayer(
                channel = pipChannel,
                onBack = closePipAndFinishApp
            )
            return
        } else if (controller != null) {
            com.example.ui.components.SystemPipPlayerView(
                playerController = controller,
                onExpandToFullScreen = {},
                onClosePip = closePipAndFinishApp,
                isVerticalShortPip = isCurrentPipVerticalShort,
                onAutoNextEpisode = if (isCurrentPipVerticalShort) advanceShortDramaEpisodeInPip else null
            )
            return
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val currentChan = activeChannel
        val currentCtrl = sharedPlayerController
        val showFullPlayer = currentChan != null && currentCtrl != null

        var wasInFullPlayer by remember { mutableStateOf(false) }
        LaunchedEffect(showFullPlayer, isSystemInPipMode) {
            onFullScreenPlayerStateChanged(showFullPlayer && !isSystemInPipMode)
            if (showFullPlayer) {
                wasInFullPlayer = true
            } else if (wasInFullPlayer && !isSystemInPipMode) {
                wasInFullPlayer = false
                restoreBrowseOrientationImmediately()
                val act = context as? Activity
                act?.window?.decorView?.post {
                    try {
                        if (!act.isFinishing && !act.isDestroyed) {
                            act.window?.decorView?.let { decor ->
                                if (decor.isAttachedToWindow) {
                                    decor.scrollTo(0, 0)
                                    decor.translationY = 0f
                                    WindowCompat.getInsetsController(act.window, decor).apply {
                                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                        hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                                        val isLight = NeliThemeManager.isLightMode
                                        isAppearanceLightStatusBars = isLight
                                        isAppearanceLightNavigationBars = isLight
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }

        val watchlistIds by neliViewModel.watchlistIds.collectAsState()
        val downloadedIds by neliViewModel.downloadedIds.collectAsState()
        val allDownloads by neliViewModel.downloads.collectAsState()
        if (activeLocalVideoUris.isNotEmpty()) {
            com.example.ui.screens.LocalOfflineVideoPlayerScreen(
                videoUris = activeLocalVideoUris,
                isTvDevice = com.example.ui.tv.NeliTvDetector.isTelevision(context),
                onClose = {
                    activeLocalVideoUris = emptyList()
                    restoreBrowseOrientationImmediately()
                }
            )
        } else if (currentChan != null && currentCtrl != null) {
            val activePlayerChan by currentCtrl.currentChannel.collectAsState()
            val activeLookupId = remember(activePlayerChan.seriesId, activePlayerChan.id) {
                activePlayerChan.seriesId.ifBlank {
                    activePlayerChan.id.removePrefix("ep_").removePrefix("dl_")
                }
            }
            val isSavedInWatchlist = remember(watchlistIds, activeLookupId) {
                activeLookupId.isNotBlank() && activeLookupId in watchlistIds
            }
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerScreen(
                    channel = currentChan,
                    onBack = {
                        val lastWatchedChannel = currentCtrl.currentChannel.value
                        val isTvNow = com.example.ui.tv.NeliTvDetector.isTelevision(context)
                        if (isTvNow) {
                            // Android TV plays movies directly without opening portrait Details page
                            if (lastWatchedChannel.isLiveBroadcast) {
                                neliViewModel.onReturnFromWatchPage(lastWatchedChannel)
                            } else {
                                neliViewModel.navigateBackFromMediaDetails()
                            }
                            closeAndReleasePlayback()
                        } else {
                            // Always route Mobile Movie/Series watchpage back navigation to its Movie Details page
                            neliViewModel.onReturnFromWatchPage(lastWatchedChannel)
                            val resolvedDetailMedia = neliViewModel.selectedMediaId.value?.let {
                                com.example.data.MediaContentRepository.getMediaById(it)
                            }
                            val returningToInlinePortraitDetails =
                                !lastWatchedChannel.isLiveBroadcast &&
                                !lastWatchedChannel.isEmbedded &&
                                resolvedDetailMedia != null &&
                                !resolvedDetailMedia.isVerticalShortDrama
                            if (returningToInlinePortraitDetails) {
                                // Seamless 0ms Fullscreen -> Portrait handoff: keep the exact same ExoPlayer
                                // running at the exact timestamp without reloading or restarting!
                                restoreBrowseOrientationImmediately()
                                onActivePlaybackChanged(false, false)
                                activeChannel = null
                            } else {
                                // Live TV, Short Drama, Embedded player, or direct catalog exit: cleanly stop & release playback.
                                closeAndReleasePlayback()
                                val isReturningToPortraitDetails =
                                    !lastWatchedChannel.isLiveBroadcast &&
                                    !lastWatchedChannel.isShortDramaChannel &&
                                    resolvedDetailMedia != null &&
                                    !resolvedDetailMedia.isVerticalShortDrama
                                val isOfflineOrDownloadedChannel = NeliAdManager.isOfflineOrDownloadedSource(
                                    lastWatchedChannel.id,
                                    lastWatchedChannel.streamUrl
                                )
                                val hostAct = com.example.data.AuthenticationRepository.findActivity(context)
                                if (hostAct != null && !isReturningToPortraitDetails && !isOfflineOrDownloadedChannel) {
                                    hostAct.window?.decorView?.post {
                                        if (!hostAct.isFinishing && !hostAct.isDestroyed) {
                                            NeliAdManager.showExitToCatalogInterstitial(hostAct, "player_exit_catalog")
                                        }
                                    }
                                }
                            }
                        }
                    },
                    sharedController = currentCtrl,
                    initialSeekPositionMs = deepLinkInitialSeekMs,
                    onConsumeInitialSeek = { deepLinkInitialSeekMs = null },
                    onEnterPipMode = {
                        // Enters Android OS Picture-in-Picture mode OUTSIDE the app (never inside the app)
                        onRequestSystemPipOutsideApp()
                    },
                    onOpenPremium = {
                        openPremiumAfterPlayerExit = true
                    },
                    isSavedToWatchLater = isSavedInWatchlist,
                    downloadedIds = downloadedIds,
                    downloads = allDownloads,
                    onToggleWatchLater = { resolvedMedia ->
                        val fallbackMedia = resolvedMedia ?: com.example.model.MediaContent(
                            id = activeLookupId.ifBlank { activePlayerChan.id },
                            title = activePlayerChan.name.substringBefore(" •").trim(),
                            type = if (activePlayerChan.seriesId.isNotBlank()) "series" else "movie",
                            posterUrl = activePlayerChan.thumbnailUrl,
                            backdropUrl = activePlayerChan.thumbnailUrl,
                            streamUrl = activePlayerChan.streamUrl,
                            genre = activePlayerChan.categories.firstOrNull().orEmpty().ifBlank { "Drama" },
                            duration = "HD",
                            rating = "8.0",
                            synopsis = activePlayerChan.description
                        )
                        neliViewModel.toggleWatchlist(fallbackMedia)
                    },
                    onDownloadMedia = { resolvedMedia ->
                        val targetMedia = resolvedMedia ?: com.example.model.MediaContent(
                            id = activeLookupId.ifBlank { activePlayerChan.id },
                            title = activePlayerChan.name.substringBefore(" •").trim(),
                            type = "movie",
                            posterUrl = activePlayerChan.thumbnailUrl,
                            backdropUrl = activePlayerChan.thumbnailUrl,
                            streamUrl = activePlayerChan.streamUrl,
                            genre = activePlayerChan.categories.firstOrNull().orEmpty().ifBlank { "Movies" },
                            duration = "HD",
                            rating = "8.0",
                            synopsis = activePlayerChan.description,
                            downloadEnabled = true,
                            allowDownload = true,
                            downloadUrl = activePlayerChan.streamUrl
                        )
                        NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = targetMedia.title,
                            isSeries = targetMedia.isSeries
                        ) {
                            neliViewModel.addDownload(targetMedia)
                        }
                    },
                    onDownloadEpisode = { episode ->
                        val targetTitle = com.example.data.MediaContentRepository.getMediaById(episode.seriesId)?.title
                            ?: activePlayerChan.name.substringBefore(" •").trim()
                        val targetPoster = com.example.data.MediaContentRepository.getMediaById(episode.seriesId)?.posterUrl
                            ?: activePlayerChan.thumbnailUrl
                        NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = "$targetTitle • Ep ${episode.episodeNumber}",
                            isSeries = true
                        ) {
                            neliViewModel.addEpisodeDownload(
                                episode = episode,
                                seriesTitle = targetTitle,
                                seriesPoster = targetPoster
                            )
                        }
                    },
                    onDownloadWholeSeries = { resolvedMedia, episodes ->
                        val targetTitle = resolvedMedia?.title?.takeIf { it.isNotBlank() }
                            ?: activePlayerChan.name.substringBefore(" •").trim()
                        val targetPoster = resolvedMedia?.posterUrl?.takeIf { it.isNotBlank() }
                            ?: activePlayerChan.thumbnailUrl
                        NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = targetTitle,
                            isSeries = true
                        ) {
                            neliViewModel.addMultipleEpisodeDownloads(
                                episodes = episodes,
                                seriesTitle = targetTitle,
                                seriesPoster = targetPoster
                            )
                        }
                    }
                )
            }
        } else {
            HomeScreen(
                onChannelSelected = { selected ->
                    startOrSwitchChannel(selected)
                },
                neliViewModel = neliViewModel,
                sharedInlinePlayerController = sharedPlayerController,
                onAcquireInlinePlayer = acquireInlinePortraitPlayer,
                onExpandInlineToFullscreen = expandInlineToFullscreen,
                onReleaseInlinePlayer = {
                    if (activeChannel == null && sharedPlayerController != null) {
                        closeAndReleasePlayback()
                    }
                },
                initialShowPremium = openPremiumAfterPlayerExit,
                onConsumeInitialShowPremium = {
                    openPremiumAfterPlayerExit = false
                },
                onOpenLocalVideos = { uris ->
                    activeLocalVideoUris = uris
                },
                externalTvVoiceSearchTick = tvRemoteVoiceSearchTick
            )
        }

        val currentUser by neliViewModel.currentUser.collectAsState()
        val celebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
        LaunchedEffect(currentUser?.email, currentUser?.realName, currentUser?.uid) {
            NeliAdManager.setCurrentUserEmail(currentUser?.email)
            com.example.celebration.NeliCelebrationEngine.onUserAccountChanged(context, currentUser)
        }
        val isPhase1CatalogReady by com.example.data.NeliStartupSyncManager.isPhase1CatalogHydrated.collectAsState()
        val hasResolvedInitialAuth by neliViewModel.hasResolvedInitialAuth.collectAsState()
        val isAuthLoading by neliViewModel.isAuthLoading.collectAsState()
        val authError by neliViewModel.authError.collectAsState()
        val tvConfig = com.example.ui.tv.LocalTvConfiguration.current
        val isTvMode = tvConfig.isTvDevice || com.example.ui.tv.NeliTvDetector.isTelevision(context)
        val needsMandatorySignIn = !isTvMode &&
            activeLocalVideoUris.isEmpty() &&
            hasResolvedInitialAuth &&
            requiresMandatoryGoogleSignIn(currentUser, isTelevision = isTvMode)

        // YouTube-style silent Google auto-login attempt when unauthenticated on launch
        LaunchedEffect(hasResolvedInitialAuth, needsMandatorySignIn, isTvMode) {
            if (!isTvMode && hasResolvedInitialAuth && needsMandatorySignIn) {
                neliViewModel.trySilentGoogleAutoSignIn(context)
            }
        }

        // First-Time Welcome Screen vs Returning User "Continue enjoying our app" Greeting
        val onboardingPrefs = remember(context) {
            context.getSharedPreferences("neli_onboarding_welcome_prefs", android.content.Context.MODE_PRIVATE)
        }
        var hadSeenAuthPageThisSession by remember { mutableStateOf(false) }
        var showFirstTimeWelcome by remember { mutableStateOf(false) }
        var showReturningContinueBanner by remember { mutableStateOf(false) }
        var hasEvaluatedSessionGreeting by remember { mutableStateOf(false) }

        LaunchedEffect(hasResolvedInitialAuth, needsMandatorySignIn, currentUser?.uid, isTvMode) {
            if (!isTvMode && hasResolvedInitialAuth) {
                if (needsMandatorySignIn) {
                    hadSeenAuthPageThisSession = true
                } else if (currentUser != null && !hasEvaluatedSessionGreeting) {
                    hasEvaluatedSessionGreeting = true
                    val hasCompletedWelcomeBefore = onboardingPrefs.getBoolean("has_completed_first_welcome", false)
                    if (hadSeenAuthPageThisSession && !hasCompletedWelcomeBefore) {
                        onboardingPrefs.edit().putBoolean("has_completed_first_welcome", true).apply()
                    } else {
                        onboardingPrefs.edit().putBoolean("has_completed_first_welcome", true).apply()
                    }
                    showReturningContinueBanner = false
                }
            }
        }

        // Transparent Recommended Movie Overlay — ONLY during the 4 East Africa Time windows:
        // Saa 4:00 Asubuhi (10:00 EAT), Saa 8:00 Mchana (14:00 EAT), Saa 10:00 Jioni (16:00 EAT), Saa 2:00 Usiku (20:00 EAT).
        // Never pops up annoyingly outside these 4 scheduled windows!
        var activeRecommendedOverlayMovie by remember { mutableStateOf<com.example.model.MediaContent?>(null) }

        LaunchedEffect(
            recommendedOverlayTriggerTick,
            hasResolvedInitialAuth,
            needsMandatorySignIn,
            showFirstTimeWelcome,
            showFullPlayer,
            isPhase1CatalogReady,
            currentUser?.uid
        ) {
            if (!isTvMode &&
                hasResolvedInitialAuth &&
                !needsMandatorySignIn &&
                !showFirstTimeWelcome &&
                !showFullPlayer &&
                isPhase1CatalogReady
            ) {
                // Brief yield so initial Home frames render smoothly before checking scheduled overlay slot
                kotlinx.coroutines.delay(2_000L)
                while (true) {
                    val snapshotCatalog = MediaContentRepository.mediaCatalog.value
                    if (snapshotCatalog.isNotEmpty() && activeRecommendedOverlayMovie == null) {
                        val dueSlotHourEat = com.example.ui.components.NeliRecommendedEntryManager.getActivePopupSlotIfDue(context)
                        if (dueSlotHourEat != null) {
                            val userKey = currentUser?.uid?.takeIf { it.isNotBlank() }
                                ?: com.example.ui.components.NeliRecommendedEntryManager.getOrCreateDeviceSalt(context).toString()
                            val picked = kotlinx.coroutines.withContext(Dispatchers.Default) {
                                com.example.ui.components.NeliRecommendedEntryManager.pickRecommendedMovieForUser(
                                    context = context,
                                    catalog = snapshotCatalog,
                                    userIdentifier = userKey,
                                    slotHourEat = dueSlotHourEat
                                )
                            }
                            if (picked != null) {
                                activeRecommendedOverlayMovie = picked
                                com.example.ui.components.NeliRecommendedEntryManager.markSlotHandled(
                                    context = context,
                                    slotHourEat = dueSlotHourEat,
                                    movieId = picked.id
                                )
                            }
                        }
                    }
                    kotlinx.coroutines.delay(60_000L)
                }
            }
        }

        // Preload Unity Ads gently after SDK init settle (never on TV, never blocks cold launch)
        val isAdSdkReady by NeliAdManager.isSdkReady.collectAsState()
        var hasShownLaunchAppOpenAd by remember { mutableStateOf(false) }
        LaunchedEffect(isAdSdkReady, hasResolvedInitialAuth, needsMandatorySignIn, showFullPlayer, isTvMode) {
            if (!isTvMode && !hasShownLaunchAppOpenAd && isAdSdkReady && hasResolvedInitialAuth && !needsMandatorySignIn && !showFullPlayer) {
                kotlinx.coroutines.delay(800L)
                if (NeliAdManager.hasReadyInterstitialAd()) {
                    hasShownLaunchAppOpenAd = true
                    (context as? Activity)?.let { act ->
                        NeliAdManager.showAppOpenAdIfAvailable(act)
                    }
                } else {
                    hasShownLaunchAppOpenAd = true
                }
            }
        }

        // Full-Page Onboarding Sign-Up / Login (NOT a popup) on Mobile/Tablet (disabled on Smart TV)
        if (needsMandatorySignIn && !showFullPlayer) {
            MandatoryGoogleSignInDialog(
                isLoading = isAuthLoading,
                errorMessage = authError,
                onContinueWithGoogle = { neliViewModel.signInWithGoogle(context) },
                onSignInWithEmail = { email, password -> neliViewModel.signInUser(email, password) },
                onSignUpWithEmail = { realName, email, password ->
                    neliViewModel.signUpUser(realName, email, password)
                },
                onSignInWithPhone = { phoneOrUsername, password ->
                    neliViewModel.signInWithPhoneCredentials(phoneOrUsername, password)
                },
                onSignUpWithPhone = { username, phone, password ->
                    neliViewModel.signUpWithPhone(username, phone, password)
                },
                onClearError = { neliViewModel.clearAuthError() },
                externalAuthAction = externalAuthAction,
                externalAuthEmailHint = externalAuthEmailHint,
                externalAuthTick = externalAuthTick
            )
        } else if (showFirstTimeWelcome && !showFullPlayer) {
            com.example.ui.components.NeliFirstTimeWelcomeScreen(
                userName = currentUser?.realName.orEmpty(),
                onStartWatching = {
                    onboardingPrefs.edit().putBoolean("has_completed_first_welcome", true).apply()
                    showFirstTimeWelcome = false
                }
            )
        }

        // Returning / Updated user subtle greeting: "Continue enjoying our app"
        if (!needsMandatorySignIn && !showFirstTimeWelcome && !showFullPlayer) {
            com.example.ui.components.NeliReturningUserContinueBanner(
                visible = showReturningContinueBanner,
                userName = currentUser?.realName.orEmpty(),
                onDismiss = { showReturningContinueBanner = false },
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter)
            )
        }

        // In-App Recommended Movie Popup with Play + Background Download (with rewarded ad gate) + X close
        val overlayMovie = activeRecommendedOverlayMovie
        if (overlayMovie != null && !needsMandatorySignIn && !showFirstTimeWelcome && !showFullPlayer) {
            com.example.ui.components.NeliRecommendedEntryOverlay(
                movie = overlayMovie,
                visible = true,
                onWatchNow = { chosen ->
                    activeRecommendedOverlayMovie = null
                    startOrSwitchChannel(chosen.toPlayableChannel())
                },
                onDownloadNow = { chosen ->
                    activeRecommendedOverlayMovie = null
                    Toast.makeText(
                        context,
                        "Downloading ${chosen.title} in background...",
                        Toast.LENGTH_SHORT
                    ).show()
                    NeliAdManager.requestDownloadWithQuotaGate(
                        context = context,
                        contentTitle = chosen.title,
                        isSeries = chosen.isSeries
                    ) {
                        neliViewModel.addDownload(chosen)
                    }
                },
                onOpenDetails = { chosen ->
                    activeRecommendedOverlayMovie = null
                    neliViewModel.openMediaDetails(chosen.id)
                },
                onDismiss = {
                    activeRecommendedOverlayMovie = null
                }
            )
        }

        // Lightweight, non-blocking Holiday Festive Atmosphere (fireworks on New Year, snow on Christmas, etc.)
        // Unmounts 100% automatically when effectiveThemeId == DEFAULT so normal days stay completely untouched.
        if (!isTvMode && !showFullPlayer && celebrationState.effectiveThemeId != com.example.celebration.CelebrationThemeId.DEFAULT) {
            com.example.celebration.NeliFestiveAtmosphereOverlay(
                state = celebrationState
            )
        }

        // One-time-per-holiday greeting card (only when an official holiday like New Year is active today)
        if (!isTvMode &&
            !needsMandatorySignIn &&
            !showFirstTimeWelcome &&
            !showFullPlayer &&
            celebrationState.activeWindow != null &&
            celebrationState.shouldShowWelcomePopup
        ) {
            val holidayRec = remember(celebrationState.activeWindow?.event?.id) {
                com.example.celebration.NeliCelebrationEngine.getOccasionRecommendations(limit = 1).firstOrNull()
            }
            com.example.celebration.NeliMobileCelebrationPopup(
                state = celebrationState,
                recommendedMedia = holidayRec,
                onWatchNow = { chosen ->
                    com.example.celebration.NeliCelebrationEngine.markWelcomePopupDismissed(context)
                    startOrSwitchChannel(chosen.toPlayableChannel())
                },
                onDismiss = {
                    com.example.celebration.NeliCelebrationEngine.markWelcomePopupDismissed(context)
                }
            )
        }

        // Smart TV Remote Numbered Channel Surfing OSD (1 = Azam One, supports 1-999 with 3s auto-tune)
        if (isTvMode) {
            val tvLiveChannels by neliViewModel.liveChannels.collectAsState()
            com.example.ui.tv.NeliTvNumberEntryOverlay(
                liveChannels = tvLiveChannels,
                onTuneChannel = { targetChannel ->
                    startOrSwitchChannel(targetChannel)
                },
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd)
            )
        }

        // Global 20-minute usage break & 5-content/24h download rewarded ad gates (0 ads for Free-forever/Admin/VIP/TV)
        com.example.ads.NeliGlobalAdGatesHost(
            isAppForegroundActive = !needsMandatorySignIn && !showFirstTimeWelcome && !isTvMode
        )

        if (com.example.ads.NeliDirectAdsManager.DIRECT_ADS_ENABLED) {
            com.example.ads.NeliDirectHomePopupHost(
                isHomeReadyAndIdle = !needsMandatorySignIn &&
                    !showFirstTimeWelcome &&
                    !isTvMode &&
                    activeChannel == null &&
                    activeRecommendedOverlayMovie == null
            )
        }

        // Mandatory In-App Update popup renders over EVERY screen and blocks until updated
        NeliHomepageAutoUpdatePopupDialog()

        // 3-second floating notification when user device does not support split screen
        com.example.notifications.FloatingSplitScreenUnsupportedNotice()

        // Sleek Deep Link Resolving Overlay while fetching `/api/catalog/item/{token}`
        if (isResolvingDeepLink) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB8080412))
                    .testTag("deep_link_loading_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xEE140928))
                        .border(1.dp, Color(0x44FF2E93), RoundedCornerShape(18.dp))
                        .padding(horizontal = 26.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color(0xFFFF2E93),
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Opening NeliPlay link...",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
