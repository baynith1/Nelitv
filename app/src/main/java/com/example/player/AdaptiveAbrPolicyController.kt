package com.example.player

/**
 * Result of evaluating one adaptive streaming sample in [AdaptiveAbrPolicyController].
 */
data class AbrDecision(
    val targetTier: AdaptiveQualityTier,
    val shouldApplyTrackCap: Boolean,
    val isMultiBitrateStream: Boolean,
    val manualOverrideActive: Boolean,
    val reason: String
)

/**
 * YouTube-inspired Adaptive Bitrate (ABR) policy controller with:
 * - Immediate downscaling when bandwidth drops, buffer depletes, or rebuffering occurs.
 * - Strict hysteresis, cooldown after downscale, 45% bandwidth headroom, and a sustained
 *   stability window before stepping UP one quality tier at a time (eliminating oscillation).
 * - Full respect for manual quality overrides (never overrides user selection).
 * - Honesty about single-bitrate streams (does not perform fake quality switches when the
 *   upstream manifest/container exposes only a single video rendition).
 */
class AdaptiveAbrPolicyController(
    initialTier: AdaptiveQualityTier = AdaptiveQualityTier.LOW_BANDO_240P
) {
    companion object {
        const val LIVE_UPGRADE_COOLDOWN_MS = 20_000L
        const val VOD_UPGRADE_COOLDOWN_MS = 25_000L
        const val LIVE_STABILITY_WINDOW_MS = 15_000L
        const val VOD_STABILITY_WINDOW_MS = 18_000L
        const val STARTUP_RAMP_STABILITY_MS = 4_000L
        const val LIVE_HEALTHY_BUFFER_MS = 6_000L
        const val VOD_HEALTHY_BUFFER_MS = 12_000L
        const val LIVE_LOW_BUFFER_MS = 2_200L
        const val VOD_LOW_BUFFER_MS = 4_000L
        const val UPGRADE_HEADROOM_FACTOR = 1.45
    }

    var currentTier: AdaptiveQualityTier = initialTier
        private set

    var availableVideoRenditionCount: Int = 0
        private set

    val isMultiBitrateStream: Boolean
        get() = availableVideoRenditionCount > 1

    var emaBitrateBps: Long = 0L
        private set

    var lastDownscaleTimestampMs: Long = 0L
        private set

    var stableHighThroughputSinceMs: Long = 0L
        private set

    var lastDecisionReason: String = "Initialized"
        private set

    fun reset(initialTier: AdaptiveQualityTier = AdaptiveQualityTier.LOW_BANDO_240P) {
        currentTier = initialTier
        availableVideoRenditionCount = 0
        emaBitrateBps = 0L
        lastDownscaleTimestampMs = 0L
        stableHighThroughputSinceMs = 0L
        lastDecisionReason = "Reset for new stream"
    }

    fun updateAvailableRenditions(videoRenditionCount: Int) {
        availableVideoRenditionCount = videoRenditionCount.coerceAtLeast(0)
    }

    fun evaluate(
        estimatedBitrateBps: Long,
        bufferedDurationMs: Long,
        isBuffering: Boolean,
        consecutiveRebufferCount: Int,
        isLive: Boolean,
        networkMode: NetworkQualityMode,
        batteryPowerProfile: BatteryPowerProfile = BatteryPowerProfile.OPTIMAL_POWER,
        isLowBandoNetwork: Boolean = false,
        nowMs: Long
    ): AbrDecision {
        // 1. Respect manual quality overrides strictly — never override user-selected quality.
        if (networkMode != NetworkQualityMode.AUTO_ADAPTIVE) {
            val manualTier = when (networkMode) {
                NetworkQualityMode.ULTRA_LOW_BANDO_SAVER -> AdaptiveQualityTier.LOW_BANDO_240P
                NetworkQualityMode.WEAK_NETWORK_SAVER -> AdaptiveQualityTier.DATA_SAVER_360P
                NetworkQualityMode.STANDARD_480P -> AdaptiveQualityTier.STANDARD_480P
                NetworkQualityMode.STRONG_NETWORK_HD -> AdaptiveQualityTier.FULL_HD_1080P
                NetworkQualityMode.AUTO_ADAPTIVE -> currentTier
            }
            currentTier = manualTier
            stableHighThroughputSinceMs = 0L
            lastDecisionReason = "Manual override (${networkMode.label})"
            return AbrDecision(
                targetTier = manualTier,
                shouldApplyTrackCap = false,
                isMultiBitrateStream = isMultiBitrateStream,
                manualOverrideActive = true,
                reason = lastDecisionReason
            )
        }

        val cleanBitrate = estimatedBitrateBps.coerceAtLeast(100_000L)
        emaBitrateBps = if (emaBitrateBps <= 0L) {
            cleanBitrate
        } else if (cleanBitrate < emaBitrateBps) {
            // Fast downward reaction (70% weight on drop) to prevent stalls early
            ((cleanBitrate * 0.70) + (emaBitrateBps * 0.30)).toLong()
        } else {
            // Smooth upward averaging (35% weight on spike) to ignore momentary bursts
            ((cleanBitrate * 0.35) + (emaBitrateBps * 0.65)).toLong()
        }

        // Enforce battery/power ceiling (higher ordinal = lower resolution)
        val minAllowedOrdinal = batteryPowerProfile.maxQualityTierCap.ordinal
            .coerceIn(0, AdaptiveQualityTier.entries.lastIndex)
        if (currentTier.ordinal < minAllowedOrdinal) {
            currentTier = AdaptiveQualityTier.entries[minAllowedOrdinal]
        }

        val lowBufferThreshold = if (isLive) LIVE_LOW_BUFFER_MS else VOD_LOW_BUFFER_MS
        val healthyBufferThreshold = if (isLive) LIVE_HEALTHY_BUFFER_MS else VOD_HEALTHY_BUFFER_MS
        val upgradeCooldownMs = if (isLive) LIVE_UPGRADE_COOLDOWN_MS else VOD_UPGRADE_COOLDOWN_MS
        // Smooth fast-start ramp-up: before any stall/downscale has ever happened, climb from
        // lowest startup quality after 4s of verified high throughput; once any downscale happens,
        // enforce the full 15-18s anti-oscillation stability window + 20-25s cooldown.
        val stabilityWindowMs = if (lastDownscaleTimestampMs == 0L) {
            STARTUP_RAMP_STABILITY_MS
        } else if (isLive) {
            LIVE_STABILITY_WINDOW_MS
        } else {
            VOD_STABILITY_WINDOW_MS
        }

        // 2. Single-bitrate source honesty: report bandwidth tier truthfully without mutating tracks
        if (availableVideoRenditionCount == 1) {
            stableHighThroughputSinceMs = 0L
            lastDecisionReason = "Single-bitrate stream (adaptive rendition switch unavailable from source)"
            return AbrDecision(
                targetTier = currentTier,
                shouldApplyTrackCap = false,
                isMultiBitrateStream = false,
                manualOverrideActive = false,
                reason = lastDecisionReason
            )
        }

        val effectiveDownscaleBitrate = minOf(cleanBitrate, emaBitrateBps)
        val currentFloorBps = tierMinimumBitrateFloorBps(currentTier)
        val bufferCriticallyLow = bufferedDurationMs in 0L until lowBufferThreshold
        val severeStall = (isBuffering && bufferedDurationMs < 2_500L) || consecutiveRebufferCount >= 1
        val bandwidthBelowCurrentTier = isLowBandoNetwork || effectiveDownscaleBitrate < currentFloorBps

        // 3. FAST DOWNSCALE on stall, depleted buffer, or bandwidth drop
        if (severeStall || bufferCriticallyLow || bandwidthBelowCurrentTier) {
            val stepsDown = when {
                consecutiveRebufferCount >= 2 || (severeStall && effectiveDownscaleBitrate < 400_000L) -> 2
                effectiveDownscaleBitrate < (currentFloorBps * 0.55).toLong() -> 2
                else -> 1
            }
            var nextTier = currentTier
            repeat(stepsDown) {
                nextTier = nextTier.stepDown()
            }
            if (isLowBandoNetwork) {
                nextTier = AdaptiveQualityTier.LOW_BANDO_240P
            }
            val changed = nextTier != currentTier
            currentTier = nextTier
            lastDownscaleTimestampMs = nowMs
            stableHighThroughputSinceMs = 0L
            lastDecisionReason = when {
                severeStall -> "Fast downscale on stall/rebuffer -> ${nextTier.badgeLabel}"
                bufferCriticallyLow -> "Fast downscale on low buffer (${bufferedDurationMs}ms) -> ${nextTier.badgeLabel}"
                else -> "Fast downscale on bandwidth drop (${effectiveDownscaleBitrate / 1000}kbps) -> ${nextTier.badgeLabel}"
            }
            return AbrDecision(
                targetTier = currentTier,
                shouldApplyTrackCap = isMultiBitrateStream && (changed || severeStall),
                isMultiBitrateStream = isMultiBitrateStream,
                manualOverrideActive = false,
                reason = lastDecisionReason
            )
        }

        // 4. CONSERVATIVE UPGRADE: single step up ONLY after cooldown + healthy buffer + 45% headroom + stability window
        val canStepUp = currentTier.ordinal > minAllowedOrdinal
        if (canStepUp && !isBuffering && consecutiveRebufferCount == 0) {
            val candidateUpTier = AdaptiveQualityTier.entries[(currentTier.ordinal - 1).coerceAtLeast(minAllowedOrdinal)]
            val requiredUpBitrate = (tierMinimumBitrateFloorBps(candidateUpTier) * UPGRADE_HEADROOM_FACTOR).toLong()
            val cooldownElapsed = lastDownscaleTimestampMs == 0L || (nowMs - lastDownscaleTimestampMs) >= upgradeCooldownMs
            val bufferHealthy = bufferedDurationMs >= healthyBufferThreshold
            val headroomMet = cleanBitrate >= requiredUpBitrate && emaBitrateBps >= requiredUpBitrate

            if (cooldownElapsed && bufferHealthy && headroomMet) {
                if (stableHighThroughputSinceMs == 0L) {
                    stableHighThroughputSinceMs = nowMs
                    lastDecisionReason = "Measuring stability before upgrading to ${candidateUpTier.badgeLabel}"
                } else if (nowMs - stableHighThroughputSinceMs >= stabilityWindowMs) {
                    currentTier = candidateUpTier
                    stableHighThroughputSinceMs = 0L
                    lastDecisionReason = "Stable upgrade -> ${candidateUpTier.badgeLabel}"
                    return AbrDecision(
                        targetTier = currentTier,
                        shouldApplyTrackCap = isMultiBitrateStream,
                        isMultiBitrateStream = isMultiBitrateStream,
                        manualOverrideActive = false,
                        reason = lastDecisionReason
                    )
                } else {
                    lastDecisionReason = "Holding ${currentTier.badgeLabel} during stability window"
                }
            } else {
                // Any dip in headroom/buffer resets the stability timer to prevent ping-pong oscillation
                stableHighThroughputSinceMs = 0L
                lastDecisionReason = "Holding ${currentTier.badgeLabel} (hysteresis guard active)"
            }
        } else {
            stableHighThroughputSinceMs = 0L
            lastDecisionReason = "Holding ${currentTier.badgeLabel}"
        }

        return AbrDecision(
            targetTier = currentTier,
            shouldApplyTrackCap = false,
            isMultiBitrateStream = isMultiBitrateStream,
            manualOverrideActive = false,
            reason = lastDecisionReason
        )
    }

    private fun tierMinimumBitrateFloorBps(tier: AdaptiveQualityTier): Long {
        return when (tier) {
            AdaptiveQualityTier.FULL_HD_1080P -> 2_400_000L
            AdaptiveQualityTier.HD_720P -> 1_300_000L
            AdaptiveQualityTier.STANDARD_480P -> 700_000L
            AdaptiveQualityTier.DATA_SAVER_360P -> 350_000L
            AdaptiveQualityTier.LOW_BANDO_240P -> 150_000L
        }
    }
}
