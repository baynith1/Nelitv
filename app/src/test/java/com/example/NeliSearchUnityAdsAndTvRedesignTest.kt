package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ads.NeliAdManager
import com.example.data.ChannelRepository
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.NeliSearchCoordinator
import com.example.data.SearchUiPhase
import com.example.data.TmdbEnrichmentResult
import com.example.data.TmdbRepository
import com.example.model.AvailabilityStatus
import com.example.model.ContentClassification
import com.example.model.MediaContent
import com.example.ui.theme.NeliThemeManager
import com.example.ui.tv.TvPrimaryPage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NeliSearchUnityAdsAndTvRedesignTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        NeliThemeManager.setTvModeSetting(context, null)
        NeliAdManager.resetNoFillState()
        NeliAdManager.resetInterstitialStateForTest(context)
        NeliAdManager.resetDownloadQuotaForTest(context)
        NeliAdManager.setMidnightContentActive(false)
        NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = false)
    }

    @Test
    fun `midnight catalog is seeded at launch and survives empty or partial syncs`() {
        val seeds = MediaContentRepository.initialSeededCatalogForTest()
        assertTrue("Expected baseline Midnight titles seeded", seeds.size >= 3)
        assertTrue(seeds.all { it.isAdult && it.classification == ContentClassification.MIDNIGHT && it.hasPlayableStream })

        val countAfterEnsure = MediaContentRepository.ensureMidnightCatalogSeeded()
        assertTrue("Midnight catalog must always remain populated", countAfterEnsure >= 3)

        // Merging a non-adult partial batch must never wipe Midnight items
        MediaContentRepository.mergeProviderRecordsSafely(
            incomingMedia = listOf(sampleMovie("partial_sync_1", "Shadow Runner")),
            incomingEpisodes = emptyMap(),
            includeAdult = false
        )
        val midnightNow = MediaContentRepository.getAdultContentCatalog()
        assertTrue("Midnight items must survive non-adult syncs", midnightNow.size >= 3)
        assertTrue(midnightNow.all { it.hasPlayableStream && it.posterUrl.isNotBlank() })
    }

    @Test
    fun `hls m3u8 streams containing live eds path are never rewritten into azam dash`() {
        val hlsUrl = "https://cdn-euronews.akamaized.net/live/eds/africanews-en/25049/index.m3u8"
        val normalized = ChannelRepository.normalizeDashStreamUrl(hlsUrl, forceLatestLiveToken = true)
        assertEquals(hlsUrl, normalized)
    }

    @Test
    fun `hongniu failover pool has all 8 owner endpoints preserving at josn spelling and tmdb guard blocks mismatches`() {
        val pool = HongniuApiService.verifiedFailoverPool()
        assertEquals(8, pool.size)
        val urls = pool.map { it.url }
        assertTrue(urls.contains("https://www.hongniuzy2.com/api.php/provide/vod/at/josn/"))
        assertTrue(urls.contains("https://www.hongniuzy2.com/api.php/provide/vod/at/xml/"))
        assertTrue(urls.contains("https://www.hongniuzy2.com/api.php/provide/vod/from/hnyun/at/xml/"))
        assertTrue(urls.contains("https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/xml/"))
        assertTrue(urls.contains("https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/"))
        assertTrue(urls.contains("https://www.hongniuzy3.com/api.php/provide/vod/at/xml/"))
        assertTrue(urls.contains("https://www.hongniuzy3.com/api.php/provide/vod/from/hnyun/at/xml/"))
        assertTrue(urls.contains("https://www.hongniuzy3.com/api.php/provide/vod/from/hnm3u8/at/xml/"))

        // Future TMDB release date never blocks playable Hongniu stream
        val spidermanUpcoming = sampleMovie(
            id = "hn_spidey_brand_new_day",
            title = "Spider-Man: Brand New Day",
            releaseYear = "2026",
            releaseDate = "2027-07-31"
        )
        assertTrue(spidermanUpcoming.hasPlayableStream)
        assertEquals(AvailabilityStatus.AVAILABLE, spidermanUpcoming.resolvedAvailabilityStatus())

        // TMDB mismatch guard accepts valid title+year and rejects completely unrelated movie
        val matchingTmdb = TmdbEnrichmentResult(
            tmdbId = 1001,
            englishTitle = "Spider-Man: Brand New Day",
            posterUrl = "https://image.tmdb.org/t/p/w500/spidey.jpg",
            backdropUrl = "",
            cast = emptyList(),
            releaseYear = "2026"
        )
        val wrongTmdb = TmdbEnrichmentResult(
            tmdbId = 9999,
            englishTitle = "Cooking With Pasta",
            posterUrl = "https://image.tmdb.org/t/p/w500/pasta.jpg",
            backdropUrl = "",
            cast = emptyList(),
            releaseYear = "2011"
        )
        assertTrue(TmdbRepository.isTmdbResultCompatibleWithMedia(spidermanUpcoming, matchingTmdb))
        assertFalse(TmdbRepository.isTmdbResultCompatibleWithMedia(spidermanUpcoming, wrongTmdb))
    }

    @Test
    fun `search coordinator enforces 6 phases debounce stale guard lru cache scoring adult filter and pagination`() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        var remoteCalls = 0

        val localCatalog = (1..25).map { idx ->
            sampleMovie("mov_$idx", "Action Hero $idx", genre = "Action")
        } + listOf(
            sampleMovie("mov_exact", "Spider", genre = "Sci-Fi"),
            sampleMovie("mov_prefix", "Spider-Man Brand New Day", genre = "Action"),
            sampleMovie("mov_contains", "The Amazing Spider Returns", genre = "Adventure"),
            sampleMovie("mov_adult", "Spider Midnight 18+", genre = "Erotic Romance", isAdult = true)
        )

        val coordinator = NeliSearchCoordinator(
            scope = scope,
            debounceMs = 250L,
            pageSize = 20,
            remoteSearcher = { query, _ ->
                remoteCalls++
                if (query.equals("slow_stale", ignoreCase = true)) {
                    delay(400L)
                    Result.success(listOf(sampleMovie("stale_id", "Slow Stale Result")))
                } else if (query.equals("trigger_error", ignoreCase = true)) {
                    Result.failure(IllegalStateException("Upstream timeout"))
                } else if (query.equals("empty_xyz", ignoreCase = true)) {
                    Result.success(emptyList())
                } else {
                    Result.success(listOf(sampleMovie("remote_$query", "Remote $query")))
                }
            }
        )

        // 1. IDLE
        assertEquals(SearchUiPhase.IDLE, coordinator.state.value.phase)

        // 2. PARTIAL -> COMPLETED with prioritized scoring & adult filtering
        coordinator.onQueryChanged("spider", localCatalog, allowMature = false)
        assertEquals(SearchUiPhase.PARTIAL, coordinator.state.value.phase)
        assertTrue(coordinator.state.value.results.none { it.isAdult })
        assertEquals("mov_exact", coordinator.state.value.results.first().id)
        assertEquals("mov_prefix", coordinator.state.value.results[1].id)

        // Debounce has not fired before 250ms
        scope.advanceTimeBy(200L)
        scope.runCurrent()
        assertEquals(0, remoteCalls)

        scope.advanceTimeBy(100L)
        scope.runCurrent()
        assertEquals(1, remoteCalls)
        assertEquals(SearchUiPhase.COMPLETED, coordinator.state.value.phase)
        assertFalse(coordinator.state.value.fromCache)

        // 3. LRU Cache hit serves immediately without another remote call
        coordinator.onQueryChanged("spider", localCatalog, allowMature = false)
        assertTrue(coordinator.state.value.fromCache)
        assertEquals(1, remoteCalls)

        // 4. Stale-response cancellation guard
        coordinator.onQueryChanged("slow_stale", emptyList(), allowMature = false)
        assertEquals(SearchUiPhase.LOADING, coordinator.state.value.phase)
        scope.advanceTimeBy(300L) // starts remote call
        scope.runCurrent()
        coordinator.onQueryChanged("empty_xyz", emptyList(), allowMature = false)
        scope.advanceTimeBy(600L)
        scope.runCurrent()
        assertEquals("empty_xyz", coordinator.state.value.query)
        assertEquals(SearchUiPhase.EMPTY, coordinator.state.value.phase)
        assertTrue(coordinator.state.value.results.isEmpty())

        // 5. ERROR state when no local match and remote fails
        coordinator.onQueryChanged("trigger_error", emptyList(), allowMature = false)
        scope.advanceTimeBy(300L)
        scope.runCurrent()
        assertEquals(SearchUiPhase.ERROR, coordinator.state.value.phase)
        assertTrue(coordinator.state.value.errorMessage.contains("Upstream timeout"))

        // 6. Incremental pagination (>20 matches)
        coordinator.onQueryChanged("Action Hero", localCatalog, allowMature = false)
        scope.advanceTimeBy(300L)
        scope.runCurrent()
        assertEquals(20, coordinator.state.value.visibleResults.size)
        assertTrue(coordinator.state.value.hasMorePages)
        coordinator.loadNextPage()
        assertTrue(coordinator.state.value.visibleResults.size > 20)
        assertFalse(coordinator.state.value.hasMorePages)
    }

    @Test
    fun `unity ads 4 22 0 caps rewarded unlock download quota app ads txt and 3 page tv redesign are enforced`() {
        assertEquals("800534255", NeliAdManager.UNITY_GAME_ID)
        assertEquals("11270749429576", NeliAdManager.UNITY_ORG_CORE_ID)
        assertEquals("BP_Banner_Android", NeliAdManager.PLACEMENT_BANNER)
        assertEquals("BP_Interstitial_Android", NeliAdManager.PLACEMENT_INTERSTITIAL)
        assertEquals("BP_Rewarded_Android", NeliAdManager.PLACEMENT_REWARDED)
        assertEquals(5, NeliAdManager.MAX_INTERSTITIALS_PER_DAY)
        assertEquals(30 * 60 * 1_000L, NeliAdManager.INTERSTITIAL_COOLDOWN_MS)
        assertEquals(3, NeliAdManager.FREE_MOVIES_PER_DAY)
        assertEquals(2, NeliAdManager.FREE_SERIES_PER_DAY)
        assertEquals(5, NeliAdManager.MAX_REWARDED_EXTRA_DOWNLOADS_PER_DAY)

        // Verify app-ads.txt files contain Unity Ads and zero start.io lines
        listOf(File("app-ads.txt"), File("../app-ads.txt")).firstOrNull { it.exists() }?.let { file ->
            val txt = file.readText()
            assertTrue(txt.contains("unityads.com, 11270749429576, DIRECT"))
            assertFalse("start.io must be removed from app-ads.txt", txt.contains("start.io", ignoreCase = true))
        }

        // Interstitial cap: 5/day + 30m cooldown counted strictly on onUnityAdsShowStart
        NeliAdManager.resetInterstitialStateForTest(context)
        val baseNow = 1_770_000_000_000L
        assertTrue(NeliAdManager.canShowInterstitialNow(baseNow, context))
        repeat(5) { idx ->
            val ts = baseNow + idx * (31 * 60 * 1_000L)
            assertTrue("Interstitial #$idx should be allowed", NeliAdManager.canShowInterstitialNow(ts, context))
            NeliAdManager.recordInterstitialShowStarted(context, ts)
            assertFalse("Cooldown must block immediate repeat", NeliAdManager.canShowInterstitialNow(ts + 5 * 60 * 1_000L, context))
        }
        assertFalse(
            "6th interstitial in same day must be blocked by 5/day cap",
            NeliAdManager.canShowInterstitialNow(baseNow + 6 * 31 * 60 * 1_000L, context)
        )

        // Rewarded 24h unlock + active episode grace
        NeliAdManager.resetDownloadQuotaForTest(context, baseNow)
        val mediaId = "series_unlock_test_1"
        assertFalse(NeliAdManager.isContentUnlocked24h(context, mediaId, baseNow))
        NeliAdManager.grantContent24hUnlock(context, mediaId, baseNow)
        assertTrue(NeliAdManager.isContentUnlocked24h(context, mediaId, baseNow + 23 * 60 * 60 * 1_000L))
        assertFalse(NeliAdManager.isContentUnlocked24h(context, mediaId, baseNow + 25 * 60 * 60 * 1_000L))
        assertTrue(
            "Active episode grace must stay ad-free until episode finishes",
            NeliAdManager.isContentAllowedWithEpisodeGrace(
                context = context,
                mediaId = mediaId,
                isSameActiveEpisode = true,
                nowMs = baseNow + 25 * 60 * 60 * 1_000L
            )
        )

        // Download quota: 3 free movies/day, 2 free series/day (batch=1), retry=0, +1 token up to 5/day, no-ad fallback allows download
        NeliAdManager.resetDownloadQuotaForTest(context, baseNow)
        repeat(3) {
            assertTrue(NeliAdManager.tryConsumeFreeOrTokenDownload(context, isSeriesOrBatch = false, nowMs = baseNow))
        }
        assertFalse(
            "4th free movie must require rewarded token",
            NeliAdManager.tryConsumeFreeOrTokenDownload(context, isSeriesOrBatch = false, nowMs = baseNow)
        )
        assertTrue(
            "Retries/resumes must cost 0 quota",
            NeliAdManager.tryConsumeFreeOrTokenDownload(context, isSeriesOrBatch = false, isRetryOrResume = true, nowMs = baseNow)
        )
        assertTrue(NeliAdManager.grantOneRewardedDownloadToken(context, baseNow))
        assertTrue(NeliAdManager.tryConsumeFreeOrTokenDownload(context, isSeriesOrBatch = false, nowMs = baseNow))

        repeat(2) {
            assertTrue(NeliAdManager.tryConsumeFreeOrTokenDownload(context, isSeriesOrBatch = true, nowMs = baseNow))
        }
        assertFalse(
            "3rd free series must require rewarded token",
            NeliAdManager.tryConsumeFreeOrTokenDownload(context, isSeriesOrBatch = true, nowMs = baseNow)
        )

        var fallbackAllowed = false
        NeliAdManager.requestDownloadWithQuotaAndRewarded(
            context = context,
            isSeriesOrBatch = true,
            onAllowDownload = { fallbackAllowed = true }
        )
        assertTrue("When rewarded ad is unavailable, download must still proceed cleanly", fallbackAllowed)

        // TV 0-ad enforcement + 3-page architecture + removal of old sidebar/topbar classes
        NeliThemeManager.setTvModeSetting(context, true)
        assertFalse(NeliAdManager.isAdsAllowed(context))
        assertEquals(listOf(TvPrimaryPage.HOME, TvPrimaryPage.SEARCH, TvPrimaryPage.PLAYER), TvPrimaryPage.entries)

        val oldRailExists = runCatching { Class.forName("com.example.ui.tv.NeliTvSideNavigationRailKt") }.isSuccess
        val oldTopBarExists = runCatching { Class.forName("com.example.ui.tv.NeliTvTopBarKt") }.isSuccess
        assertFalse("Old NeliTvSideNavigationRail must remain removed", oldRailExists)
        assertFalse("Old NeliTvTopBar must remain removed", oldTopBarExists)
    }

    private fun sampleMovie(
        id: String,
        title: String,
        genre: String = "Action",
        releaseYear: String = "2026",
        releaseDate: String = "2026-06-01",
        isAdult: Boolean = false
    ): MediaContent = MediaContent(
        id = id,
        title = title,
        originalTitle = title,
        type = if (isAdult) "adult" else "movie",
        contentTypeTag = if (isAdult) "mature_romance" else "movie",
        classification = if (isAdult) ContentClassification.MIDNIGHT else ContentClassification.GENERAL,
        posterUrl = "https://cdn.example.com/$id.jpg",
        backdropUrl = "https://cdn.example.com/${id}_bg.jpg",
        streamUrl = "https://cdn.example.com/$id/index.m3u8",
        genre = genre,
        duration = "2h 00m",
        rating = "8.0",
        synopsis = "Sample synopsis for $title",
        releaseYear = releaseYear,
        releaseDate = releaseDate,
        published = true
    )
}
