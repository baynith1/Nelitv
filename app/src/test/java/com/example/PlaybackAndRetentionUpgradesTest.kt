package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContinueWatchingEntry
import com.example.data.NeliMatchAlertsManager
import com.example.data.NeliUserTasteEngine
import com.example.data.NeliWatchProgressManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.LivePlayerController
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
class PlaybackAndRetentionUpgradesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        NeliWatchProgressManager.clearAllWatchHistory(context)
        NeliMatchAlertsManager.resetForTesting(context)
    }

    @Test
    fun livePlayerZeroBufferConstants_areTunedForStabilityAndFastStart() {
        assertTrue(LivePlayerController.MOBILE_LIVE_MIN_BUFFER_MS >= 12_000)
        assertTrue(LivePlayerController.MOBILE_LIVE_MAX_BUFFER_MS >= 30_000)
        assertTrue(LivePlayerController.MOBILE_LIVE_BUFFER_FOR_PLAYBACK_MS in 1_000..1_500)
        assertTrue(LivePlayerController.MOBILE_LIVE_BUFFER_AFTER_REBUFFER_MS >= 3_500)
        assertTrue(LivePlayerController.LIVE_DASH_TARGET_OFFSET_MS >= 12_000L)
        assertTrue(LivePlayerController.LIVE_DASH_MIN_OFFSET_MS >= 6_000L)
        assertTrue(LivePlayerController.LIVE_HLS_MOBILE_TARGET_OFFSET_MS >= 7_500L)
        assertTrue(LivePlayerController.ADAPTIVE_BANDWIDTH_FRACTION <= 0.72f)
    }

    @Test
    fun continueWatching_retainsFourteenDaysAndPromotesNextEpisode() {
        val now = System.currentTimeMillis()
        val tenDaysAgo = now - (10L * 24L * 60L * 60L * 1000L)
        val sixteenDaysAgo = now - (16L * 24L * 60L * 60L * 1000L)

        val entries = listOf(
            ContinueWatchingEntry(
                id = "movie_recent",
                title = "Recent Movie",
                subtitle = "Action",
                posterUrl = "https://image.tmdb.org/t/p/w500/recent.jpg",
                genre = "Action",
                isLiveBroadcast = false,
                lastPositionMs = 120_000L,
                durationMs = 3_600_000L,
                progressPercent = 12,
                lastLineLabel = "Stopped at 02:00",
                updatedAtMs = tenDaysAgo
            ),
            ContinueWatchingEntry(
                id = "movie_old",
                title = "Expired Movie",
                subtitle = "Drama",
                posterUrl = "https://image.tmdb.org/t/p/w500/old.jpg",
                genre = "Drama",
                isLiveBroadcast = false,
                lastPositionMs = 120_000L,
                durationMs = 3_600_000L,
                progressPercent = 12,
                lastLineLabel = "Stopped at 02:00",
                updatedAtMs = sixteenDaysAgo
            )
        )

        val filtered = NeliWatchProgressManager.filterRecentForHomeContinueWatching(entries, nowMs = now)
        assertEquals(1, filtered.size)
        assertEquals("movie_recent", filtered.first().id)

        NeliWatchProgressManager.recordPlaybackProgress(
            context = context,
            id = "ep_s1e1",
            title = "Shadow Realm • S1 E1",
            posterUrl = "https://image.tmdb.org/t/p/w500/s1.jpg",
            genre = "Sci-Fi",
            positionMs = 2_400_000L,
            durationMs = 2_500_000L,
            seriesId = "series_shadow",
            isSeries = true
        )

        NeliWatchProgressManager.promoteNextEpisodeInContinueWatching(
            context = context,
            finishedEpisodeId = "ep_s1e1",
            seriesId = "series_shadow",
            seriesTitle = "Shadow Realm",
            nextEpisodeId = "ep_s1e2",
            nextEpisodeLabel = "S1 E2",
            posterUrl = "https://image.tmdb.org/t/p/w500/s1.jpg",
            genre = "Sci-Fi",
            nextStreamUrl = "https://cdn.example.com/s1e2.m3u8"
        )

        val afterPromote = NeliWatchProgressManager.continueWatching.value
        assertTrue(afterPromote.isNotEmpty())
        assertEquals("ep_s1e2", afterPromote.first().id)
        assertTrue(afterPromote.first().lastLineLabel.contains("Up Next"))
        assertFalse(afterPromote.any { it.id == "ep_s1e1" })

        NeliWatchProgressManager.setAutoNextEpisodeEnabled(context, false)
        assertFalse(NeliWatchProgressManager.preferences.value.tvAutoNextEpisodeEnabled)
        NeliWatchProgressManager.setAutoNextEpisodeEnabled(context, true)
        assertTrue(NeliWatchProgressManager.preferences.value.tvAutoNextEpisodeEnabled)
    }

    @Test
    fun matchAlertsManager_togglesPersistsAndMatchesLiveChannel() {
        val schedule = NeliMatchAlertsManager.dailySportsSchedule
        assertTrue(schedule.isNotEmpty())
        val firstMatch = schedule.first()

        assertFalse(NeliMatchAlertsManager.isMatchReminded(firstMatch.id))
        val armed = NeliMatchAlertsManager.toggleMatchReminder(context, firstMatch)
        assertTrue(armed)
        assertTrue(NeliMatchAlertsManager.isMatchReminded(firstMatch.id))

        val disarmed = NeliMatchAlertsManager.toggleMatchReminder(context, firstMatch)
        assertFalse(disarmed)
        assertFalse(NeliMatchAlertsManager.isMatchReminded(firstMatch.id))

        val fakeChannels = listOf(
            LiveChannel(
                id = "ch_news",
                name = "TBC1",
                description = "Tanzania News",
                streamUrl = "https://example.com/tbc.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "",
                categories = listOf("News")
            ),
            LiveChannel(
                id = "azam_sports_1_hd",
                name = "Azam Sports 1 HD",
                description = "Live Sports",
                streamUrl = "https://example.com/as1.m3u8",
                streamFormat = "dash",
                thumbnailUrl = "",
                categories = listOf("Sports")
            )
        )
        val matched = NeliMatchAlertsManager.findMatchingChannel(fakeChannels, firstMatch)
        assertNotNull(matched)
        assertEquals("azam_sports_1_hd", matched?.id)
    }

    @Test
    fun becauseYouWatchedRail_excludesWatchedTitleAndRecommendsSameGenre() {
        val catalog = listOf(
            MediaContent(
                id = "m_anchor",
                title = "Night Strike",
                type = "movie",
                posterUrl = "https://image.tmdb.org/t/p/w500/anchor.jpg",
                backdropUrl = "https://image.tmdb.org/t/p/w780/anchor.jpg",
                streamUrl = "https://cdn.example.com/anchor.m3u8",
                genre = "Action, Thriller",
                duration = "1h 52m",
                rating = "8.4",
                synopsis = "High stakes action thriller.",
                releaseYear = "2026",
                published = true
            ),
            MediaContent(
                id = "m_rec_1",
                title = "Velocity Force",
                type = "movie",
                posterUrl = "https://image.tmdb.org/t/p/w500/r1.jpg",
                backdropUrl = "https://image.tmdb.org/t/p/w780/r1.jpg",
                streamUrl = "https://cdn.example.com/r1.m3u8",
                genre = "Action, Adventure",
                duration = "2h 04m",
                rating = "8.1",
                synopsis = "Fast-paced action.",
                releaseYear = "2026",
                published = true
            ),
            MediaContent(
                id = "m_rec_2",
                title = "Iron Extraction",
                type = "movie",
                posterUrl = "https://image.tmdb.org/t/p/w500/r2.jpg",
                backdropUrl = "https://image.tmdb.org/t/p/w780/r2.jpg",
                streamUrl = "https://cdn.example.com/r2.m3u8",
                genre = "Action, Thriller",
                duration = "1h 48m",
                rating = "7.9",
                synopsis = "Tactical extraction mission.",
                releaseYear = "2025",
                published = true
            ),
            MediaContent(
                id = "m_rec_3",
                title = "Tactical Zero",
                type = "movie",
                posterUrl = "https://image.tmdb.org/t/p/w500/r3.jpg",
                backdropUrl = "https://image.tmdb.org/t/p/w780/r3.jpg",
                streamUrl = "https://cdn.example.com/r3.m3u8",
                genre = "Action",
                duration = "1h 56m",
                rating = "8.0",
                synopsis = "Special ops action.",
                releaseYear = "2026",
                published = true
            )
        )
        val continueList = listOf(
            ContinueWatchingEntry(
                id = "m_anchor",
                title = "Night Strike",
                subtitle = "Action",
                posterUrl = "https://image.tmdb.org/t/p/w500/anchor.jpg",
                genre = "Action",
                isLiveBroadcast = false,
                lastPositionMs = 450_000L,
                durationMs = 5_400_000L,
                progressPercent = 10,
                lastLineLabel = "Stopped at 07:30",
                updatedAtMs = System.currentTimeMillis()
            )
        )

        val rail = NeliUserTasteEngine.buildBecauseYouWatchedRail(
            mediaCatalog = catalog,
            continueWatching = continueList
        )
        assertNotNull(rail)
        assertTrue(rail!!.headerTitle.contains("Night Strike"))
        assertEquals(3, rail.items.size)
        assertFalse(rail.items.any { it.id == "m_anchor" })
    }
}
