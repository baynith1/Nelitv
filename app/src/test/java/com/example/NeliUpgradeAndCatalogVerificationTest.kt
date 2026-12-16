package com.example

import android.app.Application
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import com.example.ads.NeliAdManager
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.NeliWatchProgressManager
import com.example.model.AvailabilityStatus
import com.example.model.ContentClassification
import com.example.model.MediaContent
import com.example.model.PlaybackSourceOption
import com.example.model.TmdbMatchStatus
import com.example.notifications.DailyNotificationReceiver
import com.example.notifications.NeliNotificationScheduler
import com.example.security.NeliMidnightSecurityManager
import com.example.ui.NeliViewModel
import com.example.ui.components.BottomNavTab
import com.example.ui.screens.buildSmartRecommendedForYou
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NeliUpgradeAndCatalogVerificationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        NeliAdManager.resetNoFillState()
        NeliAdManager.setMidnightContentActive(false)
        NeliMidnightSecurityManager.resetCustomMidnightPinByReRegistration(context)
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(false)
    }

    @After
    fun tearDown() {
        NeliAdManager.resetNoFillState()
        NeliAdManager.setMidnightContentActive(false)
        NeliMidnightSecurityManager.resetCustomMidnightPinByReRegistration(context)
        MediaContentRepository.setUserInterests(context, emptySet())
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(false)
    }

    @Test
    fun `canonical merge combines multi-language sources and promotes tmdb discovery cleanly`() {
        val tmdbDiscoveryOnly = MediaContent(
            id = "tmdb_test_brand_new_day_999",
            title = "Spider-Man: Brand New Day",
            originalTitle = "Spider-Man: Brand New Day",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/spidey_test.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/spidey_bg.jpg",
            streamUrl = "",
            genre = "Action",
            duration = "132m",
            rating = "8.4",
            synopsis = "TMDB verified upcoming/discovered release",
            releaseYear = "2026",
            releaseDate = "2026-01-10",
            tmdbId = 999888777L,
            tmdbMatchStatus = TmdbMatchStatus.MATCHED,
            isComingSoon = true,
            isTmdbDiscoveryOnly = true,
            downloadEnabled = false,
            allowDownload = false
        )

        val upcomingFuture = tmdbDiscoveryOnly.copy(
            id = "tmdb_future_2099",
            title = "Future Odyssey",
            releaseYear = "2099",
            releaseDate = "2099-12-01",
            tmdbId = 999888778L
        )
        assertEquals(AvailabilityStatus.UPCOMING, upcomingFuture.resolvedAvailabilityStatus())
        assertFalse(upcomingFuture.hasPlayableStream)

        val sourceOriginal = MediaContent(
            id = "hn_spidey_orig",
            title = "Spider-Man: Brand New Day",
            originalTitle = "Spider-Man: Brand New Day",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/spidey_original.m3u8",
            genre = "Action",
            duration = "132m",
            rating = "8.4",
            synopsis = "",
            releaseYear = "2026",
            originalLanguage = "en",
            tmdbId = 999888777L,
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "hnm3u8",
                    label = "Original Audio (English)",
                    streamUrl = "https://cdn.example.com/spidey_original.m3u8",
                    providerName = "Hongniu",
                    providerRecordId = "hn_1",
                    audioLanguage = "Original Audio (English)",
                    isAuthorized = true,
                    availabilityStatus = "available"
                )
            )
        )

        val sourceMandarin = MediaContent(
            id = "hn_spidey_zh",
            title = "Spider-Man: Brand New Day (Mandarin)",
            originalTitle = "Spider-Man: Brand New Day",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/spidey_mandarin.m3u8",
            genre = "Action",
            duration = "132m",
            rating = "8.4",
            synopsis = "",
            releaseYear = "2026",
            originalLanguage = "zh",
            tmdbId = 999888777L,
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "hnm3u8_zh",
                    label = "Mandarin Dubbed",
                    streamUrl = "https://cdn.example.com/spidey_mandarin.m3u8",
                    providerName = "Hongniu",
                    providerRecordId = "hn_2",
                    audioLanguage = "Mandarin Dubbed",
                    isAuthorized = true,
                    availabilityStatus = "available"
                )
            )
        )

        MediaContentRepository.mergeProviderRecordsSafely(listOf(tmdbDiscoveryOnly), emptyMap())
        MediaContentRepository.mergeProviderRecordsSafely(listOf(sourceOriginal, sourceMandarin), emptyMap())
        MediaContentRepository.deduplicateCatalogSafely()

        val merged = MediaContentRepository.mediaCatalog.value.firstOrNull { it.tmdbId == 999888777L }
        assertNotNull("Canonical TMDB item must exist after merge", merged)
        merged!!
        assertFalse("Playable stream promotion must clear discovery-only flag", merged.isTmdbDiscoveryOnly)
        assertFalse("Playable stream promotion must clear coming-soon flag", merged.isComingSoon)
        assertEquals(AvailabilityStatus.AVAILABLE, merged.resolvedAvailabilityStatus())
        assertTrue(merged.hasPlayableStream)
        assertTrue(merged.availableVersionCount >= 2)
        assertTrue(merged.availableLanguages.any { it.contains("Original", ignoreCase = true) || it.contains("English", ignoreCase = true) })
        assertTrue(merged.availableLanguages.any { it.contains("Mandarin", ignoreCase = true) })
    }

    @Test
    fun `pick interest persists across reloads and boosts matching recommendations`() {
        MediaContentRepository.setUserInterests(context, emptySet())
        MediaContentRepository.toggleUserInterest(context, "Sci-Fi")
        MediaContentRepository.toggleUserInterest(context, "Thriller")
        MediaContentRepository.loadUserInterests(context)

        assertEquals(setOf("Sci-Fi", "Thriller"), MediaContentRepository.userInterests.value)

        val romItem = MediaContent(
            id = "rec_rom_1",
            title = "Quiet Romance",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/rom.jpg",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/rom.m3u8",
            genre = "Romance",
            duration = "100m",
            rating = "7.0",
            synopsis = "Romance",
            releaseYear = "2024"
        )
        val scifiItem = MediaContent(
            id = "rec_scifi_1",
            title = "Orbital Horizon",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/scifi.jpg",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/scifi.m3u8",
            genre = "Sci-Fi, Thriller",
            duration = "120m",
            rating = "8.8",
            synopsis = "Sci-Fi Thriller",
            releaseYear = "2026"
        )

        val recommended = buildSmartRecommendedForYou(
            catalog = listOf(romItem, scifiItem),
            continueWatching = emptyList(),
            watchlistIds = emptySet(),
            selectedInterests = MediaContentRepository.userInterests.value,
            limit = 5
        )
        assertEquals("rec_scifi_1", recommended.firstOrNull()?.id)
    }

    @Test
    fun `hongniu 0CCCCS and typeId 21 classify as Midnight while hardcore tokens stay excluded`() {
        val cat0cccs = HongniuApiService.normalizeCategory(21, "0CCCCS")
        val catLunli = HongniuApiService.normalizeCategory(21, "伦理片")
        val catHardcore = HongniuApiService.normalizeCategory(50, "色情片")

        assertEquals("mature_romance", cat0cccs.contentType)
        assertEquals("mature_romance", catLunli.contentType)
        assertTrue(catHardcore.isAdultExcluded)

        assertEquals(
            ContentClassification.MIDNIGHT,
            HongniuApiService.classifyProviderRecord(cat0cccs, "Midnight Desire", "0CCCCS")
        )
        assertEquals(
            ContentClassification.EXCLUDED,
            HongniuApiService.classifyProviderRecord(cat0cccs, "av女优 无码", "伦理片")
        )
        assertEquals(
            ContentClassification.EXCLUDED,
            HongniuApiService.classifyProviderRecord(catHardcore, "Any", "色情片")
        )
    }

    @Test
    fun `midnight security enforces 18 plus DOB, lockout after 5 failures, birthday reset, and device lock upgrade`() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 14) }
        assertFalse(NeliMidnightSecurityManager.prefersSystemDeviceAuth(context))

        // Reject under-18 DOB
        val minorSetup = NeliMidnightSecurityManager.registerAdultAccountWithDobAndPin(
            context = context,
            dobIso = "2010-05-01",
            pin = "4821",
            nowCalendar = now
        )
        assertFalse("Minor DOB must be rejected", minorSetup.success)

        // Accept 18+ DOB + PIN
        val adultSetup = NeliMidnightSecurityManager.registerAdultAccountWithDobAndPin(
            context = context,
            dobIso = "1996-03-20",
            pin = "4821",
            nowCalendar = now
        )
        assertTrue("Adult 18+ setup should succeed", adultSetup.success)
        assertTrue(NeliMidnightSecurityManager.isMidnightUnlocked.value)

        // Lock & verify brute-force lockout after 5 wrong PINs
        NeliMidnightSecurityManager.lockMidnight(context)
        assertFalse(NeliMidnightSecurityManager.isMidnightUnlocked.value)

        repeat(NeliMidnightSecurityManager.MAX_PIN_ATTEMPTS - 1) { idx ->
            val attempt = NeliMidnightSecurityManager.verifyCustomPinWithLockout(context, "000$idx", nowMs = 10_000L + idx)
            assertFalse(attempt.success)
            assertEquals(0L, attempt.lockoutSecondsRemaining)
        }
        val lockedOut = NeliMidnightSecurityManager.verifyCustomPinWithLockout(context, "9999", nowMs = 20_000L)
        assertFalse(lockedOut.success)
        assertTrue("5th wrong PIN must lock out for 60s", lockedOut.lockoutSecondsRemaining >= 59L)

        // Correct PIN after lockout expiry succeeds
        val unlockedAfterCooldown = NeliMidnightSecurityManager.verifyCustomPinWithLockout(
            context = context,
            pin = "4821",
            nowMs = 20_000L + NeliMidnightSecurityManager.LOCKOUT_DURATION_MS + 1_000L
        )
        assertTrue(unlockedAfterCooldown.success)

        // Birthday reset in Me page checks DOB match & locks Midnight afterward
        val wrongDobReset = NeliMidnightSecurityManager.resetCustomPinWithBirthday(
            context = context,
            dobIso = "1990-01-01",
            newPin = "9911",
            nowCalendar = now
        )
        assertFalse("Mismatched birthday must fail reset", wrongDobReset.success)

        val validReset = NeliMidnightSecurityManager.resetCustomPinWithBirthday(
            context = context,
            dobIso = "1996-03-20",
            newPin = "9911",
            nowCalendar = now
        )
        assertTrue("Matching birthday must reset PIN", validReset.success)
        assertFalse("Midnight must stay locked after PIN reset", NeliMidnightSecurityManager.isMidnightUnlocked.value)
        assertTrue(NeliMidnightSecurityManager.verifyCustomPin(context, "9911"))

        // Scenario C: User later configures Android device screen lock -> prefers real OS auth
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        Shadows.shadowOf(km).setIsDeviceSecure(true)
        assertTrue(
            "App must upgrade to Android device authentication as soon as screen lock is enabled",
            NeliMidnightSecurityManager.prefersSystemDeviceAuth(context)
        )
    }

    @Test
    fun `viewmodel retains ranking genre page across player transition and keeps home offline when cached`() {
        val vm = NeliViewModel(context.applicationContext as Application)
        vm.openGenrePage("Ranking")
        assertEquals("Ranking", vm.activeGenrePage.value)
        vm.closeGenrePage()
        assertEquals(null, vm.activeGenrePage.value)

        // Ensure cached movie keeps user on HOME when going offline
        MediaContentRepository.mergeProviderRecordsSafely(
            listOf(
                MediaContent(
                    id = "offline_keep_home_1",
                    title = "Cached Cinema",
                    type = "movie",
                    posterUrl = "https://image.tmdb.org/t/p/w500/cached.jpg",
                    backdropUrl = "",
                    streamUrl = "https://cdn.example.com/cached.m3u8",
                    genre = "Drama",
                    duration = "100m",
                    rating = "8.0",
                    synopsis = "Cached"
                )
            ),
            emptyMap()
        )
        vm.selectTab(BottomNavTab.HOME)
        vm.updateOfflineState(true)
        assertEquals(BottomNavTab.HOME, vm.selectedTab.value)
    }

    @Test
    fun `zero boot auto start, pip action contract, and offline unclosed spotlight notification work properly`() {
        // 1. Zero RECEIVE_BOOT_COMPLETED permission & non-exported receiver
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_RECEIVERS
        )
        val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertFalse(
            "App must NOT request RECEIVE_BOOT_COMPLETED so it never auto-starts at boot",
            permissions.contains("android.permission.RECEIVE_BOOT_COMPLETED")
        )
        val notifReceiver = pkgInfo.receivers?.firstOrNull {
            it.name == DailyNotificationReceiver::class.java.name
        }
        assertNotNull(notifReceiver)
        assertFalse("DailyNotificationReceiver must remain non-exported", notifReceiver!!.exported)

        // 2. PiP Play/Pause toggle action constant is wired
        assertEquals("com.nelitv.app.ACTION_PIP_TOGGLE_PLAY_PAUSE", MainActivity.ACTION_PIP_TOGGLE_PLAY_PAUSE)

        // 3. Offline Ongoing Spotlight Bar posts with FLAG_ONGOING_EVENT & rotates cleanly offline
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        Shadows.shadowOf(cm).setDefaultNetworkActive(false)
        @Suppress("DEPRECATION")
        Shadows.shadowOf(cm).setActiveNetworkInfo(null)

        MediaContentRepository.mergeProviderRecordsSafely(
            listOf(
                MediaContent(
                    id = "spotlight_adult_excluded",
                    title = "Midnight Secret Only",
                    type = "movie",
                    posterUrl = "",
                    backdropUrl = "",
                    streamUrl = "https://cdn.example.com/adult.m3u8",
                    genre = "Mature Drama",
                    duration = "90m",
                    rating = "18+",
                    synopsis = "Adult",
                    classification = ContentClassification.MIDNIGHT
                ),
                MediaContent(
                    id = "spotlight_safe_a",
                    title = "Aurora Rescue",
                    type = "movie",
                    posterUrl = "",
                    backdropUrl = "",
                    streamUrl = "https://cdn.example.com/aurora.m3u8",
                    genre = "Action",
                    duration = "110m",
                    rating = "8.2",
                    synopsis = "Action movie"
                ),
                MediaContent(
                    id = "spotlight_safe_b",
                    title = "Velvet Horizon",
                    type = "movie",
                    posterUrl = "",
                    backdropUrl = "",
                    streamUrl = "https://cdn.example.com/velvet.m3u8",
                    genre = "Drama",
                    duration = "105m",
                    rating = "7.9",
                    synopsis = "Drama movie"
                )
            ),
            emptyMap()
        )
        NeliWatchProgressManager.initialize(context)
        NeliWatchProgressManager.setNotificationToggles(context, dailyMovies = true)

        NeliNotificationScheduler.showOrRotateOngoingSpotlightBar(context, advanceIndex = false)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activeBefore = Shadows.shadowOf(nm).allNotifications
            .firstOrNull { (it.flags and Notification.FLAG_ONGOING_EVENT) != 0 }
        assertNotNull("Unclosed ongoing spotlight notification must be posted", activeBefore)
        val titleBefore = activeBefore!!.extras.getString(Notification.EXTRA_TITLE).orEmpty()
        assertFalse("Adult content must never appear in Spotlight Bar", titleBefore.contains("Midnight Secret Only"))

        // Trigger Next Movie offline rotation via receiver
        DailyNotificationReceiver().onReceive(
            context,
            Intent(NeliNotificationScheduler.ACTION_NEXT_ONGOING_MOVIE)
        )
        val activeAfter = Shadows.shadowOf(nm).getNotification(NeliNotificationScheduler.NOTIFICATION_ID_ONGOING_SPOTLIGHT)
        assertNotNull(activeAfter)
        assertTrue((activeAfter.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        val titleAfter = activeAfter.extras.getString(Notification.EXTRA_TITLE).orEmpty()
        assertFalse("Adult content must stay excluded after rotation", titleAfter.contains("Midnight Secret Only"))
    }

    @Test
    fun `unity ads diagnostics and midnight ad suppression behave strictly`() {
        assertEquals(BuildConfig.DEBUG, NeliAdManager.IS_TEST_MODE_ENABLED)
        assertEquals("800534255", NeliAdManager.UNITY_GAME_ID)
        assertEquals("11270749429576", NeliAdManager.UNITY_ORG_CORE_ID)
        val t0 = 5_000_000L
        NeliAdManager.recordInlineAdFailure("banner_diag_test", t0)
        assertFalse(NeliAdManager.canRequestInlineAd("banner_diag_test", t0 + 89_000L))
        assertTrue(NeliAdManager.canRequestInlineAd("banner_diag_test", t0 + 91_000L))
        NeliAdManager.resetNoFillState()

        NeliAdManager.initialize(context)
        assertTrue(NeliAdManager.isAdsAllowed(context))

        NeliAdManager.setMidnightContentActive(true)
        assertFalse("Midnight screen must suppress all Unity Ads", NeliAdManager.isAdsAllowed(context))
        val snap = NeliAdManager.refreshDiagnosticsSnapshot()
        assertTrue(snap.isMidnightSuppressed)
        assertEquals(BuildConfig.DEBUG, snap.isTestModeEnabled)
        assertEquals("800534255", snap.gameId)

        NeliAdManager.setMidnightContentActive(false)
        assertTrue(NeliAdManager.isAdsAllowed(context))
    }

    @Test
    fun `startio repeated no-fill errors escalate exponentially from 3m to 10m to prevent ad log storms`() {
        NeliAdManager.resetNoFillState()
        val t0 = 10_000_000L

        // Wave 1: banner + native fail -> 3 minute global pause
        NeliAdManager.recordInlineAdFailure("banner_home_1", t0)
        NeliAdManager.recordFormatNoFill("native", t0 + 1_000L)
        assertTrue(NeliAdManager.isInGlobalNoFillPause(t0 + 60_000L))
        assertFalse(NeliAdManager.isInGlobalNoFillPause(t0 + 182_000L))

        // Wave 2: next probe still gets NO FILL -> must immediately jump to 10-minute pause (never 90s loop)
        NeliAdManager.recordInlineAdFailure("banner_home_2", t0 + 183_000L)
        assertTrue("2nd wave NO FILL must stay paused at 5 minutes", NeliAdManager.isInGlobalNoFillPause(t0 + 480_000L))
        assertFalse("2nd wave pause lifts after 10 minutes", NeliAdManager.isInGlobalNoFillPause(t0 + 784_000L))

        // Success resets backoff cleanly
        NeliAdManager.recordAdFillSuccess()
        assertFalse(NeliAdManager.isInGlobalNoFillPause(t0 + 785_000L))
        assertTrue(NeliAdManager.canRequestInlineAd("banner_home_2", t0 + 785_000L))
    }

    @Test
    fun `hongniuzy stream stays playable even when tmdb enrichment carries a future unreleased date`() {
        val hongniuPrimary = MediaContent(
            id = "hn_michael_stream_1",
            title = "Michael",
            originalTitle = "Michael",
            type = "movie",
            posterUrl = "https://img.hongniuzy.com/michael.jpg",
            backdropUrl = "",
            streamUrl = "https://cdn.hongniuzy.com/michael/index.m3u8",
            genre = "Drama, Music",
            duration = "140m",
            rating = "8.1",
            synopsis = "",
            releaseYear = "2026",
            releaseDate = "2027-04-18",
            tmdbId = 888777666L,
            tmdbMatchStatus = TmdbMatchStatus.MATCHED,
            isComingSoon = false,
            isTmdbDiscoveryOnly = false,
            classification = ContentClassification.GENERAL,
            playbackSources = listOf(
                PlaybackSourceOption(
                    sourceName = "hnm3u8",
                    label = "HD Stream",
                    streamUrl = "https://cdn.hongniuzy.com/michael/index.m3u8",
                    providerName = "Hongniu",
                    providerRecordId = "hn_michael_1",
                    isAuthorized = true,
                    availabilityStatus = "available"
                )
            )
        )

        MediaContentRepository.mergeProviderRecordsSafely(listOf(hongniuPrimary), emptyMap())
        val saved = MediaContentRepository.mediaCatalog.value.firstOrNull { it.id == "hn_michael_stream_1" }
        assertNotNull(saved)
        saved!!
        assertTrue("Playable Hongniuzy stream must stay playable", saved.hasPlayableStream)
        assertFalse("Playable Hongniuzy stream must never become coming soon", saved.isComingSoon)
        assertFalse("Playable Hongniuzy stream must never be marked TMDB discovery only", saved.isTmdbDiscoveryOnly)
        assertEquals(AvailabilityStatus.AVAILABLE, saved.resolvedAvailabilityStatus())
    }

    @Test
    fun `category cast explorer separates Western and Chinese stars and gates playback to in-app streams`() {
        val westernMovie = MediaContent(
            id = "cast_west_1",
            title = "Spider-Man: Brand New Day",
            originalTitle = "Spider-Man: Brand New Day",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/spidey.jpg",
            backdropUrl = "",
            streamUrl = "https://cdn.hongniuzy.com/spidey_bnd.m3u8",
            genre = "Action, Adventure",
            duration = "138m",
            rating = "8.5",
            synopsis = "Action adventure",
            releaseYear = "2026",
            originalLanguage = "en",
            productionCountries = listOf("United States"),
            tmdbId = 1010101L,
            cast = listOf(
                com.example.model.CastMember(id = "tmdb_p_1136406", name = "Tom Holland", role = "Peter Parker", avatarUrl = ""),
                com.example.model.CastMember(id = "tmdb_p_505710", name = "Zendaya", role = "MJ", avatarUrl = "")
            )
        )
        val chineseDrama = MediaContent(
            id = "cast_cn_1",
            title = "Legend of Condor",
            originalTitle = "射雕英雄传",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/condor.jpg",
            backdropUrl = "",
            streamUrl = "https://cdn.hongniuzy.com/condor.m3u8",
            genre = "Action, Wuxia",
            duration = "125m",
            rating = "7.9",
            synopsis = "Chinese martial arts cinema",
            releaseYear = "2025",
            originalLanguage = "zh",
            productionCountries = listOf("China"),
            cast = listOf(
                com.example.model.CastMember(id = "tmdb_p_2101", name = "Xiao Zhan", role = "Guo Jing", avatarUrl = "")
            )
        )
        val unplayableTrailerOnly = MediaContent(
            id = "cast_west_no_stream",
            title = "Unavailable Studio Film",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/none.jpg",
            backdropUrl = "",
            streamUrl = "",
            genre = "Drama",
            duration = "110m",
            rating = "7.0",
            synopsis = "No stream",
            releaseYear = "2026",
            isTmdbDiscoveryOnly = true,
            isComingSoon = true,
            cast = listOf(com.example.model.CastMember(id = "tmdb_p_1136406", name = "Tom Holland", role = "Lead", avatarUrl = ""))
        )

        val catalog = listOf(westernMovie, chineseDrama, unplayableTrailerOnly)
        val westernStars = MediaContentRepository.getCategoryCastProfiles("Western", catalog)
        val chineseStars = MediaContentRepository.getCategoryCastProfiles("Chinese", catalog)

        assertTrue("Western category must include Tom Holland", westernStars.any { it.name == "Tom Holland" })
        assertTrue("Chinese category must include Xiao Zhan", chineseStars.any { it.name == "Xiao Zhan" })

        val playableHit = MediaContentRepository.findCatalogMatchForCastCredit(
            tmdbId = westernMovie.tmdbId ?: 0L,
            title = "Spider-Man: Brand New Day",
            isSeries = false,
            catalog = catalog
        )
        assertNotNull("Playable movie must resolve for in-app playback", playableHit)
        assertEquals("cast_west_1", playableHit!!.id)
        assertTrue(playableHit.hasPlayableStream)

        val blockedHit = MediaContentRepository.findCatalogMatchForCastCredit(
            tmdbId = 0L,
            title = "Unavailable Studio Film",
            isSeries = false,
            catalog = catalog
        )
        assertEquals("Movie without a streaming link must not resolve as playable", null, blockedHit)
    }
}
