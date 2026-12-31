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
    fun matchAlertsManager_parsesGitHubJsonAutoHidesFinishedAndMatchesLiveChannel() {
        // Build one upcoming match (+2 hours) and one finished match (-4 hours, duration 120m) in EAT
        val eatTz = java.util.TimeZone.getTimeZone("Africa/Dar_es_Salaam")
        val nowMs = System.currentTimeMillis()
        val calUpcoming = java.util.Calendar.getInstance(eatTz).apply {
            timeInMillis = nowMs + 2L * 60L * 60L * 1000L
        }
        val calFinished = java.util.Calendar.getInstance(eatTz).apply {
            timeInMillis = nowMs - 4L * 60L * 60L * 1000L
        }
        val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = eatTz
        }
        val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply {
            timeZone = eatTz
        }

        val upcomingDate = dateFmt.format(calUpcoming.time)
        val upcomingTime = timeFmt.format(calUpcoming.time)
        val finishedDate = dateFmt.format(calFinished.time)
        val finishedTime = timeFmt.format(calFinished.time)

        val sampleGitHubJson = """
            {
              "matches": [
                {
                  "id": "simba_vs_yanga_upcoming",
                  "teamA": "Simba SC",
                  "teamB": "Young Africans",
                  "teamALogo": "https://example.com/simba.png",
                  "teamBLogo": "https://example.com/yanga.png",
                  "date": "$upcomingDate",
                  "time": "$upcomingTime",
                  "channelName": "Azam Sports 1 HD",
                  "league": "NBC Premier League",
                  "durationMinutes": 120
                },
                {
                  "id": "finished_match_should_hide",
                  "teamA": "Arsenal",
                  "teamB": "Chelsea",
                  "teamALogo": "https://example.com/arsenal.png",
                  "teamBLogo": "https://example.com/chelsea.png",
                  "date": "$finishedDate",
                  "time": "$finishedTime",
                  "channelName": "SuperSport Premier League",
                  "league": "Premier League",
                  "durationMinutes": 120
                }
              ]
            }
        """.trimIndent()

        val parsed = NeliMatchAlertsManager.parseMatchesJson(sampleGitHubJson)
        assertEquals(2, parsed.size)
        val parsedUpcoming = parsed.first { it.id == "simba_vs_yanga_upcoming" }
        assertEquals("Simba SC", parsedUpcoming.teamA)
        assertEquals("Young Africans", parsedUpcoming.teamB)
        assertEquals("https://example.com/simba.png", parsedUpcoming.teamALogo)
        assertEquals("https://example.com/yanga.png", parsedUpcoming.teamBLogo)
        assertEquals("Azam Sports 1 HD", parsedUpcoming.channelName)

        // Filter active matches: finished match must disappear automatically
        val activeOnly = NeliMatchAlertsManager.filterActiveMatches(parsed, nowMs = nowMs)
        assertEquals(1, activeOnly.size)
        assertEquals("simba_vs_yanga_upcoming", activeOnly.first().id)

        // Feed into manager state and verify 1-time reminder toggling
        NeliMatchAlertsManager.setMatchesForTesting(parsed, nowMs = nowMs)
        val visible = NeliMatchAlertsManager.activeMatches.value
        assertEquals(1, visible.size)
        val firstMatch = visible.first()

        assertFalse(NeliMatchAlertsManager.isMatchReminded(firstMatch.id))
        val armed = NeliMatchAlertsManager.toggleMatchReminder(context, firstMatch)
        assertTrue(armed)
        assertTrue(NeliMatchAlertsManager.isMatchReminded(firstMatch.id))

        val disarmed = NeliMatchAlertsManager.toggleMatchReminder(context, firstMatch)
        assertFalse(disarmed)
        assertFalse(NeliMatchAlertsManager.isMatchReminded(firstMatch.id))

        // Verify tapping the match resolves the specific Live TV channel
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

    @Test
    fun matchAlertsManager_prioritizesMatchesByUserCountryAndSupportsTemporaryStreamUrl() {
        val eatTz = java.util.TimeZone.getTimeZone("Africa/Dar_es_Salaam")
        val nowMs = System.currentTimeMillis()
        val cal1 = java.util.Calendar.getInstance(eatTz).apply {
            timeInMillis = nowMs + 1L * 60L * 60L * 1000L
        }
        val cal2 = java.util.Calendar.getInstance(eatTz).apply {
            timeInMillis = nowMs + 2L * 60L * 60L * 1000L
        }
        val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = eatTz
        }
        val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply {
            timeZone = eatTz
        }

        val json = """
            {
              "matches": [
                {
                  "id": "us_nba_match",
                  "teamA": "Lakers",
                  "teamB": "Celtics",
                  "teamALogo": "https://example.com/lakers.png",
                  "teamBLogo": "https://example.com/celtics.png",
                  "date": "${dateFmt.format(cal1.time)}",
                  "time": "${timeFmt.format(cal1.time)}",
                  "channelName": "ESPN HD",
                  "country": "US",
                  "league": "NBA"
                },
                {
                  "id": "tz_derby_match",
                  "teamA": "Young Africans",
                  "teamB": "Simba SC",
                  "teamALogo": "https://example.com/yanga.png",
                  "teamBLogo": "https://example.com/simba.png",
                  "date": "${dateFmt.format(cal2.time)}",
                  "time": "${timeFmt.format(cal2.time)}",
                  "channelName": "Azam Sports 1 HD",
                  "league": "NBC Premier League"
                },
                {
                  "id": "temp_direct_stream_match",
                  "teamA": "Arsenal",
                  "teamB": "Real Madrid",
                  "teamALogo": "https://example.com/arsenal.png",
                  "teamBLogo": "https://example.com/rma.png",
                  "date": "${dateFmt.format(cal2.time)}",
                  "time": "${timeFmt.format(cal2.time)}",
                  "channelName": "UCL Temporary Feed HD",
                  "channelLogo": "https://example.com/ucl_logo.png",
                  "streamUrl": "https://cdn.example.com/live/ucl_temp.m3u8",
                  "country": "ALL",
                  "league": "UEFA Champions League"
                }
              ]
            }
        """.trimIndent()

        val parsed = NeliMatchAlertsManager.parseMatchesJson(json)
        assertEquals(3, parsed.size)

        // In Tanzania, Yanga vs Simba on Azam Sports 1 HD MUST come first ahead of US match
        val sortedForTz = NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = parsed,
            channels = emptyList(),
            userCountryCode = "TZ",
            nowMs = nowMs
        )
        assertEquals("tz_derby_match", sortedForTz.first().id)

        // In the US, ESPN US match MUST come first
        val sortedForUs = NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = parsed,
            channels = emptyList(),
            userCountryCode = "US",
            nowMs = nowMs
        )
        assertEquals("us_nba_match", sortedForUs.first().id)

        // Temporary direct streamUrl match resolves to a playable LiveChannel even with empty channel list
        val tempMatch = parsed.first { it.id == "temp_direct_stream_match" }
        assertTrue(tempMatch.hasTemporaryStreamUrl)
        val playable = NeliMatchAlertsManager.resolvePlayableChannelForMatch(emptyList(), tempMatch)
        assertNotNull(playable)
        assertEquals("UCL Temporary Feed HD", playable!!.name)
        assertEquals("https://cdn.example.com/live/ucl_temp.m3u8", playable.streamUrl)
        assertEquals("https://example.com/ucl_logo.png", playable.thumbnailUrl)
        assertEquals("hls", playable.streamFormat)
    }

    @Test
    fun channelsJsonResolver_loadsTemporaryChannelWithLogoAndDirectVideoUrl() {
        val rawChannelsJson = """
            {
              "channels": [
                {
                  "channelName": "Match Day Temp HD",
                  "logoUrl": "https://example.com/temp_logo.png",
                  "videoUrl": "https://cdn.example.com/temp_match/index.m3u8",
                  "category": "Sports",
                  "country": "TZ"
                }
              ]
            }
        """.trimIndent()

        val entries = com.example.data.ChannelsJsonStreamResolver.loadFromRawJson(rawChannelsJson, isFromRemoteGitHub = false)
        assertEquals(1, entries.size)
        val entry = entries.first()
        assertEquals("Match Day Temp HD", entry.name)
        assertEquals("https://example.com/temp_logo.png", entry.logo)
        assertEquals("https://cdn.example.com/temp_match/index.m3u8", entry.streamUrl)
        assertEquals("hls", entry.streamFormat)
        assertEquals("TZ", entry.countryCode)
    }

    @Test
    fun eplAndSuperSport_areVisibleWorldwideAndPaidInTanzaniaLikeAzamVip() {
        val superSport = LiveChannel(
            id = "baynith_sport_1",
            name = "Super Sport HD",
            description = "Live Sports",
            streamUrl = "https://cdn.example.com/ss.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "",
            categories = listOf("Sports"),
            country = "International",
            countryCode = "ALL",
            isLiveBroadcast = true,
            isUniversalAllNations = true
        )
        val eplLeague = LiveChannel(
            id = "baynith_sport_2",
            name = "EPL League Tv",
            description = "Live English Premier League",
            streamUrl = "https://cdn.example.com/epl.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "",
            categories = listOf("Sports"),
            country = "International",
            countryCode = "ALL",
            isLiveBroadcast = true,
            isUniversalAllNations = true
        )

        // Never monthly-only, never explicitly free in Tanzania
        assertFalse(com.example.data.NeliAdminManager.isChannelExplicitlyFree(superSport))
        assertFalse(com.example.data.NeliAdminManager.isChannelExplicitlyFree(eplLeague))
        assertFalse(com.example.data.NeliAdminManager.isMonthlyOnlyExclusiveChannel(superSport))
        assertFalse(com.example.data.NeliAdminManager.isMonthlyOnlyExclusiveChannel(eplLeague))

        // Tanzania: visible AND paid (locked without VIP, unlocked with normal VIP)
        com.example.data.UserLocationManager.setRegionForTesting("TZ")
        assertTrue(com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(superSport))
        assertTrue(com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(eplLeague))
        assertTrue(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = superSport.id,
                channelObj = superSport,
                isPremiumActive = false
            )
        )
        assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = superSport.id,
                channelObj = superSport,
                isPremiumActive = true
            )
        )
        assertTrue(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = eplLeague.id,
                channelObj = eplLeague,
                isPremiumActive = false
            )
        )
        assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = eplLeague.id,
                channelObj = eplLeague,
                isPremiumActive = true
            )
        )

        // Outside Tanzania (US): visible AND free for everyone
        com.example.data.UserLocationManager.setRegionForTesting("US")
        assertTrue(com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(superSport))
        assertTrue(com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(eplLeague))
        assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = superSport.id,
                channelObj = superSport,
                isPremiumActive = false
            )
        )
        assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = eplLeague.id,
                channelObj = eplLeague,
                isPremiumActive = false
            )
        )
    }

    @Test
    fun matchAlertsManager_resolvesExactChannelIdAndAvoidsWrongChannelMismatch() {
        val channels = listOf(
            LiveChannel(
                id = "6b2f1f250e11253066120051",
                name = "Azam One",
                description = "Entertainment",
                streamUrl = "https://cdn.example.com/azamone.mpd",
                streamFormat = "dash",
                thumbnailUrl = "",
                categories = listOf("Entertainment")
            ),
            LiveChannel(
                id = "6b2f1f250e11253066120053",
                name = "Azam Sport 1",
                description = "Sports",
                streamUrl = "https://cdn.example.com/as1.mpd",
                streamFormat = "dash",
                thumbnailUrl = "",
                categories = listOf("Sports")
            ),
            LiveChannel(
                id = "6b2f1f250e11253066120054",
                name = "Azam Sport 2",
                description = "Sports",
                streamUrl = "https://cdn.example.com/as2.mpd",
                streamFormat = "dash",
                thumbnailUrl = "",
                categories = listOf("Sports")
            )
        )

        // 1. Exact channelId match
        val byId = NeliMatchAlertsManager.findMatchingChannelByNameOrId(
            channels = channels,
            channelName = "Azam Sports 1 HD",
            channelId = "6b2f1f250e11253066120053"
        )
        assertNotNull(byId)
        assertEquals("6b2f1f250e11253066120053", byId!!.id)
        assertEquals("Azam Sport 1", byId.name)

        // 2. Fallback channelName match (plural "Sports" + "HD" must hit "Azam Sport 1", never "Azam One" or "Azam Sport 2")
        val byName = NeliMatchAlertsManager.findMatchingChannelByNameOrId(
            channels = channels,
            channelName = "Azam Sports 1 HD",
            channelId = ""
        )
        assertNotNull(byName)
        assertEquals("6b2f1f250e11253066120053", byName!!.id)

        // 3. Ended matches are surfaced in endedMatches while kept out of activeMatches
        val nowMs = System.currentTimeMillis()
        val eatTz = java.util.TimeZone.getTimeZone("Africa/Dar_es_Salaam")
        val calEnded = java.util.Calendar.getInstance(eatTz).apply {
            timeInMillis = nowMs - 3L * 60L * 60L * 1000L
        }
        val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = eatTz }
        val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply { timeZone = eatTz }
        val endedJson = """
            {
              "matches": [
                {
                  "id": "ended_derby",
                  "teamA": "Young Africans",
                  "teamB": "Azam FC",
                  "date": "${dateFmt.format(calEnded.time)}",
                  "time": "${timeFmt.format(calEnded.time)}",
                  "channelName": "Azam Sports 1 HD",
                  "channelId": "6b2f1f250e11253066120053",
                  "durationMinutes": 120
                }
              ]
            }
        """.trimIndent()
        val parsed = NeliMatchAlertsManager.parseMatchesJson(endedJson)
        NeliMatchAlertsManager.setMatchesForTesting(parsed, nowMs = nowMs)
        assertTrue(NeliMatchAlertsManager.activeMatches.value.isEmpty())
        assertEquals(1, NeliMatchAlertsManager.endedMatches.value.size)
        assertEquals("6b2f1f250e11253066120053", NeliMatchAlertsManager.endedMatches.value.first().channelId)
    }

    @Test
    fun youtubeStyleAbr_sharedBandwidthMeterAndStallGuardStepDownWorkCorrectly() {
        // Crisp upward climb & generous downward proactive headroom
        assertTrue(LivePlayerController.ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS <= 10_000)
        assertTrue(LivePlayerController.ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS >= 20_000)
        assertTrue(LivePlayerController.ADAPTIVE_MIN_DURATION_TO_RETAIN_AFTER_DISCARD_MS >= 10_000)

        // Process-wide shared BandwidthMeter returns same singleton across player switches
        val meter1 = LivePlayerController.getOrCreateSharedBandwidthMeter(context)
        val meter2 = LivePlayerController.getOrCreateSharedBandwidthMeter(context)
        assertTrue(meter1 === meter2)

        // Stall-guard ceiling smoothly steps down on consecutive rebuffers and respects stricter battery cap
        assertEquals(
            com.example.player.AdaptiveQualityTier.FULL_HD_1080P,
            LivePlayerController.resolveAutoAbrCeilingTier(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, 0)
        )
        assertEquals(
            com.example.player.AdaptiveQualityTier.FULL_HD_1080P,
            LivePlayerController.resolveAutoAbrCeilingTier(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, 1)
        )
        assertEquals(
            com.example.player.AdaptiveQualityTier.HD_720P,
            LivePlayerController.resolveAutoAbrCeilingTier(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, 2)
        )
        assertEquals(
            com.example.player.AdaptiveQualityTier.STANDARD_480P,
            LivePlayerController.resolveAutoAbrCeilingTier(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, 3)
        )
        assertEquals(
            com.example.player.AdaptiveQualityTier.LOW_BANDO_240P,
            LivePlayerController.resolveAutoAbrCeilingTier(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, 4)
        )
        // Battery cap at 360p stays 360p even when rebuffer count is 2 (720p stall cap)
        assertEquals(
            com.example.player.AdaptiveQualityTier.DATA_SAVER_360P,
            LivePlayerController.resolveAutoAbrCeilingTier(com.example.player.AdaptiveQualityTier.DATA_SAVER_360P, 2)
        )
    }

    @Test
    fun appUpdateManager_usesHighThroughput128KbStreamBuffer() {
        assertTrue(com.example.data.NeliAppUpdateManager.APK_STREAM_BUFFER_SIZE_BYTES >= 128 * 1024)
    }

    @Test
    fun matchAlertsManager_formatsCountdownDateGroupsAndPersistsFanSupportVotes() {
        val nowMs = System.currentTimeMillis()
        val kickoffIn3h43m = nowMs + (3L * 3600L + 43L * 60L + 33L) * 1000L
        val upcomingItem = com.example.data.LiveMatchScheduleItem(
            id = "epl_utd_sun",
            teamA = "Manchester United",
            teamB = "Sunderland",
            teamALogo = "https://example.com/utd.png",
            teamBLogo = "https://example.com/sun.png",
            date = "2026-12-30",
            time = "22:30",
            channelName = "SuperSport Premier League",
            channelId = "ss_pl",
            leagueLabel = "Premier League Round 18",
            kickoffEpochMs = kickoffIn3h43m,
            durationMinutes = 120
        )

        val hms = NeliMatchAlertsManager.formatLiveCountdownHms(upcomingItem, nowMs = nowMs)
        assertEquals("03:43:33", hms)

        val todayHeader = NeliMatchAlertsManager.formatDateGroupHeader(
            upcomingItem.copy(kickoffEpochMs = nowMs + 60_000L),
            nowMs = nowMs
        )
        assertTrue(todayHeader.startsWith("Today • "))

        val initialStats = NeliMatchAlertsManager.getFanSupportStats(upcomingItem)
        assertEquals("", initialStats.userVoteSide)
        assertEquals(100, initialStats.teamAPercent + initialStats.teamBPercent)
        assertTrue(initialStats.totalSupporters >= 180)

        val votedA = NeliMatchAlertsManager.voteForMatchTeam(context, upcomingItem.id, isTeamA = true)
        assertEquals("A", votedA)
        val afterA = NeliMatchAlertsManager.getFanSupportStats(upcomingItem)
        assertEquals("A", afterA.userVoteSide)
        assertEquals(initialStats.totalSupporters + 1, afterA.totalSupporters)
        assertTrue(afterA.teamAPercent >= initialStats.teamAPercent)

        val votedB = NeliMatchAlertsManager.voteForMatchTeam(context, upcomingItem.id, isTeamA = false)
        assertEquals("B", votedB)
        val afterB = NeliMatchAlertsManager.getFanSupportStats(upcomingItem)
        assertEquals("B", afterB.userVoteSide)
        assertTrue(afterB.teamBPercent >= initialStats.teamBPercent)
    }

    @Test
    fun homeHeroAndForYou_excludeUnplayableComingSoonTmdbDiscoveryStubsWhenPlayableMoviesExist() {
        val playableMovie = MediaContent(
            id = "playable_action_1",
            title = "Mission Shadow",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/playable1.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/playable1_bg.jpg",
            streamUrl = "https://cdn.example.com/movies/mission_shadow.m3u8",
            genre = "Action, Thriller",
            duration = "2h 05m",
            rating = "8.2",
            synopsis = "Playable action thriller.",
            releaseYear = "2026",
            published = true,
            isComingSoon = false,
            isTmdbDiscoveryOnly = false
        )
        val comingSoonStub = MediaContent(
            id = "tmdb_stub_spiderman_2026",
            title = "Spider-Man: Brand New Day",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/spidey2026.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/spidey2026_bg.jpg",
            streamUrl = "",
            genre = "Action, Science Fiction",
            duration = "TBA",
            rating = "8.8",
            synopsis = "Upcoming 2026 film without stream.",
            releaseYear = "2026",
            published = true,
            isComingSoon = true,
            isTmdbDiscoveryOnly = true
        )
        val mixedCatalog = listOf(comingSoonStub, playableMovie)

        val heroPicks = com.example.ui.screens.pickInternationalActionHeroMovies(
            catalog = mixedCatalog,
            rotationSeed = 0L,
            limit = 5
        )
        assertEquals(1, heroPicks.size)
        assertEquals("playable_action_1", heroPicks.first().id)

        val forYouPicks = com.example.ui.screens.buildSmartRecommendedForYou(
            catalog = mixedCatalog,
            continueWatching = emptyList(),
            watchlistIds = emptySet(),
            selectedInterests = setOf("Action"),
            limit = 5
        )
        assertEquals(1, forYouPicks.size)
        assertEquals("playable_action_1", forYouPicks.first().id)
    }

    @Test
    fun searchPreRollPromoOverlay_showsForAllMoviesAndSeriesWithinTwoWeekNewYearWindow() {
        val withinWindowMs = com.example.ui.components.NEW_YEAR_PROMO_EXPIRY_MS - 86_400_000L
        val afterExpiryMs = com.example.ui.components.NEW_YEAR_PROMO_EXPIRY_MS + 86_400_000L

        // Within 2-week New Year campaign: ALL Movies & Series (both searched and homepage) show 5s promo
        assertTrue(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = true,
                nowMs = withinWindowMs
            )
        )
        assertTrue(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = false,
                nowMs = withinWindowMs
            )
        )
        // After 2-week expiry window (after Jan 15, 2027) -> auto-expires
        assertFalse(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = true,
                nowMs = afterExpiryMs
            )
        )
        // Live TV -> NEVER show overlay
        assertFalse(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = true,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = true,
                nowMs = withinWindowMs
            )
        )
        // Shorts / Vertical Short Drama -> NEVER show overlay
        assertFalse(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = true,
                startedNeedingBackgroundStreamLookup = true,
                nowMs = withinWindowMs
            )
        )
        assertEquals(5, com.example.ui.components.SEARCH_PREROLL_PROMO_DURATION_SEC)
    }

    @Test
    fun seriesEpisodeSwitching_detectsDistinctEpisodesAndIgnoresStalePreviousEpisodeSource() {
        val ep1 = com.example.model.EpisodeItem(
            id = "ep_101",
            seriesId = "series_99",
            seasonNumber = 1,
            episodeNumber = 1,
            name = "Pilot",
            overview = "Episode 1 overview",
            stillPath = "",
            streamUrl = "https://cdn.example.com/series99/ep1.m3u8"
        )
        val ep2 = com.example.model.EpisodeItem(
            id = "ep_102",
            seriesId = "series_99",
            seasonNumber = 1,
            episodeNumber = 2,
            name = "Second Chapter",
            overview = "Episode 2 overview",
            stillPath = "",
            streamUrl = "https://cdn.example.com/series99/ep2.m3u8"
        )
        val staleEp1Source = com.example.model.PlaybackSourceOption(
            sourceName = "primary",
            label = "HD Server 1",
            streamUrl = ep1.streamUrl,
            format = "hls",
            isDirectPlayable = true,
            isAuthorized = true
        )

        val ch1 = ep1.toPlayableChannel("Test Series")
        // Even if caller accidentally passes Episode 1's PlaybackSourceOption, Episode 2 MUST use Episode 2's own streamUrl!
        val ch2 = ep2.toPlayableChannel("Test Series", staleEp1Source)

        assertEquals(ep2.streamUrl, ch2.streamUrl)
        assertEquals("ep_ep_102", ch2.id)
        assertEquals("ep_102", ch2.episodeId)

        // Switching from Episode 1 -> Episode 2 must NEVER be treated as same-VOD refresh
        assertFalse(com.example.player.isSameVodEpisodeRefresh(ch1, ch2))
        // Refreshing the exact same episode IS recognized as same-VOD refresh
        assertTrue(com.example.player.isSameVodEpisodeRefresh(ch1, ch1))
    }

    @Test
    fun spiderManBrandNewDay_resolvesDirectlyWithTmdb969681AndPlayableStreams() {
        val curated = com.example.data.NeliPosterExemptions.buildSpiderManBrandNewDayMedia()
        assertEquals(969681L, curated.tmdbId)
        assertEquals("https://www.themoviedb.org/movie/969681-spider-man-brand-new-day", curated.tmdbUrl)
        assertEquals("https://hn.bfvvs.com/play/axklJyqe/index.m3u8", curated.streamUrl)
        assertEquals("https://hn.bfvvs.com/play/axklJyqe", curated.playbackUrl)
        assertTrue(curated.hasPlayableStream)
        assertFalse(curated.isTmdbDiscoveryOnly)
        assertFalse(curated.isComingSoon)

        // Unlinked TMDB discovery stub must instantly resolve via NeliTmdbCatalogLinker
        val unlinkedDiscovery = com.example.model.MediaContent(
            id = "tmdb_movie_969681",
            title = "Spider-Man: Brand New Day",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "",
            genre = "Action",
            duration = "2h 15m",
            rating = "8.4",
            synopsis = "",
            tmdbId = 969681L,
            isTmdbDiscoveryOnly = true,
            isComingSoon = true
        )
        val linked = com.example.data.NeliTmdbCatalogLinker.findInstantPlayableMatch(unlinkedDiscovery)
        assertNotNull(linked)
        assertEquals("https://hn.bfvvs.com/play/axklJyqe/index.m3u8", linked!!.streamUrl)
        assertEquals("https://hn.bfvvs.com/play/axklJyqe", linked.playbackUrl)
        assertFalse(linked.isComingSoon)

        // Query matcher catches common user searches
        assertTrue(com.example.data.NeliPosterExemptions.matchesSpiderManBrandNewDayQuery("spiderman brand new day"))
        assertTrue(com.example.data.NeliPosterExemptions.matchesSpiderManBrandNewDayQuery("Spider-Man"))
        assertTrue(com.example.data.NeliPosterExemptions.matchesSpiderManBrandNewDayQuery("brand new day"))
        assertTrue(com.example.data.NeliPosterExemptions.matchesSpiderManBrandNewDayQuery("969681"))
    }

    @Test
    fun shortDramaPlayback_usesUltraFastStartBuffersAndEndedMatchesCannotBePlayed() {
        // Ultra-fast Shorts startup constants
        assertTrue(LivePlayerController.SHORT_DRAMA_BUFFER_FOR_PLAYBACK_MS <= 100)
        assertTrue(LivePlayerController.SHORT_DRAMA_BUFFER_AFTER_REBUFFER_MS <= 250)

        // Ended match MUST NOT be playable AND MUST disappear from active Home Trending matches
        val nowMs = System.currentTimeMillis()
        val endedMatch = com.example.data.LiveMatchScheduleItem(
            id = "ended_test_match",
            teamA = "Everton",
            teamB = "Manchester City",
            teamALogo = "https://example.com/ev.png",
            teamBLogo = "https://example.com/mc.png",
            date = "2026-12-29",
            time = "23:15",
            channelName = "SuperSport Premier League",
            kickoffEpochMs = nowMs - 4L * 3600L * 1000L,
            durationMinutes = 120
        )
        val liveMatch = endedMatch.copy(
            id = "live_test_match",
            kickoffEpochMs = nowMs - 20L * 60L * 1000L
        )
        assertFalse(NeliMatchAlertsManager.canPlayMatch(endedMatch, nowMs = nowMs))
        assertTrue(NeliMatchAlertsManager.canPlayMatch(liveMatch, nowMs = nowMs))

        val activeForTrending = NeliMatchAlertsManager.filterActiveMatches(
            matches = listOf(endedMatch, liveMatch),
            nowMs = nowMs
        )
        assertEquals(listOf("live_test_match"), activeForTrending.map { it.id })
    }

    @Test
    fun preRollPromo_showsOncePerContentNeverOnFullscreenReturnAndNeverOfflineOrDownloaded() {
        com.example.ui.components.NeliPreRollPromoSession.clearForTesting()
        val withinWindowMs = com.example.ui.components.NEW_YEAR_PROMO_EXPIRY_MS - 86_400_000L

        // 1. Offline or downloaded movie/series -> NEVER show promo overlay
        assertFalse(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = false,
                nowMs = withinWindowMs,
                isOfflineOrDownloaded = true
            )
        )
        assertTrue(com.example.ads.NeliAdManager.isOfflineOrDownloadedSource("dl_movie_1", "https://cdn.example.com/a.m3u8"))
        assertTrue(com.example.ads.NeliAdManager.isOfflineOrDownloadedSource("vod_movie_1", "file:///storage/emulated/0/m.mp4"))
        assertFalse(com.example.ads.NeliAdManager.isOfflineOrDownloadedSource("vod_movie_1", "https://cdn.example.com/a.m3u8"))

        // 2. Returning from Fullscreen to Portrait while shared player is already playing -> NEVER show promo overlay
        assertFalse(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = false,
                nowMs = withinWindowMs,
                alreadyPlayingInSharedPlayer = true
            )
        )

        // 3. Series / Movie session tracking: shows ONCE, never repeats on Ep 2 or subsequent re-mounts
        val seriesId = "series_once_only_42"
        assertFalse(com.example.ui.components.NeliPreRollPromoSession.hasShownForContent(seriesId))
        assertTrue(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = false,
                nowMs = withinWindowMs,
                alreadyShownForContent = com.example.ui.components.NeliPreRollPromoSession.hasShownForContent(seriesId)
            )
        )
        com.example.ui.components.NeliPreRollPromoSession.markShownForContent(seriesId)
        assertTrue(com.example.ui.components.NeliPreRollPromoSession.hasShownForContent(seriesId))
        assertFalse(
            com.example.ui.components.shouldShowSearchPreRollPromoOverlay(
                isLiveBroadcast = false,
                isShortDrama = false,
                startedNeedingBackgroundStreamLookup = false,
                nowMs = withinWindowMs,
                alreadyShownForContent = com.example.ui.components.NeliPreRollPromoSession.hasShownForContent(seriesId)
            )
        )
    }

    @Test
    fun categoryTabAllCatalogSort_ordersByYearAndTmdbTrendingAndLatestYear() {
        val oldClassic = MediaContent(
            id = "m_old",
            title = "Old Classic",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/old.m3u8",
            genre = "Drama",
            duration = "2h",
            rating = "8.9",
            synopsis = "",
            releaseYear = "2018",
            published = true
        )
        val hit2026 = MediaContent(
            id = "m_2026_hit",
            title = "2026 Blockbuster",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/2026.m3u8",
            genre = "Action",
            duration = "2h 10m",
            rating = "8.4",
            synopsis = "",
            releaseYear = "2026",
            tmdbId = 969681L,
            tmdbMatchStatus = com.example.model.TmdbMatchStatus.MATCHED,
            featured = true,
            published = true
        )
        val mid2025 = MediaContent(
            id = "m_2025",
            title = "2025 Thriller",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://cdn.example.com/2025.m3u8",
            genre = "Thriller",
            duration = "1h 55m",
            rating = "7.6",
            synopsis = "",
            releaseYear = "2025",
            tmdbId = 12345L,
            published = true
        )

        val trendingSorted = com.example.ui.screens.sortCatalogByYearAndTrending(
            listOf(oldClassic, mid2025, hit2026),
            "Trending & Year"
        )
        assertEquals("m_2026_hit", trendingSorted.first().id)

        val yearSorted = com.example.ui.screens.sortCatalogByYearAndTrending(
            listOf(oldClassic, mid2025, hit2026),
            "Latest Year"
        )
        assertEquals(listOf("m_2026_hit", "m_2025", "m_old"), yearSorted.map { it.id })

        val topRatedSorted = com.example.ui.screens.sortCatalogByYearAndTrending(
            listOf(mid2025, hit2026, oldClassic),
            "Top Rated"
        )
        assertEquals("m_old", topRatedSorted.first().id)
    }

    @Test
    fun newYear2027CelebrationEvent_isConfiguredForJanuaryFirst() {
        val newYearEvent = com.example.celebration.NeliGlobalHolidayCatalog.builtInEvents
            .firstOrNull { it.id == "global_new_year" }
        assertNotNull(newYearEvent)
        assertEquals(1, newYearEvent!!.month)
        assertEquals(1, newYearEvent.day)
        assertEquals(com.example.celebration.CelebrationThemeId.NEW_YEAR, newYearEvent.themeId)
    }

    @Test
    fun matchAlerts130MinAutoStartAutoEnd_andBase44Json_workCorrectly() {
        val base44Payload = """
            {
              "data": [
                {
                  "id": "b44_direct_1",
                  "teamA": "Arsenal",
                  "teamB": "Chelsea",
                  "teamALogo": "https://img.example.com/ars.png",
                  "teamBLogo": "https://img.example.com/che.png",
                  "date": "2026-12-31",
                  "time": "20:00",
                  "league": "Premier League",
                  "streamUrl": "https://cdn.example.com/ars_che.m3u8"
                },
                {
                  "id": "b44_forced_end",
                  "teamA": "Simba SC",
                  "teamB": "Azam FC",
                  "date": "2026-12-31",
                  "time": "20:00",
                  "channelId": "azam_sports_1_hd",
                  "manualStatus": "ended",
                  "scoreA": 2,
                  "scoreB": 1
                }
              ]
            }
        """.trimIndent()

        val parsed = NeliMatchAlertsManager.parseMatchesJson(base44Payload)
        assertEquals(2, parsed.size)

        val directMatch = parsed.first { it.id == "b44_direct_1" }
        assertEquals(130, directMatch.durationMinutes)
        assertEquals(130, directMatch.effectiveDurationMinutes)
        assertTrue(directMatch.usesStandaloneMatchPlayer)
        assertTrue(directMatch.hasTemporaryStreamUrl)

        // 125 minutes after kickoff -> STILL LIVE (because default is now 130 minutes!)
        val at125Min = directMatch.kickoffEpochMs + (125L * 60_000L)
        assertTrue(NeliMatchAlertsManager.isMatchLiveNow(directMatch, nowMs = at125Min))
        assertFalse(NeliMatchAlertsManager.isMatchFinished(directMatch, nowMs = at125Min))

        // 131 minutes after kickoff -> AUTO-ENDED!
        val at131Min = directMatch.kickoffEpochMs + (131L * 60_000L)
        assertFalse(NeliMatchAlertsManager.isMatchLiveNow(directMatch, nowMs = at131Min))
        assertTrue(NeliMatchAlertsManager.isMatchFinished(directMatch, nowMs = at131Min))

        // Forced manualStatus = "ended" is immediately finished even during kickoff minute
        val forcedEnded = parsed.first { it.id == "b44_forced_end" }
        assertFalse(forcedEnded.usesStandaloneMatchPlayer)
        assertEquals(2, forcedEnded.scoreA)
        assertEquals(1, forcedEnded.scoreB)
        assertTrue(NeliMatchAlertsManager.isMatchFinished(forcedEnded, nowMs = forcedEnded.kickoffEpochMs + 10_000L))
    }

    @Test
    fun freeEspnLiveScoresAndLineupsParser_parsesScoresFormationAndTeamMatching() {
        val scoreboardJson = """
            {
              "leagues": [{ "name": "Premier League" }],
              "events": [
                {
                  "id": "704512",
                  "date": "2026-12-31T17:30:00Z",
                  "competitions": [{
                    "venue": { "fullName": "Emirates Stadium" },
                    "status": {
                      "displayClock": "67'",
                      "type": { "state": "in", "shortDetail": "67'" }
                    },
                    "competitors": [
                      {
                        "homeAway": "home",
                        "score": "2",
                        "team": { "displayName": "Arsenal", "shortDisplayName": "Arsenal", "logo": "https://a.espncdn.com/ars.png" }
                      },
                      {
                        "homeAway": "away",
                        "score": "1",
                        "team": { "displayName": "Manchester United", "shortDisplayName": "Man Utd", "logo": "https://a.espncdn.com/utd.png" }
                      }
                    ]
                  }]
                }
              ]
            }
        """.trimIndent()

        val scores = com.example.data.NeliFreeSportsLiveEngine.parseEspnScoreboardJson(
            rawJson = scoreboardJson,
            leagueSlug = "eng.1",
            fallbackLeagueName = "Premier League"
        )
        assertEquals(1, scores.size)
        val first = scores.first()
        assertTrue(first.isLive)
        assertEquals(2, first.homeScore)
        assertEquals(1, first.awayScore)
        assertEquals("67'", first.statusClock)

        // Fuzzy team matching links "Man Utd" schedule entry to ESPN's "Manchester United"
        val schedule = com.example.data.LiveMatchScheduleItem(
            id = "sched_ars_utd",
            teamA = "Arsenal FC",
            teamB = "Man Utd",
            teamALogo = "",
            teamBLogo = "",
            date = "2026-12-31",
            time = "20:30",
            channelName = "",
            kickoffEpochMs = System.currentTimeMillis()
        )
        val linked = com.example.data.NeliFreeSportsLiveEngine.findMatchingLiveScoreForSchedule(schedule, scores)
        assertNotNull(linked)
        assertEquals("704512", linked?.eventId)

        val summaryJson = """
            {
              "rosters": [
                {
                  "homeAway": "home",
                  "formation": "4-3-3",
                  "team": { "displayName": "Arsenal", "logo": "https://a.espncdn.com/ars.png" },
                  "roster": [
                    { "starter": true, "jersey": "22", "formationPlace": "1", "position": { "abbreviation": "GK" }, "athlete": { "displayName": "David Raya", "shortName": "Raya" } },
                    { "starter": true, "jersey": "7", "formationPlace": "9", "position": { "abbreviation": "RW" }, "athlete": { "displayName": "Bukayo Saka", "shortName": "Saka" } },
                    { "starter": false, "jersey": "19", "formationPlace": "0", "position": { "abbreviation": "FW" }, "athlete": { "displayName": "Leandro Trossard", "shortName": "Trossard" } }
                  ]
                }
              ],
              "boxscore": {
                "teams": [
                  { "statistics": [{ "name": "possessionPct", "displayValue": "58" }] },
                  { "statistics": [{ "name": "possessionPct", "displayValue": "42" }] }
                ]
              }
            }
        """.trimIndent()
        val summary = com.example.data.NeliFreeSportsLiveEngine.parseEspnSummaryJson(summaryJson, "704512")
        assertTrue(summary.hasLineups)
        assertEquals("4-3-3", summary.homeLineup?.formation)
        assertEquals(2, summary.homeLineup?.starters?.size)
        assertEquals(1, summary.homeLineup?.substitutes?.size)
        assertEquals("58%", summary.stats.firstOrNull { it.label == "Possession" }?.homeValue)
    }

    @Test
    fun appUpdateManager_picksHighestVersionAndIgnoresFutureBuildTimestamp() {
        val releasesJson = """
            [
              {
                "tag_name": "v6.3.0",
                "name": "NeliPlay v6.3.0",
                "published_at": "2026-12-20T10:00:00Z",
                "assets": [{ "name": "Nelitv-v6.3.0.apk", "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v6.3.0/Nelitv-v6.3.0.apk" }]
              },
              {
                "tag_name": "v6.5.0",
                "name": "NeliPlay v6.5.0",
                "published_at": "2026-12-29T10:00:00Z",
                "assets": [{ "name": "Nelitv-v6.5.0.apk", "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v6.5.0/Nelitv-v6.5.0.apk" }]
              }
            ]
        """.trimIndent()

        // Even if a future build timestamp were supplied, v6.5.0 MUST be selected over v6.3.0 and detected as newer than v6.4.0!
        val parsed = com.example.data.NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = releasesJson,
            currentVersionTag = "v6.4.0",
            appBuildTimestampMs = System.currentTimeMillis() + (90L * 86_400_000L)
        )
        assertNotNull(parsed)
        assertTrue(parsed!!.isNewUpdateAvailable)
        assertEquals("v6.5.0", parsed.versionTag)
    }

    @Test
    fun freeSportsEngine_parsesStandingsTeamRosterAndWikipediaPlayerBio() {
        val standingsJson = """
            {
              "name": "English Premier League",
              "children": [
                {
                  "standings": {
                    "entries": [
                      {
                        "team": {
                          "id": "382",
                          "displayName": "Manchester City",
                          "shortDisplayName": "Man City",
                          "logos": [{ "href": "https://a.espncdn.com/i/teamlogos/soccer/500/382.png" }]
                        },
                        "stats": [
                          { "name": "rank", "displayValue": "1" },
                          { "name": "gamesPlayed", "displayValue": "20" },
                          { "name": "wins", "displayValue": "15" },
                          { "name": "ties", "displayValue": "3" },
                          { "name": "losses", "displayValue": "2" },
                          { "name": "pointDifferential", "displayValue": "+28" },
                          { "name": "points", "displayValue": "48" }
                        ]
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val table = com.example.data.NeliFreeSportsLiveEngine.parseEspnStandingsJson(
            standingsJson,
            "eng.1",
            "Premier League"
        )
        assertEquals(1, table.size)
        assertEquals("382", table.first().teamId)
        assertEquals("Man City", table.first().teamShortName)
        assertEquals(48, table.first().points)
        assertEquals(28, table.first().goalDiff)

        val rosterJson = """
            {
              "athletes": [
                {
                  "id": "253989",
                  "fullName": "Erling Haaland",
                  "shortName": "E. Haaland",
                  "jersey": "9",
                  "age": 26,
                  "displayHeight": "6' 5\"",
                  "citizenship": "Norway",
                  "position": { "abbreviation": "F" },
                  "headshot": { "href": "https://a.espncdn.com/i/headshots/soccer/players/full/253989.png" }
                }
              ]
            }
        """.trimIndent()
        val squad = com.example.data.NeliFreeSportsLiveEngine.parseEspnTeamRosterJson(rosterJson)
        assertEquals(1, squad.size)
        assertEquals("Erling Haaland", squad.first().name)
        assertEquals("9", squad.first().jersey)
        assertEquals("Norway", squad.first().nationality)
        assertEquals("26", squad.first().age)

        val wikiJson = """
            {
              "title": "Erling Haaland",
              "description": "Norwegian footballer (born 2000)",
              "extract": "Erling Braut Haaland is a Norwegian professional footballer who plays as a striker for Manchester City.",
              "thumbnail": { "source": "https://upload.wikimedia.org/wikipedia/commons/haaland.jpg" },
              "content_urls": { "mobile": { "page": "https://en.m.wikipedia.org/wiki/Erling_Haaland" } }
            }
        """.trimIndent()
        val wiki = com.example.data.NeliFreeSportsLiveEngine.parseWikipediaSummaryJson(wikiJson)
        assertNotNull(wiki)
        assertEquals("Norwegian footballer (born 2000)", wiki!!.description)
        assertTrue(wiki.extract.contains("Manchester City"))
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/haaland.jpg", wiki.imageUrl)
    }

    @Test
    fun matchAlertsManager_ingestFreeSportsMatches_populatesLiveUpcomingAndEndedImmediately() {
        val realNowMs = 1_745_000_000_000L // Real-world epoch
        val driftedEmulatorNowMs = 1_798_750_000_000L // Future emulator clock (2026-12-31)
        val liveMatch = com.example.data.FreeLiveScoreMatch(
            eventId = "ev_live_1",
            leagueSlug = "eng.1",
            leagueName = "Premier League",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            homeShortName = "Arsenal",
            awayShortName = "Chelsea",
            homeLogo = "",
            awayLogo = "",
            homeScore = 2,
            awayScore = 1,
            statusState = "in",
            statusClock = "67'",
            kickoffEpochMs = realNowMs - 67 * 60_000L
        )
        val upcomingMatch = com.example.data.FreeLiveScoreMatch(
            eventId = "ev_up_2",
            leagueSlug = "esp.1",
            leagueName = "La Liga",
            homeTeam = "Real Madrid",
            awayTeam = "Barcelona",
            homeShortName = "Real Madrid",
            awayShortName = "Barcelona",
            homeLogo = "",
            awayLogo = "",
            homeScore = null,
            awayScore = null,
            statusState = "pre",
            statusClock = "22:00 EAT",
            kickoffEpochMs = realNowMs + 3 * 3_600_000L
        )
        val endedMatch = com.example.data.FreeLiveScoreMatch(
            eventId = "ev_post_3",
            leagueSlug = "ita.1",
            leagueName = "Serie A",
            homeTeam = "Inter",
            awayTeam = "Milan",
            homeShortName = "Inter",
            awayShortName = "Milan",
            homeLogo = "",
            awayLogo = "",
            homeScore = 3,
            awayScore = 0,
            statusState = "post",
            statusClock = "FT",
            kickoffEpochMs = realNowMs - 5 * 3_600_000L
        )

        val active = NeliMatchAlertsManager.ingestFreeSportsMatches(
            freeMatches = listOf(liveMatch, upcomingMatch, endedMatch),
            nowMs = driftedEmulatorNowMs
        )
        assertEquals(2, active.size)
        assertTrue(NeliMatchAlertsManager.isMatchLiveNow(active[0], driftedEmulatorNowMs))
        assertEquals("Arsenal", active[0].teamA)
        assertFalse(NeliMatchAlertsManager.isMatchLiveNow(active[1], driftedEmulatorNowMs))
        assertEquals("Real Madrid", active[1].teamA)
        assertEquals(1, NeliMatchAlertsManager.endedMatches.value.size)
        assertEquals("Inter", NeliMatchAlertsManager.endedMatches.value.first().teamA)
        org.junit.Assert.assertNull(NeliMatchAlertsManager.lastSyncError.value)
    }
}





