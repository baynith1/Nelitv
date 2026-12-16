package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ads.NeliAdManager
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliDeepLinkManager
import com.example.data.NeliDeepLinkRoute
import com.example.data.OfflineDownloadManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.components.BottomNavTab
import com.example.ui.components.requiresMandatoryGoogleSignIn
import com.example.ui.screens.clearRecentSearches
import com.example.ui.screens.loadRecentSearches
import com.example.ui.screens.saveRecentSearch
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NeliUpdate17VerificationTest {

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NeliThemeManager.setTvModeSetting(context, null)
        NeliAdManager.resetNoFillState()
        clearRecentSearches(context)
    }

    @Test
    fun `unity ads credentials active with zero startio admob and zero tv ads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(BuildConfig.DEBUG, NeliAdManager.IS_TEST_MODE_ENABLED)
        assertEquals("800534255", NeliAdManager.UNITY_GAME_ID)
        assertEquals("11270749429576", NeliAdManager.UNITY_ORG_CORE_ID)
        assertEquals("BP_Banner_Android", NeliAdManager.PLACEMENT_BANNER)
        assertEquals("BP_Interstitial_Android", NeliAdManager.PLACEMENT_INTERSTITIAL)
        assertEquals("BP_Rewarded_Android", NeliAdManager.PLACEMENT_REWARDED)
        assertEquals("unityads.com, 11270749429576, DIRECT", NeliAdManager.APP_ADS_TXT_LINE)

        val adMobPresent = try {
            Class.forName("com.example.ads.NeliAdMobManager")
            true
        } catch (_: ClassNotFoundException) {
            false
        }
        assertFalse("Google AdMob must remain completely removed", adMobPresent)

        NeliAdManager.initialize(context)
        assertTrue(NeliAdManager.isAdsAllowed(context))

        NeliThemeManager.setTvModeSetting(context, true)
        assertTrue(NeliTvDetector.isTelevision(context))
        assertFalse("Smart TV must never display ads", NeliAdManager.isAdsAllowed(context))
        assertFalse(requiresMandatoryGoogleSignIn(currentUser = null, isTelevision = true))
        assertEquals(
            listOf(
                TvPrimaryPage.HOME,
                TvPrimaryPage.SEARCH,
                TvPrimaryPage.PLAYER
            ),
            TvPrimaryPage.entries
        )
    }

    @Test
    fun `startio no-fill detection and 3 minute inline cooldown prevent repeated ad request bursts`() {
        assertTrue(NeliAdManager.isNoFillOrEmptyError("NO FILL"))
        assertTrue(NeliAdManager.isNoFillOrEmptyError("Failed to load NATIVE ad: Empty Response"))
        assertTrue(NeliAdManager.isNoFillOrEmptyError(""))
        assertFalse(NeliAdManager.isNoFillOrEmptyError("Network timeout"))

        NeliAdManager.resetNoFillState()
        val tag = "unit_test_banner"
        val t0 = 1_000_000L
        assertTrue(NeliAdManager.canRequestInlineAd(tag, t0))

        NeliAdManager.recordInlineAdFailure(tag, t0)
        assertFalse("Must stay in cooldown 30s after NO FILL", NeliAdManager.canRequestInlineAd(tag, t0 + 30_000L))
        assertTrue("Cooldown must lift after 3 minutes", NeliAdManager.canRequestInlineAd(tag, t0 + 180_000L))

        // Format-level sharing: failing one banner tag puts all banner tags in cooldown
        NeliAdManager.resetNoFillState()
        NeliAdManager.recordInlineAdFailure("banner_slot_a", t0)
        assertFalse("Format-level banner cooldown must pause sibling banner tags", NeliAdManager.canRequestInlineAd("banner_slot_b", t0 + 5_000L))
        assertTrue("Different format mrec still allowed until global threshold reached", NeliAdManager.canRequestInlineAd("mrec_slot_a", t0 + 5_000L))

        // Global backoff: 2 consecutive NO FILL probes pause remaining formats cleanly until fill/cooldown expiry
        NeliAdManager.recordFormatNoFill("interstitial", t0 + 5_000L)
        assertTrue(NeliAdManager.isInGlobalNoFillPause(t0 + 10_000L))
        assertFalse("Global no-fill pause must block MREC bursts", NeliAdManager.canRequestInlineAd("mrec_slot_a", t0 + 10_000L))
        assertTrue("Global no-fill pause must lift after 3 minutes", NeliAdManager.canRequestInlineAd("mrec_slot_a", t0 + 185_001L))

        NeliAdManager.resetNoFillState()
        assertFalse(NeliAdManager.hasReadyInterstitialAd())
    }

    @Test
    fun `recent searches persist ordered history ignore short queries and clear cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        clearRecentSearches(context)
        assertTrue(loadRecentSearches(context).isEmpty())

        saveRecentSearch(context, "a")
        assertTrue("1-character queries must not pollute search history", loadRecentSearches(context).isEmpty())

        saveRecentSearch(context, "Azam Sports")
        saveRecentSearch(context, "Action Movies")
        saveRecentSearch(context, "azam sports")

        val history = loadRecentSearches(context)
        assertEquals(listOf("azam sports", "Action Movies"), history)

        clearRecentSearches(context)
        assertTrue(loadRecentSearches(context).isEmpty())
    }

    @Test
    fun `pip allowance enables both live tv and vod movies while blocking youtube embeds`() {
        val liveTvChannel = LiveChannel(
            id = "live_1",
            slug = "AzamOne",
            name = "Azam One",
            description = "Live",
            streamUrl = "https://cdnedgch2.azamtvltd.co.tz/live/eds/AzamOne/DASH/AzamOne.mpd",
            streamFormat = "dash",
            thumbnailUrl = "",
            isLiveBroadcast = true
        )
        val movieVodChannel = LiveChannel(
            id = "vod_1",
            slug = "movie_1",
            name = "Blockbuster Movie",
            description = "VOD",
            streamUrl = "https://example.com/movie/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "",
            isLiveBroadcast = false
        )
        val ytEmbeddedChannel = LiveChannel(
            id = "yt_1",
            slug = "yt",
            name = "YouTube Channel",
            description = "YT",
            streamUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            streamFormat = "youtube",
            thumbnailUrl = "",
            isLiveBroadcast = false
        )

        assertTrue("Live TV stream must allow PiP", liveTvChannel.isPipAllowedForChannel)
        assertTrue("Movie/Series VOD stream must allow PiP", movieVodChannel.isPipAllowedForChannel)
        assertFalse("YouTube embedded WebView must block PiP", ytEmbeddedChannel.isPipAllowedForChannel)
    }

    @Test
    fun `offline download manager excludes public phone exports and release json parses clean`() {
        val methodNames = OfflineDownloadManager::class.java.declaredMethods.map { it.name }.toSet()
        assertFalse("saveDownloadedMovieToPhone must be removed", methodNames.contains("saveDownloadedMovieToPhone"))
        assertFalse("saveDownloadedSeriesToPhone must be removed", methodNames.contains("saveDownloadedSeriesToPhone"))

        val releaseJson = """
            {
              "tag_name": "v2.6.0",
              "name": "Neliplay v2.6.0",
              "html_url": "https://github.com/baynith1/Nelitv/releases/tag/v2.6.0",
              "body": "- Smooth scrolling and Android TV fixes\n- Android PiP support",
              "published_at": "2026-12-11T00:00:00Z",
              "assets": [
                {
                  "name": "Neliplay.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v2.6.0/Neliplay.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = NeliAppUpdateManager.parseGitHubReleaseJson(releaseJson)
        assertNotNull(parsed)
        assertEquals("v2.6.0", parsed!!.versionTag)
        assertTrue(parsed.whatsNewNotes.contains("Android PiP support"))
    }

    @Test
    fun `web catalog parser preserves watchUrl shareUrl watchId shareId contentId sourceId and builds https-only shares`() {
        val catalogJson = """
            {
              "items": [
                {
                  "id": "db_mov_901",
                  "watchId": "w_shadow_protocol",
                  "shareId": "sh_7788",
                  "contentId": "cid_shadow",
                  "sourceId": "src_hongniu_901",
                  "watchUrl": "https://neliplay.ai.studio/watch/w_shadow_protocol?s=sh_7788",
                  "shareUrl": "https://neliplay.ai.studio/watch/w_shadow_protocol?s=sh_7788",
                  "title": "Shadow Protocol",
                  "type": "movie",
                  "tmdbId": 998877,
                  "posterUrl": "https://cdn.example.com/shadow.jpg",
                  "streamUrl": "https://cdn.example.com/shadow.m3u8"
                },
                {
                  "id": "db_chn_1",
                  "watchId": "azam_sports_2_hd",
                  "shareId": "sh_az2",
                  "name": "Azam Sports 2 HD",
                  "type": "live",
                  "streamUrl": "https://cdn.example.com/az2.m3u8"
                }
              ]
            }
        """.trimIndent()

        val items = NeliDeepLinkManager.parseAndroidCatalogPagePayload(catalogJson)
        assertEquals(1, items.size)
        val movie = items.first()
        assertEquals("w_shadow_protocol", movie.watchId)
        assertEquals("sh_7788", movie.shareId)
        assertEquals("cid_shadow", movie.contentId)
        assertEquals("src_hongniu_901", movie.sourceId)
        assertEquals("https://neliplay.ai.studio/watch/w_shadow_protocol?s=sh_7788", movie.watchUrl)

        val shareSheetUrl = NeliDeepLinkManager.buildShareSheetTextForMedia(movie)
        assertEquals("https://neliplay.ai.studio/watch/w_shadow_protocol?s=sh_7788", shareSheetUrl)
        assertFalse(shareSheetUrl.contains("neliplay://"))
        assertFalse(shareSheetUrl.contains("\n"))

        val channels = NeliDeepLinkManager.parseAndroidCatalogChannelsPayload(catalogJson)
        assertEquals(1, channels.size)
        val liveShareSheetUrl = NeliDeepLinkManager.buildShareSheetTextForLiveChannel(channels.first())
        assertEquals("https://neliplay.ai.studio/live/azam_sports_2_hd?s=sh_az2", liveShareSheetUrl)

        // Fallback when watchUrl/shareUrl are absent: uses watchId + shareId, or falls back to id/contentId
        val localWatchIdItem = movie.copy(watchUrl = "", shareUrl = "")
        assertEquals(
            "https://neliplay.ai.studio/watch/w_shadow_protocol?s=sh_7788",
            NeliDeepLinkManager.buildWatchShareUrl(localWatchIdItem)
        )
        val contentIdFallbackItem = movie.copy(watchId = "", id = "", watchUrl = "", shareUrl = "")
        assertEquals(
            "https://neliplay.ai.studio/watch/cid_shadow?s=sh_7788",
            NeliDeepLinkManager.buildWatchShareUrl(contentIdFallbackItem)
        )
    }

    @Test
    fun `deep link parser handles movie short-drama series anime query params and case-insensitive catalog matching`() {
        val moviePath = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/movie/MV42?s=sh42")
        assertTrue(moviePath is NeliDeepLinkRoute.Watch)
        assertEquals("MV42", (moviePath as NeliDeepLinkRoute.Watch).token)
        assertEquals("sh42", moviePath.shareId)

        val shortDramaPath = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/short-drama/SD99")
        assertTrue(shortDramaPath is NeliDeepLinkRoute.Watch)
        assertEquals("SD99", (shortDramaPath as NeliDeepLinkRoute.Watch).token)

        val shortDramaTab = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/short-drama/")
        assertEquals(NeliDeepLinkRoute.CatalogTab("short-dramas"), shortDramaTab)

        val queryV = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/?v=TOK_V")
        assertEquals("TOK_V", (queryV as NeliDeepLinkRoute.Watch).token)

        val queryMovie = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/?movie=TOK_MOV")
        assertEquals("TOK_MOV", (queryMovie as NeliDeepLinkRoute.Watch).token)

        val querySourceId = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/?sourceId=SRC_77")
        assertEquals("SRC_77", (querySourceId as NeliDeepLinkRoute.Watch).token)

        val queryShareOnly = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/?s=SH_ONLY")
        assertEquals("SH_ONLY", (queryShareOnly as NeliDeepLinkRoute.Watch).token)
        assertEquals("SH_ONLY", queryShareOnly.shareId)

        val sample = MediaContent(
            id = "ID_100",
            title = "Test Cinema",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/m.m3u8",
            genre = "Action",
            duration = "2h",
            rating = "8.5",
            synopsis = "Synopsis",
            tmdbId = 554433L,
            watchId = "WATCH_ABC",
            shareId = "SHARE_XYZ",
            contentId = "CONTENT_9",
            sourceId = "SOURCE_77"
        )
        val catalog = listOf(sample)

        assertEquals(sample, NeliDeepLinkManager.findLocalMediaByToken("watch_abc", catalog))
        assertEquals(sample, NeliDeepLinkManager.findLocalMediaByToken("share_xyz", catalog))
        assertEquals(sample, NeliDeepLinkManager.findLocalMediaByToken("id_100", catalog))
        assertEquals(sample, NeliDeepLinkManager.findLocalMediaByToken("content_9", catalog))
        assertEquals(sample, NeliDeepLinkManager.findLocalMediaByToken("source_77", catalog))
        assertEquals(sample, NeliDeepLinkManager.findLocalMediaByToken("554433", catalog))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val assetLinks = context.assets.open("assetlinks.json").bufferedReader().use { it.readText() }
        assertTrue(assetLinks.contains(NeliDeepLinkManager.ANDROID_PACKAGE_NAME))
        assertTrue(assetLinks.contains(NeliDeepLinkManager.RELEASE_SHA256_FINGERPRINT))
    }
}
