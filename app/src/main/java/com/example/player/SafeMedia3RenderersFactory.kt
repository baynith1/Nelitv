package com.example.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.SynchronousMediaCodecAdapter

/**
 * Production-hardened Media3 RenderersFactory that fixes two Android 15 (API 35) / Emulator MediaCodec bugs:
 *
 * 1. Prevents `LoudnessCodecController` `IllegalStateException: getInput/OutputFormat() is valid only at
 *    Executing/Configured states; currently at Released state` and `MediaCodec.flush()` in Released state
 *    during codec reset/release in Media3 1.5.1 by disabling async codec queueing and stripping the
 *    buggy platform `LoudnessCodecController` attachment from audio codec configurations.
 * 2. Prevents `MediaCodec err 0xe/14` crashes on Android emulators (`goldfish`/`ranchu`) by preferring
 *    reliable software decoders (`c2.android.*`) on emulated hardware while preserving full hardware
 *    acceleration on all real phones, tablets, and Android TV devices.
 */
@OptIn(UnstableApi::class)
class SafeMedia3RenderersFactory(
    context: Context,
    private val preferSoftwareVideoProvider: () -> Boolean = { false }
) : DefaultRenderersFactory(context) {

    private val syncCodecAdapterFactory = object : MediaCodecAdapter.Factory {
        private val delegate = SynchronousMediaCodecAdapter.Factory()

        override fun createAdapter(configuration: MediaCodecAdapter.Configuration): MediaCodecAdapter {
            // Strip Android 15 LoudnessCodecController so MediaCodecAudioRenderer.onReset/releaseCodec
            // never calls MediaCodec.getInputFormat() after the native codec entered Released state.
            val safeConfig = if (configuration.loudnessCodecController != null && configuration.surface == null) {
                MediaCodecAdapter.Configuration.createForAudioDecoding(
                    configuration.codecInfo,
                    configuration.mediaFormat,
                    configuration.format,
                    configuration.crypto,
                    null
                )
            } else {
                configuration
            }
            return delegate.createAdapter(safeConfig)
        }
    }

    init {
        forceDisableMediaCodecAsynchronousQueueing()
        setEnableDecoderFallback(true)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_OFF)
        setMediaCodecSelector(buildReliableCodecSelector(preferSoftwareVideoProvider))
    }

    override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory = syncCodecAdapterFactory

    companion object {
        fun isAndroidEmulator(): Boolean {
            val fingerprint = Build.FINGERPRINT.orEmpty().lowercase()
            val model = Build.MODEL.orEmpty().lowercase()
            val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
            val hardware = Build.HARDWARE.orEmpty().lowercase()
            val product = Build.PRODUCT.orEmpty().lowercase()
            val brand = Build.BRAND.orEmpty().lowercase()
            val device = Build.DEVICE.orEmpty().lowercase()
            val board = Build.BOARD.orEmpty().lowercase()
            return fingerprint.startsWith("generic") ||
                fingerprint.contains("emulator") ||
                fingerprint.contains("vbox") ||
                fingerprint.contains("cutf") ||
                fingerprint.contains("aosp_cf") ||
                fingerprint.contains("vsoc") ||
                (fingerprint.contains("test-keys") && (hardware.contains("ranchu") || hardware.contains("goldfish") || hardware.contains("cutf"))) ||
                model.contains("emulator") ||
                model.contains("cuttlefish") ||
                model.contains("android sdk built for") ||
                model.contains("sdk_gphone") ||
                model.contains("gphone") ||
                manufacturer.contains("genymotion") ||
                hardware.contains("goldfish") ||
                hardware.contains("ranchu") ||
                hardware.contains("cutf") ||
                hardware.contains("virtio") ||
                board.contains("cutf") ||
                board.contains("goldfish") ||
                board.contains("ranchu") ||
                board.contains("vsoc") ||
                device.contains("vsoc") ||
                device.contains("cutf") ||
                product.contains("sdk_gphone") ||
                product.contains("gphone") ||
                product.contains("cf_x86") ||
                product.contains("cf_arm") ||
                product.contains("aosp_cf") ||
                product.contains("cuttlefish") ||
                product.contains("emulator") ||
                product.contains("simulator") ||
                (brand.startsWith("generic") && device.startsWith("generic"))
        }

        /**
         * Returns true on Android emulators (`ranchu`/`goldfish`/`sdk_gphone`) where HIDL passthrough
         * MediaDrm factories are absent and probing Widevine/ClearKey triggers repeated
         * `E/DrmHalHidl: Failed to find passthrough drm factories` errors. Uses pure [Build] checks
         * without ever calling `android.media.MediaDrm`.
         */
        fun hasBrokenDrmHal(): Boolean = isAndroidEmulator()

        fun buildReliableCodecSelector(
            preferSoftwareVideoProvider: () -> Boolean = { false }
        ): MediaCodecSelector {
            val onEmulator = isAndroidEmulator()
            return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                try {
                    val defaultInfos = MediaCodecSelector.DEFAULT.getDecoderInfos(
                        mimeType,
                        requiresSecureDecoder,
                        requiresTunnelingDecoder
                    ).ifEmpty {
                        MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, false, false)
                    }
                    val isVideo = mimeType.startsWith("video/", ignoreCase = true)
                    val shouldPreferSoftware = isVideo && (onEmulator || preferSoftwareVideoProvider())
                    if (shouldPreferSoftware) {
                        val withoutFlakyGoldfish = if (onEmulator) {
                            defaultInfos.filterNot { it.name.contains("goldfish", ignoreCase = true) }
                                .ifEmpty { defaultInfos }
                        } else {
                            defaultInfos
                        }
                        withoutFlakyGoldfish.sortedBy { if (it.softwareOnly) 0 else 1 }
                    } else {
                        defaultInfos
                    }
                } catch (_: Throwable) {
                    try {
                        MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, false, false)
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
            }
        }
    }
}
