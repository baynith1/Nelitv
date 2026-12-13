package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ads.AdPlacementConfig
import com.example.ads.NeliAdManager
import com.example.data.ChannelRepository
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.NeliAdminManager
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliDeepLinkManager
import com.example.model.EpisodeItem
import com.example.model.FreshnessCategory
import com.example.model.MediaContent
import com.example.model.PlaybackSourceOption
import com.example.model.inferVerifiedAudioLanguage
import com.example.ui.theme.NeliThemeManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NeliSyncMultiVersionAndAdsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        MediaContentRepository.resetCatalogForTest()
        NeliAdManager.resetNoFillState()
        NeliAdManager.resetInterstitialCooldownForTest()
        NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = false)
        NeliAdManager.setPlacementConfig(AdPlacementConfig())
        NeliThemeManager.setTvModeSetting(context, null)
        NeliAdminManager.setAdminSessionActive(context, false)
    }

    @After
    fun tearDown() {
        MediaContentRepository.resetCatalogForTest()
        NeliAdManager.resetNoFillState()
        NeliAdManager.resetInterstitialCooldownForTest()
        NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = false)
        NeliAdManager.setPlacementConfig(AdPlacementConfig())
        NeliThemeManager.setTvModeSetting(context, null)
        NeliAdminManager.setAdminSessionActive(context, false)
    }

    @Test
    fun `1_automatic_detection_and_persistent_scheduled_polling_sync_state`() {
        val sample = MediaContent(
            id = "hn_99100",
            title = "Neon Skyline",
            originalTitle = "Neon Skyline",
            type = "movie",
            posterUrl = "https://cdn.example.com/poster.jpg",
            backdropUrl = "https://cdn.example.com/backdrop.jpg",
            streamUrl = "https://cdn.example.com/neon/index.m3u8",
            genre = "Action",
            duration = "112m",
            rating = "8.1",
            synopsis = "Action thriller",
            releaseYear = "2026",
            providerId = "99100",
            providerName = HongniuApiService.PROVIDER_NAME
        )

        val firstImport = MediaContentRepository.mergeProviderRecordsSafely(listOf(sample), emptyMap())
        assertEquals(1, firstImport.savedNew)
        assertEquals(0, firstImport.updated)

        // Incremental re-check updates existing record rather than duplicating it
        val secondImport = MediaContentRepository.mergeProviderRecordsSafely(listOf(sample), emptyMap())
        assertEquals(0, secondImport.savedNew)
        assertEquals(1, secondImport.updated)
        assertEquals(1, secondImport.duplicates)

        // Record scheduled polling cursor/timestamps and verify persistence across reloads
        MediaContentRepository.recordProviderSyncResult(
            context = context,
            providerKey = "hongniu",
            success = true,
            cursorOrPage = 5,
            syncedRecordsCount = 240
        )

        val stateBeforeReset = MediaContentRepository.providerSyncStates.value["hongniu"]
        assertNotNull(stateBeforeReset)
        assertFalse("Scheduled polling must never pretend webhooks/realtime", stateBeforeReset!!.supportsWebhooks)
        assertEquals("scheduled_polling", stateBeforeReset.syncMode)
        assertEquals(5, stateBeforeReset.lastCursorOrPage)
        assertEquals(240, stateBeforeReset.totalSyncedRecords)
        assertTrue(stateBeforeReset.lastSuccessAtMs > 0L)

        // Reset in-memory catalog/sync states and reload from SharedPreferences
        MediaContentRepository.resetCatalogForTest()
        MediaContentRepository.loadPersistedProviderSyncStates(context)
        val restored = MediaContentRepository.providerSyncStates.value["hongniu"]
        assertNotNull(restored)
        assertEquals(5, restored!!.lastCursorOrPage)
        assertEquals(240, restored.totalSyncedRecords)
        assertTrue(restored.isHealthy)
        assertTrue(restored.lastSyncAtMs > 0L)
    }

    @Test
    fun `2_multi_version_language_retention_and_no_audio_guessing`() {
        // Never guess audio language from title alone when explicit metadata is absent
        assertEquals("Unknown Language", inferVerifiedAudioLanguage(explicitLanguage = "", narrated = false))
        assertEquals("Swahili Narrated", inferVerifiedAudioLanguage(explicitLanguage = "", narrated = true, narrationLanguage = "Swahili"))
        assertEquals("English", inferVerifiedAudioLanguage(explicitLanguage = "en", narrated = false))
        assertEquals("Chinese", inferVerifiedAudioLanguage(explicitLanguage = "国语", narrated = false))

        val swahiliVersion = MediaContent(
            id = "sw_55001",
            title = "Shadow Horizon",
            originalTitle = "Shadow Horizon",
            type = "movie",
            posterUrl = "https://cdn.example.com/sw_p.jpg",
            backdropUrl = "https://cdn.example.com/sw_b.jpg",
            streamUrl = "https://vz.b-cdn.net/shadow/playlist.m3u8",
            genre = "Thriller",
            duration = "108m",
            rating = "8.0",
            synopsis = "Action film",
            releaseYear = "2024",
            tmdbId = 55001L,
            narrated = true,
            narrationLanguage = "Swahili",
            originalLanguage = "sw",
            providerId = "sw_55001",
            providerName = "neliplay_bunny",
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "bunny_sw",
                    label = "Swahili Narrated",
                    streamUrl = "https://vz.b-cdn.net/shadow/playlist.m3u8",
                    providerName = "neliplay_bunny",
                    providerRecordId = "sw_55001",
                    audioLanguage = "Swahili Narrated"
                )
            )
        )

        val englishVersion = swahiliVersion.copy(
            id = "web_55001",
            narrated = false,
            narrationLanguage = "",
            originalLanguage = "en",
            providerId = "web_55001",
            providerName = "neliplay_web",
            streamUrl = "https://cdn.neliplay.example/en/shadow.m3u8",
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "neli_web_en",
                    label = "English HD",
                    streamUrl = "https://cdn.neliplay.example/en/shadow.m3u8",
                    providerName = "neliplay_web",
                    providerRecordId = "web_55001",
                    audioLanguage = "English"
                )
            )
        )

        val unverifiedVersion = swahiliVersion.copy(
            id = "hn_55001",
            narrated = false,
            narrationLanguage = "",
            originalLanguage = "",
            providerId = "hn_55001",
            providerName = HongniuApiService.PROVIDER_NAME,
            streamUrl = "https://cdn.hongniu.example/unknown/shadow.m3u8",
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "hnm3u8",
                    label = "Hongniu Server",
                    streamUrl = "https://cdn.hongniu.example/unknown/shadow.m3u8",
                    providerName = HongniuApiService.PROVIDER_NAME,
                    providerRecordId = "hn_55001",
                    audioLanguage = inferVerifiedAudioLanguage("", false)
                )
            )
        )

        MediaContentRepository.mergeProviderRecordsSafely(
            listOf(swahiliVersion, englishVersion, unverifiedVersion),
            emptyMap()
        )

        val mergedMatches = MediaContentRepository.mediaCatalog.value.filter { it.tmdbId == 55001L }
        assertEquals("Genuinely different language versions must stay on ONE catalog entry", 1, mergedMatches.size)
        val centralEntry = mergedMatches.first()
        assertEquals(3, centralEntry.playbackSources.size)
        assertEquals(3, centralEntry.availableVersionCount)
        assertTrue(centralEntry.availableLanguages.contains("Swahili Narrated"))
        assertTrue(centralEntry.availableLanguages.contains("English"))
        assertTrue(centralEntry.availableLanguages.contains("Unknown Language"))
    }

    @Test
    fun `3_movie_detail_version_labels_availability_filtering_and_language_filter`() {
        val sources = listOf(
            PlaybackSourceOption(
                sourceName = "sw_main",
                label = "Bunny CDN",
                streamUrl = "https://vz.b-cdn.net/movie/sw.m3u8",
                audioLanguage = "Swahili Narrated",
                isAuthorized = true,
                availabilityStatus = "available"
            ),
            PlaybackSourceOption(
                sourceName = "en_main",
                label = "Global HD",
                streamUrl = "https://cdn.example.com/movie/en.m3u8",
                audioLanguage = "English",
                subtitleLanguage = "Swahili",
                isAuthorized = true,
                availabilityStatus = "available"
            ),
            PlaybackSourceOption(
                sourceName = "dead_mirror",
                label = "Offline Mirror",
                streamUrl = "https://dead.example.com/movie.m3u8",
                audioLanguage = "Hindi",
                isAuthorized = true,
                availabilityStatus = "unavailable"
            ),
            PlaybackSourceOption(
                sourceName = "unauth_mirror",
                label = "Locked Mirror",
                streamUrl = "https://locked.example.com/movie.m3u8",
                audioLanguage = "French",
                isAuthorized = false,
                availabilityStatus = "available"
            )
        )

        val movie = MediaContent(
            id = "mov_versions_1",
            title = "Desert Siege",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://vz.b-cdn.net/movie/sw.m3u8",
            genre = "Action",
            duration = "102m",
            rating = "7.9",
            synopsis = "Action",
            narrated = true,
            narrationLanguage = "Swahili",
            originalLanguage = "sw",
            playbackSources = sources
        )

        // Only authorized & non-unavailable versions count
        assertEquals(2, movie.availableVersionCount)
        assertEquals("English • Swahili Sub (Global HD)", sources[1].resolvedVersionDisplayLabel)
        assertFalse(movie.availableLanguages.contains("Hindi"))
        assertFalse(movie.availableLanguages.contains("French"))

        val swFiltered = MediaContentRepository.filterCatalogByLanguage("Swahili", listOf(movie))
        assertEquals(1, swFiltered.size)
        val koreanFiltered = MediaContentRepository.filterCatalogByLanguage("Korean", listOf(movie))
        assertEquals(0, koreanFiltered.size)

        val topLanguages = MediaContentRepository.getAvailableLanguages(listOf(movie))
        assertEquals("All Languages", topLanguages.first())
        assertTrue(topLanguages.contains("Swahili Narrated"))
        assertTrue(topLanguages.contains("English"))
    }

    @Test
    fun `4_playing_selected_version_url_and_automatic_backup_fallback`() {
        val primaryEn = PlaybackSourceOption(
            sourceName = "en_primary",
            label = "English Server 1",
            streamUrl = "https://cdn.example.com/fail-stream.m3u8",
            audioLanguage = "English",
            isAuthorized = true,
            availabilityStatus = "available"
        )
        val backupSw = PlaybackSourceOption(
            sourceName = "sw_backup",
            label = "Swahili Server 2",
            streamUrl = "https://vz.b-cdn.net/working-swahili/playlist.m3u8",
            audioLanguage = "Swahili Narrated",
            isAuthorized = true,
            availabilityStatus = "available"
        )
        val unavailableHindi = PlaybackSourceOption(
            sourceName = "hi_dead",
            label = "Broken Server",
            streamUrl = "https://broken.example.com/stream.m3u8",
            audioLanguage = "Hindi",
            isAuthorized = true,
            availabilityStatus = "unavailable"
        )

        val media = MediaContent(
            id = "mov_play_select",
            title = "Crossroads",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = primaryEn.streamUrl,
            genre = "Drama",
            duration = "96m",
            rating = "7.6",
            synopsis = "Drama",
            playbackSources = listOf(primaryEn, backupSw, unavailableHindi)
        )

        val channelPrimary = media.toPlayableChannel(selectedSource = primaryEn)
        assertEquals(primaryEn.streamUrl, channelPrimary.streamUrl)

        val channelSwahili = media.toPlayableChannel(selectedSource = backupSw)
        assertEquals(backupSw.streamUrl, channelSwahili.streamUrl)

        // Simulate MediaDetailScreen fallback selection on playback error
        val playableVersions = media.playbackSources.filter {
            it.isAuthorized && it.streamUrl.isNotBlank() &&
                !it.availabilityStatus.equals("unavailable", ignoreCase = true)
        }
        val currentIdx = playableVersions.indexOfFirst { it.streamUrl == primaryEn.streamUrl }
        val nextFallback = playableVersions.getOrNull(currentIdx + 1)
        assertNotNull("Automatic fallback must locate next authorized version", nextFallback)
        assertEquals(backupSw.streamUrl, nextFallback!!.streamUrl)
    }

    @Test
    fun `5_deduplication_merges_same_tmdb_or_normalized_title_year_type_separately`() {
        val movieA = MediaContent(
            id = "prov1_101",
            title = "Golden Dragon (HD)",
            originalTitle = "Golden Dragon",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://p1.example.com/gd.m3u8",
            genre = "Action",
            duration = "100m",
            rating = "8.2",
            synopsis = "Movie A",
            releaseYear = "2024",
            tmdbId = 88221L,
            providerId = "101",
            providerName = "provider_one"
        )

        // Same film from second provider with punctuation differences & missing tmdbId
        val movieADup = movieA.copy(
            id = "prov2_502",
            title = "golden dragon [CAM]",
            originalTitle = "Golden Dragon",
            tmdbId = 0L,
            providerId = "502",
            providerName = "provider_two",
            streamUrl = "https://p2.example.com/gd.m3u8",
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "p2_src",
                    label = "Server 2",
                    streamUrl = "https://p2.example.com/gd.m3u8",
                    providerName = "provider_two",
                    providerRecordId = "502",
                    audioLanguage = "English"
                )
            )
        )

        // Series sharing same title & year MUST remain distinct from Movie
        val seriesSameTitle = movieA.copy(
            id = "prov1_ser_301",
            title = "Golden Dragon",
            type = "series",
            contentTypeTag = "series",
            categoryId = "series",
            tmdbId = 99441L,
            providerId = "301",
            streamUrl = "https://p1.example.com/gd-series.m3u8"
        )

        // Remake from different year MUST remain distinct
        val olderMovieSameTitle = movieA.copy(
            id = "prov1_old_99",
            releaseYear = "2008",
            tmdbId = 1234L,
            providerId = "99",
            streamUrl = "https://p1.example.com/gd-2008.m3u8"
        )

        val counts = MediaContentRepository.mergeProviderRecordsSafely(
            listOf(movieA, movieADup, seriesSameTitle, olderMovieSameTitle),
            emptyMap()
        )
        assertEquals(3, counts.savedNew)
        assertEquals(1, counts.duplicates)
        assertEquals(3, MediaContentRepository.mediaCatalog.value.size)
    }

    @Test
    fun `6_existing_78_swahili_bunny_films_and_live_tv_channels_remain_intact`() {
        val loadedSwahili = MediaContentRepository.loadSwahiliMoviesFromAssetIfNeeded(context)
        assertEquals("All 78 bundled Swahili Bunny films must load intact", 78, loadedSwahili)

        val swahiliCatalog = MediaContentRepository.mediaCatalog.value.filter { it.narrated }
        assertTrue(swahiliCatalog.size >= 78)
        assertTrue(swahiliCatalog.all { it.streamUrl.contains("b-cdn.net", ignoreCase = true) })
        assertTrue(swahiliCatalog.all { it.isSwahiliNarratedMovie })
        assertTrue(swahiliCatalog.all { it.availableLanguages.contains("Swahili Narrated") })

        // Merge an incoming API film — all 78 Bunny films must remain untouched
        val extraApiMovie = MediaContent(
            id = "api_extra_1",
            title = "API Extra Film",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://api.example.com/extra.m3u8",
            genre = "Drama",
            duration = "95m",
            rating = "7.5",
            synopsis = "Extra",
            releaseYear = "2026",
            providerId = "extra_1",
            providerName = HongniuApiService.PROVIDER_NAME
        )
        MediaContentRepository.mergeProviderRecordsSafely(listOf(extraApiMovie), emptyMap())

        val swahiliAfterSync = MediaContentRepository.mediaCatalog.value.filter {
            it.narrated && it.streamUrl.contains("b-cdn.net", ignoreCase = true)
        }
        assertTrue(swahiliAfterSync.size >= 78)

        // Verify Live TV channels repository remains intact
        assertTrue("Live TV channels must remain populated", ChannelRepository.channels.isNotEmpty())
        assertTrue(ChannelRepository.channels.any { it.isLiveBroadcast })
    }

    @Test
    fun `7_isolated_provider_failure_logs_error_without_stopping_other_sources`() {
        val swCount = MediaContentRepository.loadSwahiliMoviesFromAssetIfNeeded(context)
        assertTrue(swCount >= 78)

        MediaContentRepository.recordProviderSyncResult(
            context = context,
            providerKey = "hongniu",
            success = false,
            errorMessage = "HTTP 503 Upstream Timeout"
        )
        MediaContentRepository.recordProviderSyncResult(
            context = context,
            providerKey = "neliplay_web",
            success = true,
            cursorOrPage = 3,
            syncedRecordsCount = 45
        )

        val states = MediaContentRepository.providerSyncStates.value
        val hongniuState = states["hongniu"]!!
        val webState = states["neliplay_web"]!!
        val swState = states["swahili_local"]!!

        assertFalse(hongniuState.isHealthy)
        assertEquals(1, hongniuState.consecutiveFailures)
        assertEquals("HTTP 503 Upstream Timeout", hongniuState.lastError)

        // Healthy sources continue uninterrupted
        assertTrue(webState.isHealthy)
        assertEquals(45, webState.totalSyncedRecords)
        assertTrue(swState.isHealthy)
        assertTrue(MediaContentRepository.mediaCatalog.value.size >= 78)
    }

    @Test
    fun `8_freshness_classification_never_labels_older_films_as_new_release`() {
        val currentYear = 2026
        val nowMs = 1_780_000_000_000L

        val film2026 = MediaContent(
            id = "f_2026",
            title = "Future Strike",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/2026.m3u8",
            genre = "Action",
            duration = "110m",
            rating = "8.0",
            synopsis = "New release",
            releaseYear = "2026",
            lastSyncedAtMs = nowMs
        )
        val classic1998NewlyAvailable = film2026.copy(
            id = "f_1998",
            title = "Classic 1998 Film",
            releaseYear = "1998",
            newlyAvailableAtMs = nowMs - 3_600_000L
        )
        val film2010AddedToday = film2026.copy(
            id = "f_2010",
            title = "Library Addition 2010",
            releaseYear = "2010",
            newlyAvailableAtMs = 0L,
            lastSyncedAtMs = nowMs - 7_200_000L
        )
        val film2005OldSync = film2026.copy(
            id = "f_2005",
            title = "Older Archive Film",
            releaseYear = "2005",
            newlyAvailableAtMs = 0L,
            lastSyncedAtMs = nowMs - (30L * 24L * 3600L * 1000L)
        )

        assertEquals(FreshnessCategory.NEW_RELEASE, MediaContentRepository.classifyFreshness(film2026, currentYear, nowMs))
        assertEquals(
            FreshnessCategory.NEWLY_AVAILABLE,
            MediaContentRepository.classifyFreshness(classic1998NewlyAvailable, currentYear, nowMs)
        )
        assertEquals(
            FreshnessCategory.NEWLY_ADDED,
            MediaContentRepository.classifyFreshness(film2010AddedToday, currentYear, nowMs)
        )
        assertEquals(FreshnessCategory.CATALOG, MediaContentRepository.classifyFreshness(film2005OldSync, currentYear, nowMs))
    }

    @Test
    fun `9_ad_placement_rules_global_guards_and_non_gating_compliance`() {
        // Interstitial frequency cap must be strictly >= 10 minutes
        assertTrue(NeliAdManager.INTERSTITIAL_COOLDOWN_MS >= 600_000L)

        // Configurable placement toggles defaults check
        val defaultCfg = NeliAdManager.placementConfig.value
        assertTrue(defaultCfg.homepageBannerEnabled)
        assertTrue(defaultCfg.homepageNativeEnabled)
        assertEquals(7, defaultCfg.searchNativeInterval)
        assertTrue(defaultCfg.movieDetailsMrecEnabled)
        assertTrue(defaultCfg.seriesDetailsAdEnabled)
        assertTrue(defaultCfg.playerPortraitBannerEnabled)
        assertTrue(defaultCfg.shortsFeedNativeEnabled)
        assertTrue(defaultCfg.shortsPlayerBannerEnabled)
        assertTrue(defaultCfg.optionalRewardedEnabled)

        // Global Guard: Loading or error state suppresses interstitials
        NeliAdManager.setCatalogLoadingOrErrorState(isLoading = true, hasError = false)
        assertFalse(NeliAdManager.canShowInterstitialNow())
        NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = true)
        assertFalse(NeliAdManager.canShowInterstitialNow())
        NeliAdManager.setCatalogLoadingOrErrorState(isLoading = false, hasError = false)
        assertTrue(NeliAdManager.canShowInterstitialNow())

        // Video start must never block playback behind an interstitial
        var startedPlayback = false
        NeliAdManager.showChannelOpeningAd(
            activity = null,
            channelName = "Azam One",
            channelId = "ch_azam_one",
            onProceed = { startedPlayback = true }
        )
        assertTrue("showChannelOpeningAd must proceed immediately without blocking", startedPlayback)

        // Optional rewarded ad is opt-in and never blocks free actions when disabled/unavailable
        var skippedGracefully = false
        NeliAdManager.setPlacementConfig(AdPlacementConfig(optionalRewardedEnabled = false))
        NeliAdManager.offerOptionalRewardedAd(
            activity = null,
            onRewardEarned = {},
            onSkippedOrUnavailable = { skippedGracefully = true }
        )
        assertTrue(skippedGracefully)

        // Admin / Smart TV strictly suppress all ads
        assertTrue(NeliAdManager.isAdsAllowed(context))
        NeliAdminManager.setAdminSessionActive(context, true)
        assertFalse("Admin session must never show ads", NeliAdManager.isAdsAllowed(context))
        NeliAdminManager.setAdminSessionActive(context, false)

        NeliThemeManager.setTvModeSetting(context, true)
        assertFalse("Smart TV mode must never show ads", NeliAdManager.isAdsAllowed(context))
    }

    @Test
    fun `10_web_catalog_parses_swahili_and_english_versions_and_detail_discovers_all_languages`() {
        val apiJson = """
            {
              "items": [
                {
                  "id": "mov_72h_sw",
                  "title": "72 Hours (Swahili)",
                  "type": "movie",
                  "language": "sw",
                  "narrated": true,
                  "narrationLanguage": "Swahili",
                  "releaseYear": "2024",
                  "streamUrl": "https://cdn.example.com/72hours-sw.m3u8"
                },
                {
                  "id": "mov_72h_en",
                  "title": "72 Hours - English Version",
                  "type": "movie",
                  "language": "en",
                  "releaseYear": "2024",
                  "streamUrl": "https://cdn.example.com/72hours-en.m3u8"
                }
              ]
            }
        """.trimIndent()

        val parsed = NeliDeepLinkManager.parseAndroidCatalogPagePayload(apiJson)
        assertEquals(2, parsed.size)

        MediaContentRepository.mergeProviderRecordsSafely(parsed, emptyMap())
        val mergedCatalog = MediaContentRepository.mediaCatalog.value
        assertEquals("Swahili & English entries of 72 Hours merge into ONE central movie", 1, mergedCatalog.size)

        val movie72 = mergedCatalog.first()
        val detailVersions = MediaContentRepository.findAllLanguageVersionsInCatalog(movie72, mergedCatalog)
        assertEquals(2, detailVersions.size)
        assertTrue(detailVersions.any { it.audioLanguage.contains("Swahili", ignoreCase = true) && it.streamUrl.contains("72hours-sw") })
        assertTrue(detailVersions.any { it.audioLanguage.equals("English", ignoreCase = true) && it.streamUrl.contains("72hours-en") })

        // Cross-catalog fallback even if two separate year entries existed in catalog
        val siblingEn = movie72.copy(
            id = "mov_72h_en_sep",
            releaseYear = "2025",
            narrated = false,
            narrationLanguage = "",
            originalLanguage = "en",
            streamUrl = "https://cdn.example.com/72hours-en-2025.m3u8",
            playbackSources = emptyList()
        )
        val crossVersions = MediaContentRepository.findAllLanguageVersionsInCatalog(movie72, listOf(movie72, siblingEn))
        assertEquals(3, crossVersions.size)
    }

    @Test
    fun `11_automatic_sync_pulls_and_merges_new_episodes_for_series_tv_and_short_drama`() {
        val initialSeries = MediaContent(
            id = "hn_ser_700",
            title = "CEO Hidden Heir",
            type = "series",
            contentTypeTag = "short_drama",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/ceo/ep1.m3u8",
            genre = "Short Drama",
            duration = "2 Eps",
            rating = "8.4",
            synopsis = "Short drama",
            releaseYear = "2026",
            numberOfEpisodes = 2,
            providerId = "700",
            providerName = HongniuApiService.PROVIDER_NAME
        )
        val ep1 = EpisodeItem(
            id = "hn_ser_700_s1e1",
            seriesId = "hn_ser_700",
            seasonNumber = 1,
            episodeNumber = 1,
            name = "Episode 1",
            overview = "",
            stillPath = "",
            streamUrl = "https://cdn.example.com/ceo/ep1.m3u8"
        )
        val ep2 = EpisodeItem(
            id = "hn_ser_700_s1e2",
            seriesId = "hn_ser_700",
            seasonNumber = 1,
            episodeNumber = 2,
            name = "Episode 2",
            overview = "",
            stillPath = "",
            streamUrl = "https://cdn.example.com/ceo/ep2.m3u8"
        )
        MediaContentRepository.mergeProviderRecordsSafely(listOf(initialSeries), mapOf("hn_ser_700" to listOf(ep1, ep2)))
        assertEquals(2, MediaContentRepository.getEpisodesForSeries("hn_ser_700").size)

        // Subsequent automatic poll finds Episode 3 & Episode 4 released upstream
        val ep3 = EpisodeItem(
            id = "hn_ser_700_s1e3",
            seriesId = "hn_ser_700",
            seasonNumber = 1,
            episodeNumber = 3,
            name = "Episode 3",
            overview = "",
            stillPath = "",
            streamUrl = "https://cdn.example.com/ceo/ep3.m3u8"
        )
        val ep4 = EpisodeItem(
            id = "hn_ser_700_s1e4",
            seriesId = "hn_ser_700",
            seasonNumber = 1,
            episodeNumber = 4,
            name = "Episode 4",
            overview = "",
            stillPath = "",
            streamUrl = "https://cdn.example.com/ceo/ep4.m3u8"
        )
        val updatedSeries = initialSeries.copy(numberOfEpisodes = 4, remarks = "4 Eps")
        val mergeRes = MediaContentRepository.mergeProviderRecordsSafely(
            listOf(updatedSeries),
            mapOf("hn_ser_700" to listOf(ep1, ep2, ep3, ep4))
        )

        assertEquals(2, mergeRes.addedEpisodes)
        val latestEpisodes = MediaContentRepository.getEpisodesForSeries("hn_ser_700")
        assertEquals(4, latestEpisodes.size)
        val latestSeries = MediaContentRepository.getMediaById("hn_ser_700")!!
        assertEquals(4, latestSeries.numberOfEpisodes)
        assertTrue(latestSeries.newlyAvailableAtMs > 0L)
    }

    @Test
    fun `12_same_version_update_never_reprompts_installed_v2_5_users`() {
        NeliAppUpdateManager.resetSessionPopupStateForTest()
        NeliAppUpdateManager.initialize(context)

        val sameVersionReleaseJson = """
            {
              "tag_name": "v2.5",
              "name": "NeliPlay v2.5 Official Release",
              "published_at": "2026-12-30T12:00:00Z",
              "assets": [
                {
                  "name": "Nelitv.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v2.5/Nelitv.apk",
                  "updated_at": "2026-12-30T12:05:00Z"
                }
              ]
            }
        """.trimIndent()

        val parsed = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = sameVersionReleaseJson,
            currentVersionTag = NeliAppUpdateManager.getEffectiveInstalledVersionTag(context),
            installedPackageUpdateTimeMs = 1_700_000_000_000L,
            alreadyInstalledFingerprint = ""
        )
        assertNotNull(parsed)
        assertFalse("Installed v2.5 users must never be prompted to update to v2.5", parsed!!.isNewUpdateAvailable)
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // Cloud config pushing "2.5" or "v2.5" must also suppress any re-prompt
        NeliAppUpdateManager.applyCloudUpdateInfo(
            latestVersion = "v2.5",
            apkUrl = "https://github.com/baynith1/Nelitv/releases/download/v2.5/Nelitv.apk",
            whatsNewNotes = "Latest production build",
            isMandatory = true
        )
        assertFalse(NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // Foreground re-entry keeps popup suppressed when on same version
        NeliAppUpdateManager.onAppEnteredForeground(context)
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // Genuinely newer tag (v2.6) DOES notify properly
        NeliAppUpdateManager.applyCloudUpdateInfo(
            latestVersion = "v2.6",
            apkUrl = "https://github.com/baynith1/Nelitv/releases/download/v2.6/Nelitv.apk",
            whatsNewNotes = "Newer v2.6 update",
            isMandatory = false
        )
        assertTrue(NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)
        assertTrue(NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // Clean up back to installed v2.5 baseline
        NeliAppUpdateManager.applyCloudUpdateInfo(
            latestVersion = "v2.5",
            apkUrl = "",
            whatsNewNotes = ""
        )
        NeliAppUpdateManager.reconcileInstalledPackageState(context)
        assertFalse(NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)
    }

    @Test
    fun `13_duplicate_same_movie_across_languages_and_post_translation_merges_cleanly`() {
        val swEntry = MediaContent(
            id = "mov_72h_sw_noyear",
            title = "72 Hours (Swahili)",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/72hours-sw.m3u8",
            genre = "Action",
            duration = "1h 45m",
            rating = "8.1",
            synopsis = "Action thriller narrated in Swahili",
            releaseYear = "",
            narrated = true,
            narrationLanguage = "Swahili",
            originalLanguage = "sw"
        )
        val enEntry = MediaContent(
            id = "mov_72h_en_colon",
            title = "72 Hours: English Version",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/72hours-en.m3u8",
            genre = "Action",
            duration = "1h 45m",
            rating = "8.1",
            synopsis = "Action thriller in English",
            releaseYear = "2024",
            narrated = false,
            originalLanguage = "en"
        )

        MediaContentRepository.mergeProviderRecordsSafely(listOf(swEntry, enEntry), emptyMap())
        val afterFirstMerge = MediaContentRepository.mediaCatalog.value
        assertEquals("Blank-year Swahili and English versions of 72 Hours must merge into 1 card", 1, afterFirstMerge.size)
        val unified = afterFirstMerge.first()
        assertEquals("Unified title must drop trailing language tag", "72 Hours", unified.title)

        val versions = MediaContentRepository.findAllLanguageVersionsInCatalog(unified, afterFirstMerge)
        assertEquals(2, versions.size)
        assertTrue(versions.any { it.audioLanguage.contains("Swahili", ignoreCase = true) })
        assertTrue(versions.any { it.audioLanguage.equals("English", ignoreCase = true) })

        // Post-translation convergence: simulate two records whose CJK title just translated to match an English card
        MediaContentRepository.resetCatalogForTest(
            catalog = listOf(
                enEntry.copy(id = "mov_dragon_en", title = "Hidden Shadow", tmdbId = 55110L),
                enEntry.copy(
                    id = "mov_dragon_zh_translated",
                    title = "Hidden Shadow",
                    originalLanguage = "zh",
                    streamUrl = "https://cdn.example.com/hidden-shadow-zh.m3u8",
                    tmdbId = 55110L
                )
            )
        )
        MediaContentRepository.deduplicateCatalogSafely()
        val deduped = MediaContentRepository.mediaCatalog.value
        assertEquals(1, deduped.size)
        val postDedupVersions = MediaContentRepository.findAllLanguageVersionsInCatalog(deduped.first(), deduped)
        assertEquals(2, postDedupVersions.size)
        assertTrue(postDedupVersions.any { it.audioLanguage.equals("English", ignoreCase = true) })
        assertTrue(postDedupVersions.any { it.audioLanguage.contains("Chinese", ignoreCase = true) })
    }
}
