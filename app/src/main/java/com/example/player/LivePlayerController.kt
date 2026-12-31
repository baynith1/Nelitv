package com.example.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.example.model.LiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface PlayerUiState {
    data object Loading : PlayerUiState
    data object Buffering : PlayerUiState
    data object Ready : PlayerUiState
    data class Error(val userFriendlyMessage: String, val technicalDetail: String? = null) : PlayerUiState
}

enum class NetworkQualityMode(val label: String) {
    AUTO_ADAPTIVE("Auto Quality"),
    ULTRA_LOW_BANDO_SAVER("Low Bando Saver (240p)"),
    WEAK_NETWORK_SAVER("Data Saver (360p)"),
    STANDARD_480P("Standard (480p)"),
    STRONG_NETWORK_HD("Full HD (720p/1080p)")
}

/**
 * User-configurable policy for Battery-Aware Adaptive Playback CPU optimization.
 */
enum class BatteryOptimizationMode(val label: String, val subtitle: String) {
    AUTO_BATTERY_AWARE(
        label = "Auto Battery-Aware",
        subtitle = "Adapts CPU, FPS & resolution on low battery or background load"
    ),
    ECO_BATTERY_SAVER(
        label = "Always Eco Saver",
        subtitle = "Caps at 480p @ 30fps & throttles background CPU wakeups"
    ),
    PERFORMANCE_UNRESTRICTED(
        label = "Max Performance",
        subtitle = "Full 1080p @ 60fps in foreground unless backgrounded"
    )
}

/**
 * Battery & background power profiles that govern ExoPlayer decoder resolution cap, frame rate limit,
 * buffer window sizing, progressive extractor check intervals, and main-thread telemetry polling frequency
 * to reduce CPU and thermal usage during low battery or background loading states.
 */
enum class BatteryPowerProfile(
    val maxQualityTierCap: AdaptiveQualityTier,
    val maxFrameRate: Int,
    val telemetryPollIntervalLiveMs: Long,
    val telemetryPollIntervalVodMs: Long,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val backBufferMs: Int,
    val continueLoadingCheckIntervalBytes: Int,
    val badgeLabel: String,
    val statusDescription: String,
    val isCpuSavingActive: Boolean
) {
    OPTIMAL_POWER(
        maxQualityTierCap = AdaptiveQualityTier.FULL_HD_1080P,
        maxFrameRate = 60,
        telemetryPollIntervalLiveMs = 600L,
        telemetryPollIntervalVodMs = 300L,
        minBufferMs = 8_000,
        maxBufferMs = 50_000,
        backBufferMs = 15_000,
        continueLoadingCheckIntervalBytes = 1024 * 1024,
        badgeLabel = "Optimal Power (60fps)",
        statusDescription = "Full hardware acceleration • Normal CPU & buffer profile",
        isCpuSavingActive = false
    ),
    LOW_BATTERY_SAVER(
        maxQualityTierCap = AdaptiveQualityTier.STANDARD_480P,
        maxFrameRate = 30,
        telemetryPollIntervalLiveMs = 1_200L,
        telemetryPollIntervalVodMs = 1_000L,
        minBufferMs = 5_000,
        maxBufferMs = 22_000,
        backBufferMs = 6_000,
        continueLoadingCheckIntervalBytes = 2 * 1024 * 1024,
        badgeLabel = "Low Battery Eco (480p•30fps)",
        statusDescription = "CPU Saver Active: 30fps cap, 480p decode & reduced polling",
        isCpuSavingActive = true
    ),
    CRITICAL_BATTERY_SAVER(
        maxQualityTierCap = AdaptiveQualityTier.DATA_SAVER_360P,
        maxFrameRate = 24,
        telemetryPollIntervalLiveMs = 1_800L,
        telemetryPollIntervalVodMs = 1_500L,
        minBufferMs = 4_000,
        maxBufferMs = 14_000,
        backBufferMs = 3_000,
        continueLoadingCheckIntervalBytes = 3 * 1024 * 1024,
        badgeLabel = "Critical Battery Saver (360p•24fps)",
        statusDescription = "Max CPU Saver: 24fps cap, 360p decode & minimal wakeups",
        isCpuSavingActive = true
    ),
    BACKGROUND_LOADING_SAVER(
        maxQualityTierCap = AdaptiveQualityTier.LOW_BANDO_240P,
        maxFrameRate = 24,
        telemetryPollIntervalLiveMs = 2_200L,
        telemetryPollIntervalVodMs = 2_000L,
        minBufferMs = 3_500,
        maxBufferMs = 12_000,
        backBufferMs = 2_000,
        continueLoadingCheckIntervalBytes = 4 * 1024 * 1024,
        badgeLabel = "Background CPU Saver",
        statusDescription = "Background/PiP Load: Throttled decoder & chunk wakeups",
        isCpuSavingActive = true
    )
}

/**
 * Snapshot of real-time Android device battery & power state used to drive battery-aware playback adaptation.
 */
data class DeviceBatterySnapshot(
    val batteryLevelPct: Int = 85,
    val isCharging: Boolean = false,
    val isOsPowerSaveMode: Boolean = false,
    val isBackgroundLoading: Boolean = false,
    val isPictureInPicture: Boolean = false
)

/**
 * Adaptive stream quality ladder ordered from highest quality (index 0) to emergency low-bandwidth (index 4).
 * Prioritizes high-quality HD streams when bandwidth & buffer are healthy, and dynamically steps down
 * when bandwidth drops, rebuffering stalls occur, or battery/background CPU saver caps are active.
 */
enum class AdaptiveQualityTier(
    val maxWidth: Int,
    val maxHeight: Int,
    val maxBitrateBps: Int,
    val minPreferredWidth: Int,
    val minPreferredHeight: Int,
    val minPreferredBitrateBps: Int,
    val forceLowestBitrate: Boolean,
    val badgeLabel: String,
    val description: String
) {
    FULL_HD_1080P(
        maxWidth = 1920,
        maxHeight = 1080,
        maxBitrateBps = 5_500_000,
        minPreferredWidth = 1280,
        minPreferredHeight = 720,
        minPreferredBitrateBps = 1_500_000,
        forceLowestBitrate = false,
        badgeLabel = "1080p Full HD",
        description = "Prioritizing High-Quality 1080p/720p HD Stream"
    ),
    HD_720P(
        maxWidth = 1280,
        maxHeight = 720,
        maxBitrateBps = 2_800_000,
        minPreferredWidth = 854,
        minPreferredHeight = 480,
        minPreferredBitrateBps = 850_000,
        forceLowestBitrate = false,
        badgeLabel = "720p HD",
        description = "High-Quality 720p Adaptive Stream"
    ),
    STANDARD_480P(
        maxWidth = 854,
        maxHeight = 480,
        maxBitrateBps = 1_250_000,
        minPreferredWidth = 640,
        minPreferredHeight = 360,
        minPreferredBitrateBps = 450_000,
        forceLowestBitrate = false,
        badgeLabel = "480p SD",
        description = "Balanced 480p Adaptive Stream"
    ),
    DATA_SAVER_360P(
        maxWidth = 640,
        maxHeight = 360,
        maxBitrateBps = 650_000,
        minPreferredWidth = 426,
        minPreferredHeight = 240,
        minPreferredBitrateBps = 220_000,
        forceLowestBitrate = false,
        badgeLabel = "360p Saver",
        description = "Dynamically Downscaled for Bandwidth / Power Stability"
    ),
    LOW_BANDO_240P(
        maxWidth = 426,
        maxHeight = 240,
        maxBitrateBps = 260_000,
        minPreferredWidth = 0,
        minPreferredHeight = 0,
        minPreferredBitrateBps = 0,
        forceLowestBitrate = true,
        badgeLabel = "240p Seamless",
        description = "Emergency Rebuffer / Background CPU Protection (240p)"
    );

    fun stepDown(): AdaptiveQualityTier {
        val nextIndex = (ordinal + 1).coerceAtMost(entries.lastIndex)
        return entries[nextIndex]
    }

    fun stepUp(): AdaptiveQualityTier {
        val prevIndex = (ordinal - 1).coerceAtLeast(0)
        return entries[prevIndex]
    }
}

data class PlayerPlaybackInfo(
    val isPlaying: Boolean = false,
    val isLive: Boolean = true,
    val isSeekable: Boolean = false,
    val currentPosition: Long = 0L,
    val bufferedPosition: Long = 0L,
    val duration: Long = C.TIME_UNSET,
    val isMuted: Boolean = false,
    val volume: Float = 1.0f,
    val networkMode: NetworkQualityMode = NetworkQualityMode.AUTO_ADAPTIVE,
    val adaptiveQualityTier: AdaptiveQualityTier = AdaptiveQualityTier.FULL_HD_1080P,
    val activeVideoResolutionLabel: String = AdaptiveQualityTier.FULL_HD_1080P.badgeLabel,
    val estimatedBandwidthKbps: Int = 3800,
    val bufferedDurationMs: Long = 0L,
    val isDynamicallyDownscaled: Boolean = false,
    val batteryOptimizationMode: BatteryOptimizationMode = BatteryOptimizationMode.AUTO_BATTERY_AWARE,
    val batteryPowerProfile: BatteryPowerProfile = BatteryPowerProfile.OPTIMAL_POWER,
    val batteryLevelPct: Int = 85,
    val isBatteryCharging: Boolean = false,
    val isOsPowerSaveMode: Boolean = false,
    val isBackgroundLoadingActive: Boolean = false,
    val isCpuSavingActive: Boolean = false,
    val activeMaxFrameRate: Int = 60,
    val connectionLabel: String = "Mobile Data / Wi-Fi",
    val autoSkipNotice: String? = null,
    val activeAudioLanguage: String = "sw",
    val preferredAudioLanguage: String = "sw",
    val languageSwitchNotice: String? = null,
    val liveAutoFixCount: Int = 0,
    val isLiveAutoFixEnabled: Boolean = true,
    val lastAutoFixReason: String? = null,
    val isReconnecting: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0
) {
    val isPortraitVideo: Boolean
        get() = videoHeight > 0 && videoWidth > 0 && videoHeight > videoWidth
}

private enum class ForcedContainerMode {
    NONE,
    FORCE_PROGRESSIVE_MP4,
    FORCE_HLS_M3U8
}

/**
 * Manages the active ExoPlayer instance for Neli TV across Full-Screen and Floating PiP modes.
 *
 * - Movies, Adult & Series Episodes use ExoPlayer with fast keyframe seeking (`CLOSEST_SYNC`),
 *   constant-bitrate seeking enabled for MP4/TS, and automatic container detection for both `.mp4` and `.m3u8`.
 * - Uses an Adaptive Track Selection strategy (`AdaptiveTrackSelection.Factory` + `DefaultTrackSelector`)
 *   that prioritizes high-quality HD streams (`1080p`/`720p`) while dynamically downscaling based on
 *   real-time network bandwidth estimates and buffering/rebuffering state to ensure seamless playback.
 * - Implements a Battery-Aware Adaptive Playback Strategy (`BatteryPowerProfile`) that monitors device
 *   battery level, charging state, OS Power Save Mode, and background/PiP loading states to dynamically
 *   cap video decoding frame rate (`30fps`/`24fps`), cap resolution (`480p`/`360p`/`240p`), disable
 *   off-screen background video track decoding, and throttle main-thread telemetry wakeups to reduce CPU usage.
 * - Auto-skips the first 5 minutes and 30 seconds (`330_000L` ms) of DJ intro ads ONLY for Movies
 *   narrated in Swahili (`channel.shouldAutoSkipSwahiliMovieIntro == true`), never for Live TV, Adult, Series, or Episodes.
 * - Automatically advances to the next episode (`onEpisodeEndedAutoNext`) when a Series episode finishes.
 * - Live TV channels always play continuously at the real-time live edge without pause or rewind.
 */
@OptIn(UnstableApi::class)
class LivePlayerController(
    private val context: Context,
    initialChannel: LiveChannel
) {
    companion object {
        /**
         * 5 minutes and 30 seconds (5 * 60 + 30 = 330 seconds = 330,000 ms)
         * Auto-skip start position strictly for Swahili-narrated Movies.
         */
        const val SWAHILI_MOVIE_INTRO_SKIP_MS = 330_000L

        /**
         * YouTube-style Media3 AdaptiveTrackSelection tuning for Mobile/Tablet:
         * - Crisp quality increase (8s of continuous healthy buffer) so quality climbs smoothly
         *   to HD once real bandwidth is confirmed (no getting stuck in blurry 240p/360p).
         * - Proactive quality decrease window (25s): smoothly steps down at the next segment
         *   boundary BEFORE the buffer runs dry so streams never freeze.
         * - Retains 10s of already-buffered video during adaptation so quality switches stay seamless.
         * - 0.70f bandwidth fraction leaves 30% safety headroom against mobile 4G/3G fluctuations.
         */
        const val ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS = 8_000
        const val ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS = 25_000
        const val ADAPTIVE_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS = 10_000
        const val ADAPTIVE_BANDWIDTH_FRACTION = 0.70f
        const val ADAPTIVE_BUFFERED_FRACTION_TO_LIVE_EDGE = 0.75f
        const val ABR_STALL_GUARD_REBUFFER_THRESHOLD = 2

        /**
         * Zero-Buffer Live TV & Azam LoadControl tuning:
         * Azam DASH streams publish 4-second (PT4S) segments. Starting at 1.2s and requiring
         * 3.5s after any rebuffer with a 12s-32s forward cushion eliminates the 2-4s micro-stutter
         * loop on mobile 4G/3G networks while keeping channel zapping fast.
         */
        const val MOBILE_LIVE_MIN_BUFFER_MS = 12_000
        const val MOBILE_LIVE_MAX_BUFFER_MS = 32_000
        const val MOBILE_LIVE_BUFFER_FOR_PLAYBACK_MS = 1_200
        const val MOBILE_LIVE_BUFFER_AFTER_REBUFFER_MS = 3_500
        const val TV_LIVE_MIN_BUFFER_MS = 14_000
        const val TV_LIVE_MAX_BUFFER_MS = 36_000
        const val TV_LIVE_BUFFER_FOR_PLAYBACK_MS = 1_200
        const val TV_LIVE_BUFFER_AFTER_REBUFFER_MS = 3_500
        const val LIVE_DASH_TARGET_OFFSET_MS = 12_000L
        const val LIVE_DASH_MIN_OFFSET_MS = 6_000L
        const val LIVE_HLS_MOBILE_TARGET_OFFSET_MS = 7_500L
        const val LIVE_HLS_TV_TARGET_OFFSET_MS = 9_000L

        /**
         * Ultra-Fast TikTok/Reels Short Drama LoadControl tuning:
         * - 80ms first-frame startup & 220ms post-rebuffer recovery so vertical Shorts start almost instantly.
         * - 3.5s..24s lean forward cushion keeps swipes snappy and responsive without heavy memory overhead.
         */
        const val SHORT_DRAMA_MIN_BUFFER_MS = 3_500
        const val SHORT_DRAMA_MAX_BUFFER_MS = 24_000
        const val SHORT_DRAMA_BUFFER_FOR_PLAYBACK_MS = 80
        const val SHORT_DRAMA_BUFFER_AFTER_REBUFFER_MS = 220
        const val SHORT_DRAMA_BACK_BUFFER_MS = 18_000

        /**
         * YouTube-style Smart TV Anti-Buffering ABR tuning (for fluctuating home Wi-Fi):
         * - Leaves 35% bandwidth headroom (0.65f) so minor Wi-Fi dips never empty the buffer.
         * - Requires 12s of proven stable buffer (or 75% of live window) before stepping resolution UP.
         * - Drops down proactively whenever buffer is below 25s and bandwidth dips, switching silently
         *   at the next segment boundary with ZERO buffer flush and ZERO visible loading interruption.
         */
        const val TV_ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS = 12_000
        const val TV_ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS = 25_000
        const val TV_ADAPTIVE_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS = 15_000
        const val TV_ADAPTIVE_BANDWIDTH_FRACTION = 0.65f
        const val TV_ADAPTIVE_BUFFERED_FRACTION_TO_LIVE_EDGE = 0.75f

        /**
         * Battery thresholds for Battery-Aware Adaptive Playback CPU optimization.
         */
        const val LOW_BATTERY_THRESHOLD_PCT = 25
        const val CRITICAL_BATTERY_THRESHOLD_PCT = 12

        /**
         * Live Stream Freeze / Stall Auto-Fix thresholds:
         * Automatically invokes [syncToLiveEdge] and stream recovery whenever a Live TV stream freezes
         * or stalls for >= 2,000 ms so the user never needs to manually click the bottom
         * "LIVE STREAM • CONTINUOUS REAL-TIME PLAYBACK" button.
         */
        const val LIVE_STREAM_STALL_AUTO_FIX_THRESHOLD_MS = 6_000L
        const val LIVE_STREAM_AUTO_FIX_COOLDOWN_MS = 6_000L
        private val BASE44_RECOVERY_BACKOFF_MS = longArrayOf(3_000L, 6_000L, 12_000L, 12_000L)

        @Volatile
        private var activeControllerRef: java.lang.ref.WeakReference<LivePlayerController>? = null

        /**
         * Process-wide shared DefaultBandwidthMeter (YouTube-style):
         * Remembers real measured network throughput across channel switches, episodes, and movies
         * while still resetting cleanly whenever the user switches Wi-Fi <-> Mobile Data.
         */
        @Volatile
        private var sharedBandwidthMeter: DefaultBandwidthMeter? = null

        fun getOrCreateSharedBandwidthMeter(context: Context): DefaultBandwidthMeter {
            sharedBandwidthMeter?.let { return it }
            return synchronized(this) {
                sharedBandwidthMeter ?: DefaultBandwidthMeter.Builder(context.applicationContext)
                    .setInitialBitrateEstimate(450_000L)
                    .setResetOnNetworkTypeChange(true)
                    .build()
                    .also { sharedBandwidthMeter = it }
            }
        }

        /**
         * Computes the YouTube-style stall-guard ceiling tier for Auto ABR:
         * - 0..1 rebuffers: leaves ceiling completely open to [batteryCapTier] (zero-flush native ABR).
         * - 2+ consecutive mid-stream rebuffers: steps ceiling down smoothly to stop buffering loops,
         *   then restores full HD once healthy buffered playback resumes.
         */
        fun resolveAutoAbrCeilingTier(
            batteryCapTier: AdaptiveQualityTier,
            consecutiveRebuffers: Int
        ): AdaptiveQualityTier {
            val stallCap = when {
                consecutiveRebuffers >= 4 -> AdaptiveQualityTier.LOW_BANDO_240P
                consecutiveRebuffers == 3 -> AdaptiveQualityTier.STANDARD_480P
                consecutiveRebuffers >= ABR_STALL_GUARD_REBUFFER_THRESHOLD -> AdaptiveQualityTier.HD_720P
                else -> batteryCapTier
            }
            return if (stallCap.ordinal > batteryCapTier.ordinal) stallCap else batteryCapTier
        }

        private const val AUDIO_PREFS_NAME = "neli_player_audio_prefs"
        private const val KEY_USER_MUTED = "user_explicit_muted"

        fun readPersistedMute(context: Context): Boolean {
            return try {
                context.getSharedPreferences(AUDIO_PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(KEY_USER_MUTED, false)
            } catch (_: Exception) {
                false
            }
        }

        fun savePersistedMute(context: Context, muted: Boolean) {
            try {
                context.getSharedPreferences(AUDIO_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_USER_MUTED, muted)
                    .apply()
            } catch (_: Exception) {
            }
        }

        /**
         * Computes the target [BatteryPowerProfile] based on real-time device battery level,
         * charging state, OS Power Save mode, background/PiP loading state, and user optimization policy.
         */
        fun computeBatteryPowerProfile(
            batteryLevelPct: Int,
            isCharging: Boolean,
            isOsPowerSaveMode: Boolean,
            isBackgroundLoading: Boolean,
            isPictureInPicture: Boolean = false,
            optimizationMode: BatteryOptimizationMode = BatteryOptimizationMode.AUTO_BATTERY_AWARE
        ): BatteryPowerProfile {
            if (isBackgroundLoading) {
                return BatteryPowerProfile.BACKGROUND_LOADING_SAVER
            }
            if (optimizationMode == BatteryOptimizationMode.ECO_BATTERY_SAVER) {
                return if (!isCharging && batteryLevelPct in 1..CRITICAL_BATTERY_THRESHOLD_PCT) {
                    BatteryPowerProfile.CRITICAL_BATTERY_SAVER
                } else {
                    BatteryPowerProfile.LOW_BATTERY_SAVER
                }
            }
            if (optimizationMode == BatteryOptimizationMode.PERFORMANCE_UNRESTRICTED) {
                return if (isPictureInPicture) {
                    BatteryPowerProfile.LOW_BATTERY_SAVER
                } else {
                    BatteryPowerProfile.OPTIMAL_POWER
                }
            }
            // AUTO_BATTERY_AWARE:
            return when {
                !isCharging && batteryLevelPct in 1..CRITICAL_BATTERY_THRESHOLD_PCT ->
                    BatteryPowerProfile.CRITICAL_BATTERY_SAVER
                (!isCharging && batteryLevelPct in 1..LOW_BATTERY_THRESHOLD_PCT) || isOsPowerSaveMode || isPictureInPicture ->
                    BatteryPowerProfile.LOW_BATTERY_SAVER
                else ->
                    BatteryPowerProfile.OPTIMAL_POWER
            }
        }

        /**
         * Computes the target [AdaptiveQualityTier] by prioritizing high-quality HD streams when network
         * bandwidth and battery are sufficient, and dynamically downscaling based on bandwidth constraints,
         * active buffering stalls, consecutive rebuffer count, and [BatteryPowerProfile] CPU saver caps.
         */
        fun computeAdaptiveQualityTier(
            estimatedBitrateBps: Long,
            bufferedDurationMs: Long,
            isBuffering: Boolean,
            consecutiveRebufferCount: Int,
            isLowBandoNetwork: Boolean = false,
            batteryPowerProfile: BatteryPowerProfile = BatteryPowerProfile.OPTIMAL_POWER
        ): AdaptiveQualityTier {
            // 1. Determine base quality tier from real-time network bandwidth estimate (prioritizing High Quality)
            val bandwidthTier = when {
                isLowBandoNetwork || (estimatedBitrateBps in 1..319_999L) -> AdaptiveQualityTier.LOW_BANDO_240P
                estimatedBitrateBps in 320_000L..649_999L -> AdaptiveQualityTier.DATA_SAVER_360P
                estimatedBitrateBps in 650_000L..1_199_999L -> AdaptiveQualityTier.STANDARD_480P
                estimatedBitrateBps in 1_200_000L..2_199_999L -> AdaptiveQualityTier.HD_720P
                else -> AdaptiveQualityTier.FULL_HD_1080P
            }

            // 2. Dynamically downscale based on buffering state and rebuffer stalls
            var downscaleSteps = consecutiveRebufferCount.coerceAtLeast(0)
            if (isBuffering && bufferedDurationMs < 1_500L && downscaleSteps == 0) {
                // Active buffering with depleted buffer immediately steps down 1 tier for faster recovery
                downscaleSteps = 1
            } else if (!isBuffering && bufferedDurationMs in 1..1_800L && downscaleSteps == 0 &&
                bandwidthTier == AdaptiveQualityTier.FULL_HD_1080P
            ) {
                // Preemptively step down from 1080p to 720p when buffer cushion is critically thin (< 1.8s)
                downscaleSteps = 1
            }

            var resolvedTier = bandwidthTier
            repeat(downscaleSteps.coerceAtMost(AdaptiveQualityTier.entries.lastIndex)) {
                resolvedTier = resolvedTier.stepDown()
            }

            // 3. Enforce battery-aware CPU & background loading quality cap so low-battery or background
            //    states do not waste CPU cycles decoding high-bitrate 1080p/720p video frames.
            val cappedOrdinal = maxOf(resolvedTier.ordinal, batteryPowerProfile.maxQualityTierCap.ordinal)
                .coerceIn(0, AdaptiveQualityTier.entries.lastIndex)
            return AdaptiveQualityTier.entries[cappedOrdinal]
        }

        /**
         * Determines whether a VOD movie/episode should use [ProgressiveMediaSource] by default.
         * Extensionless movie URLs (Firebase Storage `?alt=media`, Cloudflare R2, Google Drive, CDN tokens)
         * MUST default to Progressive so [DefaultExtractorsFactory] auto-sniffs MP4/MKV/WebM/TS/FLV
         * instead of erroneously falling into HlsMediaSource.
         */
        fun resolveVodUsesProgressive(
            streamUrl: String,
            streamFormat: String,
            isMp4: Boolean
        ): Boolean {
            val cleanUrl = streamUrl.trim().lowercase()
            val cleanFormat = streamFormat.trim().lowercase()
            if (cleanFormat == "hls" || cleanFormat == "m3u8" || cleanUrl.contains(".m3u8")) {
                return false
            }
            if (cleanFormat == "dash" || cleanFormat == "mpd" || cleanUrl.contains(".mpd")) {
                return false
            }
            return isMp4 || true
        }

        init {
            NativeLogSuppressor.suppressNonFatalNativeLogs()
        }
    }

    var channel: LiveChannel = initialChannel
        private set

    private val _currentChannel = MutableStateFlow(initialChannel)
    val currentChannel: StateFlow<LiveChannel> = _currentChannel.asStateFlow()

    /**
     * Optional callback invoked when a VOD Series episode reaches [Player.STATE_ENDED].
     * If it returns a non-null [LiveChannel], the controller automatically plays that next episode.
     */
    var onEpisodeEndedAutoNext: (() -> LiveChannel?)? = null
    var onVodPlaybackCompletedNaturally: ((proceedAfterEndRoll: () -> Unit) -> Unit)? = null
    private var adPausedForBreak: Boolean = false

    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var bandwidthMeter: DefaultBandwidthMeter? = null
    private val abrPolicyController = AdaptiveAbrPolicyController()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var autoReconnectAttempts = 0
    private var codecRecoveryAttempts = 0
    @Volatile
    private var preferSoftwareVideoDecoder = false
    private var wasCodecSuspendedForBackgroundOrAd = false
    private var forcedContainerMode = ForcedContainerMode.NONE
    private var vodRecoveryTier: Int = 0
    private var useCleanDirectHttpForVod: Boolean = false
    private var hasAppliedSwahiliMovieIntroSkip = false
    private var lastKnownVodPositionMs = 0L
    private var pausedByCallOrExternalAudio: Boolean = false
    private var pausedSpecificallyByPhoneCall: Boolean = false
    @Volatile
    private var isUserPaused: Boolean = false
    private var lastTogglePlayPauseRealtimeMs: Long = 0L
    private var lastSystemStatusPollTimeMs = 0L
    private var cachedPhoneCallActive = false
    private var cachedConnectionLabel: String = "Mobile Data / Wi-Fi"

    // Adaptive Track Selection & Buffering State Telemetry
    private var latestEstimatedBandwidthBps: Long = 3_800_000L
    private var hasReachedReadyForCurrentStream: Boolean = false
    private var consecutiveRebufferCount: Int = 0
    private var bufferingEnteredAtRealtimeMs: Long = 0L
    private var healthyPlaybackSinceRealtimeMs: Long = 0L
    private var currentAdaptiveTier: AdaptiveQualityTier = AdaptiveQualityTier.FULL_HD_1080P
    private var activeTrackResolutionLabel: String = AdaptiveQualityTier.FULL_HD_1080P.badgeLabel
    private var lastAppliedTrackSelectorKey: String = ""
    private var cachedOfflineStreamChannelId: String = ""
    private var cachedIsLocalOfflineStream: Boolean = false

    // Live Stream Freeze / Stall Auto-Fix & 3-Step Failover Telemetry
    private var lastLiveObservedPositionMs: Long = C.TIME_UNSET
    private var lastLivePositionProgressRealtimeMs: Long = 0L
    private var lastLiveAutoFixRealtimeMs: Long = 0L
    private var consecutiveLiveStallAutoFixes: Int = 0
    private var totalLiveAutoFixCount: Int = 0
    private var lastAutoFixReasonLabel: String? = null
    private var liveFailoverStep: Int = 0
    private var originalLiveStreamUrl: String = initialChannel.streamUrl
    private var originalBackupStreamUrl: String = initialChannel.backupStreamUrl
    private val triedLiveFailoverUrls: MutableSet<String> = mutableSetOf()

    // Base44 Live TV Auto-Renewal, Silent Recovery (&fresh=1) & 10s Fast-Start Rendition Cap
    @Volatile
    private var hasRenderedFirstFrameForCurrentChannel: Boolean = false
    @Volatile
    private var channelLoadStartedRealtimeMs: Long = 0L
    @Volatile
    private var usedChannelsJsonBackupForChannelId: String = ""
    private var base44RecoveryAttempt: Int = 0
    @Volatile
    private var base44TicketResolvedForChannelId: String = ""
    @Volatile
    private var activeBase44TicketExpiresAtMs: Long = 0L
    @Volatile
    private var pendingRenewedBase44Ticket: com.example.data.BaynithLiveChannelsClient.Base44PlaybackTicket? = null
    @Volatile
    private var isReconnectingLive: Boolean = false
    @Volatile
    private var lastBase44ErrorHttpCode: Int = 0
    private var base44PendingRecoveryRunnable: Runnable? = null
    private var liftFastStartRenditionCapRunnable: Runnable? = null

    private val sharedBaseHttpDataSourceFactory: DefaultHttpDataSource.Factory by lazy {
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(6_500)
            .setReadTimeoutMs(10_500)
            .setUserAgent(TokenManager.USER_AGENT)
        TokenManager.injectHeadersIntoFactory(factory, channel.streamUrl)
    }

    private val sharedExtractorsFactory: DefaultExtractorsFactory by lazy {
        DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_WORKAROUND_IGNORE_EDIT_LISTS)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                        DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
    }

    // Battery-Aware Adaptive Playback & Background CPU Saver Telemetry
    private var batteryOptimizationMode: BatteryOptimizationMode = BatteryOptimizationMode.AUTO_BATTERY_AWARE
    private var currentBatteryProfile: BatteryPowerProfile = BatteryPowerProfile.OPTIMAL_POWER
    private var cachedBatterySnapshot: DeviceBatterySnapshot = DeviceBatterySnapshot()
    private var lastBatteryPollTimeMs: Long = 0L
    private var isBackgroundLoadingActive: Boolean = false
    private var isPictureInPictureActive: Boolean = false
    private var isPowerBroadcastReceiverRegistered: Boolean = false
    private var manualBatterySnapshotOverride: DeviceBatterySnapshot? = null

    private val powerStateBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Immediately refresh battery snapshot & apply battery-aware ExoPlayer track/CPU limits
            readDeviceBatterySnapshot(forceRefresh = true)
            evaluateAndApplyBatteryAwareConfig()
        }
    }

    private val azamTokenKeepAliveRunnable = object : Runnable {
        override fun run() {
            val activePlayer = exoPlayer ?: return
            if (channel.isLiveBroadcast && TokenManager.isAzamOrStreamzoneUrl(channel.streamUrl)) {
                Thread {
                    try {
                        TokenManager.fetchLiveTokenBlocking(
                            forceRefresh = false,
                            excludeProvider = TokenManager.getActiveExcludedProvider()
                        )
                    } catch (_: Exception) {
                    }
                }.start()
                if (activePlayer.playbackState != Player.STATE_ENDED) {
                    mainHandler.postDelayed(this, 30_000L)
                }
            }
        }
    }

    // Smart TV High-Performance Wi-Fi Lock & Automatic Network Reconnect Watchdog
    private var tvWifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var isDeviceCurrentlyOnline: Boolean = true
    private var lastBandwidthAdaptationRealtimeMs: Long = 0L

    private fun isSmartTvDevice(): Boolean {
        return com.example.ui.tv.NeliTvDetector.isHardwareTelevision(context) ||
            com.example.ui.tv.NeliTvDetector.isTelevision(context)
    }

    private fun acquireTvWifiLockIfNeeded() {
        if (!isSmartTvDevice()) return
        if (tvWifiLock?.isHeld == true) return
        try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return
            @Suppress("DEPRECATION")
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            val lock = wifiManager.createWifiLock(lockMode, "NeliTv:LivePlaybackWifiLock")
            lock.setReferenceCounted(false)
            lock.acquire()
            tvWifiLock = lock
        } catch (_: Throwable) {
        }
    }

    private fun releaseTvWifiLockIfHeld() {
        try {
            tvWifiLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        } catch (_: Throwable) {
        }
        tvWifiLock = null
    }

    private fun registerNetworkRecoveryCallbackIfNeeded() {
        if (networkCallback != null) return
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOffline = !isDeviceCurrentlyOnline
                    isDeviceCurrentlyOnline = true
                    mainHandler.post {
                        val player = exoPlayer ?: return@post
                        if (adPausedForBreak || wasCodecSuspendedForBackgroundOrAd || pausedByCallOrExternalAudio || isUserPaused) return@post
                        val currentUi = _uiState.value
                        val stalledForReconnect = currentUi is PlayerUiState.Error ||
                            player.playbackState == Player.STATE_IDLE ||
                            (wasOffline && player.playbackState == Player.STATE_BUFFERING)
                        if (stalledForReconnect) {
                            autoReconnectAttempts = 0
                            liveFailoverStep = 0
                            _uiState.value = PlayerUiState.Buffering
                            if (channel.isLiveBroadcast) {
                                loadChannelStream(player, preserveVodPosition = false)
                            } else {
                                if (lastKnownVodPositionMs > 0L) {
                                    player.seekTo(lastKnownVodPositionMs)
                                }
                                player.prepare()
                                if (!isUserPaused) {
                                    player.playWhenReady = true
                                    player.play()
                                }
                            }
                        }
                    }
                }

                override fun onLost(network: Network) {
                    val activeNow = try {
                        cm.activeNetwork != null
                    } catch (_: Exception) {
                        false
                    }
                    isDeviceCurrentlyOnline = activeNow
                }
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
            isDeviceCurrentlyOnline = try {
                cm.activeNetwork != null
            } catch (_: Exception) {
                true
            }
        } catch (_: Throwable) {
        }
    }

    private fun unregisterNetworkRecoveryCallbackIfNeeded() {
        val cb = networkCallback ?: return
        networkCallback = null
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.unregisterNetworkCallback(cb)
        } catch (_: Throwable) {
        }
    }

    private val bandwidthEventListener = BandwidthMeter.EventListener { _, _, bitrateEstimate ->
        if (bitrateEstimate > 0L) {
            // Smooth throughput samples with exponential moving average so momentary 1-2s spikes/dips
            // never cause jerky UI badges or sudden quality oscillations.
            val prev = latestEstimatedBandwidthBps
            latestEstimatedBandwidthBps = if (prev > 0L) {
                ((prev * 3L) + bitrateEstimate) / 4L
            } else {
                bitrateEstimate
            }
            val now = android.os.SystemClock.elapsedRealtime()
            val minDebounceMs = if (isSmartTvDevice()) 8_000L else 4_000L
            if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE &&
                (now - lastBandwidthAdaptationRealtimeMs) >= minDebounceMs
            ) {
                lastBandwidthAdaptationRealtimeMs = now
                // Telemetry + battery check only — native AdaptiveTrackSelection switches bitrates
                // silently in the background at segment boundaries without flushing the buffer!
                evaluateAndApplyAdaptiveTrackSelection(
                    forceBufferingState = _uiState.value is PlayerUiState.Buffering
                )
            } else {
                updatePlaybackInfo()
            }
        }
    }

    private val audioManager: AudioManager? by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private val powerManager: PowerManager? by lazy {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    private val batteryManager: BatteryManager? by lazy {
        context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    }

    /**
     * Reads real-time device battery level, charging status, and OS Power Save Mode using
     * Android's [BatteryManager], sticky [Intent.ACTION_BATTERY_CHANGED], and [PowerManager].
     */
    fun readDeviceBatterySnapshot(forceRefresh: Boolean = false): DeviceBatterySnapshot {
        manualBatterySnapshotOverride?.let { override ->
            cachedBatterySnapshot = override.copy(
                isBackgroundLoading = isBackgroundLoadingActive,
                isPictureInPicture = isPictureInPictureActive
            )
            return cachedBatterySnapshot
        }

        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && lastBatteryPollTimeMs > 0L && now - lastBatteryPollTimeMs < 4_000L) {
            cachedBatterySnapshot = cachedBatterySnapshot.copy(
                isBackgroundLoading = isBackgroundLoadingActive,
                isPictureInPicture = isPictureInPictureActive
            )
            return cachedBatterySnapshot
        }
        lastBatteryPollTimeMs = now

        var levelPct = 85
        var charging = false
        try {
            val stickyIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (stickyIntent != null) {
                val level = stickyIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = stickyIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) {
                    levelPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(1, 100)
                } else {
                    val propCap = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                    if (propCap in 1..100) {
                        levelPct = propCap
                    }
                }
                val status = stickyIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = stickyIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL ||
                        plugged != 0
            } else {
                val propCap = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (propCap in 1..100) {
                    levelPct = propCap
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    charging = batteryManager?.isCharging == true
                }
            }
        } catch (_: Exception) {
        }

        val osPowerSave = try {
            powerManager?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }

        cachedBatterySnapshot = DeviceBatterySnapshot(
            batteryLevelPct = levelPct,
            isCharging = charging,
            isOsPowerSaveMode = osPowerSave,
            isBackgroundLoading = isBackgroundLoadingActive,
            isPictureInPicture = isPictureInPictureActive
        )
        return cachedBatterySnapshot
    }

    private fun resolveActiveBatteryPowerProfile(forceRefreshBattery: Boolean = false): BatteryPowerProfile {
        if (manualBatterySnapshotOverride == null &&
            (com.example.ui.tv.NeliTvDetector.isHardwareTelevision(context) ||
                com.example.ui.tv.NeliTvDetector.isTelevision(context))
        ) {
            currentBatteryProfile = BatteryPowerProfile.OPTIMAL_POWER
            return BatteryPowerProfile.OPTIMAL_POWER
        }
        val snap = readDeviceBatterySnapshot(forceRefresh = forceRefreshBattery)
        val profile = computeBatteryPowerProfile(
            batteryLevelPct = snap.batteryLevelPct,
            isCharging = snap.isCharging,
            isOsPowerSaveMode = snap.isOsPowerSaveMode,
            isBackgroundLoading = snap.isBackgroundLoading,
            isPictureInPicture = snap.isPictureInPicture,
            optimizationMode = batteryOptimizationMode
        )
        currentBatteryProfile = profile
        return profile
    }

    private fun registerPowerBroadcastReceiverIfNeeded() {
        if (isPowerBroadcastReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_LOW)
                addAction(Intent.ACTION_BATTERY_OKAY)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(powerStateBroadcastReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(powerStateBroadcastReceiver, filter)
            }
            isPowerBroadcastReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterPowerBroadcastReceiverIfNeeded() {
        if (!isPowerBroadcastReceiverRegistered) return
        try {
            context.unregisterReceiver(powerStateBroadcastReceiver)
        } catch (_: Exception) {
        }
        isPowerBroadcastReceiverRegistered = false
    }

    private fun isPhoneCallActiveOrRinging(forceRefresh: Boolean = false): Boolean {
        // Smart TVs, Leanback devices, Android TV boxes and TV emulators NEVER make phone calls
        if (com.example.ui.tv.NeliTvDetector.isHardwareTelevision(context) ||
            com.example.ui.tv.NeliTvDetector.isTelevision(context)
        ) {
            return false
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && now - lastSystemStatusPollTimeMs < 2500L) {
            return cachedPhoneCallActive
        }
        val mode = try {
            audioManager?.mode ?: AudioManager.MODE_NORMAL
        } catch (_: Exception) {
            AudioManager.MODE_NORMAL
        }
        // Only genuine cellular ringtone or active in-call modes count as phone calls.
        // MODE_IN_COMMUNICATION is used by audio drivers/headsets and should not block video playback.
        cachedPhoneCallActive = mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_CALL_SCREENING
        return cachedPhoneCallActive
    }

    private val _uiState = MutableStateFlow<PlayerUiState>(PlayerUiState.Loading)
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackInfo = MutableStateFlow(
        PlayerPlaybackInfo(
            isLive = initialChannel.isLiveBroadcast,
            isSeekable = !initialChannel.isLiveBroadcast,
            connectionLabel = detectConnectionLabel(),
            autoSkipNotice = if (initialChannel.shouldAutoSkipSwahiliMovieIntro) {
                "Auto-skipped to 05:30 • Swahili Movie Intro Ads Skipped"
            } else null
        )
    )
    val playbackInfo: StateFlow<PlayerPlaybackInfo> = _playbackInfo.asStateFlow()

    private val positionUpdateRunnable = object : Runnable {
        override fun run() {
            val player = exoPlayer ?: return
            val now = android.os.SystemClock.elapsedRealtime()
            val callActive = isPhoneCallActiveOrRinging()
            if (callActive) {
                if (player.isPlaying || player.playWhenReady) {
                    // Auto-pause and stop immediately when phone rings or user is in any cellular/WhatsApp/VoIP call
                    pausedByCallOrExternalAudio = true
                    pausedSpecificallyByPhoneCall = true
                    player.playWhenReady = false
                    player.pause()
                    updatePlaybackInfo()
                }
                mainHandler.postDelayed(this, 450L)
                return
            } else if (pausedSpecificallyByPhoneCall) {
                // Call ended: automatically clear call flag and resume cleanly unless user manually paused VOD
                pausedSpecificallyByPhoneCall = false
                pausedByCallOrExternalAudio = false
                if (channel.isLiveBroadcast && player.isCurrentMediaItemLive) {
                    player.seekToDefaultPosition()
                }
                if (channel.isLiveBroadcast || !isUserPaused) {
                    player.playWhenReady = true
                    player.play()
                }
            }

            // Refresh bandwidth estimate from DefaultBandwidthMeter
            bandwidthMeter?.bitrateEstimate?.takeIf { it > 0L }?.let { measuredBps ->
                latestEstimatedBandwidthBps = measuredBps
            }

            // Refresh device battery & background power profile
            val activePowerProfile = resolveActiveBatteryPowerProfile(forceRefreshBattery = false)

            // Dynamic buffering, bandwidth & battery-aware adaptation during active playback/buffering
            if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
                if (player.playbackState == Player.STATE_BUFFERING) {
                    val rebufferStepThresholdMs = if (hasReachedReadyForCurrentStream) 5_500L else 12_000L
                    if (bufferingEnteredAtRealtimeMs > 0L && now - bufferingEnteredAtRealtimeMs >= rebufferStepThresholdMs) {
                        // Prolonged buffering stall -> step down another quality tier dynamically
                        consecutiveRebufferCount = (consecutiveRebufferCount + 1).coerceAtMost(4)
                        bufferingEnteredAtRealtimeMs = now
                        evaluateAndApplyAdaptiveTrackSelection(forceBufferingState = true)
                    }
                } else if (player.playbackState == Player.STATE_READY && player.isPlaying) {
                    val bufferedAheadMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
                    if (healthyPlaybackSinceRealtimeMs == 0L) {
                        healthyPlaybackSinceRealtimeMs = now
                    }
                    // When buffer cushion is healthy and playback has been steady, recover toward HD.
                    // Smart TV requires a longer stability window (25s + 10s buffer) so unstable home Wi-Fi
                    // does not ping-pong up to 1080p and immediately rebuffer.
                    val isTvNow = isSmartTvDevice()
                    val requiredHealthyBufferMs = if (isTvNow) 10_000L else 6_000L
                    val requiredHealthyDurationMs = if (isTvNow) 25_000L else 8_000L
                    if (consecutiveRebufferCount > 0 &&
                        bufferedAheadMs >= requiredHealthyBufferMs &&
                        now - healthyPlaybackSinceRealtimeMs >= requiredHealthyDurationMs
                    ) {
                        consecutiveRebufferCount = (consecutiveRebufferCount - 1).coerceAtLeast(0)
                        healthyPlaybackSinceRealtimeMs = now
                        evaluateAndApplyAdaptiveTrackSelection(forceBufferingState = false)
                    }
                }
            }

            // If backgrounded (not in PiP) and paused/idle, stop scheduling UI polling wakeups to save CPU
            if (isBackgroundLoadingActive && !isPictureInPictureActive &&
                !player.isPlaying && player.playbackState != Player.STATE_BUFFERING
            ) {
                updatePlaybackInfo()
                return
            }

            if (channel.isLiveBroadcast) {
                // Ensure Live TV never freezes or gets stuck: run continuous Auto-Fix stall detection
                if (!pausedByCallOrExternalAudio && !isBackgroundLoadingActive) {
                    checkAndAutoFixLiveStreamStall(elapsedRealtimeMs = now)
                }
                updatePlaybackInfo()
                mainHandler.postDelayed(this, activePowerProfile.telemetryPollIntervalLiveMs)
            } else {
                updatePlaybackInfo()
                mainHandler.postDelayed(this, activePowerProfile.telemetryPollIntervalVodMs)
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val now = android.os.SystemClock.elapsedRealtime()
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _uiState.value = PlayerUiState.Buffering
                    bufferingEnteredAtRealtimeMs = now
                    healthyPlaybackSinceRealtimeMs = 0L
                    if (hasReachedReadyForCurrentStream) {
                        // Mid-stream rebuffer detected: dynamically step down quality tier
                        consecutiveRebufferCount = (consecutiveRebufferCount + 1).coerceAtMost(4)
                        if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
                            evaluateAndApplyAdaptiveTrackSelection(forceBufferingState = true)
                        }
                    }
                    updatePlaybackInfo()
                    mainHandler.removeCallbacks(positionUpdateRunnable)
                    mainHandler.postDelayed(positionUpdateRunnable, 450L)
                }
                Player.STATE_READY -> {
                    autoReconnectAttempts = 0
                    liveFailoverStep = 0
                    base44RecoveryAttempt = 0
                    isReconnectingLive = false
                    cancelPendingBase44Recovery()
                    triedLiveFailoverUrls.clear()
                    if (channel.isLiveBroadcast && channel.streamUrl.isNotBlank()) {
                        com.example.data.ChannelHealthGuardian.markStreamHealthy(channel.id, channel.streamUrl)
                    }
                    hasReachedReadyForCurrentStream = true
                    bufferingEnteredAtRealtimeMs = 0L
                    if (healthyPlaybackSinceRealtimeMs == 0L) {
                        healthyPlaybackSinceRealtimeMs = now
                    }
                    val player = exoPlayer
                    if (player != null) {
                        if (isPhoneCallActiveOrRinging()) {
                            pausedByCallOrExternalAudio = true
                            pausedSpecificallyByPhoneCall = true
                            player.playWhenReady = false
                            player.pause()
                        }
                        val dur = player.duration
                        if (channel.shouldAutoSkipSwahiliMovieIntro && dur != C.TIME_UNSET && dur in 1..(SWAHILI_MOVIE_INTRO_SKIP_MS + 5_000L)) {
                            // Stream is shorter than the 5:30 intro skip window; start at 0:00 so it plays normally
                            if (player.currentPosition >= dur - 2_000L || player.currentPosition >= SWAHILI_MOVIE_INTRO_SKIP_MS) {
                                lastKnownVodPositionMs = 0L
                                player.seekTo(0L)
                            }
                        } else if (!hasAppliedSwahiliMovieIntroSkip && channel.shouldAutoSkipSwahiliMovieIntro) {
                            hasAppliedSwahiliMovieIntroSkip = true
                            val canSkipTo530 = player.isCurrentMediaItemSeekable &&
                                dur != C.TIME_UNSET &&
                                dur > (SWAHILI_MOVIE_INTRO_SKIP_MS + 10_000L)
                            if (canSkipTo530 && player.currentPosition < SWAHILI_MOVIE_INTRO_SKIP_MS - 3_000L) {
                                lastKnownVodPositionMs = SWAHILI_MOVIE_INTRO_SKIP_MS
                                player.seekTo(SWAHILI_MOVIE_INTRO_SKIP_MS)
                            }
                        }
                    }
                    if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
                        evaluateAndApplyAdaptiveTrackSelection(forceBufferingState = false)
                    }
                    codecRecoveryAttempts = 0
                    _uiState.value = PlayerUiState.Ready
                    updatePlaybackInfo()
                    mainHandler.removeCallbacks(positionUpdateRunnable)
                    mainHandler.post(positionUpdateRunnable)
                }
                Player.STATE_ENDED -> {
                    val player = exoPlayer
                    val dur = player?.duration ?: C.TIME_UNSET
                    if (channel.isLiveBroadcast) {
                        // Live TV never ends; restart or re-sync seamlessly
                        player?.let { p ->
                            p.seekTo(0L)
                            if (!pausedByCallOrExternalAudio) {
                                p.playWhenReady = true
                                p.play()
                            }
                        }
                    } else if (player != null && channel.shouldAutoSkipSwahiliMovieIntro && dur != C.TIME_UNSET && dur in 1..(SWAHILI_MOVIE_INTRO_SKIP_MS + 5_000L) && lastKnownVodPositionMs >= SWAHILI_MOVIE_INTRO_SKIP_MS) {
                        // Recover if initial 5:30 seek jumped past the end of a shorter movie clip
                        lastKnownVodPositionMs = 0L
                        player.seekTo(0L)
                        player.playWhenReady = true
                        player.play()
                    } else {
                        val proceedNext: () -> Unit = {
                            // Check if there is a Next Episode in Series VOD to auto-advance to
                            val nextEpChannel = onEpisodeEndedAutoNext?.invoke()
                            if (nextEpChannel != null) {
                                switchChannel(nextEpChannel)
                            } else {
                                _uiState.value = PlayerUiState.Ready
                                updatePlaybackInfo()
                            }
                        }
                        val endHook = onVodPlaybackCompletedNaturally
                        if (endHook != null) {
                            endHook.invoke(proceedNext)
                        } else {
                            proceedNext()
                        }
                    }
                }
                Player.STATE_IDLE -> {}
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val totalVideoRenditions = tracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .sumOf { it.length }
            abrPolicyController.updateAvailableRenditions(totalVideoRenditions)

            for (group in tracks.groups) {
                if (group.type == C.TRACK_TYPE_VIDEO && group.isSelected) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            val format = group.getTrackFormat(i)
                            if (format.height > 0) {
                                activeTrackResolutionLabel = formatResolutionLabel(format.height, format.bitrate)
                                updatePlaybackInfo()
                                return
                            }
                        }
                    }
                }
            }
        }

        override fun onRenderedFirstFrame() {
            hasRenderedFirstFrameForCurrentChannel = true
            base44RecoveryAttempt = 0
            isReconnectingLive = false
            cancelPendingBase44Recovery()
            updatePlaybackInfo()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height > 0) {
                activeTrackResolutionLabel = formatResolutionLabel(videoSize.height, C.INDEX_UNSET)
                _playbackInfo.value = _playbackInfo.value.copy(
                    videoWidth = videoSize.width,
                    videoHeight = videoSize.height
                )
                updatePlaybackInfo()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying && isPhoneCallActiveOrRinging()) {
                pausedByCallOrExternalAudio = true
                pausedSpecificallyByPhoneCall = true
                exoPlayer?.playWhenReady = false
                exoPlayer?.pause()
                return
            }
            if (isPlaying) {
                pausedByCallOrExternalAudio = false
            }
            _playbackInfo.value = _playbackInfo.value.copy(
                isPlaying = isPlaying,
                connectionLabel = detectConnectionLabel()
            )
            mainHandler.removeCallbacks(positionUpdateRunnable)
            mainHandler.post(positionUpdateRunnable)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && (
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                    )
            ) {
                // On Live TV, only latch external pause when an actual phone call is active/ringing;
                // transient notification sounds must NOT freeze Live TV until the user double-taps.
                if (channel.isLiveBroadcast && !isPhoneCallActiveOrRinging()) {
                    mainHandler.postDelayed({
                        if (channel.isLiveBroadcast && !isPhoneCallActiveOrRinging() && !adPausedForBreak) {
                            syncToLiveEdge("live_transient_audio_focus_recovery")
                        }
                    }, 900L)
                } else {
                    pausedByCallOrExternalAudio = true
                    exoPlayer?.pause()
                    updatePlaybackInfo()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val cause = error.cause
            val innerCause = cause?.cause
            val combinedErrorMsg = listOfNotNull(error.message, cause?.message, innerCause?.message).joinToString(" ")

            // Handle MediaCodec resource reclamation ("Released by resource manager") or decoder init failures
            // by cleanly releasing the dead codec, stepping down resolution / falling back to software decoder,
            // and re-preparing without triggering misleading network errors.
            val isCodecReclaimedOrDecoderError =
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                    cause is android.media.MediaCodec.CodecException ||
                    innerCause is android.media.MediaCodec.CodecException ||
                    combinedErrorMsg.contains("resource manager", ignoreCase = true) ||
                    combinedErrorMsg.contains("reclaimed", ignoreCase = true)

            if (isCodecReclaimedOrDecoderError && codecRecoveryAttempts < 3) {
                codecRecoveryAttempts++
                val attempt = codecRecoveryAttempts
                _uiState.value = PlayerUiState.Buffering
                val resumeVodPos = if (!channel.isLiveBroadcast) {
                    exoPlayer?.currentPosition?.takeIf { it > 0L } ?: lastKnownVodPositionMs
                } else {
                    0L
                }
                if (!channel.isLiveBroadcast && resumeVodPos > 0L) {
                    lastKnownVodPositionMs = resumeVodPos
                }
                if (attempt >= 2) {
                    preferSoftwareVideoDecoder = true
                }
                try {
                    exoPlayer?.stop()
                } catch (_: Exception) {
                }
                try {
                    trackSelector?.let { selector ->
                        val maxW = if (attempt == 1) 1280 else 854
                        val maxH = if (attempt == 1) 720 else 480
                        selector.setParameters(
                            selector.buildUponParameters()
                                .setMaxVideoSize(maxW, maxH)
                        )
                    }
                } catch (_: Exception) {
                }
                mainHandler.postDelayed({
                    val p = exoPlayer ?: return@postDelayed
                    if (adPausedForBreak || wasCodecSuspendedForBackgroundOrAd) return@postDelayed
                    try {
                        if (!channel.isLiveBroadcast && lastKnownVodPositionMs > 0L) {
                            p.seekTo(lastKnownVodPositionMs)
                        } else if (channel.isLiveBroadcast && !channel.isMp4) {
                            p.seekToDefaultPosition()
                        }
                        p.prepare()
                        if (!pausedByCallOrExternalAudio && (channel.isLiveBroadcast || !isUserPaused)) {
                            p.playWhenReady = true
                            p.play()
                        }
                    } catch (_: Exception) {
                        loadChannelStream(p, preserveVodPosition = !channel.isLiveBroadcast)
                    }
                }, 350L * attempt)
                return
            }

            val isDrmHalOrSchemeError =
                error.errorCode == PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR ||
                    error.errorCode == PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION ||
                    cause is android.media.UnsupportedSchemeException ||
                    innerCause is android.media.UnsupportedSchemeException ||
                    combinedErrorMsg.contains("DrmHal", ignoreCase = true) ||
                    combinedErrorMsg.contains("MediaDrm", ignoreCase = true) ||
                    combinedErrorMsg.contains("Widevine", ignoreCase = true)

            if (isDrmHalOrSchemeError && channel.isWidevine) {
                channel = channel.copy(
                    encryptionType = if (channel.clearKeys.isNotEmpty()) "clearkey" else "none",
                    widevineLicenseUrl = "",
                    widevineAuthToken = ""
                )
                _currentChannel.value = channel
                _uiState.value = PlayerUiState.Buffering
                mainHandler.post {
                    exoPlayer?.let { p ->
                        loadChannelStream(p, preserveVodPosition = !channel.isLiveBroadcast)
                    }
                }
                return
            }

            val isContainerFormatMismatch = cause is UnrecognizedInputFormatException ||
                    cause is ParserException ||
                    (error.message?.contains("EXTM3U", ignoreCase = true) == true) ||
                    (cause?.message?.contains("EXTM3U", ignoreCase = true) == true)

            // If metadata format (e.g. "hls" vs "mp4") didn't match actual stream container, switch container automatically
            if (isContainerFormatMismatch && forcedContainerMode == ForcedContainerMode.NONE) {
                forcedContainerMode = if (channel.isMp4) {
                    ForcedContainerMode.FORCE_HLS_M3U8
                } else {
                    ForcedContainerMode.FORCE_PROGRESSIVE_MP4
                }
                _uiState.value = PlayerUiState.Buffering
                mainHandler.post {
                    exoPlayer?.let { p ->
                        loadChannelStream(p, preserveVodPosition = true)
                    }
                }
                return
            }

            val httpCode = extractHttpErrorCode(error)
            if (channel.isLiveBroadcast && com.example.data.BaynithLiveChannelsClient.isManagedNativeBase44Channel(channel)) {
                if (httpCode != null) {
                    lastBase44ErrorHttpCode = httpCode
                }
                if (!com.example.data.BaynithLiveChannelsClient.BAYNITH_SERVER_ENABLED) {
                    // channels.json is primary: first retry once with a fresh probe, then fall through
                    // to the multi-tier ChannelHealthGuardian backup/proxy/GitHub failover chain instead
                    // of immediately terminating Azam channels on a transient error!
                    if (base44RecoveryAttempt < 1) {
                        lastAutoFixReasonLabel = "Refreshing live stream..."
                        updatePlaybackInfo()
                        if (scheduleBase44SilentRenewalAndReload(
                                reason = "channels_json_retry_http_${httpCode ?: error.errorCode}",
                                forceFreshTicket = true
                            )
                        ) {
                            return
                        }
                    }
                    // Clear authoritative ticket lock so the multi-tier backup & proxy failover below runs cleanly
                    base44TicketResolvedForChannelId = ""
                    lastAutoFixReasonLabel = "Switching to faster stream..."
                    updatePlaybackInfo()
                } else {
                val isBreakError = httpCode != null && (httpCode in 400..599) ||
                    isDrmHalOrSchemeError ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    combinedErrorMsg.contains("clearkey", ignoreCase = true) ||
                    combinedErrorMsg.contains("drm", ignoreCase = true)
                if (isBreakError || base44RecoveryAttempt < BASE44_RECOVERY_BACKOFF_MS.size) {
                    if (scheduleBase44SilentRenewalAndReload(
                            reason = "error_http_${httpCode ?: error.errorCode}",
                            forceFreshTicket = base44RecoveryAttempt >= 1 || httpCode in listOf(401, 403, 404, 410, 502)
                        )
                    ) {
                        return
                    }
                    if (tryFailoverToChannelsJsonBackup(reason = "error_backup_fallback")) {
                        return
                    }
                    isReconnectingLive = false
                    updatePlaybackInfo()
                    _uiState.value = PlayerUiState.Error(
                        userFriendlyMessage = formatBase44ErrorMessage(lastBase44ErrorHttpCode),
                        technicalDetail = null
                    )
                    return
                }
                }
            }
            if (channel.isLiveBroadcast) {
                // Zero-Death Multi-Tier Channel Keep-Alive Failover:
                // Preserves originalBackupStreamUrl and walks every untried healthy candidate
                // (Distinct Backup -> Explicit Proxy -> NeliTv Proxy(Primary) -> NeliTv Proxy(Backup) -> Fresh Server Refresh)
                triedLiveFailoverUrls.add(channel.streamUrl.trim())
                if (liveFailoverStep < 6) {
                    val nextCandidate = com.example.data.ChannelHealthGuardian.getNextFailoverCandidate(
                        channel = channel,
                        failedUrl = channel.streamUrl,
                        triedUrls = triedLiveFailoverUrls,
                        originalPrimaryUrl = originalLiveStreamUrl.ifBlank { channel.streamUrl },
                        originalBackupUrl = originalBackupStreamUrl
                    )
                    if (nextCandidate != null) {
                        liveFailoverStep++
                        triedLiveFailoverUrls.add(nextCandidate)
                        _uiState.value = PlayerUiState.Buffering
                        mainHandler.post {
                            exoPlayer?.let { p ->
                                channel = channel.copy(
                                    streamUrl = nextCandidate,
                                    backupStreamUrl = originalBackupStreamUrl
                                )
                                _currentChannel.value = channel
                                TokenManager.injectHeadersIntoFactory(sharedBaseHttpDataSourceFactory, nextCandidate)
                                loadChannelStream(p, preserveVodPosition = false)
                            }
                        }
                        return
                    }
                }

                // Final silent rescue step: force-refresh /baynithalex/api/app + /baynithalex/api/azam-resolver ONCE to pull fresh server URLs & ClearKeys
                if (liveFailoverStep < 7) {
                    liveFailoverStep = 7
                    _uiState.value = PlayerUiState.Buffering
                    mainHandler.post {
                        if (exoPlayer == null) return@post
                        Thread {
                            var freshResolvedJson: com.example.data.ChannelsJsonStreamResolver.ResolvedStreamResult? = null
                            try {
                                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                                    com.example.data.ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = true)
                                    freshResolvedJson = com.example.data.ChannelsJsonStreamResolver.resolveStream(
                                        channel = channel,
                                        forceReprobe = true
                                    )
                                }
                            } catch (_: Exception) {
                            }
                            try {
                                com.example.data.NeliTvRepository.fetchAppBootstrapBlocking(forceRefresh = true)
                            } catch (_: Exception) {
                            }
                            try {
                                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                                    com.example.data.AzamResolverRepository.syncResolver(forceRefresh = true)
                                }
                            } catch (_: Exception) {
                            }
                            mainHandler.post {
                                exoPlayer?.let { p ->
                                    val cachedBase = com.example.data.NeliTvRepository.findCachedChannel(channel)
                                        ?: com.example.data.ChannelRepository.getChannelById(channel.id)
                                        ?: channel
                                    val resolvedFresh = freshResolvedJson
                                    val baseRefreshed = if (resolvedFresh != null && resolvedFresh.resolvedUrl.isNotBlank()) {
                                        cachedBase.copy(
                                            streamUrl = resolvedFresh.resolvedUrl,
                                            clearKeys = resolvedFresh.clearKeys.ifEmpty { cachedBase.clearKeys }
                                        )
                                    } else {
                                        cachedBase
                                    }
                                    val refreshed = com.example.data.AzamResolverRepository
                                        .overlayManagedAzamChannels(listOf(baseRefreshed))
                                        .firstOrNull() ?: baseRefreshed
                                    val resolverItem = com.example.data.AzamResolverRepository.findResolverItemForChannel(refreshed)
                                    val refreshedDirect = refreshed.streamUrl.trim()
                                    val refreshedProxy = refreshed.proxyStreamUrl.trim()
                                    val refreshedBackup = refreshed.backupStreamUrl.trim()
                                    val resolverProxyFallback = resolverItem?.proxyFallbackUrl?.trim().orEmpty()
                                    val nextUrl = listOf(refreshedDirect, refreshedProxy, resolverProxyFallback, refreshedBackup)
                                        .firstOrNull { it.isNotBlank() && it !in triedLiveFailoverUrls }
                                        ?: refreshedDirect.ifBlank { originalLiveStreamUrl.ifBlank { channel.streamUrl } }
                                    triedLiveFailoverUrls.add(nextUrl)
                                    val mergedKeys = com.example.data.NeliTvRepository.getMergedClearKeysForChannel(refreshed)
                                    channel = refreshed.copy(
                                        streamUrl = nextUrl,
                                        proxyStreamUrl = refreshedProxy.ifBlank { channel.proxyStreamUrl },
                                        backupStreamUrl = refreshedBackup.ifBlank { originalBackupStreamUrl },
                                        clearKeys = mergedKeys,
                                        encryptionType = if (mergedKeys.isNotEmpty()) "clearkey" else refreshed.encryptionType
                                    )
                                    _currentChannel.value = channel
                                    TokenManager.injectHeadersIntoFactory(sharedBaseHttpDataSourceFactory, nextUrl)
                                    loadChannelStream(p, preserveVodPosition = false)
                                }
                            }
                        }.start()
                    }
                    return
                }

                // All failover tiers exhausted -> show friendly Swahili error overlay with 1-tap "Jaribu Tena"
                _uiState.value = PlayerUiState.Error(
                    userFriendlyMessage = "Imeshindwa kufungua chaneli hii kwa sasa. Tafadhali bonyeza Jaribu Tena.",
                    technicalDetail = null
                )
                return
            }

            // Smart Multi-Tier VOD Movie Recovery Path (fixes slow/stuck/expired/TLS-blocked Hongniu & VOD streams on Mobile & TV)
            if (vodRecoveryTier == 0) {
                vodRecoveryTier = 1
                useCleanDirectHttpForVod = true
                _uiState.value = PlayerUiState.Buffering
                mainHandler.postDelayed({
                    exoPlayer?.let { p ->
                        // Tier 1: Reload with clean Android DefaultHttpDataSource (HTTP/1.1, Chrome UA, no foreign headers)
                        loadChannelStream(p, preserveVodPosition = lastKnownVodPositionMs > 5_000L)
                    }
                }, 250L)
                return
            }

            if (vodRecoveryTier == 1) {
                vodRecoveryTier = 2
                val currentTrimmed = channel.streamUrl.trim()
                val httpDowngrade = com.example.data.HongniuApiService.buildHttpDowngradeUrl(currentTrimmed)
                val distinctBackup = originalBackupStreamUrl.trim().takeIf { cand ->
                    cand.isNotBlank() &&
                        !cand.equals(currentTrimmed, ignoreCase = true) &&
                        (cand.startsWith("https://", ignoreCase = true) ||
                            cand.startsWith("http://", ignoreCase = true))
                }
                val nextDirectCandidate = distinctBackup ?: httpDowngrade
                if (!nextDirectCandidate.isNullOrBlank()) {
                    lastAutoFixReasonLabel = if (distinctBackup != null) "Switched to backup stream" else "Retrying secure fallback"
                    updatePlaybackInfo()
                    _uiState.value = PlayerUiState.Buffering
                    mainHandler.postDelayed({
                        exoPlayer?.let { p ->
                            channel = channel.copy(streamUrl = nextDirectCandidate)
                            _currentChannel.value = channel
                            forcedContainerMode = ForcedContainerMode.NONE
                            loadChannelStream(p, preserveVodPosition = lastKnownVodPositionMs > 5_000L)
                        }
                    }, 220L)
                    return
                } else if (forcedContainerMode == ForcedContainerMode.NONE) {
                    // Try opposite container mode (Progressive <-> HLS)
                    val currentlyProgressive = resolveVodUsesProgressive(channel.streamUrl, channel.streamFormat, channel.isMp4)
                    forcedContainerMode = if (currentlyProgressive) {
                        ForcedContainerMode.FORCE_HLS_M3U8
                    } else {
                        ForcedContainerMode.FORCE_PROGRESSIVE_MP4
                    }
                    _uiState.value = PlayerUiState.Buffering
                    mainHandler.postDelayed({
                        exoPlayer?.let { p ->
                            loadChannelStream(p, preserveVodPosition = lastKnownVodPositionMs > 5_000L)
                        }
                    }, 250L)
                    return
                }
            }

            if (vodRecoveryTier == 2) {
                vodRecoveryTier = 3
                val primaryUrl = originalLiveStreamUrl.ifBlank { channel.streamUrl }.trim()
                val rawLookupId = channel.seriesId.ifBlank {
                    channel.id.removePrefix("vod_").removePrefix("ep_").removePrefix("dl_")
                }
                val hongniuVodId = when {
                    rawLookupId.startsWith("hn_") -> rawLookupId.removePrefix("hn_").substringBefore("_")
                    else -> ""
                }
                val isHongniuVod = hongniuVodId.isNotBlank() ||
                    com.example.data.HongniuApiService.isHongniuStreamOrParserUrl(primaryUrl)

                if (isHongniuVod) {
                    // Tier 3 (Hongniu): Re-fetch fresh live stream URL across official Hongniu mirrors
                    // (hongniuzy2 -> hongniuzy3 XML -> cj.hongniuzy1) + P2P accelerated parser extraction
                    _uiState.value = PlayerUiState.Buffering
                    val epNumTarget = channel.episodeNumber
                    Thread {
                        var freshUrl: String? = null
                        try {
                            kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                                if (hongniuVodId.isNotBlank()) {
                                    val (freshMedia, freshEps) = com.example.data.HongniuApiService.fetchDetailByProviderId(
                                        providerVodId = hongniuVodId,
                                        forceRefresh = true
                                    )
                                    val matchedEpUrl = if (epNumTarget > 0 && freshEps.isNotEmpty()) {
                                        val ep = freshEps.firstOrNull { it.episodeNumber == epNumTarget }
                                            ?: freshEps.getOrNull((epNumTarget - 1).coerceIn(0, freshEps.lastIndex))
                                        ep?.playbackSources?.firstOrNull { it.isDirectPlayable && it.streamUrl.isNotBlank() }?.streamUrl
                                            ?: ep?.streamUrl
                                    } else {
                                        null
                                    }
                                    val candidate = matchedEpUrl?.takeIf { it.isNotBlank() }
                                        ?: freshMedia?.playbackSources?.firstOrNull { it.isDirectPlayable && it.streamUrl.isNotBlank() }?.streamUrl
                                        ?: freshMedia?.streamUrl
                                    if (!candidate.isNullOrBlank() && !candidate.equals(channel.streamUrl.trim(), ignoreCase = true)) {
                                        freshUrl = candidate
                                    }
                                }
                                if (freshUrl.isNullOrBlank()) {
                                    val parsed = com.example.data.HongniuApiService.extractDirectM3u8FromStreamOrParser(primaryUrl)
                                    if (!parsed.isNullOrBlank() && !parsed.equals(channel.streamUrl.trim(), ignoreCase = true)) {
                                        freshUrl = parsed
                                    }
                                }
                            }
                        } catch (_: Throwable) {
                        }
                        mainHandler.post {
                            val p = exoPlayer ?: return@post
                            val resolved = freshUrl
                            if (!resolved.isNullOrBlank()) {
                                channel = channel.copy(streamUrl = resolved)
                                _currentChannel.value = channel
                                useCleanDirectHttpForVod = true
                                forcedContainerMode = ForcedContainerMode.NONE
                                loadChannelStream(p, preserveVodPosition = lastKnownVodPositionMs > 5_000L)
                            } else {
                                val friendlyMsg = mapPlaybackError(error)
                                _uiState.value = PlayerUiState.Error(friendlyMsg, "${error.errorCodeName}: ${error.message ?: "Unable to connect"}")
                            }
                        }
                    }.start()
                    return
                }

                val alreadyProxied = primaryUrl.contains("/api/proxy-stream", ignoreCase = true)
                if (primaryUrl.startsWith("http", ignoreCase = true) && !alreadyProxied) {
                    val proxyRelay = NeliLocalStreamEngine.buildNeliTvProxyStreamUrl(primaryUrl)
                    if (proxyRelay.isNotBlank()) {
                        _uiState.value = PlayerUiState.Buffering
                        mainHandler.postDelayed({
                            exoPlayer?.let { p ->
                                channel = channel.copy(streamUrl = proxyRelay)
                                _currentChannel.value = channel
                                useCleanDirectHttpForVod = false
                                forcedContainerMode = ForcedContainerMode.NONE
                                loadChannelStream(p, preserveVodPosition = lastKnownVodPositionMs > 5_000L)
                            }
                        }, 300L)
                        return
                    }
                }
            }

            // Final simple retry
            if (autoReconnectAttempts < 1) {
                autoReconnectAttempts++
                _uiState.value = PlayerUiState.Buffering
                val resumePos = lastKnownVodPositionMs
                mainHandler.postDelayed({
                    exoPlayer?.let { p ->
                        if (resumePos > 0L) {
                            p.seekTo(resumePos)
                        }
                        p.prepare()
                        p.play()
                    }
                }, 350L)
                return
            }

            val friendlyMsg = mapPlaybackError(error)
            val techMsg = if (httpCode == 401 || httpCode == 403) {
                null
            } else {
                "${error.errorCodeName}: ${error.message ?: "Unable to connect"}"
            }

            _uiState.value = PlayerUiState.Error(friendlyMsg, techMsg)
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            updatePlaybackInfo()
        }
    }

    private fun formatResolutionLabel(height: Int, bitrateBps: Int): String {
        val base = when {
            height >= 1080 -> "1080p Full HD"
            height >= 720 -> "720p HD"
            height >= 480 -> "480p SD"
            height >= 360 -> "360p Saver"
            height > 0 -> "${height}p Seamless"
            else -> currentAdaptiveTier.badgeLabel
        }
        return if (bitrateBps > 0) {
            val kbps = (bitrateBps / 1000).coerceAtLeast(100)
            "$base ($kbps kbps)"
        } else {
            base
        }
    }

    private fun isLowBandoNetworkDetected(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            val downKbps = caps.linkDownstreamBandwidthKbps
            val isUnvalidatedCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            isUnvalidatedCellular || (downKbps in 1..450)
        } catch (_: Exception) {
            false
        }
    }

    private fun detectConnectionLabel(forceRefresh: Boolean = false): String {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && now - lastSystemStatusPollTimeMs < 2500L) {
            return cachedConnectionLabel
        }
        lastSystemStatusPollTimeMs = now
        cachedConnectionLabel = try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork
            val caps = net?.let { cm.getNetworkCapabilities(it) }
            when {
                caps == null -> "Low Bando / Zero-Rated Mode"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                        (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) || caps.linkDownstreamBandwidthKbps in 1..450) ->
                    "Low Bando Data Saver"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                else -> "Online"
            }
        } catch (_: Exception) {
            "Mobile Data / Wi-Fi"
        }
        return cachedConnectionLabel
    }

    /**
     * Seeds the initial bandwidth estimate with a healthy default (2.2 Mbps on Wi-Fi/4G, 450 kbps on
     * constrained Low Bando networks) so HD/SD single-variant live streams select their video track cleanly
     * without prematurely throttling down to 240p before the first frame arrives.
     */
    private fun detectInitialBitrateEstimate(): Long {
        if (isLowBandoNetworkDetected()) return 450_000L
        // Start Live TV at balanced normal quality (~950 kbps -> 480p SD) so playback starts fast
        // with loading ONLY on channel start, then native YouTube-style ABR silently climbs to
        // 720p/1080p in the background once sustained network stability (18-25s) is proven.
        if (channel.isLiveBroadcast) return 950_000L
        return 2_200_000L
    }

    /**
     * Updates the background loading or Picture-in-Picture state so ExoPlayer immediately reduces
     * CPU decoder workload, frame rate, wake locks, and UI telemetry polling during background or PiP states.
     */
    fun setBackgroundLoadingState(
        isBackgroundLoading: Boolean,
        isPictureInPicture: Boolean = false
    ): BatteryPowerProfile {
        isBackgroundLoadingActive = isBackgroundLoading
        isPictureInPictureActive = isPictureInPicture
        val profile = evaluateAndApplyBatteryAwareConfig()
        // Keep PowerManager WakeLock disabled (C.WAKE_MODE_NONE); PlayerView.keepScreenOn keeps the screen awake safely without WakeLock leaks
        exoPlayer?.setWakeMode(C.WAKE_MODE_NONE)
        if (!isBackgroundLoading || isPictureInPicture) {
            mainHandler.removeCallbacks(positionUpdateRunnable)
            mainHandler.post(positionUpdateRunnable)
        }
        return profile
    }

    /**
     * Sets the user's [BatteryOptimizationMode] policy and immediately re-evaluates ExoPlayer's
     * battery-aware track selection, frame rate cap, and CPU polling intervals.
     */
    fun setBatteryOptimizationMode(mode: BatteryOptimizationMode): BatteryPowerProfile {
        batteryOptimizationMode = mode
        return evaluateAndApplyBatteryAwareConfig()
    }

    fun cycleBatteryOptimizationMode(): BatteryOptimizationMode {
        val entries = BatteryOptimizationMode.entries
        val nextIndex = (entries.indexOf(batteryOptimizationMode) + 1) % entries.size
        val nextMode = entries[nextIndex]
        setBatteryOptimizationMode(nextMode)
        return nextMode
    }

    /**
     * Allows deterministic testing or runtime simulation of a specific [DeviceBatterySnapshot]
     * (pass `null` to return to live Android [BatteryManager]/[PowerManager] hardware queries).
     */
    fun setDeviceBatterySnapshotOverrideForTesting(snapshot: DeviceBatterySnapshot?): BatteryPowerProfile {
        manualBatterySnapshotOverride = snapshot
        if (snapshot != null) {
            isBackgroundLoadingActive = snapshot.isBackgroundLoading
            isPictureInPictureActive = snapshot.isPictureInPicture
        }
        return evaluateAndApplyBatteryAwareConfig(forceRefreshBattery = true)
    }

    /**
     * Evaluates current device battery state, charging status, OS Power Save Mode, and background/PiP
     * loading state to apply CPU-saving parameters to ExoPlayer.
     */
    fun evaluateAndApplyBatteryAwareConfig(forceRefreshBattery: Boolean = false): BatteryPowerProfile {
        val profile = resolveActiveBatteryPowerProfile(forceRefreshBattery = forceRefreshBattery)
        val disableOffscreenVideoTrack = isBackgroundLoadingActive && !isPictureInPictureActive

        if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
            evaluateAndApplyAdaptiveTrackSelection(
                estimatedBitrateBps = latestEstimatedBandwidthBps,
                forceBufferingState = _uiState.value is PlayerUiState.Buffering,
                batteryProfileOverride = profile
            )
        } else {
            // Even in manual quality modes, enforce frame rate cap and off-screen background video track disabling
            // strictly via DefaultTrackSelector so exceedVideoConstraintsIfNecessary stays enabled.
            trackSelector?.let { selector ->
                selector.setParameters(
                    selector.buildUponParameters()
                        .setMaxVideoFrameRate(profile.maxFrameRate)
                        .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                        .setExceedVideoConstraintsIfNecessary(true)
                        .setExceedRendererCapabilitiesIfNecessary(true)
                )
            }
            exoPlayer?.setWakeMode(C.WAKE_MODE_NONE)
            updatePlaybackInfo()
        }
        return profile
    }

    /**
     * Evaluates current network bandwidth, buffering state, and battery power profile to dynamically update
     * ExoPlayer's [DefaultTrackSelector] parameters for seamless, battery-aware adaptive playback.
     */
    fun evaluateAndApplyAdaptiveTrackSelection(
        estimatedBitrateBps: Long = latestEstimatedBandwidthBps,
        bufferedDurationMs: Long = exoPlayer?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0L) } ?: 0L,
        forceBufferingState: Boolean = _uiState.value is PlayerUiState.Buffering,
        rebufferCountOverride: Int = consecutiveRebufferCount,
        batteryProfileOverride: BatteryPowerProfile? = null
    ): AdaptiveQualityTier {
        latestEstimatedBandwidthBps = estimatedBitrateBps.coerceAtLeast(100_000L)
        consecutiveRebufferCount = rebufferCountOverride.coerceIn(0, 4)

        val activePowerProfile = batteryProfileOverride ?: resolveActiveBatteryPowerProfile(forceRefreshBattery = false)
        currentBatteryProfile = activePowerProfile
        val disableOffscreenVideoTrack = isBackgroundLoadingActive && !isPictureInPictureActive

        val currentNetworkMode = _playbackInfo.value.networkMode
        val isOfflineLocalFile = isPlayingLocalOfflineStream()
        val abrDecision = abrPolicyController.evaluate(
            estimatedBitrateBps = latestEstimatedBandwidthBps,
            bufferedDurationMs = bufferedDurationMs,
            isBuffering = forceBufferingState,
            consecutiveRebufferCount = consecutiveRebufferCount,
            isLive = channel.isLiveBroadcast,
            networkMode = currentNetworkMode,
            batteryPowerProfile = activePowerProfile,
            isLowBandoNetwork = isLowBandoNetworkDetected() && estimatedBitrateBps < 350_000L,
            nowMs = android.os.SystemClock.elapsedRealtime()
        )
        val resolvedTier = if (isOfflineLocalFile) {
            AdaptiveQualityTier.FULL_HD_1080P
        } else if (abrDecision.isMultiBitrateStream || abrDecision.manualOverrideActive) {
            abrDecision.targetTier
        } else {
            computeAdaptiveQualityTier(
                estimatedBitrateBps = latestEstimatedBandwidthBps,
                bufferedDurationMs = bufferedDurationMs,
                isBuffering = forceBufferingState,
                consecutiveRebufferCount = consecutiveRebufferCount,
                isLowBandoNetwork = isLowBandoNetworkDetected() && estimatedBitrateBps < 350_000L,
                batteryPowerProfile = activePowerProfile
            )
        }
        currentAdaptiveTier = resolvedTier
        activeTrackResolutionLabel = if (activePowerProfile.isCpuSavingActive) {
            "${resolvedTier.badgeLabel} • ${activePowerProfile.maxFrameRate}fps Eco"
        } else {
            resolvedTier.badgeLabel
        }

        if (currentNetworkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
            // YouTube-style Zero-Flush Native ExoPlayer ABR + Stall-Guard Ceiling Step-Down:
            // - During normal playback (consecutiveRebufferCount < 2), NEVER flush TrackSelector on
            //   transient buffering/bandwidth ticks — let AdaptiveTrackSelection switch seamlessly at
            //   segment boundaries using our shared real-time DefaultBandwidthMeter!
            // - If repeated mid-stream rebuffers occur (consecutiveRebufferCount >= 2), step down the
            //   ABR ceiling smoothly (720p -> 480p -> 240p) so streams stop freezing, and automatically
            //   lift the ceiling back to full HD once healthy buffered playback is restored.
            val batteryCapTier = if (isOfflineLocalFile) {
                AdaptiveQualityTier.FULL_HD_1080P
            } else {
                activePowerProfile.maxQualityTierCap
            }
            val effectiveCeilingTier = if (isOfflineLocalFile) {
                AdaptiveQualityTier.FULL_HD_1080P
            } else {
                resolveAutoAbrCeilingTier(batteryCapTier, consecutiveRebufferCount)
            }
            val maxW = if (isOfflineLocalFile) Int.MAX_VALUE else effectiveCeilingTier.maxWidth
            val maxH = if (isOfflineLocalFile) Int.MAX_VALUE else effectiveCeilingTier.maxHeight
            val maxBr = if (isOfflineLocalFile) Int.MAX_VALUE else effectiveCeilingTier.maxBitrateBps
            val forceLowest = if (isOfflineLocalFile) {
                false
            } else {
                activePowerProfile == BatteryPowerProfile.CRITICAL_BATTERY_SAVER ||
                    activePowerProfile == BatteryPowerProfile.BACKGROUND_LOADING_SAVER ||
                    consecutiveRebufferCount >= 4
            }
            val selectorKey = "AUTO_NATIVE_${maxW}x${maxH}_${maxBr}_${activePowerProfile.maxFrameRate}_${forceLowest}_${disableOffscreenVideoTrack}"
            if (selectorKey != lastAppliedTrackSelectorKey) {
                lastAppliedTrackSelectorKey = selectorKey
                trackSelector?.let { selector ->
                    selector.setParameters(
                        selector.buildUponParameters()
                            .setMaxVideoSize(maxW, maxH)
                            .setMaxVideoBitrate(maxBr)
                            .setMaxVideoFrameRate(activePowerProfile.maxFrameRate)
                            .setMinVideoSize(0, 0)
                            .setMinVideoBitrate(0)
                            .setForceLowestBitrate(forceLowest)
                            .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                            .setExceedVideoConstraintsIfNecessary(true)
                            .setExceedRendererCapabilitiesIfNecessary(true)
                            .setAllowVideoMixedMimeTypeAdaptiveness(true)
                            .setAllowVideoNonSeamlessAdaptiveness(true)
                            .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                            .setAllowMultipleAdaptiveSelections(true)
                    )
                }
                exoPlayer?.setWakeMode(C.WAKE_MODE_NONE)
            }
        }

        updatePlaybackInfo(
            overrideBufferedDurationMs = bufferedDurationMs,
            overrideEstimatedBitrateBps = latestEstimatedBandwidthBps
        )
        return resolvedTier
    }

    fun initializePlayer(): ExoPlayer {
        NativeLogSuppressor.suppressNonFatalNativeLogs()
        exoPlayer?.let { return it }
        // Guarantee only a single ExoPlayer holds hardware MediaCodec slots at any time
        activeControllerRef?.get()?.let { existing ->
            if (existing !== this && existing.exoPlayer != null) {
                existing.release()
            }
        }
        activeControllerRef = java.lang.ref.WeakReference(this)
        autoReconnectAttempts = 0
        codecRecoveryAttempts = 0
        wasCodecSuspendedForBackgroundOrAd = false
        hasReachedReadyForCurrentStream = false
        consecutiveRebufferCount = 0
        _uiState.value = PlayerUiState.Loading
        registerPowerBroadcastReceiverIfNeeded()
        registerNetworkRecoveryCallbackIfNeeded()
        acquireTvWifiLockIfNeeded()

        val isTvDevice = isSmartTvDevice()

        // Use SafeMedia3RenderersFactory (synchronous codec adapter without buggy API 35 LoudnessCodecController
        // and automatic software decoder preference on emulators or after hardware codec reclamation).
        val renderersFactory = SafeMedia3RenderersFactory(
            context = context,
            preferSoftwareVideoProvider = { preferSoftwareVideoDecoder }
        )

        val isOfflineLocalInitial = isPlayingLocalOfflineStream()
        val meter = getOrCreateSharedBandwidthMeter(context).also { bwMeter ->
            bwMeter.removeEventListener(bandwidthEventListener)
            bwMeter.addEventListener(mainHandler, bandwidthEventListener)
        }
        bandwidthMeter = meter
        val measuredSharedBitrate = meter.bitrateEstimate.takeIf { it > 0L }
        val initialBitrate = if (isOfflineLocalInitial) {
            detectInitialBitrateEstimate()
        } else {
            (measuredSharedBitrate ?: 450_000L).coerceIn(220_000L, 4_500_000L)
        }
        latestEstimatedBandwidthBps = initialBitrate
        val lowBandoActive = isLowBandoNetworkDetected() && initialBitrate < 350_000L
        val initialBatteryProfile = resolveActiveBatteryPowerProfile(forceRefreshBattery = true)
        val disableOffscreenVideoTrack = isBackgroundLoadingActive && !isPictureInPictureActive

        // YouTube-style AdaptiveTrackSelection: starts smoothly at measured network speed and adapts
        // seamlessly up/down at HLS & DASH segment boundaries without freezing.
        val adaptiveTrackSelectionFactory = AdaptiveTrackSelection.Factory(
            /* minDurationForQualityIncreaseMs = */ if (isTvDevice) TV_ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS else ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS,
            /* maxDurationForQualityDecreaseMs = */ if (isTvDevice) TV_ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS else ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS,
            /* minDurationToRetainAfterDiscardMs = */ if (isTvDevice) TV_ADAPTIVE_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS else ADAPTIVE_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS,
            /* bandwidthFraction = */ if (isTvDevice) TV_ADAPTIVE_BANDWIDTH_FRACTION else ADAPTIVE_BANDWIDTH_FRACTION,
            /* bufferedFractionToLiveEdgeForQualityIncrease = */ if (isTvDevice) TV_ADAPTIVE_BUFFERED_FRACTION_TO_LIVE_EDGE else ADAPTIVE_BUFFERED_FRACTION_TO_LIVE_EDGE,
            /* clock = */ Clock.DEFAULT
        )

        val initialTier = if (isOfflineLocalInitial) {
            AdaptiveQualityTier.FULL_HD_1080P
        } else {
            computeAdaptiveQualityTier(
                estimatedBitrateBps = initialBitrate,
                bufferedDurationMs = 4_000L,
                isBuffering = false,
                consecutiveRebufferCount = 0,
                isLowBandoNetwork = lowBandoActive,
                batteryPowerProfile = initialBatteryProfile
            )
        }
        currentAdaptiveTier = initialTier
        abrPolicyController.reset(initialTier = initialTier)
        activeTrackResolutionLabel = if (initialBatteryProfile.isCpuSavingActive) {
            "${initialTier.badgeLabel} • ${initialBatteryProfile.maxFrameRate}fps Eco"
        } else {
            initialTier.badgeLabel
        }

        val initialCeilingTier = if (isOfflineLocalInitial) {
            AdaptiveQualityTier.FULL_HD_1080P
        } else {
            initialBatteryProfile.maxQualityTierCap
        }
        val initialMaxW = if (isOfflineLocalInitial) Int.MAX_VALUE else initialCeilingTier.maxWidth
        val initialMaxH = if (isOfflineLocalInitial) Int.MAX_VALUE else initialCeilingTier.maxHeight
        val initialMaxBr = if (isOfflineLocalInitial) Int.MAX_VALUE else initialCeilingTier.maxBitrateBps
        val initialForceLowest = !isOfflineLocalInitial && (
            initialBatteryProfile == BatteryPowerProfile.CRITICAL_BATTERY_SAVER ||
                initialBatteryProfile == BatteryPowerProfile.BACKGROUND_LOADING_SAVER
            )
        lastAppliedTrackSelectorKey =
            "AUTO_NATIVE_${initialMaxW}x${initialMaxH}_${initialMaxBr}_${initialBatteryProfile.maxFrameRate}_${initialForceLowest}_${disableOffscreenVideoTrack}"

        val selector = DefaultTrackSelector(context, adaptiveTrackSelectionFactory).apply {
            setParameters(
                buildUponParameters()
                    .setMaxVideoSize(initialMaxW, initialMaxH)
                    .setMaxVideoBitrate(initialMaxBr)
                    .setMaxVideoFrameRate(initialBatteryProfile.maxFrameRate)
                    .setMinVideoSize(0, 0)
                    .setMinVideoBitrate(0)
                    .setForceLowestBitrate(initialForceLowest)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                    .setRendererDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                    .setAllowMultipleAdaptiveSelections(true)
                    .setPreferredAudioLanguages("sw", "swa", "kis", "en", "eng")
            )
        }
        trackSelector = selector

        val loadControl = if (isPlayingLocalOfflineStream()) {
            // Instant Local Offline LoadControl: ultra-low 100ms start / 150ms post-seek resume
            // with lean 3s–15s local disk read-ahead so seeking downloaded videos never buffers!
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 3_000,
                    /* maxBufferMs = */ 15_000,
                    /* bufferForPlaybackMs = */ 100,
                    /* bufferForPlaybackAfterRebufferMs = */ 150
                )
                .setBackBuffer(
                    /* backBufferDurationMs = */ 45_000,
                    /* retainBackBufferFromKeyframe = */ true
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else if (channel.isLiveBroadcast) {
            // Zero-Buffer Fast-Start Live TV LoadControl (Azam TV & all Live TV channels):
            // 1.2s fast start on lowest rendition + deep 12s-32s mobile (14s-36s TV) buffer cushion
            // and 3.5s post-rebuffer guard so 4-second Azam DASH/HLS segments NEVER stutter every few seconds!
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ if (isTvDevice) TV_LIVE_MIN_BUFFER_MS else MOBILE_LIVE_MIN_BUFFER_MS,
                    /* maxBufferMs = */ if (isTvDevice) TV_LIVE_MAX_BUFFER_MS else MOBILE_LIVE_MAX_BUFFER_MS,
                    /* bufferForPlaybackMs = */ if (isTvDevice) TV_LIVE_BUFFER_FOR_PLAYBACK_MS else MOBILE_LIVE_BUFFER_FOR_PLAYBACK_MS,
                    /* bufferForPlaybackAfterRebufferMs = */ if (isTvDevice) TV_LIVE_BUFFER_AFTER_REBUFFER_MS else MOBILE_LIVE_BUFFER_AFTER_REBUFFER_MS
                )
                .setBackBuffer(
                    /* backBufferDurationMs = */ 6_000,
                    /* retainBackBufferFromKeyframe = */ false
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else if (channel.isShortDramaChannel) {
            // Ultra-Fast Short TV LoadControl: ~80ms instant first-frame start + 220ms post-rebuffer resume
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ SHORT_DRAMA_MIN_BUFFER_MS,
                    /* maxBufferMs = */ SHORT_DRAMA_MAX_BUFFER_MS,
                    /* bufferForPlaybackMs = */ SHORT_DRAMA_BUFFER_FOR_PLAYBACK_MS,
                    /* bufferForPlaybackAfterRebufferMs = */ SHORT_DRAMA_BUFFER_AFTER_REBUFFER_MS
                )
                .setBackBuffer(
                    /* backBufferDurationMs = */ SHORT_DRAMA_BACK_BUFFER_MS,
                    /* retainBackBufferFromKeyframe = */ true
                )
                .setTargetBufferBytes(24 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        } else {
            // Fast-Start Anti-Stutter VOD Movies/Series LoadControl: ~350ms first-frame start on
            // lowest rendition + deep 150s forward pre-cache + 3-minute back-seek RAM cache
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 12_000,
                    /* maxBufferMs = */ 150_000,
                    /* bufferForPlaybackMs = */ 350,
                    /* bufferForPlaybackAfterRebufferMs = */ 1_500
                )
                .setBackBuffer(
                    /* backBufferDurationMs = */ 180_000,
                    /* retainBackBufferFromKeyframe = */ true
                )
                .setTargetBufferBytes(if (isTvDevice) 64 * 1024 * 1024 else 48 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }

        val mediaAudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val persistedMuted = readPersistedMute(context)
        val player = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(selector)
            .setBandwidthMeter(meter)
            .setLoadControl(loadControl)
            .setAudioAttributes(mediaAudioAttributes, /* handleAudioFocus = */ false)
            .setHandleAudioBecomingNoisy(false)
            .setWakeMode(C.WAKE_MODE_NONE)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .build()
            .apply {
                val isTv = com.example.ui.tv.NeliTvDetector.isHardwareTelevision(context) ||
                    com.example.ui.tv.NeliTvDetector.isTelevision(context)
                val isAdActive = !isTv && com.example.ads.NeliAdManager.isAdCurrentlyDisplaying.value
                volume = if (isAdActive || persistedMuted) 0.0f else 1.0f
                playWhenReady = isTv || (!isPhoneCallActiveOrRinging() && !isAdActive)
                addListener(playerListener)
            }

        val isTvNow = com.example.ui.tv.NeliTvDetector.isHardwareTelevision(context) ||
            com.example.ui.tv.NeliTvDetector.isTelevision(context)
        val effectiveMuted = persistedMuted || (!isTvNow && com.example.ads.NeliAdManager.isAdCurrentlyDisplaying.value)
        _playbackInfo.value = _playbackInfo.value.copy(
            isMuted = persistedMuted,
            volume = if (effectiveMuted) 0.0f else 1.0f
        )
        exoPlayer = player
        loadChannelStream(player, preserveVodPosition = false)
        updatePlaybackInfo()
        return player
    }

    fun getPlayer(): ExoPlayer? = exoPlayer
    fun getTrackSelector(): DefaultTrackSelector? = trackSelector

    /**
     * Seamlessly switches the active channel or episode on the existing ExoPlayer instance
     * (used by Next/Previous Episode buttons, In-Player VOD Episode Switcher, Portrait Episode Strip,
     * and Auto-Next Episode).
     */
    fun switchChannel(newChannel: LiveChannel) {
        val previousChannel = channel
        val existingPlayer = exoPlayer
        val isIdenticalActiveTarget = newChannel.id == previousChannel.id &&
            newChannel.episodeId == previousChannel.episodeId &&
            newChannel.streamUrl.trim() == previousChannel.streamUrl.trim() &&
            existingPlayer != null &&
            existingPlayer.playbackState != Player.STATE_IDLE &&
            _uiState.value !is PlayerUiState.Error
        if (isIdenticalActiveTarget) {
            return
        }
        val isSameVodRefresh = isSameVodEpisodeRefresh(previousChannel, newChannel)
        channel = newChannel
        _currentChannel.value = newChannel
        originalLiveStreamUrl = newChannel.streamUrl
        originalBackupStreamUrl = newChannel.backupStreamUrl
        cancelPendingBase44Recovery()
        cancelFastStartRenditionCap()
        com.example.data.BaynithLiveChannelsClient.stopActiveChannelAutoRenewal()
        hasRenderedFirstFrameForCurrentChannel = false
        channelLoadStartedRealtimeMs = 0L
        usedChannelsJsonBackupForChannelId = ""
        base44RecoveryAttempt = 0
        base44TicketResolvedForChannelId = ""
        activeBase44TicketExpiresAtMs = 0L
        pendingRenewedBase44Ticket = null
        isReconnectingLive = false
        lastBase44ErrorHttpCode = 0
        triedLiveFailoverUrls.clear()
        autoReconnectAttempts = 0
        liveFailoverStep = 0
        hasReachedReadyForCurrentStream = false
        consecutiveRebufferCount = 0
        abrPolicyController.reset(
            initialTier = if (isPlayingLocalOfflineStream(newChannel)) {
                AdaptiveQualityTier.FULL_HD_1080P
            } else {
                AdaptiveQualityTier.LOW_BANDO_240P
            }
        )
        bufferingEnteredAtRealtimeMs = 0L
        healthyPlaybackSinceRealtimeMs = 0L
        lastLiveObservedPositionMs = C.TIME_UNSET
        lastLivePositionProgressRealtimeMs = 0L
        consecutiveLiveStallAutoFixes = 0
        forcedContainerMode = ForcedContainerMode.NONE
        vodRecoveryTier = 0
        useCleanDirectHttpForVod = false
        hasAppliedSwahiliMovieIntroSkip = false
        if (!isSameVodRefresh) {
            lastKnownVodPositionMs = 0L
            isUserPaused = false
            adPausedForBreak = false
            wasCodecSuspendedForBackgroundOrAd = false
        }
        val activePowerProfile = resolveActiveBatteryPowerProfile(forceRefreshBattery = false)
        if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
            evaluateAndApplyAdaptiveTrackSelection(
                estimatedBitrateBps = latestEstimatedBandwidthBps,
                bufferedDurationMs = 5_000L,
                forceBufferingState = false,
                rebufferCountOverride = 0,
                batteryProfileOverride = activePowerProfile
            )
        }
        val persistedMuteNow = readPersistedMute(context)
        val initialPosMs = if (isSameVodRefresh) lastKnownVodPositionMs else 0L
        _playbackInfo.value = PlayerPlaybackInfo(
            isPlaying = false,
            isLive = newChannel.isLiveBroadcast,
            isSeekable = !newChannel.isLiveBroadcast,
            currentPosition = initialPosMs,
            bufferedPosition = initialPosMs,
            duration = C.TIME_UNSET,
            isMuted = persistedMuteNow,
            volume = if (persistedMuteNow) 0.0f else 1.0f,
            networkMode = _playbackInfo.value.networkMode,
            adaptiveQualityTier = currentAdaptiveTier,
            activeVideoResolutionLabel = activeTrackResolutionLabel,
            estimatedBandwidthKbps = (latestEstimatedBandwidthBps / 1000L).toInt().coerceAtLeast(100),
            bufferedDurationMs = 0L,
            isDynamicallyDownscaled = currentAdaptiveTier.ordinal > AdaptiveQualityTier.HD_720P.ordinal ||
                    activePowerProfile.isCpuSavingActive,
            batteryOptimizationMode = batteryOptimizationMode,
            batteryPowerProfile = activePowerProfile,
            batteryLevelPct = cachedBatterySnapshot.batteryLevelPct,
            isBatteryCharging = cachedBatterySnapshot.isCharging,
            isOsPowerSaveMode = cachedBatterySnapshot.isOsPowerSaveMode,
            isBackgroundLoadingActive = isBackgroundLoadingActive,
            isCpuSavingActive = activePowerProfile.isCpuSavingActive,
            activeMaxFrameRate = activePowerProfile.maxFrameRate,
            connectionLabel = detectConnectionLabel(),
            autoSkipNotice = if (newChannel.shouldAutoSkipSwahiliMovieIntro) {
                "Auto-skipped to 05:30 • Swahili Movie Intro Ads Skipped"
            } else null,
            activeAudioLanguage = "sw",
            preferredAudioLanguage = "sw",
            languageSwitchNotice = null,
            liveAutoFixCount = totalLiveAutoFixCount,
            isLiveAutoFixEnabled = true,
            lastAutoFixReason = lastAutoFixReasonLabel
        )
        val player = exoPlayer ?: initializePlayer()
        if (!isSameVodRefresh) {
            runCatching {
                player.stop()
                player.clearMediaItems()
                player.seekTo(0L)
                player.playWhenReady = !isPhoneCallActiveOrRinging()
            }
        }
        _uiState.value = PlayerUiState.Loading
        loadChannelStream(player, preserveVodPosition = isSameVodRefresh)
    }

    fun applyNetworkQualityMode(mode: NetworkQualityMode) {
        val activePowerProfile = resolveActiveBatteryPowerProfile(forceRefreshBattery = false)
        val disableOffscreenVideoTrack = isBackgroundLoadingActive && !isPictureInPictureActive
        val mappedTier = when (mode) {
            NetworkQualityMode.ULTRA_LOW_BANDO_SAVER -> AdaptiveQualityTier.LOW_BANDO_240P
            NetworkQualityMode.WEAK_NETWORK_SAVER -> AdaptiveQualityTier.DATA_SAVER_360P
            NetworkQualityMode.STANDARD_480P -> AdaptiveQualityTier.STANDARD_480P
            NetworkQualityMode.STRONG_NETWORK_HD -> AdaptiveQualityTier.FULL_HD_1080P
            NetworkQualityMode.AUTO_ADAPTIVE -> {
                consecutiveRebufferCount = 0
                computeAdaptiveQualityTier(
                    estimatedBitrateBps = latestEstimatedBandwidthBps.takeIf { it > 0L } ?: detectInitialBitrateEstimate(),
                    bufferedDurationMs = exoPlayer?.let { (it.bufferedPosition - it.currentPosition).coerceAtLeast(0L) } ?: 5_000L,
                    isBuffering = false,
                    consecutiveRebufferCount = 0,
                    isLowBandoNetwork = isLowBandoNetworkDetected() && latestEstimatedBandwidthBps < 350_000L,
                    batteryPowerProfile = activePowerProfile
                )
            }
        }
        currentAdaptiveTier = mappedTier
        activeTrackResolutionLabel = if (activePowerProfile.isCpuSavingActive) {
            "${mappedTier.badgeLabel} • ${activePowerProfile.maxFrameRate}fps Eco"
        } else {
            mappedTier.badgeLabel
        }

        _playbackInfo.value = _playbackInfo.value.copy(
            networkMode = mode,
            adaptiveQualityTier = mappedTier,
            activeVideoResolutionLabel = activeTrackResolutionLabel,
            isDynamicallyDownscaled = (mode == NetworkQualityMode.AUTO_ADAPTIVE &&
                    mappedTier.ordinal > AdaptiveQualityTier.HD_720P.ordinal) || activePowerProfile.isCpuSavingActive,
            batteryOptimizationMode = batteryOptimizationMode,
            batteryPowerProfile = activePowerProfile,
            batteryLevelPct = cachedBatterySnapshot.batteryLevelPct,
            isBatteryCharging = cachedBatterySnapshot.isCharging,
            isOsPowerSaveMode = cachedBatterySnapshot.isOsPowerSaveMode,
            isBackgroundLoadingActive = isBackgroundLoadingActive,
            isCpuSavingActive = activePowerProfile.isCpuSavingActive,
            activeMaxFrameRate = activePowerProfile.maxFrameRate,
            connectionLabel = detectConnectionLabel()
        )
        val selector = trackSelector ?: return
        val updatedParams = when (mode) {
            NetworkQualityMode.ULTRA_LOW_BANDO_SAVER -> {
                selector.buildUponParameters()
                    .setMaxVideoSize(426, 240)
                    .setMaxVideoBitrate(220_000)
                    .setMaxVideoFrameRate(activePowerProfile.maxFrameRate)
                    .setMinVideoSize(0, 0)
                    .setMinVideoBitrate(0)
                    .setForceLowestBitrate(true)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            }
            NetworkQualityMode.WEAK_NETWORK_SAVER -> {
                selector.buildUponParameters()
                    .setMaxVideoSize(640, 360)
                    .setMaxVideoBitrate(550_000)
                    .setMaxVideoFrameRate(activePowerProfile.maxFrameRate)
                    .setMinVideoSize(0, 0)
                    .setMinVideoBitrate(0)
                    .setForceLowestBitrate(true)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            }
            NetworkQualityMode.STANDARD_480P -> {
                selector.buildUponParameters()
                    .setMaxVideoSize(854, 480)
                    .setMaxVideoBitrate(1_100_000)
                    .setMaxVideoFrameRate(activePowerProfile.maxFrameRate)
                    .setMinVideoSize(0, 0)
                    .setMinVideoBitrate(0)
                    .setForceLowestBitrate(false)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            }
            NetworkQualityMode.AUTO_ADAPTIVE -> {
                val isOfflineLocal = isPlayingLocalOfflineStream()
                val batteryCapTier = if (isOfflineLocal) AdaptiveQualityTier.FULL_HD_1080P else activePowerProfile.maxQualityTierCap
                val maxW = if (isOfflineLocal) Int.MAX_VALUE else batteryCapTier.maxWidth
                val maxH = if (isOfflineLocal) Int.MAX_VALUE else batteryCapTier.maxHeight
                val maxBr = if (isOfflineLocal) Int.MAX_VALUE else batteryCapTier.maxBitrateBps
                val forceLow = !isOfflineLocal && (
                    activePowerProfile == BatteryPowerProfile.CRITICAL_BATTERY_SAVER ||
                        activePowerProfile == BatteryPowerProfile.BACKGROUND_LOADING_SAVER
                    )
                lastAppliedTrackSelectorKey =
                    "AUTO_NATIVE_${maxW}x${maxH}_${maxBr}_${activePowerProfile.maxFrameRate}_${forceLow}_${disableOffscreenVideoTrack}"
                selector.buildUponParameters()
                    .setMaxVideoSize(maxW, maxH)
                    .setMaxVideoBitrate(maxBr)
                    .setMaxVideoFrameRate(activePowerProfile.maxFrameRate)
                    .setMinVideoSize(0, 0)
                    .setMinVideoBitrate(0)
                    .setForceLowestBitrate(forceLow)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            }
            NetworkQualityMode.STRONG_NETWORK_HD -> {
                selector.buildUponParameters()
                    .setMaxVideoSize(1920, 1080)
                    .setMaxVideoBitrate(5_500_000)
                    .setMaxVideoFrameRate(activePowerProfile.maxFrameRate)
                    .setMinVideoSize(0, 0)
                    .setMinVideoBitrate(0)
                    .setForceLowestBitrate(false)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, disableOffscreenVideoTrack)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            }
        }
        selector.setParameters(updatedParams)
    }

    fun cycleNetworkQualityMode() {
        val next = when (_playbackInfo.value.networkMode) {
            NetworkQualityMode.AUTO_ADAPTIVE -> NetworkQualityMode.ULTRA_LOW_BANDO_SAVER
            NetworkQualityMode.ULTRA_LOW_BANDO_SAVER -> NetworkQualityMode.WEAK_NETWORK_SAVER
            NetworkQualityMode.WEAK_NETWORK_SAVER -> NetworkQualityMode.STANDARD_480P
            NetworkQualityMode.STANDARD_480P -> NetworkQualityMode.STRONG_NETWORK_HD
            NetworkQualityMode.STRONG_NETWORK_HD -> NetworkQualityMode.AUTO_ADAPTIVE
        }
        applyNetworkQualityMode(next)
    }

    fun isAdPausedForBreak(): Boolean = adPausedForBreak

    /**
     * Proactively stops decoding and releases the hardware MediaCodec surface when the player
     * goes to the background or behind a full-screen video ad, preventing Android's
     * MediaResourceManagerService from forcibly reclaiming the codec (`Released by resource manager`).
     */
    fun suspendPlaybackAndReleaseCodec() {
        wasCodecSuspendedForBackgroundOrAd = true
        exoPlayer?.let { player ->
            if (!channel.isLiveBroadcast) {
                val pos = player.currentPosition
                if (pos > 0L) {
                    lastKnownVodPositionMs = pos
                }
            }
            try {
                player.playWhenReady = false
                player.stop()
                player.clearVideoSurface()
            } catch (_: Exception) {
            }
        }
        updatePlaybackInfo()
    }

    /**
     * Cleanly re-prepares ExoPlayer after returning from background or ad break once a valid
     * video surface is attached again.
     */
    fun resumePlaybackAfterCodecSuspend() {
        wasCodecSuspendedForBackgroundOrAd = false
        if (adPausedForBreak || pausedByCallOrExternalAudio) return
        val keepPaused = !channel.isLiveBroadcast && isUserPaused
        exoPlayer?.let { player ->
            try {
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    if (!channel.isLiveBroadcast && lastKnownVodPositionMs > 0L) {
                        player.seekTo(lastKnownVodPositionMs)
                    } else if (channel.isLiveBroadcast && !channel.isMp4) {
                        player.seekToDefaultPosition()
                    }
                    player.prepare()
                } else if (channel.isLiveBroadcast && !channel.isMp4) {
                    player.seekToDefaultPosition()
                }
                player.volume = if (_playbackInfo.value.isMuted) 0f else 1f
                if (keepPaused) {
                    player.playWhenReady = false
                    player.pause()
                } else {
                    player.playWhenReady = true
                    player.play()
                }
            } catch (_: Exception) {
                loadChannelStream(player, preserveVodPosition = !channel.isLiveBroadcast)
            }
        }
        updatePlaybackInfo()
    }

    fun pauseForAdBreak() {
        adPausedForBreak = true
        exoPlayer?.let { player ->
            player.volume = 0f
        }
        // Release hardware MediaCodec while full-screen AdActivity is displaying so video ads never reclaim it
        suspendPlaybackAndReleaseCodec()
    }

    fun resumeVodFromPreRoll() {
        adPausedForBreak = false
        wasCodecSuspendedForBackgroundOrAd = false
        val keepPaused = !channel.isLiveBroadcast && isUserPaused
        exoPlayer?.let { player ->
            if (!pausedByCallOrExternalAudio) {
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    if (!channel.isLiveBroadcast && lastKnownVodPositionMs > 0L) {
                        player.seekTo(lastKnownVodPositionMs)
                    }
                    player.prepare()
                }
                player.volume = if (_playbackInfo.value.isMuted) 0f else 1f
                if (keepPaused) {
                    player.playWhenReady = false
                    player.pause()
                } else {
                    player.playWhenReady = true
                    player.play()
                }
            }
        }
    }

    fun captureExactVodPositionMs(): Long {
        return exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: lastKnownVodPositionMs.coerceAtLeast(0L)
    }

    fun resumeVodAtExactPosition(savedPosMs: Long) {
        adPausedForBreak = false
        wasCodecSuspendedForBackgroundOrAd = false
        val keepPaused = !channel.isLiveBroadcast && isUserPaused
        if (savedPosMs > 0L) {
            lastKnownVodPositionMs = savedPosMs
        }
        exoPlayer?.let { player ->
            if (savedPosMs > 0L) {
                player.seekTo(savedPosMs)
            }
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                player.prepare()
            }
            if (!pausedByCallOrExternalAudio) {
                player.volume = if (_playbackInfo.value.isMuted) 0f else 1f
                if (keepPaused) {
                    player.playWhenReady = false
                    player.pause()
                } else {
                    player.playWhenReady = true
                    player.play()
                }
            }
        }
    }

    fun reconnectLiveEdgeBehind(behindEdgeMs: Long = 30_000L) {
        adPausedForBreak = false
        wasCodecSuspendedForBackgroundOrAd = false
        exoPlayer?.let { player ->
            if (!pausedByCallOrExternalAudio) {
                player.volume = if (_playbackInfo.value.isMuted) 0f else 1f
            }
        }
        syncToLiveEdge(reason = "ad_break_live_edge_reconnect_${behindEdgeMs}ms")
    }

    /**
     * Ensures Live TV playback jumps directly to the current live broadcast edge without rewinding,
     * and recovers immediately if ExoPlayer was in IDLE, ENDED, or a frozen segment state.
     */
    fun syncToLiveEdge(reason: String = "manual_or_auto_live_edge_sync") {
        if (!isPhoneCallActiveOrRinging()) {
            pausedByCallOrExternalAudio = false
            pausedSpecificallyByPhoneCall = false
        }
        exoPlayer?.let { player ->
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                player.prepare()
            }
            if (player.isCurrentMediaItemLive || (channel.isLiveBroadcast && !channel.isMp4)) {
                player.seekToDefaultPosition()
            }
            player.playWhenReady = true
            player.play()
            lastLivePositionProgressRealtimeMs = android.os.SystemClock.elapsedRealtime()
            lastLiveObservedPositionMs = player.currentPosition
        }
    }

    /**
     * Automatic Live Stream Freeze / Stall Watchdog & Auto-Fix Engine:
     * Detects when a Live TV stream freezes or gets stuck (e.g. playback position stops advancing,
     * prolonged buffering stall, paused while ready, or idle/ended state) and automatically executes
     * [triggerLiveStreamAutoFix] (which invokes [syncToLiveEdge] + adaptive track step-down + media
     * source reload if needed) so the user NEVER has to manually press the bottom
     * "LIVE STREAM • CONTINUOUS REAL-TIME PLAYBACK" button.
     */
    fun checkAndAutoFixLiveStreamStall(
        currentPositionMs: Long? = null,
        playbackState: Int? = null,
        isPlaying: Boolean? = null,
        elapsedRealtimeMs: Long = android.os.SystemClock.elapsedRealtime()
    ): Boolean {
        if (!channel.isLiveBroadcast || pausedByCallOrExternalAudio || isBackgroundLoadingActive) {
            return false
        }
        val player = exoPlayer
        val pos = currentPositionMs ?: player?.currentPosition ?: 0L
        val state = playbackState ?: player?.playbackState ?: Player.STATE_READY
        val playing = isPlaying ?: (player?.isPlaying == true)

        if (lastLivePositionProgressRealtimeMs == 0L) {
            lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
            lastLiveObservedPositionMs = pos
        }

        val positionDeltaMs = if (lastLiveObservedPositionMs == C.TIME_UNSET) {
            0L
        } else {
            kotlin.math.abs(pos - lastLiveObservedPositionMs)
        }

        val isManagedBase44 = com.example.data.BaynithLiveChannelsClient.isManagedNativeBase44Channel(channel)

        // If playback is active in STATE_READY AND the playback position is actually advancing
        // (and first frame rendered for managed streams), the stream is healthy.
        if (playing &&
            state == Player.STATE_READY &&
            positionDeltaMs > 0L &&
            (!isManagedBase44 || hasRenderedFirstFrameForCurrentChannel)
        ) {
            lastLiveObservedPositionMs = pos
            lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
            consecutiveLiveStallAutoFixes = 0
            return false
        }

        // Do not tear down/reload an in-flight stream while Wi-Fi is momentarily offline;
        // NetworkCallback.onAvailable() will immediately resume once the TV Wi-Fi returns.
        if (!isDeviceCurrentlyOnline) {
            return false
        }

        val stalledDurationMs = (elapsedRealtimeMs - lastLivePositionProgressRealtimeMs).coerceAtLeast(0L)

        val baynithEnabled = com.example.data.BaynithLiveChannelsClient.BAYNITH_SERVER_ENABLED
        // Pre-first-frame black-screen / stuck-startup watchdog:
        // - When Baynith server is enabled: after 5s with no first frame, test &fresh=1 then fail over to channels.json backup.
        // - When channels.json is primary (!baynithEnabled): give ExoPlayer a full 14s window to fetch MPD + init + first 4s DASH
        //   segment without tearing down in-flight downloads every 5s. If STATE_READY is playing for 6s with a black screen, switch
        //   to software video decoding once; after 2 recovery attempts surface a clean retryable Error instead of hanging at 96%.
        if (isManagedBase44 && !hasRenderedFirstFrameForCurrentChannel) {
            val waitedForFirstFrameMs = if (channelLoadStartedRealtimeMs > 0L) {
                (elapsedRealtimeMs - channelLoadStartedRealtimeMs).coerceAtLeast(0L)
            } else {
                stalledDurationMs
            }
            if (baynithEnabled) {
                if (waitedForFirstFrameMs < 5_000L) {
                    return false
                }
                val canRecoverPreFrame = lastLiveAutoFixRealtimeMs == 0L ||
                    (elapsedRealtimeMs - lastLiveAutoFixRealtimeMs >= 4_500L)
                if (!canRecoverPreFrame) {
                    return false
                }
                lastLiveAutoFixRealtimeMs = elapsedRealtimeMs
                lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
                channelLoadStartedRealtimeMs = elapsedRealtimeMs
                if (base44RecoveryAttempt == 0) {
                    return scheduleBase44SilentRenewalAndReload(
                        reason = "black_screen_no_first_frame_5s",
                        forceFreshTicket = true
                    )
                }
                if (tryFailoverToChannelsJsonBackup(reason = "black_screen_channels_json_backup")) {
                    return true
                }
                return scheduleBase44SilentRenewalAndReload(
                    reason = "black_screen_retry",
                    forceFreshTicket = true
                )
            } else {
                val blackReadyStall = state == Player.STATE_READY && playing && waitedForFirstFrameMs >= 5_500L
                val mobileTimeoutMs = if (isSmartTvDevice()) 13_000L else 9_500L
                val bufferingTimeout = waitedForFirstFrameMs >= mobileTimeoutMs
                if (!blackReadyStall && !bufferingTimeout) {
                    return false
                }
                val canRecoverPreFrame = lastLiveAutoFixRealtimeMs == 0L ||
                    (elapsedRealtimeMs - lastLiveAutoFixRealtimeMs >= 8_000L)
                if (!canRecoverPreFrame) {
                    return false
                }
                lastLiveAutoFixRealtimeMs = elapsedRealtimeMs
                lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
                channelLoadStartedRealtimeMs = elapsedRealtimeMs
                if (blackReadyStall && !preferSoftwareVideoDecoder) {
                    preferSoftwareVideoDecoder = true
                    lastAutoFixReasonLabel = "Optimizing video decoder..."
                    updatePlaybackInfo()
                    exoPlayer?.let { loadChannelStream(it, preserveVodPosition = false) }
                    return true
                }
                if (base44RecoveryAttempt < 1) {
                    lastAutoFixReasonLabel = "Refreshing live stream..."
                    updatePlaybackInfo()
                    return scheduleBase44SilentRenewalAndReload(
                        reason = "channels_json_initial_stall",
                        forceFreshTicket = true
                    )
                }
                if (consecutiveLiveStallAutoFixes < 2) {
                    base44TicketResolvedForChannelId = ""
                    lastAutoFixReasonLabel = "Switching to faster stream..."
                    return triggerLiveStreamAutoFix(
                        reason = "live_buffering_stall_failover",
                        elapsedRealtimeMs = elapsedRealtimeMs
                    )
                }
                isReconnectingLive = false
                updatePlaybackInfo()
                exoPlayer?.stop()
                _uiState.value = PlayerUiState.Error(
                    userFriendlyMessage = "Chaneli imechelewa kufunguka. Hakikisha mtandao wako upo sawa kisha bonyeza Jaribu Tena.",
                    technicalDetail = null
                )
                return true
            }
        }

        val isTvDeviceNow = isSmartTvDevice()
        val effectiveBufferingThresholdMs = when {
            isManagedBase44 && baynithEnabled -> LIVE_STREAM_STALL_AUTO_FIX_THRESHOLD_MS // ~6s post-first-frame stall threshold
            hasReachedReadyForCurrentStream -> if (isTvDeviceNow) 14_000L else 10_000L
            else -> if (isTvDeviceNow) 16_000L else 14_000L
        }
        // Universal Live TV Unexpected-Pause Auto-Resume (applies to ALL live channels: TBC, FTA, HLS, DASH):
        // If Live TV drops into paused STATE_READY without a phone call, immediately sync to live edge & resume
        // so the user NEVER has to double-tap to unpause!
        if (state == Player.STATE_READY && !playing && !isPhoneCallActiveOrRinging() && stalledDurationMs >= 1_800L) {
            val canResumeNow = lastLiveAutoFixRealtimeMs == 0L ||
                (elapsedRealtimeMs - lastLiveAutoFixRealtimeMs >= 2_500L)
            if (canResumeNow) {
                lastLiveAutoFixRealtimeMs = elapsedRealtimeMs
                lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
                syncToLiveEdge(reason = "live_unexpected_pause_autoresume")
                return true
            }
            return false
        }

        val stallReason = when {
            state == Player.STATE_IDLE || state == Player.STATE_ENDED ->
                "live_state_idle_or_ended"
            state == Player.STATE_READY && playing && positionDeltaMs == 0L && stalledDurationMs >= 6_500L ->
                "live_ready_position_frozen_${stalledDurationMs}ms"
            state == Player.STATE_BUFFERING && stalledDurationMs >= effectiveBufferingThresholdMs ->
                "live_buffering_stall_${stalledDurationMs}ms"
            else -> null
        } ?: return false

        val canRunAutoFixNow = lastLiveAutoFixRealtimeMs == 0L ||
            (elapsedRealtimeMs - lastLiveAutoFixRealtimeMs >= LIVE_STREAM_AUTO_FIX_COOLDOWN_MS)
        if (!canRunAutoFixNow) {
            return false
        }

        if (isManagedBase44 && hasRenderedFirstFrameForCurrentChannel) {
            lastLiveAutoFixRealtimeMs = elapsedRealtimeMs
            lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
            return scheduleBase44SilentRenewalAndReload(reason = stallReason)
        }

        return triggerLiveStreamAutoFix(reason = stallReason, elapsedRealtimeMs = elapsedRealtimeMs)
    }

    /**
     * Immediately unfreezes a stuck Live TV stream by automatically running the live-edge recovery
     * ([syncToLiveEdge]), stepping down adaptive bitrate if needed, and reloading the live manifest
     * if repeated stalls occur.
     */
    fun triggerLiveStreamAutoFix(
        reason: String = "auto_fix_live_stall",
        elapsedRealtimeMs: Long = android.os.SystemClock.elapsedRealtime()
    ): Boolean {
        if (!channel.isLiveBroadcast) return false
        lastLiveAutoFixRealtimeMs = elapsedRealtimeMs
        lastLivePositionProgressRealtimeMs = elapsedRealtimeMs
        consecutiveLiveStallAutoFixes = (consecutiveLiveStallAutoFixes + 1).coerceAtMost(6)
        totalLiveAutoFixCount++
        lastAutoFixReasonLabel = reason

        if (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE) {
            consecutiveRebufferCount = (consecutiveRebufferCount + 1).coerceAtMost(4)
            evaluateAndApplyAdaptiveTrackSelection(forceBufferingState = true)
        }

        val player = exoPlayer
        if (player != null) {
            // Never call seekToDefaultPosition() repeatedly before initial playback has ever reached READY,
            // as doing so aborts in-flight DASH/HLS segment downloads and traps the player in a loading loop.
            val shouldEscalateReload = (!hasReachedReadyForCurrentStream && reason.startsWith("live_buffering_stall")) ||
                consecutiveLiveStallAutoFixes >= 3
            if (shouldEscalateReload) {
                if (!hasReachedReadyForCurrentStream && consecutiveLiveStallAutoFixes >= 4) {
                    // Already tried initial recovery + backup failover without reaching READY -> surface clear retryable error
                    consecutiveLiveStallAutoFixes = 0
                    player.stop()
                    _uiState.value = PlayerUiState.Error(
                        userFriendlyMessage = "Kuna shida ya mtandao au seva ya chaneli kwa sasa. Bonyeza Jaribu Tena.",
                        technicalDetail = null
                    )
                    return true
                }
                if (hasReachedReadyForCurrentStream) {
                    consecutiveLiveStallAutoFixes = 0
                }
                val currentCh = channel
                val backupMatch = com.example.data.ChannelRepository.findBackupChannelFor(currentCh)
                val distinctBackup = currentCh.allBackupStreamUrls
                    .firstOrNull {
                        it != currentCh.streamUrl &&
                            it !in triedLiveFailoverUrls &&
                            com.example.data.ChannelRepository.isCompatibleBackupStreamForChannel(currentCh, it)
                    }
                    ?: currentCh.backupStreamUrl.trim()
                        .ifBlank { backupMatch?.streamUrl.orEmpty().trim() }
                        .ifBlank { backupMatch?.backupStreamUrl.orEmpty().trim() }
                        .takeIf {
                            it.isNotBlank() &&
                                it != currentCh.streamUrl &&
                                com.example.data.ChannelRepository.isCompatibleBackupStreamForChannel(currentCh, it)
                        }
                if (distinctBackup != null) {
                    val oldPrimary = currentCh.streamUrl
                    triedLiveFailoverUrls.add(oldPrimary)
                    channel = currentCh.copy(
                        streamUrl = distinctBackup,
                        backupStreamUrl = oldPrimary
                    )
                    _currentChannel.value = channel
                }
                if (channel.isAzamPriority ||
                    channel.streamUrl.contains("azamtvltd.co.tz", ignoreCase = true) ||
                    channel.streamUrl.contains("cdntoken=", ignoreCase = true) ||
                    com.example.data.AzamResolverRepository.findResolverItemForChannel(channel) != null
                ) {
                    Thread {
                        try {
                            kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                                com.example.data.AzamResolverRepository.syncResolver(forceRefresh = true)
                            }
                        } catch (_: Exception) {
                        }
                        try {
                            TokenManager.renewCdnKeysAndChannelsBlocking(
                                failedChannel = channel,
                                httpStatusCode = 429,
                                switchProvider = true,
                                includeBackupChannelsSync = false
                            )
                        } catch (_: Exception) {
                        }
                        mainHandler.post {
                            exoPlayer?.let { p ->
                                channel = com.example.data.AzamResolverRepository
                                    .overlayManagedAzamChannels(listOf(channel))
                                    .firstOrNull() ?: channel
                                _currentChannel.value = channel
                                loadChannelStream(p, preserveVodPosition = false)
                            }
                        }
                    }.start()
                } else {
                    loadChannelStream(player, preserveVodPosition = false)
                }
            } else {
                syncToLiveEdge(reason = reason)
            }
            lastLiveObservedPositionMs = player.currentPosition
        }

        _playbackInfo.value = _playbackInfo.value.copy(
            liveAutoFixCount = totalLiveAutoFixCount,
            isLiveAutoFixEnabled = true,
            lastAutoFixReason = reason
        )
        return true
    }

    private fun isPlayingLocalOfflineStream(targetChannel: LiveChannel = channel): Boolean {
        val rawUrl = targetChannel.streamUrl.trim()
        if (rawUrl.startsWith("file:", ignoreCase = true) || rawUrl.startsWith("/")) {
            return true
        }
        // Live TV broadcasts are never local offline files; avoid any disk I/O on the main thread
        if (targetChannel.isLiveBroadcast && !targetChannel.id.startsWith("dl_")) {
            return false
        }
        val cacheKey = "${targetChannel.id}|${targetChannel.episodeId}|$rawUrl"
        if (cacheKey == cachedOfflineStreamChannelId) {
            return cachedIsLocalOfflineStream
        }
        val lookupId = targetChannel.episodeId.ifBlank { targetChannel.id }
        val resolved = com.example.data.OfflineDownloadManager.resolveLocalOfflineUriIfPresent(
            context = context,
            rawId = lookupId,
            fallbackStreamUrl = rawUrl
        )
        val isLocal = resolved.startsWith("file:", ignoreCase = true) || resolved.startsWith("/")
        cachedOfflineStreamChannelId = cacheKey
        cachedIsLocalOfflineStream = isLocal
        return isLocal
    }

    @Volatile
    private var streamZoneMintAttemptedForChannelId: String = ""

    private val streamZoneWidevineRenewalRunnable = Runnable {
        val currentCh = channel
        if (!currentCh.isLiveBroadcast || !currentCh.isWidevine) return@Runnable
        Thread({
            val res = com.example.data.StreamZoneBackendClient.mintAfrozstreamPlaybackSync(
                channel = currentCh,
                forceRefresh = true
            )
            if (res is com.example.data.StreamZoneBackendClient.MintResult.Success) {
                val p = res.playback
                mainHandler.post {
                    val activePlayer = exoPlayer ?: return@post
                    if (channel.id != currentCh.id) return@post
                    channel = channel.copy(
                        streamUrl = p.mpdUrl,
                        streamFormat = "dash",
                        encryptionType = "widevine",
                        widevineLicenseUrl = p.widevineLicenseServer,
                        widevineAuthToken = p.authXmlToken
                    )
                    _currentChannel.value = channel
                    scheduleStreamZoneWidevineRenewal(p)
                    loadChannelStream(activePlayer, preserveVodPosition = false)
                }
            }
        }, "NeliStreamZoneRenew").start()
    }

    private fun scheduleStreamZoneWidevineRenewal(
        playback: com.example.data.StreamZoneBackendClient.MintedWidevinePlayback
    ) {
        mainHandler.removeCallbacks(streamZoneWidevineRenewalRunnable)
        mainHandler.postDelayed(streamZoneWidevineRenewalRunnable, playback.renewalDelayMs())
    }

    private fun cancelPendingBase44Recovery() {
        base44PendingRecoveryRunnable?.let { mainHandler.removeCallbacks(it) }
        base44PendingRecoveryRunnable = null
    }

    private fun cancelFastStartRenditionCap() {
        liftFastStartRenditionCapRunnable?.let { mainHandler.removeCallbacks(it) }
        liftFastStartRenditionCapRunnable = null
    }

    /**
     * Zero-Flush Fast-Start ("Chap") for Azam TV, all Live TV channels, and online Movies/Series:
     * Rather than mutating `DefaultTrackSelector.setParameters(...)` mid-stream (which flushes
     * ExoPlayer's decoded buffer and triggers repeated 1-second loading loops on Android TV),
     * fast-start is handled natively by `DefaultBandwidthMeter(initialBitrate = 220_000L)` +
     * `AdaptiveTrackSelection`. Segment #1 automatically starts on the lowest 240p/360p rendition
     * and climbs seamlessly to 480p/720p/1080p HD at segment boundaries with ZERO buffer flush.
     */
    private fun applyFastStartLowRenditionCap() {
        cancelFastStartRenditionCap()
    }

    private fun formatBase44ErrorMessage(httpCode: Int): String {
        return when (httpCode) {
            404 -> "Channel stream not found (404). Tap Retry to fetch a fresh stream."
            403 -> "Stream access denied (403). Tap Retry to refresh your ticket."
            502, 503, 504 -> "Streaming server is temporarily unavailable ($httpCode). Tap Retry."
            else -> "Stream unavailable. Tap Retry to reconnect."
        }
    }

    /**
     * Re-calls `/api/v1/live/play&channel=<ID>` every `renew_after` seconds in the background
     * ONLY for the currently watched channel.
     *
     * CRITICAL: NEVER interrupts active playback — keeps playing smoothly and stores the fresh
     * ticket in RAM (`pendingRenewedBase44Ticket`). The manifest is ONLY swapped if playback
     * actually breaks (error, stall > 6s, or HTTP 4xx/5xx).
     */
    private fun startBase44ActiveRenewalForCurrentChannel() {
        val watchedChannel = channel
        if (!watchedChannel.isLiveBroadcast || !com.example.data.BaynithLiveChannelsClient.isManagedNativeBase44Channel(watchedChannel)) {
            return
        }
        com.example.data.BaynithLiveChannelsClient.startActiveChannelAutoRenewal(watchedChannel) { freshTicket ->
            mainHandler.post {
                if (channel.id != watchedChannel.id) return@post
                pendingRenewedBase44Ticket = freshTicket
                activeBase44TicketExpiresAtMs = freshTicket.expiresAtMs
            }
        }
    }

    /**
     * Fails over automatically to the matching entry in bundled `channels.json` if Baynith TV
     * fails to resolve or fails/stalls with a black screen after testing.
     */
    private fun tryFailoverToChannelsJsonBackup(reason: String): Boolean {
        val activePlayer = exoPlayer ?: return false
        if (usedChannelsJsonBackupForChannelId == channel.id) {
            return false
        }
        val backupTicket = com.example.data.BaynithLiveChannelsClient.getChannelsJsonBackupTicket(channel)
            ?: return false
        usedChannelsJsonBackupForChannelId = channel.id
        cancelPendingBase44Recovery()
        pendingRenewedBase44Ticket = null
        hasRenderedFirstFrameForCurrentChannel = false
        channelLoadStartedRealtimeMs = android.os.SystemClock.elapsedRealtime()
        isReconnectingLive = true
        lastAutoFixReasonLabel = reason
        _uiState.value = PlayerUiState.Buffering
        updatePlaybackInfo()

        val applied = backupTicket.applyTo(channel)
        channel = applied
        _currentChannel.value = applied
        activeBase44TicketExpiresAtMs = backupTicket.expiresAtMs
        base44TicketResolvedForChannelId = applied.id
        loadChannelStream(activePlayer, preserveVodPosition = false)
        return true
    }

    /**
     * Player-side silent recovery when playback actually breaks (error, stall > 6s, or 4xx/5xx):
     * - Shows small "Reconnecting…" overlay (`isReconnecting = true`), hides on success.
     * - Attempt 1: uses any already-renewed background ticket in RAM (0ms swap!) or resolves live.
     * - On a failed swap, retries with `&fresh=1` appended to force a brand-new server ticket.
     * - If Baynith TV still fails after testing, automatically fails over to bundled `channels.json` backup!
     */
    private fun scheduleBase44SilentRenewalAndReload(
        reason: String,
        forceFreshTicket: Boolean = false
    ): Boolean {
        // After 2 failed Baynith TV attempts (initial + &fresh=1), fail over immediately to channels.json backup!
        if (base44RecoveryAttempt >= 2 && usedChannelsJsonBackupForChannelId != channel.id) {
            if (tryFailoverToChannelsJsonBackup(reason = "${reason}_backup_server")) {
                return true
            }
        }
        if (base44RecoveryAttempt >= BASE44_RECOVERY_BACKOFF_MS.size) {
            return tryFailoverToChannelsJsonBackup(reason = "${reason}_backup_exhausted")
        }
        val attemptIdx = base44RecoveryAttempt
        val useFreshParam = forceFreshTicket || attemptIdx >= 1
        // Attempt 1 with a pre-renewed RAM ticket swaps immediately (0ms); otherwise gentle backoff
        val preRenewed = pendingRenewedBase44Ticket?.takeIf {
            !useFreshParam && it.isStillValid() && !it.streamUrl.equals(channel.streamUrl, ignoreCase = false)
        }
        val delayMs = if (preRenewed != null) 0L else if (attemptIdx == 0) 350L else BASE44_RECOVERY_BACKOFF_MS[attemptIdx - 1]
        base44RecoveryAttempt++
        cancelPendingBase44Recovery()
        isReconnectingLive = true
        lastAutoFixReasonLabel = "${reason}_attempt_${base44RecoveryAttempt}"
        _uiState.value = PlayerUiState.Buffering
        updatePlaybackInfo()

        val targetChannel = channel
        val runnable = Runnable {
            if (exoPlayer == null || channel.id != targetChannel.id) return@Runnable

            // Fast path: swap to already-renewed RAM ticket without waiting on a network round-trip
            if (preRenewed != null) {
                pendingRenewedBase44Ticket = null
                val activePlayer = exoPlayer ?: return@Runnable
                val updated = preRenewed.applyTo(channel)
                channel = updated
                _currentChannel.value = updated
                activeBase44TicketExpiresAtMs = preRenewed.expiresAtMs
                base44TicketResolvedForChannelId = updated.id
                loadChannelStream(activePlayer, preserveVodPosition = false)
                return@Runnable
            }

            Thread({
                val result = runCatching {
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.data.BaynithLiveChannelsClient.resolvePlaybackTicketDetailed(
                            channel = targetChannel,
                            forceRefresh = true,
                            freshTicket = useFreshParam
                        )
                    }
                }.getOrElse {
                    com.example.data.BaynithLiveChannelsClient.TicketResolveResult(null, 0, it.message)
                }

                mainHandler.post {
                    val activePlayer = exoPlayer ?: return@post
                    if (channel.id != targetChannel.id) return@post
                    if (result.lastHttpCode > 0) {
                        lastBase44ErrorHttpCode = result.lastHttpCode
                    }
                    val freshTicket = result.ticket
                    if (freshTicket != null && freshTicket.isStillValid()) {
                        pendingRenewedBase44Ticket = null
                        val updated = freshTicket.applyTo(channel)
                        channel = updated
                        _currentChannel.value = updated
                        activeBase44TicketExpiresAtMs = freshTicket.expiresAtMs
                        base44TicketResolvedForChannelId = updated.id
                        startBase44ActiveRenewalForCurrentChannel()
                        loadChannelStream(activePlayer, preserveVodPosition = false)
                    } else if (tryFailoverToChannelsJsonBackup(reason = "base44_unreachable_backup")) {
                        // Automatically switched to channels.json backup server
                    } else if (base44RecoveryAttempt < BASE44_RECOVERY_BACKOFF_MS.size) {
                        scheduleBase44SilentRenewalAndReload(
                            reason = "retry_fresh_ticket",
                            forceFreshTicket = true
                        )
                    } else {
                        isReconnectingLive = false
                        updatePlaybackInfo()
                        _uiState.value = PlayerUiState.Error(
                            userFriendlyMessage = formatBase44ErrorMessage(lastBase44ErrorHttpCode),
                            technicalDetail = null
                        )
                    }
                }
            }, "NeliBase44Renew").start()
        }
        base44PendingRecoveryRunnable = runnable
        if (delayMs <= 0L) {
            mainHandler.post(runnable)
        } else {
            mainHandler.postDelayed(runnable, delayMs)
        }
        return true
    }

    private fun isUnresolvedBase44PlayEndpoint(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return true
        return trimmed.contains("/api/v1/live/play", ignoreCase = true) ||
            trimmed.contains("/api/channels/", ignoreCase = true)
    }

    private fun loadChannelStream(player: ExoPlayer, preserveVodPosition: Boolean = false) {
        try {
            // Cleanly cancel any prior player load before setting the new stream
            player.stop()
            player.clearMediaItems()

            // While Baynith server is blocked, never allow stale baynith-tv.base44.app embed/stream URLs;
            // immediately resolve through the primary channels.json stream resolver instead.
            if (channel.isLiveBroadcast && !com.example.data.BaynithLiveChannelsClient.BAYNITH_SERVER_ENABLED) {
                com.example.data.ChannelsJsonStreamResolver.ensureLoaded(context)
                val hasBlockedBaynith = channel.streamUrl.contains("baynith-tv.base44.app", ignoreCase = true) ||
                    channel.embedUrl.contains("baynith-tv.base44.app", ignoreCase = true)
                val primaryJsonTicket = com.example.data.ChannelsJsonStreamResolver.getInstantTicket(channel)
                if (primaryJsonTicket != null && (hasBlockedBaynith || base44TicketResolvedForChannelId != channel.id)) {
                    val applied = primaryJsonTicket.applyTo(channel)
                    channel = applied
                    _currentChannel.value = applied
                    activeBase44TicketExpiresAtMs = primaryJsonTicket.expiresAtMs
                    base44TicketResolvedForChannelId = applied.id
                    applyFastStartLowRenditionCap()
                } else if (hasBlockedBaynith) {
                    _uiState.value = PlayerUiState.Error(
                        userFriendlyMessage = "Chaneli hii haipo kwenye channels.json kwa sasa (seva ya Baynith imefungwa).",
                        technicalDetail = null
                    )
                    return
                }
            }

            // Embedded WebView players handle ONLY genuinely embed-only third-party channels;
            // Azam TV & channels.json live channels play natively in this single persistent ExoPlayer.
            if (channel.isEmbedded) {
                player.playWhenReady = false
                _uiState.value = PlayerUiState.Ready
                return
            }

            // Base44 Live TV Runtime Resolution (always resolved at runtime so source changes need zero app updates)
            val isManagedBase44Live = channel.isLiveBroadcast &&
                com.example.data.BaynithLiveChannelsClient.isManagedNativeBase44Channel(channel)
            if (isManagedBase44Live) {
                val needsRuntimeResolve = isUnresolvedBase44PlayEndpoint(channel.streamUrl) ||
                    base44TicketResolvedForChannelId != channel.id

                if (needsRuntimeResolve) {
                    // 0ms INSTANT LAUNCH: if prewarmPriorityChannelsAsync() already warmed a fresh session
                    // RAM ticket for this channel, start ExoPlayer immediately in 0ms!
                    val warmTicket = com.example.data.BaynithLiveChannelsClient.getCachedFreshTicket(channel)
                    if (warmTicket != null && warmTicket.isFreshAndUsable()) {
                        pendingRenewedBase44Ticket = null
                        val applied = warmTicket.applyTo(channel)
                        channel = applied
                        _currentChannel.value = applied
                        activeBase44TicketExpiresAtMs = warmTicket.expiresAtMs
                        base44TicketResolvedForChannelId = applied.id
                        startBase44ActiveRenewalForCurrentChannel()
                        applyFastStartLowRenditionCap()
                        // If warm ticket is > 60s old, silently refresh a brand-new ticket into RAM in background
                        if ((System.currentTimeMillis() - warmTicket.fetchedAtMs) > 60_000L) {
                            val refreshTarget = applied
                            Thread({
                                runCatching {
                                    val fresh = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                                        com.example.data.BaynithLiveChannelsClient.resolvePlaybackTicket(
                                            channel = refreshTarget,
                                            forceRefresh = true,
                                            freshTicket = false
                                        )
                                    }
                                    if (fresh != null && fresh.isStillValid()) {
                                        mainHandler.post {
                                            if (channel.id == refreshTarget.id) {
                                                pendingRenewedBase44Ticket = fresh
                                            }
                                        }
                                    }
                                }
                            }, "NeliBase44BgWarm").start()
                        }
                    } else {
                        val targetChannel = channel
                        _uiState.value = PlayerUiState.Loading
                        Thread({
                            val result = runCatching {
                                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                                    com.example.data.BaynithLiveChannelsClient.resolvePlaybackTicketDetailed(
                                        channel = targetChannel,
                                        forceRefresh = true,
                                        freshTicket = false
                                    )
                                }
                            }.getOrElse {
                                com.example.data.BaynithLiveChannelsClient.TicketResolveResult(null, 0, it.message)
                            }

                            mainHandler.post {
                                val activePlayer = exoPlayer ?: return@post
                                if (channel.id != targetChannel.id) return@post
                                if (result.lastHttpCode > 0) {
                                    lastBase44ErrorHttpCode = result.lastHttpCode
                                }
                                val fetchedTicket = result.ticket
                                if (fetchedTicket != null && fetchedTicket.isStillValid()) {
                                    pendingRenewedBase44Ticket = null
                                    val applied = fetchedTicket.applyTo(channel)
                                    channel = applied
                                    _currentChannel.value = applied
                                    activeBase44TicketExpiresAtMs = fetchedTicket.expiresAtMs
                                    base44TicketResolvedForChannelId = applied.id
                                    startBase44ActiveRenewalForCurrentChannel()
                                    loadChannelStream(activePlayer, preserveVodPosition = false)
                                } else if (tryFailoverToChannelsJsonBackup(reason = "initial_resolve_backup")) {
                                    // Immediately failed over to channels.json backup server
                                } else if (!scheduleBase44SilentRenewalAndReload(
                                        reason = "initial_ticket_lookup",
                                        forceFreshTicket = true
                                    )
                                ) {
                                    isReconnectingLive = false
                                    updatePlaybackInfo()
                                    _uiState.value = PlayerUiState.Error(
                                        userFriendlyMessage = formatBase44ErrorMessage(lastBase44ErrorHttpCode),
                                        technicalDetail = null
                                    )
                                }
                            }
                        }, "NeliBase44Resolve").start()
                        return
                    }
                } else {
                    startBase44ActiveRenewalForCurrentChannel()
                    applyFastStartLowRenditionCap()
                }
            }

            // StreamZone afrozstream Widevine minting for Azam DASH channels when a StreamZone viewer session is active.
            // Without a viewer session, skip the unauthenticated 401 round-trip so playback starts immediately in 0ms.
            val hasStreamZoneSession = com.example.data.StreamZoneBackendClient.configuredViewerId.isNotBlank() ||
                com.example.data.StreamZoneBackendClient.configuredSessionCookie.isNotBlank()
            val shouldTryStreamZoneMint = channel.isLiveBroadcast &&
                channel.isDash &&
                !channel.isWidevine &&
                !SafeMedia3RenderersFactory.hasBrokenDrmHal() &&
                hasStreamZoneSession &&
                streamZoneMintAttemptedForChannelId != channel.id &&
                (channel.isAzamPriority || channel.streamZoneProvider.equals("afrozstream", ignoreCase = true)) &&
                com.example.data.StreamZoneBackendClient.resolveProviderChannelId(channel) != null

            if (shouldTryStreamZoneMint) {
                val targetChannel = channel
                streamZoneMintAttemptedForChannelId = targetChannel.id
                _uiState.value = PlayerUiState.Loading
                Thread({
                    val mintResult = com.example.data.StreamZoneBackendClient.mintAfrozstreamPlaybackSync(
                        channel = targetChannel,
                        forceRefresh = false,
                        preview = false
                    )
                    mainHandler.post {
                        val activePlayer = exoPlayer ?: return@post
                        if (channel.id != targetChannel.id) return@post
                        when (mintResult) {
                            is com.example.data.StreamZoneBackendClient.MintResult.Success -> {
                                val p = mintResult.playback
                                channel = channel.copy(
                                    streamUrl = p.mpdUrl,
                                    streamFormat = "dash",
                                    encryptionType = "widevine",
                                    widevineLicenseUrl = p.widevineLicenseServer,
                                    widevineAuthToken = p.authXmlToken,
                                    isFromNeliTvServer = true
                                )
                                _currentChannel.value = channel
                                scheduleStreamZoneWidevineRenewal(p)
                                loadChannelStream(activePlayer, preserveVodPosition = false)
                            }
                            else -> {
                                // Fall through seamlessly to StreamZone /api/cdn-token + ClearKey DASH playback
                                loadChannelStream(activePlayer, preserveVodPosition = false)
                            }
                        }
                    }
                }, "NeliStreamZoneMint").start()
                return
            }

            // Apply any live override from NeliTv's built-in in-app server / Firebase RTDB if available
            if (channel.isLiveBroadcast && !channel.isWidevine) {
                val serverOverride = com.example.data.NeliInAppLocalServer.getChannelUrlOverride(channel.id)
                    ?: com.example.data.NeliTvRepository.findCachedChannel(channel)
                        ?.streamUrl
                        ?.takeIf { it.isNotBlank() && !it.contains("nelitv.online", ignoreCase = true) }
                if (!serverOverride.isNullOrBlank() && (channel.streamUrl.isBlank() || channel.streamUrl.contains("nelitv.online", ignoreCase = true))) {
                    channel = channel.copy(
                        streamUrl = serverOverride,
                        proxyStreamUrl = com.example.data.NeliInAppLocalServer.buildLocalProxyUrl(serverOverride),
                        isFromNeliTvServer = true
                    )
                }
            }

            val isLocalOffline = isPlayingLocalOfflineStream(channel)
            if (!isLocalOffline) {
                // Start Azam TV, all Live TV channels, and online Movies/Series on lowest quality for instant open
                applyFastStartLowRenditionCap()
            } else {
                cancelFastStartRenditionCap()
            }
            val mediaSource = createMediaSource(channel)
            player.repeatMode = Player.REPEAT_MODE_OFF
            // Always start VOD movies from 0L on initial open so frame #1 renders immediately on Android TV
            // without stalling on a remote Range-seek before moov/metadata completes. Swahili intro skip
            // happens seamlessly right after STATE_READY once seekability & duration are verified.
            val startPositionMs = when {
                channel.isLiveBroadcast -> C.TIME_UNSET
                preserveVodPosition && lastKnownVodPositionMs > 0L -> lastKnownVodPositionMs
                isLocalOffline -> 0L
                else -> 0L
            }

            if (startPositionMs != C.TIME_UNSET && startPositionMs > 0L) {
                player.setMediaSource(mediaSource, startPositionMs)
                _playbackInfo.value = _playbackInfo.value.copy(
                    currentPosition = startPositionMs,
                    bufferedPosition = startPositionMs
                )
            } else {
                player.setMediaSource(mediaSource, /* resetPosition = */ true)
            }

            if (channel.isLiveBroadcast) {
                channelLoadStartedRealtimeMs = android.os.SystemClock.elapsedRealtime()
            }
            player.prepare()
            player.playWhenReady = !isPhoneCallActiveOrRinging() && (channel.isLiveBroadcast || !isUserPaused)
            if (player.playWhenReady) {
                player.play()
            }
            mainHandler.removeCallbacks(azamTokenKeepAliveRunnable)
        } catch (e: Exception) {
            _uiState.value = PlayerUiState.Error(
                userFriendlyMessage = "Imeshindwa kufungua chaneli hii kwa sasa. Tafadhali bonyeza Jaribu Tena.",
                technicalDetail = e.message
            )
        }
    }

    private fun createMediaSource(channel: LiveChannel): MediaSource {
        // 0ms Instant Open: enrich from in-memory NeliTvRepository cache + Managed Azam Resolver without blocking
        // Skip legacy cache overlay when an authoritative Base44 playback ticket is already active for this channel.
        val isProxyMode = channel.streamUrl.contains("/api/proxy-stream", ignoreCase = true)
        val hasAuthoritativeBase44Ticket = base44TicketResolvedForChannelId == channel.id &&
            channel.streamUrl.startsWith("http", ignoreCase = true) &&
            !isUnresolvedBase44PlayEndpoint(channel.streamUrl)
        val liveServerChannel = if (channel.isLiveBroadcast && !channel.id.startsWith("dl_") && !isProxyMode && !channel.isWidevine && !hasAuthoritativeBase44Ticket && liveFailoverStep == 0) {
            val cachedServer = com.example.data.NeliTvRepository.findCachedChannel(channel)
                ?: com.example.data.ChannelRepository.getChannelById(channel.id)
            val mergedCacheChannel = if (cachedServer != null && cachedServer.streamUrl.isNotBlank()) {
                channel.copy(
                    slug = cachedServer.slug.ifBlank { channel.slug },
                    streamUrl = cachedServer.streamUrl,
                    proxyStreamUrl = cachedServer.proxyStreamUrl.ifBlank { channel.proxyStreamUrl },
                    backupStreamUrl = cachedServer.backupStreamUrl.ifBlank { channel.backupStreamUrl },
                    clearKeys = channel.clearKeys + cachedServer.clearKeys,
                    streamFormat = cachedServer.streamFormat.ifBlank { channel.streamFormat },
                    isAzam = cachedServer.isAzam || channel.isAzam,
                    streamZoneProvider = cachedServer.streamZoneProvider.ifBlank { channel.streamZoneProvider },
                    streamZoneProviderChannelId = cachedServer.streamZoneProviderChannelId.ifBlank { channel.streamZoneProviderChannelId }
                )
            } else {
                channel
            }
            val baseChannel = com.example.data.AzamResolverRepository
                .overlayManagedAzamChannels(listOf(mergedCacheChannel))
                .firstOrNull() ?: mergedCacheChannel
            val preferredUrl = com.example.data.ChannelHealthGuardian.resolvePreferredStreamUrl(baseChannel)
            if (preferredUrl.isNotBlank() && preferredUrl != baseChannel.streamUrl) {
                baseChannel.copy(streamUrl = preferredUrl)
            } else {
                baseChannel
            }
        } else {
            channel
        }

        val resolvedOfflineOrOnlineUrl = if (liveServerChannel.isLiveBroadcast && !liveServerChannel.id.startsWith("dl_")) {
            liveServerChannel.streamUrl
        } else {
            val lookupId = liveServerChannel.episodeId.ifBlank { liveServerChannel.id }
            com.example.data.OfflineDownloadManager.resolveLocalOfflineUriIfPresent(
                context = context,
                rawId = lookupId,
                fallbackStreamUrl = liveServerChannel.streamUrl
            )
        }
        val isLocalOfflineFile = resolvedOfflineOrOnlineUrl.startsWith("file:", ignoreCase = true) ||
                resolvedOfflineOrOnlineUrl.startsWith("/")
        val effectiveStreamUrl = if (isLocalOfflineFile || resolvedOfflineOrOnlineUrl.contains("/api/proxy-stream", ignoreCase = true)) {
            resolvedOfflineOrOnlineUrl
        } else {
            com.example.data.ChannelRepository.resolvePlayableAzamManifestUrl(resolvedOfflineOrOnlineUrl)
        }
        val manifestUri = if (effectiveStreamUrl.startsWith("/")) {
            Uri.fromFile(java.io.File(effectiveStreamUrl))
        } else {
            Uri.parse(effectiveStreamUrl)
        }
        val encodedManifestQuery = manifestUri.encodedQuery

        val isVodCleanDirect = !liveServerChannel.isLiveBroadcast && useCleanDirectHttpForVod
        val baseHttpDataSourceFactory = if (isVodCleanDirect) {
            DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(14_000)
                .setReadTimeoutMs(24_000)
                .setUserAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .setDefaultRequestProperties(mapOf("Accept" to "*/*"))
        } else {
            val targetLower = effectiveStreamUrl.lowercase()
            val isCleanBase44OrClverStream = hasAuthoritativeBase44Ticket ||
                targetLower.contains("baynith-tv.base44.app") ||
                targetLower.contains("clver.store")
            val attachNeliHeaders = !isCleanBase44OrClverStream && (
                liveServerChannel.isLiveBroadcast ||
                    targetLower.contains("nelitv.online") ||
                    targetLower.contains("azamtvltd.co.tz") ||
                    targetLower.contains("streamzone.fun") ||
                    targetLower.contains("cdn77.org") ||
                    targetLower.contains("ai.studio") ||
                    targetLower.contains("/api/proxy-stream")
                )
            val streamHeaders = LinkedHashMap<String, String>().apply {
                if (attachNeliHeaders) {
                    putAll(TokenManager.buildExoPlayerHeaders(streamUrl = effectiveStreamUrl))
                    putAll(com.example.data.NeliTvRepository.buildStreamPlayerHeaders(effectiveStreamUrl))
                } else {
                    put("User-Agent", TokenManager.USER_AGENT)
                    put("Accept", "*/*")
                }
                if (liveServerChannel.isLiveBroadcast && !isCleanBase44OrClverStream) {
                    putAll(
                        com.example.data.AzamResolverRepository.buildPlaybackHeadersForChannel(
                            channel = liveServerChannel,
                            targetUrl = effectiveStreamUrl
                        )
                    )
                }
            }
            NeliLocalStreamEngine.createPooledHttpDataSourceFactory(
                streamUrl = effectiveStreamUrl,
                isLive = liveServerChannel.isLiveBroadcast
            ).let { pooledFactory ->
                if (pooledFactory is HttpDataSource.Factory) {
                    pooledFactory.setDefaultRequestProperties(streamHeaders)
                }
                pooledFactory
            }
        }

        // CRITICAL: When an authoritative Base44 or channels.json backup ticket is active, use
        // EXCLUSIVELY its exact fresh ClearKey pair (never merge stale AzamResolverRepository keys
        // that would overwrite/corrupt decryption and cause a silent black screen!).
        val mergedClearKeys = when {
            isLocalOfflineFile -> emptyMap()
            hasAuthoritativeBase44Ticket -> liveServerChannel.clearKeys
            else -> com.example.data.NeliTvRepository.getMergedClearKeysForChannel(liveServerChannel)
        }

        val isLocalHlsPlaylist = isLocalOfflineFile &&
                effectiveStreamUrl.substringBefore("?").endsWith(".m3u8", ignoreCase = true)
        val useDash = forcedContainerMode == ForcedContainerMode.NONE &&
                !isLocalOfflineFile &&
                (liveServerChannel.isDash || effectiveStreamUrl.contains(".mpd", ignoreCase = true))
        val useProgressive = when (forcedContainerMode) {
            ForcedContainerMode.FORCE_PROGRESSIVE_MP4 -> true
            ForcedContainerMode.FORCE_HLS_M3U8 -> false
            ForcedContainerMode.NONE -> when {
                isLocalOfflineFile -> !isLocalHlsPlaylist
                useDash -> false
                !liveServerChannel.isLiveBroadcast -> resolveVodUsesProgressive(
                    streamUrl = effectiveStreamUrl,
                    streamFormat = liveServerChannel.streamFormat,
                    isMp4 = liveServerChannel.isMp4
                )
                else -> !isLocalHlsPlaylist && liveServerChannel.isMp4
            }
        }

        val allowHardwareWidevine = liveServerChannel.isWidevine && !SafeMedia3RenderersFactory.hasBrokenDrmHal()

        // Always decrypt DASH ClearKey streams in-process via ClearKeyDecryptingDataSource + Mp4CencDecryptor.
        // IMPORTANT: Bypass ClearKey wrapper for StreamZone Widevine DRM streams on real devices so
        // <ContentProtection> stays intact for Media3's Widevine license session (`nv-authorizations`),
        // while emulators without passthrough DRM HAL always use ClearKeyDecryptingDataSource to avoid DrmHalHidl errors.
        val needsClearKeyWrapper = !isLocalOfflineFile && !allowHardwareWidevine && (
            useDash ||
                (liveServerChannel.isClearKey && mergedClearKeys.isNotEmpty()) ||
                effectiveStreamUrl.contains("/live/eds/", ignoreCase = true) ||
                effectiveStreamUrl.contains("azamtvltd.co.tz", ignoreCase = true)
            )

        val upstreamDataSourceFactory = if (needsClearKeyWrapper) {
            val decryptor = if (mergedClearKeys.isNotEmpty()) {
                Mp4CencDecryptor(mergedClearKeys)
            } else {
                null
            }
            ClearKeyDecryptingDataSource.Factory(
                upstreamFactory = baseHttpDataSourceFactory,
                encodedManifestQuery = encodedManifestQuery,
                decryptor = decryptor
            )
        } else {
            baseHttpDataSourceFactory
        }

        val dataSourceFactory = when {
            isLocalOfflineFile && effectiveStreamUrl.startsWith("file:", ignoreCase = true) -> {
                // Strictly local disk I/O with ZERO HTTP upstream so downloaded video seeks are instant & 100% offline.
                FileDataSource.Factory()
            }
            isLocalOfflineFile -> {
                // Content URI / local storage playback without network upstream
                DefaultDataSource.Factory(context)
            }
            else -> DefaultDataSource.Factory(context, upstreamDataSourceFactory)
        }
        val loadErrorHandlingPolicy = LiveStreamLoadErrorHandlingPolicy()
        val extractorsFactory = sharedExtractorsFactory

        val isTvDevice = isSmartTvDevice()
        // For live DASH streams with ~4s segments (e.g., Azam clver.store MPD with PT4S segments & PT1M1S window),
        // target 12s (3 full published segments) behind live edge on BOTH Mobile and TV so ExoPlayer
        // always has published segments ready to fill its buffer instead of starving at the live edge!
        val targetLiveOffsetMs = when {
            useDash -> LIVE_DASH_TARGET_OFFSET_MS
            isTvDevice -> LIVE_HLS_TV_TARGET_OFFSET_MS
            else -> LIVE_HLS_MOBILE_TARGET_OFFSET_MS
        }
        val liveConfiguration = MediaItem.LiveConfiguration.Builder()
            .setTargetOffsetMs(targetLiveOffsetMs)
            .setMinOffsetMs(if (useDash) LIVE_DASH_MIN_OFFSET_MS else 3_500L)
            .setMaxOffsetMs(if (useDash) 45_000L else if (isTvDevice) 20_000L else 18_000L)
            .setMinPlaybackSpeed(0.97f)
            .setMaxPlaybackSpeed(1.03f)
            .build()

        val mainMediaSource = when {
            useProgressive -> {
                val mediaItemBuilder = MediaItem.Builder()
                    .setUri(manifestUri)
                    .setMediaId(liveServerChannel.id)

                // Do NOT force MimeTypes.VIDEO_MP4 for VOD movies so DefaultExtractorsFactory auto-sniffs
                // MP4, MKV, WebM, TS, FLV, and MOV containers cleanly on Android TV & mobile.
                ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                    .setContinueLoadingCheckIntervalBytes(currentBatteryProfile.continueLoadingCheckIntervalBytes)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                    .createMediaSource(mediaItemBuilder.build())
            }

            useDash -> {
                val mediaItemBuilder = MediaItem.Builder()
                    .setUri(manifestUri)
                    .setMimeType(MimeTypes.APPLICATION_MPD)
                    .setMediaId(liveServerChannel.id)

                if (liveServerChannel.isLiveBroadcast) {
                    mediaItemBuilder.setLiveConfiguration(liveConfiguration)
                }

                if (allowHardwareWidevine) {
                    val activeWidevineToken = liveServerChannel.widevineAuthToken.ifBlank {
                        com.example.player.TokenManager.currentToken
                    }
                    val licenseUrl = liveServerChannel.widevineLicenseUrl.ifBlank {
                        com.example.data.ChannelRepository.DEFAULT_AZAM_WIDEVINE_LICENSE_URL
                    }
                    val licenseHeaders = linkedMapOf(
                        "nv-authorizations" to activeWidevineToken,
                        "Authorization" to "Bearer $activeWidevineToken",
                        "cdntoken" to activeWidevineToken,
                        "Origin" to com.example.data.StreamZoneBackendClient.BASE_URL,
                        "Referer" to "${com.example.data.StreamZoneBackendClient.BASE_URL}/"
                    )
                    mediaItemBuilder.setDrmConfiguration(
                        MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                            .setLicenseUri(licenseUrl)
                            .setLicenseRequestHeaders(licenseHeaders)
                            .setForceDefaultLicenseUri(true)
                            .build()
                    )
                }

                DashMediaSource.Factory(dataSourceFactory)
                    .setFallbackTargetLiveOffsetMs(targetLiveOffsetMs)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                    .createMediaSource(mediaItemBuilder.build())
            }

            else -> {
                val mediaItemBuilder = MediaItem.Builder()
                    .setUri(manifestUri)
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .setMediaId(liveServerChannel.id)

                if (liveServerChannel.isLiveBroadcast) {
                    mediaItemBuilder.setLiveConfiguration(liveConfiguration)
                }

                HlsMediaSource.Factory(dataSourceFactory)
                    .setAllowChunklessPreparation(true)
                    .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                    .createMediaSource(mediaItemBuilder.build())
            }
        }

        if (liveServerChannel.audioStreamUrl.isNotBlank() && effectiveStreamUrl.contains("-video=", ignoreCase = true)) {
            val audioUri = Uri.parse(liveServerChannel.audioStreamUrl)
            val audioMediaItem = MediaItem.Builder()
                .setUri(audioUri)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .setMediaId("${liveServerChannel.id}_audio")
                .apply {
                    if (liveServerChannel.isLiveBroadcast) {
                        setLiveConfiguration(liveConfiguration)
                    }
                }
                .build()

            val audioMediaSource = HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
                .createMediaSource(audioMediaItem)

            return MergingMediaSource(
                /* adjustPeriodTimeOffsets = */ true,
                /* clipDurations = */ false,
                mainMediaSource,
                audioMediaSource
            )
        }

        return mainMediaSource
    }

    fun retry() {
        autoReconnectAttempts = 0
        liveFailoverStep = 0
        base44RecoveryAttempt = 0
        hasRenderedFirstFrameForCurrentChannel = false
        channelLoadStartedRealtimeMs = 0L
        usedChannelsJsonBackupForChannelId = ""
        base44TicketResolvedForChannelId = ""
        activeBase44TicketExpiresAtMs = 0L
        pendingRenewedBase44Ticket = null
        isReconnectingLive = false
        lastBase44ErrorHttpCode = 0
        cancelPendingBase44Recovery()
        cancelFastStartRenditionCap()
        streamZoneMintAttemptedForChannelId = ""
        triedLiveFailoverUrls.clear()
        val player = exoPlayer ?: return initializePlayer().let { }
        _uiState.value = PlayerUiState.Loading
        player.stop()
        player.clearMediaItems()
        if (channel.isLiveBroadcast && com.example.data.BaynithLiveChannelsClient.isManagedNativeBase44Channel(channel)) {
            val targetChannel = channel
            Thread({
                // Retry button ALWAYS calls the playback endpoint with &fresh=1 to force a brand-new ticket
                val result = runCatching {
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.data.BaynithLiveChannelsClient.resolvePlaybackTicketDetailed(
                            channel = targetChannel,
                            forceRefresh = true,
                            freshTicket = true
                        )
                    }
                }.getOrElse {
                    com.example.data.BaynithLiveChannelsClient.TicketResolveResult(null, 0, it.message)
                }
                mainHandler.post {
                    val activePlayer = exoPlayer ?: return@post
                    if (channel.id != targetChannel.id) return@post
                    if (result.lastHttpCode > 0) {
                        lastBase44ErrorHttpCode = result.lastHttpCode
                    }
                    val freshTicket = result.ticket
                    if (freshTicket != null && freshTicket.isStillValid()) {
                        val applied = freshTicket.applyTo(channel)
                        channel = applied
                        _currentChannel.value = applied
                        activeBase44TicketExpiresAtMs = freshTicket.expiresAtMs
                        base44TicketResolvedForChannelId = applied.id
                        startBase44ActiveRenewalForCurrentChannel()
                        loadChannelStream(activePlayer, preserveVodPosition = false)
                    } else if (tryFailoverToChannelsJsonBackup(reason = "manual_retry_backup")) {
                        // Automatically failed over to channels.json backup server
                    } else if (!scheduleBase44SilentRenewalAndReload(
                            reason = "manual_retry",
                            forceFreshTicket = true
                        )
                    ) {
                        isReconnectingLive = false
                        updatePlaybackInfo()
                        _uiState.value = PlayerUiState.Error(
                            userFriendlyMessage = formatBase44ErrorMessage(lastBase44ErrorHttpCode),
                            technicalDetail = null
                        )
                    }
                }
            }, "NeliBase44ManualRetry").start()
            return
        }
        if (channel.isLiveBroadcast) {
            Thread {
                try {
                    com.example.data.NeliTvRepository.fetchAppBootstrapBlocking(forceRefresh = true)
                } catch (_: Exception) {
                }
                try {
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.data.AzamResolverRepository.syncResolver(forceRefresh = true)
                    }
                } catch (_: Exception) {
                }
                mainHandler.post {
                    val activePlayer = exoPlayer ?: return@post
                    val baseRefreshed = com.example.data.NeliTvRepository.findCachedChannel(channel)
                        ?: com.example.data.ChannelRepository.getChannelById(channel.id)
                        ?: channel
                    val refreshed = com.example.data.AzamResolverRepository
                        .overlayManagedAzamChannels(listOf(baseRefreshed))
                        .firstOrNull() ?: baseRefreshed
                    val primaryUrl = refreshed.streamUrl.trim().takeIf { it.isNotBlank() }
                        ?: originalLiveStreamUrl.ifBlank { channel.streamUrl }
                    val backupUrl = refreshed.backupStreamUrl.trim().takeIf { it.isNotBlank() }
                        ?: originalBackupStreamUrl
                    val mergedKeys = com.example.data.NeliTvRepository.getMergedClearKeysForChannel(refreshed)
                    channel = refreshed.copy(
                        streamUrl = primaryUrl,
                        proxyStreamUrl = refreshed.proxyStreamUrl.ifBlank { channel.proxyStreamUrl },
                        backupStreamUrl = backupUrl,
                        clearKeys = mergedKeys,
                        encryptionType = if (mergedKeys.isNotEmpty()) "clearkey" else refreshed.encryptionType
                    )
                    originalLiveStreamUrl = primaryUrl
                    originalBackupStreamUrl = backupUrl
                    _currentChannel.value = channel
                    loadChannelStream(activePlayer, preserveVodPosition = false)
                }
            }.start()
        } else {
            loadChannelStream(player, preserveVodPosition = true)
        }
    }

    fun isPausedByUser(): Boolean = !channel.isLiveBroadcast && isUserPaused

    /**
     * Only Movies, Adult & Series (`!channel.isLiveBroadcast`) can be paused or resumed manually.
     * Live TV always continues playing at the live broadcast edge.
     */
    fun togglePlayPause() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastTogglePlayPauseRealtimeMs < 260L) {
            return
        }
        lastTogglePlayPauseRealtimeMs = now
        exoPlayer?.let { player ->
            if (channel.isLiveBroadcast) {
                isUserPaused = false
                if (!player.isPlaying) {
                    pausedByCallOrExternalAudio = false
                    pausedSpecificallyByPhoneCall = false
                    syncToLiveEdge()
                } else {
                    syncToLiveEdge()
                }
                return
            }
            if (player.isPlaying || player.playWhenReady) {
                isUserPaused = true
                player.playWhenReady = false
                player.pause()
            } else {
                isUserPaused = false
                pausedByCallOrExternalAudio = false
                pausedSpecificallyByPhoneCall = false
                if (player.playbackState == Player.STATE_ENDED) {
                    val restartPos = if (channel.shouldAutoSkipSwahiliMovieIntro) SWAHILI_MOVIE_INTRO_SKIP_MS else 0L
                    player.seekTo(restartPos)
                }
                player.playWhenReady = true
                player.play()
            }
            updatePlaybackInfo()
        }
    }

    fun toggleMute() {
        exoPlayer?.let { player ->
            val currentlyMuted = _playbackInfo.value.isMuted
            val nextMuted = !currentlyMuted
            savePersistedMute(context, nextMuted)
            if (nextMuted) {
                player.volume = 0.0f
                _playbackInfo.value = _playbackInfo.value.copy(isMuted = true, volume = 0.0f)
            } else {
                player.volume = 1.0f
                _playbackInfo.value = _playbackInfo.value.copy(isMuted = false, volume = 1.0f)
            }
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        val isNowMuted = clamped <= 0.01f
        savePersistedMute(context, isNowMuted)
        exoPlayer?.volume = if (isNowMuted) 0f else clamped
        _playbackInfo.value = _playbackInfo.value.copy(
            volume = if (isNowMuted) 0f else clamped,
            isMuted = isNowMuted
        )
    }

    /**
     * Switches the audio language for Azam TV channels between Kiswahili (`"sw"`, Primary) and English (`"en"`).
     *
     * Rules:
     * 1. Primary language is always Kiswahili (`"sw"`).
     * 2. If the user selects English (`"en"`) while watching a program that is strictly Kiswahili
     *    (`channel.isKiswahiliOnlyProgram == true` or the active stream tracks only contain Swahili audio),
     *    the active language MUST NOT change — it stays `"sw"` (Kiswahili) and notifies the user.
     */
    private var languageNoticeDismissRunnable: Runnable? = null

    fun switchAzamAudioLanguage(targetLanguageCode: String): String {
        val normalizedTarget = if (targetLanguageCode.lowercase().startsWith("en")) "en" else "sw"

        // Check if current ExoPlayer tracks haveloaded and only have Kiswahili audio
        val hasLoadedTracksButNoEnglish = exoPlayer?.currentTracks?.let { tracks ->
            val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            if (audioGroups.isEmpty()) {
                false
            } else {
                val allLangs = mutableListOf<String>()
                for (group in audioGroups) {
                    for (i in 0 until group.length) {
                        val lang = group.getTrackFormat(i).language?.lowercase().orEmpty()
                        if (lang.isNotBlank()) allLangs.add(lang)
                    }
                }
                allLangs.isNotEmpty() && allLangs.none { it.startsWith("en") }
            }
        } ?: false

        languageNoticeDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        val dismissRunnable = Runnable {
            clearLanguageSwitchNotice()
        }
        languageNoticeDismissRunnable = dismissRunnable
        mainHandler.postDelayed(dismissRunnable, 2000L)

        if (normalizedTarget == "en" && (channel.isKiswahiliOnlyProgram || hasLoadedTracksButNoEnglish)) {
            // Do NOT change the language when the program is in Kiswahili!
            applyPreferredAudioLanguagesToPlayer("sw")
            _playbackInfo.value = _playbackInfo.value.copy(
                activeAudioLanguage = "sw",
                preferredAudioLanguage = "en",
                languageSwitchNotice = "Kipindi hiki ni cha Kiswahili pekee — lugha haijabadilika (imebaki Kiswahili)."
            )
            return "sw"
        }

        applyPreferredAudioLanguagesToPlayer(normalizedTarget)
        val notice = if (normalizedTarget == "sw") {
            "Lugha ya Sauti: Kiswahili (Primary Language)"
        } else {
            "Lugha ya Sauti: English (Azam TV Dual Audio)"
        }
        _playbackInfo.value = _playbackInfo.value.copy(
            activeAudioLanguage = normalizedTarget,
            preferredAudioLanguage = normalizedTarget,
            languageSwitchNotice = notice
        )
        return normalizedTarget
    }

    fun selectAudioTrackLanguage(targetLanguageCode: String): String {
        return switchAzamAudioLanguage(targetLanguageCode)
    }

    fun clearLanguageSwitchNotice() {
        languageNoticeDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        languageNoticeDismissRunnable = null
        _playbackInfo.value = _playbackInfo.value.copy(languageSwitchNotice = null)
    }

    private fun applyPreferredAudioLanguagesToPlayer(langCode: String) {
        val preferredOrder = if (langCode == "en") {
            arrayOf("en", "eng", "sw", "swa", "kis")
        } else {
            arrayOf("sw", "swa", "kis", "en", "eng")
        }
        trackSelector?.let { selector ->
            selector.setParameters(
                selector.buildUponParameters()
                    .setPreferredAudioLanguages(*preferredOrder)
            )
        }
        exoPlayer?.let { player ->
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setPreferredAudioLanguages(*preferredOrder)
                .build()
        }
    }

    fun seekTo(positionMs: Long) {
        if (channel.isLiveBroadcast) return
        exoPlayer?.let { player ->
            val duration = player.duration
            val target = if (duration != C.TIME_UNSET && duration > 0L) {
                positionMs.coerceIn(0L, duration)
            } else {
                positionMs.coerceAtLeast(0L)
            }
            lastKnownVodPositionMs = target
            _playbackInfo.value = _playbackInfo.value.copy(
                currentPosition = target,
                bufferedPosition = maxOf(player.bufferedPosition, target)
            )
            player.seekTo(target)
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            if (!isUserPaused) {
                player.playWhenReady = true
                player.play()
            }
        }
    }

    fun seekRelative(deltaMs: Long) {
        if (channel.isLiveBroadcast) return
        val basePos = exoPlayer?.currentPosition?.takeIf { it > 0L } ?: _playbackInfo.value.currentPosition
        seekTo(basePos + deltaMs)
    }

    fun pause() {
        if (!channel.isLiveBroadcast) {
            isUserPaused = true
        }
        exoPlayer?.let { player ->
            player.playWhenReady = false
            player.pause()
        }
        updatePlaybackInfo()
    }

    fun play() {
        isUserPaused = false
        exoPlayer?.let { player ->
            if (channel.isLiveBroadcast && player.isCurrentMediaItemLive) {
                // Returning to Live HLS/DASH TV jumps to the live edge, while progressive CDN MP4 continues smoothly
                player.seekToDefaultPosition()
            }
            player.playWhenReady = true
            player.play()
        }
        updatePlaybackInfo()
    }

    fun release() {
        cancelPendingBase44Recovery()
        cancelFastStartRenditionCap()
        com.example.data.BaynithLiveChannelsClient.stopActiveChannelAutoRenewal()
        mainHandler.removeCallbacksAndMessages(null)
        unregisterPowerBroadcastReceiverIfNeeded()
        unregisterNetworkRecoveryCallbackIfNeeded()
        releaseTvWifiLockIfHeld()
        bandwidthMeter?.removeEventListener(bandwidthEventListener)
        bandwidthMeter = null
        trackSelector = null
        exoPlayer?.let { player ->
            try {
                player.setWakeMode(C.WAKE_MODE_NONE)
                player.playWhenReady = false
                player.removeListener(playerListener)
                player.clearVideoSurface()
                player.stop()
            } catch (_: Exception) {
            } finally {
                try {
                    player.release()
                } catch (_: Exception) {
                }
            }
        }
        exoPlayer = null
        if (activeControllerRef?.get() === this) {
            activeControllerRef = null
        }
    }

    private fun updatePlaybackInfo(
        overrideBufferedDurationMs: Long? = null,
        overrideEstimatedBitrateBps: Long? = null
    ) {
        val player = exoPlayer
        val isLive = channel.isLiveBroadcast
        val duration = player?.duration ?: C.TIME_UNSET
        val currentPos = (player?.currentPosition ?: lastKnownVodPositionMs).coerceAtLeast(0L)
        if (!isLive && currentPos > 0L) {
            lastKnownVodPositionMs = currentPos
        }
        val bufferedPos = (player?.bufferedPosition ?: currentPos).coerceAtLeast(currentPos)
        val computedBufferedAheadMs = overrideBufferedDurationMs ?: (bufferedPos - currentPos).coerceAtLeast(0L)
        val effectiveBps = overrideEstimatedBitrateBps
            ?: bandwidthMeter?.bitrateEstimate?.takeIf { it > 0L }
            ?: latestEstimatedBandwidthBps
        val kbps = (effectiveBps / 1000L).toInt().coerceAtLeast(100)
        val isSeekable = !isLive && ((player?.isCurrentMediaItemSeekable == true) || duration > 0)
        val isDownscaled = (_playbackInfo.value.networkMode == NetworkQualityMode.AUTO_ADAPTIVE &&
                (currentAdaptiveTier.ordinal > AdaptiveQualityTier.HD_720P.ordinal || consecutiveRebufferCount > 0)) ||
                currentBatteryProfile.isCpuSavingActive

        _playbackInfo.value = _playbackInfo.value.copy(
            isPlaying = player?.isPlaying ?: _playbackInfo.value.isPlaying,
            isLive = isLive,
            isSeekable = isSeekable,
            currentPosition = currentPos,
            bufferedPosition = bufferedPos,
            duration = if (duration > 0) duration else C.TIME_UNSET,
            adaptiveQualityTier = currentAdaptiveTier,
            activeVideoResolutionLabel = activeTrackResolutionLabel,
            estimatedBandwidthKbps = kbps,
            bufferedDurationMs = computedBufferedAheadMs,
            isDynamicallyDownscaled = isDownscaled,
            batteryOptimizationMode = batteryOptimizationMode,
            batteryPowerProfile = currentBatteryProfile,
            batteryLevelPct = cachedBatterySnapshot.batteryLevelPct,
            isBatteryCharging = cachedBatterySnapshot.isCharging,
            isOsPowerSaveMode = cachedBatterySnapshot.isOsPowerSaveMode,
            isBackgroundLoadingActive = isBackgroundLoadingActive,
            isCpuSavingActive = currentBatteryProfile.isCpuSavingActive,
            activeMaxFrameRate = currentBatteryProfile.maxFrameRate,
            connectionLabel = detectConnectionLabel(),
            liveAutoFixCount = totalLiveAutoFixCount,
            isLiveAutoFixEnabled = true,
            lastAutoFixReason = lastAutoFixReasonLabel,
            isReconnecting = isReconnectingLive
        )
    }

    private fun extractHttpErrorCode(error: PlaybackException): Int? {
        val cause = error.cause
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode
        }
        val innerCause = cause?.cause
        if (innerCause is HttpDataSource.InvalidResponseCodeException) {
            return innerCause.responseCode
        }
        val msg = (error.message ?: "") + " " + (cause?.message ?: "")
        return when {
            msg.contains("429") -> 429
            msg.contains("403") -> 403
            msg.contains("401") -> 401
            msg.contains("404") -> 404
            msg.contains("410") -> 410
            msg.contains("500") -> 500
            msg.contains("502") -> 502
            msg.contains("503") -> 503
            else -> null
        }
    }

    private fun mapPlaybackError(error: PlaybackException): String {
        val code = extractHttpErrorCode(error)
        return if (code == 429) {
            "Seva ya Azam ina watumiaji wengi sasa hivi. Subiri sekunde chache kisha bonyeza Jaribu Tena."
        } else {
            "Kuna shida ya mtandao kwa sasa jaribu tena baadae"
        }
    }

    internal class LiveStreamLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val ex = loadErrorInfo.exception
            val responseCode = (ex as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                ?: (ex.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode

            // Hard auth / missing / rate-limit HTTP codes fail fast so proxy failover triggers immediately
            if ((responseCode == 401 || responseCode == 403 || responseCode == 404 || responseCode == 410 || responseCode == 429) &&
                loadErrorInfo.errorCount >= 1
            ) {
                return C.TIME_UNSET
            }
            // Bounded exponential backoff (500ms -> 1s -> 2s -> 4s) for transient Wi-Fi drops,
            // socket timeouts, DNS hiccups, and 5xx glitches without hammering unstable links.
            val shift = (loadErrorInfo.errorCount - 1).coerceIn(0, 4)
            return (500L shl shift).coerceAtMost(4_000L)
        }

        override fun getMinimumLoadableRetryCount(dataType: Int): Int = 4
    }
}

internal fun isSameVodEpisodeRefresh(previous: LiveChannel, next: LiveChannel): Boolean {
    if (next.isLiveBroadcast || previous.isLiveBroadcast) return false
    return next.id == previous.id &&
        next.episodeId == previous.episodeId &&
        next.streamUrl.trim() == previous.streamUrl.trim()
}

