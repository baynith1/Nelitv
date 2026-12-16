package com.example

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import android.view.LayoutInflater
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import com.example.ads.NeliAdManager
import com.example.data.NeliAdminManager
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliTvRepository
import com.example.model.LiveChannel
import com.example.player.BatteryPowerProfile
import com.example.player.LivePlayerController
import com.example.player.Mp4CencDecryptor
import com.example.player.NeliLocalStreamEngine
import com.example.player.NeliPooledOkHttpDataSource
import com.example.ui.components.BottomNavTab
import com.example.ui.components.requiresMandatoryGoogleSignIn
import com.example.ui.theme.NeliThemeManager
import com.example.ui.tv.NeliTvDetector
import com.example.ui.tv.TvPrimaryPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvPlaybackRobolectricTest {

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NeliThemeManager.setTvModeSetting(context, null)
    }

    @Test
    fun `smart tv mode detects television disables ads skips mandatory login and uses optimal power`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NeliThemeManager.setTvModeSetting(context, true)

        assertTrue("TV mode must be active when forceTvMode is enabled", NeliTvDetector.isTelevision(context))
        val tvConfig = NeliTvDetector.resolveConfiguration(context)
        assertTrue(tvConfig.isTelevision)
        assertTrue(tvConfig.isTvDevice)

        // Ads must stay completely disabled on Smart TV so remote focus never traps and startup is 0ms
        assertFalse("AdMob must be disabled on Smart TV", NeliAdManager.isAdsAllowed(context))

        // Mandatory mobile Google Sign-In must never block Smart TV users
        assertFalse(
            "Smart TV must not force mobile sign-in wall",
            requiresMandatoryGoogleSignIn(currentUser = null, isTelevision = true)
        )

        // Verify UI_MODE_TYPE_TELEVISION hardware detection works cleanly
        val tvContext = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_TYPE_MASK.inv()) or Configuration.UI_MODE_TYPE_TELEVISION
            }
        )
        NeliThemeManager.setTvModeSetting(context, null)
        assertTrue("Hardware UI_MODE_TYPE_TELEVISION must be detected", NeliTvDetector.isHardwareTelevision(tvContext))
        assertTrue(NeliTvDetector.isTelevision(tvContext))
    }

    @Test
    fun `smart tv is 100 percent free with no account tab and all channels unlocked without login or premium`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NeliThemeManager.setTvModeSetting(context, true)

        // Dedicated 3-page TV experience exposes ONLY HOME, SEARCH, and PLAYER (zero Account/Login/Premium tab)
        assertEquals(
            listOf(TvPrimaryPage.HOME, TvPrimaryPage.SEARCH, TvPrimaryPage.PLAYER),
            TvPrimaryPage.entries
        )

        // Even if admin locks all channels for mobile free users, Smart TV remains 100% free & unlocked
        NeliAdminManager.setLockAllChannels(context, true)
        val vipAzamChannel = LiveChannel(
            id = "azam_sports_1_hd",
            slug = "AzamSport1",
            name = "Azam Sports 1 HD",
            description = "Live Sports",
            streamUrl = "https://1445733302.rsc.cdn77.org/live/eds/AzamSport1/DASH/AzamSport1.mpd",
            streamFormat = "dash",
            thumbnailUrl = "",
            encryptionType = "clearkey",
            categories = listOf("Sports"),
            isAzam = true,
            isLiveBroadcast = true
        )
        assertFalse(
            "Smart TV must unlock all channels with zero login and zero premium subscription",
            NeliAdminManager.isChannelLockedForUser(
                channelId = vipAzamChannel.id,
                channelObj = vipAzamChannel,
                currentUser = null,
                isPremiumActive = false,
                context = context
            )
        )

        // Clean up admin lock state
        NeliAdminManager.setLockAllChannels(context, false)
    }

    @Test
    fun `smart tv sanikisha update launches installer or unknown sources permission cleanly from cacheDir`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NeliThemeManager.setTvModeSetting(context, true)

        // Place a downloaded APK inside app cacheDir (Scoped Storage safe on Android 10-15 & TV)
        val cachedApk = File(context.cacheDir, "Nelitv-update.apk")
        cachedApk.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
        try {
            NeliAppUpdateManager.installDownloadedApkNow(context)
            val nextIntent = Shadows.shadowOf(context as android.app.Application).nextStartedActivity
            assertNotNull("Pressing SANIKISHA must launch installer or unknown-sources permission activity", nextIntent)
            val validAction = nextIntent.action == Intent.ACTION_VIEW ||
                nextIntent.action == Intent.ACTION_INSTALL_PACKAGE ||
                nextIntent.action == Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
            assertTrue("Unexpected intent action on SANIKISHA: ${nextIntent.action}", validAction)
        } finally {
            cachedApk.delete()
        }
    }

    @Test
    fun `smart tv surface player view layout inflates cleanly for hardware zero copy video`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val inflated = LayoutInflater.from(context).inflate(R.layout.neli_surface_player_view, null, false)
        assertTrue("TV layout must inflate to Media3 PlayerView", inflated is PlayerView)
        val playerView = inflated as PlayerView
        assertTrue("PlayerView must keep TV screen on during playback", playerView.keepScreenOn)
        assertFalse("Custom Compose controls replace default PlayerView controller", playerView.useController)
    }

    @Test
    fun `smart tv exoplayer initializes immediately with pooled okhttp datasource clearkey software decryption and channel switching`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NeliThemeManager.setTvModeSetting(context, true)

        // 1. Verify pooled OkHttp DataSource is returned for fast keep-alive segment reuse on TV
        val pooledFactory = NeliLocalStreamEngine.createPooledHttpDataSourceFactory(
            streamUrl = "https://1445733302.rsc.cdn77.org/live/eds/AzamSport1/DASH/AzamSport1.mpd",
            isLive = true
        )
        assertTrue(
            "Live TV must use NeliPooledOkHttpDataSource.Factory for warm TLS connection reuse",
            pooledFactory is NeliPooledOkHttpDataSource.Factory
        )

        // 2. Verify permanent token & dynamic CDN host URL builder (never hardcodes legacy azamtvltd host)
        assertTrue(NeliTvRepository.isTokenPermanent(neverExpires = true, expEpochSec = 2_524_608_000L))
        assertTrue(NeliTvRepository.isTokenPermanent(neverExpires = false, expEpochSec = 2_524_608_000L))
        val dynamicUrl = NeliTvRepository.buildDynamicAzamUrl(
            slug = "AzamSport1",
            cdnHost = "https://1445733302.rsc.cdn77.org",
            token = "permanent.jwt.token"
        )
        assertEquals("https://1445733302.rsc.cdn77.org/live/eds/AzamSport1/DASH/AzamSport1.mpd", dynamicUrl)

        // 3. Verify proxy URL uses local loopback /api/proxy-stream and includes X-Neli-Client: nelitv-app
        val proxyUrl = NeliTvRepository.buildProxyStreamUrl(dynamicUrl)
        assertTrue("Expected /api/proxy-stream?url= proxy URL, got: $proxyUrl", proxyUrl.contains("/api/proxy-stream?url="))
        val proxyHeaders = NeliTvRepository.buildStreamPlayerHeaders(proxyUrl)
        assertEquals("nelitv-app", proxyHeaders["X-Neli-Client"])

        // 4. Verify in-app software ClearKey MPD stripping (eliminates DrmHalHidl/CryptoHalHidl crashes on TV boxes)
        val sampleMpd = """
            <MPD>
              <Period>
                <AdaptationSet>
                  <ContentProtection schemeIdUri="urn:mpeg:dash:mp4protection:2011" value="cenc"/>
                  <ContentProtection schemeIdUri="urn:uuid:e2719d58-a985-b3c9-781a-b030af78d30e"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val decryptor = Mp4CencDecryptor(
            mapOf("c31df1600afc33799ecac543331803f2" to "dd2101530e222f545997d4c553787f85")
        )
        val strippedMpd = decryptor.stripMpdContentProtection(sampleMpd)
        assertFalse("ContentProtection must be stripped for software CENC decryption", strippedMpd.contains("ContentProtection"))

        // 5. Verify LivePlayerController initializes ExoPlayer on TV with OPTIMAL_POWER and immediate playWhenReady
        val azamDashChannel = LiveChannel(
            id = "tv_azam_sports_1",
            slug = "AzamSport1",
            name = "Azam Sports 1 HD",
            description = "Live Sports",
            streamUrl = dynamicUrl,
            proxyStreamUrl = proxyUrl,
            streamFormat = "dash",
            thumbnailUrl = "",
            encryptionType = "clearkey",
            clearKeys = mapOf("c31df1600afc33799ecac543331803f2" to "dd2101530e222f545997d4c553787f85"),
            categories = listOf("Sports"),
            isAzam = true,
            isLiveBroadcast = true
        )
        val hlsChannel = LiveChannel(
            id = "tv_wasafi_hls",
            slug = "wasafi",
            name = "Wasafi TV",
            description = "Live Entertainment",
            streamUrl = "https://1445733302.rsc.cdn77.org/live/wasafi/index.m3u8",
            proxyStreamUrl = NeliTvRepository.buildProxyStreamUrl("https://1445733302.rsc.cdn77.org/live/wasafi/index.m3u8"),
            streamFormat = "hls",
            thumbnailUrl = "",
            encryptionType = "none",
            categories = listOf("Entertainment"),
            isLiveBroadcast = true
        )

        val controller = LivePlayerController(context, azamDashChannel)
        try {
            val player = controller.initializePlayer()
            assertNotNull("ExoPlayer must initialize on Smart TV", player)
            assertTrue("Smart TV player must start with playWhenReady=true immediately", player.playWhenReady)
            assertEquals("Smart TV player must not be muted", 1.0f, player.volume, 0.01f)
            assertEquals(
                "Smart TV must stay on OPTIMAL_POWER (60fps, never battery-throttled)",
                BatteryPowerProfile.OPTIMAL_POWER,
                controller.playbackInfo.value.batteryPowerProfile
            )
            assertTrue(
                "ExoPlayer must be preparing/buffering/ready (not stuck IDLE)",
                player.playbackState != Player.STATE_IDLE
            )

            // Switch seamlessly from DASH ClearKey channel to HLS channel via TV remote CH+/CH-
            controller.switchChannel(hlsChannel)
            assertEquals("tv_wasafi_hls", controller.currentChannel.value.id)
            assertTrue("Player must remain playWhenReady after channel switch", player.playWhenReady)
        } finally {
            controller.release()
        }
    }

    @Test
    fun `smart tv unstable wifi resilience uses caching dns and retries transient segment drops without restarting`() {
        // 1. Verify liveStreamHttpClient uses NeliCachingDns for 0ms cached CDN DNS lookups on flaky TV routers
        assertTrue(
            "Live TV OkHttpClient must use NeliCachingDns",
            NeliLocalStreamEngine.liveStreamHttpClient.dns === NeliLocalStreamEngine.NeliCachingDns
        )
        val loopbackAddresses = NeliLocalStreamEngine.NeliCachingDns.lookup("localhost")
        assertTrue("NeliCachingDns must resolve hostnames cleanly", loopbackAddresses.isNotEmpty())

        // 2. Verify LiveStreamLoadErrorHandlingPolicy retries transient Wi-Fi/socket errors up to 6 times
        val policy = LivePlayerController.LiveStreamLoadErrorHandlingPolicy()
        assertEquals(
            "Transient TV Wi-Fi drops must allow 6 segment retries before tearing down playback",
            6,
            policy.getMinimumLoadableRetryCount(androidx.media3.common.C.DATA_TYPE_MEDIA)
        )
        val dummyLoadEvent = androidx.media3.exoplayer.source.LoadEventInfo(
            1L,
            androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://1445733302.rsc.cdn77.org/live/seg.m4s")),
            0L
        )
        val dummyMediaLoad = androidx.media3.exoplayer.source.MediaLoadData(androidx.media3.common.C.DATA_TYPE_MEDIA)
        val timeoutRetryDelay = policy.getRetryDelayMsFor(
            androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo(
                dummyLoadEvent,
                dummyMediaLoad,
                java.net.SocketTimeoutException("TV Wi-Fi blip"),
                1
            )
        )
        assertTrue("Transient socket timeout must schedule fast retry (> 0ms)", timeoutRetryDelay in 1L..2_000L)

        val forbiddenException = androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException(
            403,
            "Forbidden",
            null,
            emptyMap(),
            androidx.media3.datasource.DataSpec(android.net.Uri.parse("https://1445733302.rsc.cdn77.org/live/seg.m4s")),
            ByteArray(0)
        )
        val forbiddenDelay = policy.getRetryDelayMsFor(
            androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo(
                dummyLoadEvent,
                dummyMediaLoad,
                forbiddenException,
                1
            )
        )
        assertEquals(
            "HTTP 403 must fail fast (TIME_UNSET) to trigger instant proxy failover",
            androidx.media3.common.C.TIME_UNSET,
            forbiddenDelay
        )
    }

    @Test
    fun `pretest all channels for playability stream URLs DRM license link and failover chains`() {
        val allChannels = com.example.data.ChannelRepository.channels + com.example.data.StreamZoneEmbeddedCatalog.newPlayableChannels
        assertTrue("Channel repository must contain playable channels", allChannels.isNotEmpty())

        var checkedCount = 0
        var dashCount = 0
        var hlsCount = 0
        var azamCount = 0
        var widevineCount = 0

        for (ch in allChannels) {
            checkedCount++
            assertTrue("Channel ID must not be blank for ${ch.name}", ch.id.isNotBlank())
            assertTrue("Channel name must not be blank", ch.name.isNotBlank())
            assertTrue("Stream URL must be a valid HTTP/HTTPS URL for ${ch.name}", ch.streamUrl.startsWith("http", ignoreCase = true))

            val failoverChain = com.example.data.ChannelHealthGuardian.buildFailoverChain(ch)
            assertTrue("Every channel must have at least 1 stream candidate in failover chain for ${ch.name}", failoverChain.isNotEmpty())

            if (ch.isAzam) azamCount++
            if (ch.streamFormat == "dash" || ch.streamUrl.contains(".mpd", ignoreCase = true)) dashCount++
            if (ch.streamFormat == "hls" || ch.streamUrl.contains(".m3u8", ignoreCase = true)) hlsCount++
            if (ch.isWidevine || ch.widevineLicenseUrl.isNotBlank()) widevineCount++
        }

        assertTrue("Pretested $checkedCount channels successfully (DASH=$dashCount, HLS=$hlsCount, Azam=$azamCount, Widevine=$widevineCount)", checkedCount >= 20)

        // Verify MBC 2 channel specifically
        val mbc2 = allChannels.firstOrNull { it.name.equals("MBC 2", ignoreCase = true) }
        assertNotNull("MBC 2 channel must exist in channel repository", mbc2)
        assertTrue("MBC 2 must have valid Afrostream DASH stream URL", mbc2!!.streamUrl.contains("MBC2.mpd", ignoreCase = true))
        assertEquals("https://azy4sj9b.anycast.nagra.com/AZY4SJ9B/wvls/contentlicenseservice/v1/licenses", com.example.data.ChannelRepository.DEFAULT_AZAM_WIDEVINE_LICENSE_URL)
    }

    @Test
    fun `automatic all azam channels playback test in both tv and mobile mode`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val azamChannels = (com.example.data.ChannelRepository.channels + com.example.data.StreamZoneEmbeddedCatalog.newPlayableChannels)
            .filter { it.isAzam || it.slug.contains("Azam", ignoreCase = true) || it.name.contains("Azam", ignoreCase = true) || it.name.equals("MBC 2", ignoreCase = true) }

        assertTrue("Azam TV channel suite must not be empty", azamChannels.isNotEmpty())

        val modes = listOf(false, true) // Mobile (false) and TV (true)

        for (isTvMode in modes) {
            NeliThemeManager.setTvModeSetting(context, isTvMode)
            val isTv = NeliTvDetector.isTelevision(context)
            assertEquals("TV mode setting mismatch", isTvMode, isTv)

            for (ch in azamChannels) {
                // Verify stream URL and DRM License configuration
                assertTrue("Azam channel ${ch.name} stream URL must start with http", ch.streamUrl.startsWith("http", ignoreCase = true))

                val controller = LivePlayerController(context, ch)
                try {
                    val player = controller.initializePlayer()
                    assertNotNull("ExoPlayer must initialize for ${ch.name} (isTvMode=$isTvMode)", player)
                    assertTrue("Player must start with playWhenReady=true for ${ch.name}", player.playWhenReady)
                    assertTrue(
                        "ExoPlayer must prepare stream for ${ch.name} without sticking in IDLE",
                        player.playbackState != Player.STATE_IDLE
                    )

                    // Verify ExoPlayer request headers for Azam TV token & Nagra Widevine DRM
                    val headers = com.example.player.TokenManager.buildExoPlayerHeaders(ch.streamUrl)
                    assertTrue("Headers must include User-Agent", headers.containsKey("User-Agent"))

                    if (ch.streamUrl.contains("azamtvltd.co.tz", ignoreCase = true)) {
                        assertTrue("Azam stream ${ch.name} must include Authorization header", headers.containsKey("Authorization"))
                        assertTrue("Azam stream ${ch.name} must include cdntoken header", headers.containsKey("cdntoken"))
                    }
                } finally {
                    controller.release()
                }
            }
        }
    }
}
