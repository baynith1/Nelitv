package com.example

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthenticationRepository
import com.example.data.NeliAppUpdateManager
import com.example.data.TmdbRepository
import com.example.data.local.NeliDatabase
import com.example.model.EpisodeItem
import com.example.model.MediaContent
import com.example.ui.screens.VerticalDramaSlot
import com.example.ui.screens.VerticalPlayerLayoutMode
import com.example.ui.screens.buildVerticalDramaSlots
import com.example.ui.screens.pickInternationalActionHeroMovies
import com.example.ui.screens.resolveVerticalPlayerLayoutMode
import com.example.ui.screens.shouldShowWelcomePopupForVersion
import com.example.ui.theme.NeliResponsiveLayout
import com.example.ui.theme.NeliScreenSizeClass
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [36])
class NeliPlayMultiDeviceAndCoreFlowsTest {

    private var inMemoryDb: NeliDatabase? = null

    @After
    fun tearDown() {
        NeliAppUpdateManager.resetSessionPopupStateForTest()
        inMemoryDb?.close()
        inMemoryDb = null
    }

    @Test
    fun `responsive layout adapts cleanly across small phones standard phones large phones and portrait landscape tablets`() {
        val smallPhone = NeliResponsiveLayout.resolveProfileForDimensions(320, 640, "Itel", "A60")
        assertEquals(NeliScreenSizeClass.COMPACT_SMALL, smallPhone.sizeClass)
        assertTrue(smallPhone.isSmallPhone)
        assertFalse(smallPhone.isTablet)
        assertEquals(2, smallPhone.liveChannelColumns)
        assertEquals(2, smallPhone.discoveryGridColumns)

        val standardPhone = NeliResponsiveLayout.resolveProfileForDimensions(390, 844, "Samsung", "Galaxy A54")
        assertEquals(NeliScreenSizeClass.COMPACT_STANDARD, standardPhone.sizeClass)
        assertFalse(standardPhone.isSmallPhone)
        assertFalse(standardPhone.isTablet)
        assertEquals(2, standardPhone.liveChannelColumns)

        val largePhone = NeliResponsiveLayout.resolveProfileForDimensions(430, 932, "Google", "Pixel 9 Pro")
        assertEquals(NeliScreenSizeClass.COMPACT_LARGE, largePhone.sizeClass)
        assertFalse(largePhone.isTablet)
        assertEquals(3, largePhone.discoveryGridColumns)

        val portraitTablet = NeliResponsiveLayout.resolveProfileForDimensions(800, 1280, "Samsung", "Galaxy Tab S9")
        assertEquals(NeliScreenSizeClass.MEDIUM_TABLET, portraitTablet.sizeClass)
        assertTrue(portraitTablet.isTablet)
        assertTrue(portraitTablet.liveChannelColumns >= 3)
        assertTrue(portraitTablet.discoveryGridColumns >= 4)

        val landscapeTablet = NeliResponsiveLayout.resolveProfileForDimensions(1280, 800, "Samsung", "Galaxy Tab S9 Ultra")
        assertEquals(NeliScreenSizeClass.EXPANDED_TABLET, landscapeTablet.sizeClass)
        assertTrue(landscapeTablet.isTablet)
        assertTrue(landscapeTablet.liveChannelColumns >= 4)
        assertTrue(landscapeTablet.discoveryGridColumns >= 4)
        assertTrue(landscapeTablet.horizontalPadding >= standardPhone.horizontalPadding)
    }

    @Test
    fun `shorts 9to16 player selects responsive layout mode for phones portrait tablets landscape tablets and tv`() {
        assertEquals(
            VerticalPlayerLayoutMode.MOBILE_FULLSCREEN,
            resolveVerticalPlayerLayoutMode(isTvDevice = false, widthDp = 390, heightDp = 844)
        )
        assertEquals(
            VerticalPlayerLayoutMode.MOBILE_FULLSCREEN,
            resolveVerticalPlayerLayoutMode(isTvDevice = false, widthDp = 430, heightDp = 932)
        )
        assertEquals(
            VerticalPlayerLayoutMode.TABLET_PORTRAIT_STAGE,
            resolveVerticalPlayerLayoutMode(isTvDevice = false, widthDp = 800, heightDp = 1280)
        )
        assertEquals(
            VerticalPlayerLayoutMode.TABLET_LANDSCAPE_THEATER,
            resolveVerticalPlayerLayoutMode(isTvDevice = false, widthDp = 1280, heightDp = 800)
        )
        assertEquals(
            VerticalPlayerLayoutMode.TV_THEATER,
            resolveVerticalPlayerLayoutMode(isTvDevice = true, widthDp = 1920, heightDp = 1080)
        )

        val episodes = listOf(
            EpisodeItem(
                id = "ep_1_1",
                seriesId = "short_1",
                seasonNumber = 1,
                episodeNumber = 1,
                name = "Episode 1",
                overview = "Pilot",
                stillPath = "",
                streamUrl = "https://cdn.example.com/s1e1.m3u8"
            ),
            EpisodeItem(
                id = "ep_1_2",
                seriesId = "short_1",
                seasonNumber = 1,
                episodeNumber = 2,
                name = "Episode 2",
                overview = "Twist",
                stillPath = "",
                streamUrl = "https://cdn.example.com/s1e2.m3u8"
            ),
            EpisodeItem(
                id = "ep_2_1",
                seriesId = "short_1",
                seasonNumber = 2,
                episodeNumber = 1,
                name = "Season 2 Premiere",
                overview = "Next chapter",
                stillPath = "",
                streamUrl = "https://cdn.example.com/s2e1.m3u8"
            )
        )

        val season1Slots = buildVerticalDramaSlots("Secret Heir", episodes, activeSeason = 1)
        assertEquals(3, season1Slots.size)
        assertTrue(season1Slots[0] is VerticalDramaSlot.EpisodeSlot)
        assertTrue(season1Slots[1] is VerticalDramaSlot.EpisodeSlot)
        assertTrue(season1Slots[2] is VerticalDramaSlot.NextSeasonTransitionSlot)

        val season2Slots = buildVerticalDramaSlots("Secret Heir", episodes, activeSeason = 2)
        assertEquals(2, season2Slots.size)
        assertTrue(season2Slots[0] is VerticalDramaSlot.EpisodeSlot)
        assertTrue(season2Slots[1] is VerticalDramaSlot.SeriesEndedSlot)
    }

    @Test
    fun `hero slider strictly prioritizes 2026 and 2025 tmdb single movies and excludes series swahili and sports`() {
        val movie2026Tmdb = sampleMedia(
            id = "m_2026_tmdb",
            title = "Hexed",
            type = "movie",
            releaseYear = "2026",
            tmdbId = 9902026L,
            genre = "Action"
        )
        val movie2026InApp = sampleMedia(
            id = "m_2026_app",
            title = "Skyfall Horizon",
            type = "movie",
            releaseYear = "2026",
            tmdbId = 0L,
            genre = "Sci-Fi"
        )
        val movie2025Tmdb = sampleMedia(
            id = "m_2025_tmdb",
            title = "Shadow Protocol",
            type = "movie",
            releaseYear = "2025",
            tmdbId = 8802025L,
            genre = "Thriller"
        )
        val movie2025InApp = sampleMedia(
            id = "m_2025_app",
            title = "Desert Storm Ops",
            type = "movie",
            releaseYear = "2025",
            tmdbId = 0L,
            genre = "Action"
        )
        val movie2022Older = sampleMedia(
            id = "m_2022_old",
            title = "Legacy Strike",
            type = "movie",
            releaseYear = "2022",
            tmdbId = 7702022L,
            genre = "Action"
        )
        val series2026 = sampleMedia(
            id = "s_2026_series",
            title = "Empire Chronicles",
            type = "series",
            releaseYear = "2026",
            tmdbId = 5552026L,
            genre = "Action"
        )
        val swahiliMovie2026 = sampleMedia(
            id = "m_2026_sw",
            title = "Bongo Action",
            type = "movie",
            releaseYear = "2026",
            tmdbId = 6662026L,
            genre = "Action",
            narrated = true,
            narrationLanguage = "Swahili"
        )
        val sportsVod2026 = sampleMedia(
            id = "m_2026_sport",
            title = "Champions Final Replay",
            type = "movie",
            releaseYear = "2026",
            tmdbId = 0L,
            genre = "Sports"
        )

        val spotlight = TmdbRepository.TmdbTrendingSpotlight(
            trendingTmdbIds = setOf(9902026L, 8802025L),
            trendingNormalizedTitles = setOf("hexed", "shadowprotocol"),
            topRatedTmdbIds = setOf(9902026L),
            fetchedAtMs = System.currentTimeMillis()
        )

        val picked = pickInternationalActionHeroMovies(
            catalog = listOf(
                sportsVod2026,
                swahiliMovie2026,
                series2026,
                movie2022Older,
                movie2025InApp,
                movie2025Tmdb,
                movie2026InApp,
                movie2026Tmdb
            ),
            rotationSeed = 1L,
            limit = 5,
            userCountryCode = "US",
            tmdbSpotlight = spotlight
        )

        val ids = picked.map { it.id }
        assertEquals(
            listOf("m_2026_tmdb", "m_2026_app", "m_2025_tmdb", "m_2025_app", "m_2022_old"),
            ids
        )
        assertFalse("TV series must be excluded when single movies are available", "s_2026_series" in ids)
        assertFalse("Swahili narrated movies must stay out of international slider", "m_2026_sw" in ids)
        assertFalse("Sports VOD must stay out of movie hero slider", "m_2026_sport" in ids)
    }

    @Test
    fun `every new app update triggers github update popup and welcome update popup`() {
        NeliAppUpdateManager.resetSessionPopupStateForTest()

        // 1. Strictly newer semantic release v2.6 over v2.5 MUST trigger update popup even if local APK install time is newer
        val releaseV26Json = """
            {
              "tag_name": "v2.6",
              "name": "NeliPlay v2.6 Official Release",
              "html_url": "https://github.com/baynith1/Nelitv/releases/tag/v2.6",
              "published_at": "2026-04-01T10:00:00Z",
              "body": "Faster streaming, tablet Shorts theater, and 2026 TMDB movies.",
              "assets": [
                {
                  "name": "Nelitv.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v2.6/Nelitv.apk",
                  "updated_at": "2026-04-01T10:05:00Z"
                }
              ]
            }
        """.trimIndent()

        val parsedV26 = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = releaseV26Json,
            currentVersionTag = "v2.5",
            installedPackageUpdateTimeMs = System.currentTimeMillis(),
            alreadyInstalledFingerprint = ""
        )
        assertNotNull(parsedV26)
        assertTrue("v2.6 over v2.5 must be flagged as a new update", parsedV26!!.isNewUpdateAvailable)

        NeliAppUpdateManager.triggerHomepageUpdatePopupForNewRelease(parsedV26.versionTag)
        assertTrue("Homepage update popup must open for v2.6", NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // 2. Deferring v2.6 ("Update Later") suppresses only v2.6 in-session, NOT a newer v2.7 release!
        NeliAppUpdateManager.deferUpdateUntilNextLaunch()
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)
        NeliAppUpdateManager.triggerHomepageUpdatePopupForNewRelease("v2.6")
        assertFalse("Deferred v2.6 should stay hidden during same session", NeliAppUpdateManager.showHomepageUpdatePopup.value)

        NeliAppUpdateManager.triggerHomepageUpdatePopupForNewRelease("v2.7")
        assertTrue("A newer v2.7 release arriving mid-session must re-open the update popup immediately", NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // 3. Same semantic version tag (v2.5 vs installed v2.5) NEVER re-prompts even if GitHub timestamps are newer
        val sameTagFresherJson = """
            {
              "tag_name": "v2.5",
              "name": "NeliPlay v2.5 Official Release",
              "published_at": "2026-12-10T12:00:00Z",
              "assets": [
                {
                  "name": "Nelitv.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v2.5/Nelitv.apk",
                  "updated_at": "2026-12-10T12:00:00Z"
                }
              ]
            }
        """.trimIndent()
        val parsedSameTag = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = sameTagFresherJson,
            currentVersionTag = "v2.5",
            installedPackageUpdateTimeMs = 1_700_000_000_000L, // much earlier than 2026-12-10
            alreadyInstalledFingerprint = ""
        )
        assertNotNull(parsedSameTag)
        assertFalse("Same semantic version v2.5 must never re-prompt installed v2.5 users", parsedSameTag!!.isNewUpdateAvailable)

        // 4. Welcome/Update dialog shows once per installed app version and re-appears automatically after every update
        assertTrue(shouldShowWelcomePopupForVersion(lastSeenVersionStamp = null, currentVersionStamp = "25_2.5"))
        assertFalse(shouldShowWelcomePopupForVersion(lastSeenVersionStamp = "25_2.5", currentVersionStamp = "25_2.5"))
        assertTrue(shouldShowWelcomePopupForVersion(lastSeenVersionStamp = "25_2.5", currentVersionStamp = "26_2.6"))
        assertTrue(shouldShowWelcomePopupForVersion(lastSeenVersionStamp = "26_2.6", currentVersionStamp = "27_2.7"))
    }

    @Test
    fun `google sign in resolves firebase client ids decodes jwt handles fallback and persists room user`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Verify Firebase & Google OAuth Web Client ID configuration
        val webClientId = AuthenticationRepository.resolveWebClientId(context)
        val googleAppId = AuthenticationRepository.resolveGoogleAppId(context)
        assertTrue(
            "Web client ID must be a valid Google OAuth client ID",
            webClientId.endsWith(".apps.googleusercontent.com") && webClientId.startsWith("39702563643-")
        )
        assertEquals("1:39702563643:android:c7917211faf4e36e83051e", googleAppId)

        // 2. Verify Google ID token JWT claim extraction
        val header = Base64.encodeToString(
            """{"alg":"RS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val payload = Base64.encodeToString(
            """{"email":"neliplay.viewer@gmail.com","name":"Amina Juma","sub":"google_uid_12345"}""".toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val syntheticJwt = "$header.$payload.signature_bytes"

        val (decodedEmail, decodedName) = AuthenticationRepository.extractGoogleJwtClaims(syntheticJwt)
        assertEquals("neliplay.viewer@gmail.com", decodedEmail)
        assertEquals("Amina Juma", decodedName)

        // 3. Verify CredentialManager -> Firebase OAuth browser fallback rules
        assertTrue(
            "Instant Play Services SHA-1 abort (<1.5s) must fall back to Firebase OAuth",
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "activity is cancelled by the user.",
                elapsedMs = 300L
            )
        )
        assertTrue(
            "Play Services reauth / developer config error must fall back to Firebase OAuth",
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "[16] Account reauth failed.",
                elapsedMs = 4_200L
            )
        )
        assertFalse(
            "Deliberate user back-press after 4s must NOT re-open OAuth popup",
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "activity is cancelled by the user.",
                elapsedMs = 4_200L
            )
        )

        // 4. Verify end-to-end Google ID token sign-in persists active session into Room
        val db = Room.inMemoryDatabaseBuilder(context, NeliDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        inMemoryDb = db
        val authRepo = AuthenticationRepository(context = context, dao = db.mediaDao())

        val result = authRepo.signInWithGoogleIdToken(idToken = syntheticJwt)
        assertTrue("Google ID token sign-in must succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val signedInUser = result.getOrThrow()
        assertEquals("neliplay.viewer@gmail.com", signedInUser.email)
        assertEquals("Amina Juma", signedInUser.realName)
        assertTrue("Signed-in user must be marked logged in", signedInUser.isLoggedIn)

        val storedUser = db.mediaDao().getActiveUserOnce()
        assertNotNull("Authenticated Google user must be persisted in Room", storedUser)
        assertEquals("neliplay.viewer@gmail.com", storedUser!!.email)
    }

    private fun sampleMedia(
        id: String,
        title: String,
        type: String,
        releaseYear: String,
        tmdbId: Long,
        genre: String,
        narrated: Boolean = false,
        narrationLanguage: String = ""
    ): MediaContent {
        return MediaContent(
            id = id,
            title = title,
            type = type,
            posterUrl = "https://image.tmdb.org/t/p/w500/$id.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/${id}_bg.jpg",
            streamUrl = "https://cdn.example.com/$id.m3u8",
            genre = genre,
            duration = "1h 58m",
            rating = "PG-13",
            synopsis = "Action thriller synopsis for $title.",
            releaseYear = releaseYear,
            tmdbId = tmdbId,
            narrated = narrated,
            narrationLanguage = narrationLanguage,
            published = true
        )
    }
}
