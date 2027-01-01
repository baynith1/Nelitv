package com.example.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class FreeSportsLeagueSpec(
    val slug: String,
    val displayName: String,
    val shortName: String
)

data class FreeLiveScoreMatch(
    val eventId: String,
    val leagueSlug: String,
    val leagueName: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeShortName: String,
    val awayShortName: String,
    val homeLogo: String,
    val awayLogo: String,
    val homeScore: Int?,
    val awayScore: Int?,
    val statusState: String, // "pre", "in", "post"
    val statusClock: String, // e.g. "64'", "HT", "FT", "19:30 EAT"
    val kickoffEpochMs: Long,
    val venue: String = "",
    val homeTeamId: String = "",
    val awayTeamId: String = ""
) {
    val isLive: Boolean get() = statusState.equals("in", ignoreCase = true)
    val isEnded: Boolean get() = statusState.equals("post", ignoreCase = true)
    val isUpcoming: Boolean get() = !isLive && !isEnded

    fun toScheduleItem(): LiveMatchScheduleItem {
        val eatTz = TimeZone.getTimeZone("Africa/Dar_es_Salaam")
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = eatTz }
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = eatTz }
        val dt = Date(kickoffEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis())
        return LiveMatchScheduleItem(
            id = "espn_${leagueSlug}_$eventId",
            teamA = homeTeam,
            teamB = awayTeam,
            teamALogo = homeLogo,
            teamBLogo = awayLogo,
            date = dateFmt.format(dt),
            time = timeFmt.format(dt),
            channelName = "",
            channelId = "",
            leagueLabel = leagueName,
            durationMinutes = NeliMatchAlertsManager.DEFAULT_MATCH_DURATION_MINUTES,
            kickoffEpochMs = kickoffEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
            streamUrl = "",
            manualStatus = when {
                isLive -> "live"
                isEnded -> "ended"
                else -> "upcoming"
            },
            scoreA = homeScore,
            scoreB = awayScore,
            liveClock = statusClock,
            venue = venue,
            espnEventId = eventId,
            espnLeagueSlug = leagueSlug,
            teamAId = homeTeamId,
            teamBId = awayTeamId
        )
    }
}

data class MatchPlayerLineupEntry(
    val name: String,
    val shortName: String,
    val jersey: String,
    val position: String,
    val formationPlace: Int,
    val isStarter: Boolean,
    val athleteId: String = "",
    val headshotUrl: String = "",
    val age: String = "",
    val height: String = "",
    val nationality: String = ""
)

data class TeamLineupSheet(
    val teamName: String,
    val teamLogo: String,
    val formation: String, // e.g. "4-3-3", "4-2-3-1"
    val starters: List<MatchPlayerLineupEntry>,
    val substitutes: List<MatchPlayerLineupEntry>,
    val teamId: String = ""
)

data class MatchStatRow(
    val label: String,
    val homeValue: String,
    val awayValue: String
)

data class MatchKeyEvent(
    val minute: String,
    val teamName: String,
    val playerName: String,
    val type: String // "Goal", "Yellow Card", "Red Card", "Sub"
)

data class MatchDetailSummaryData(
    val eventId: String,
    val homeLineup: TeamLineupSheet? = null,
    val awayLineup: TeamLineupSheet? = null,
    val stats: List<MatchStatRow> = emptyList(),
    val keyEvents: List<MatchKeyEvent> = emptyList(),
    val fetchedAtMs: Long = System.currentTimeMillis()
) {
    val hasLineups: Boolean
        get() = (homeLineup?.starters?.isNotEmpty() == true) || (awayLineup?.starters?.isNotEmpty() == true)
}

data class LeagueStandingRow(
    val rank: Int,
    val teamId: String,
    val teamName: String,
    val teamShortName: String,
    val teamLogo: String,
    val played: Int,
    val wins: Int,
    val draws: Int,
    val losses: Int,
    val goalsFor: Int = 0,
    val goalsAgainst: Int = 0,
    val goalDiff: Int,
    val points: Int,
    val leagueSlug: String,
    val leagueName: String
)

data class TeamProfileRequest(
    val leagueSlug: String,
    val teamId: String,
    val teamName: String,
    val teamLogo: String = ""
)

data class PlayerProfileRequest(
    val playerName: String,
    val jersey: String = "",
    val position: String = "",
    val headshotUrl: String = "",
    val age: String = "",
    val height: String = "",
    val nationality: String = "",
    val clubName: String = "",
    val clubId: String = "",
    val clubLogo: String = "",
    val leagueSlug: String = ""
)

data class WikipediaSummaryData(
    val title: String,
    val description: String,
    val extract: String,
    val imageUrl: String = "",
    val pageUrl: String = ""
)

data class TeamProfileData(
    val teamId: String,
    val leagueSlug: String,
    val leagueName: String,
    val name: String,
    val shortName: String,
    val logo: String,
    val recordSummary: String = "",
    val standingSummary: String = "",
    val venue: String = "",
    val wikiDescription: String = "",
    val wikiSummary: String = "",
    val squad: List<MatchPlayerLineupEntry> = emptyList(),
    val recentMatches: List<FreeLiveScoreMatch> = emptyList(),
    val upcomingMatches: List<FreeLiveScoreMatch> = emptyList(),
    val fetchedAtMs: Long = System.currentTimeMillis()
)

data class PlayerProfileData(
    val name: String,
    val jersey: String = "",
    val position: String = "",
    val clubName: String = "",
    val clubId: String = "",
    val clubLogo: String = "",
    val leagueSlug: String = "",
    val age: String = "",
    val height: String = "",
    val nationality: String = "",
    val photoUrl: String = "",
    val wikiDescription: String = "",
    val wikiBioExtract: String = "",
    val wikipediaUrl: String = "",
    val fetchedAtMs: Long = System.currentTimeMillis()
)

data class FootballTeamSearchHit(
    val teamId: String,
    val name: String,
    val shortName: String,
    val logoUrl: String,
    val leagueSlug: String,
    val leagueName: String
) {
    fun toTeamProfileRequest(): TeamProfileRequest = TeamProfileRequest(
        leagueSlug = leagueSlug.ifBlank { "eng.1" },
        teamId = teamId,
        teamName = name,
        teamLogo = logoUrl
    )
}

data class FootballPlayerSearchHit(
    val athleteId: String,
    val name: String,
    val clubName: String,
    val clubId: String,
    val leagueSlug: String,
    val position: String,
    val headshotUrl: String
) {
    fun toPlayerProfileRequest(): PlayerProfileRequest = PlayerProfileRequest(
        playerName = name,
        position = position,
        headshotUrl = headshotUrl,
        clubName = clubName,
        clubId = clubId,
        leagueSlug = leagueSlug.ifBlank { "eng.1" }
    )
}

data class FootballUniversalSearchResult(
    val matches: List<FreeLiveScoreMatch> = emptyList(),
    val teams: List<FootballTeamSearchHit> = emptyList(),
    val players: List<FootballPlayerSearchHit> = emptyList()
) {
    val isEmpty: Boolean get() = matches.isEmpty() && teams.isEmpty() && players.isEmpty()
    val totalCount: Int get() = matches.size + teams.size + players.size
}

/**
 * 100% Free Forever, Zero-API-Key Live Football Scores, Auto-Scroll Ticker & Pitch Line-Ups Engine.
 * Powered directly by ESPN's public open JSON sports endpoints (`site.api.espn.com`) —
 * requires NO API key, NO signup, and auto-refreshes live scores, match clocks, team logos,
 * Starting XI formations, match stats, and goal timelines across major global & African leagues.
 */
object NeliFreeSportsLiveEngine {
    private const val TAG = "NeliFreeSports"
    private const val AUTO_REFRESH_INTERVAL_MS = 45_000L
    private const val SUMMARY_CACHE_TTL_MS = 35_000L

    val SUPPORTED_LEAGUES: List<FreeSportsLeagueSpec> = listOf(
        FreeSportsLeagueSpec("eng.1", "Premier League", "EPL"),
        FreeSportsLeagueSpec("uefa.champions", "UEFA Champions League", "UCL"),
        FreeSportsLeagueSpec("esp.1", "La Liga", "La Liga"),
        FreeSportsLeagueSpec("ita.1", "Serie A", "Serie A"),
        FreeSportsLeagueSpec("ger.1", "Bundesliga", "Bundesliga"),
        FreeSportsLeagueSpec("fra.1", "Ligue 1", "Ligue 1"),
        FreeSportsLeagueSpec("uefa.europa", "UEFA Europa League", "UEL"),
        FreeSportsLeagueSpec("caf.champions", "CAF Champions League", "CAF CL"),
        FreeSportsLeagueSpec("caf.nations", "AFCON", "AFCON"),
        FreeSportsLeagueSpec("eng.fa", "FA Cup", "FA Cup")
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoRefreshJob: Job? = null

    private val _liveScores = MutableStateFlow<List<FreeLiveScoreMatch>>(emptyList())
    val liveScores: StateFlow<List<FreeLiveScoreMatch>> = _liveScores.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastUpdatedMs = MutableStateFlow(0L)
    val lastUpdatedMs: StateFlow<Long> = _lastUpdatedMs.asStateFlow()

    val STANDINGS_LEAGUES: List<FreeSportsLeagueSpec> = listOf(
        FreeSportsLeagueSpec("eng.1", "Premier League", "EPL"),
        FreeSportsLeagueSpec("esp.1", "La Liga", "La Liga"),
        FreeSportsLeagueSpec("ita.1", "Serie A", "Serie A"),
        FreeSportsLeagueSpec("ger.1", "Bundesliga", "Bundesliga"),
        FreeSportsLeagueSpec("fra.1", "Ligue 1", "Ligue 1"),
        FreeSportsLeagueSpec("uefa.champions", "UEFA Champions League", "UCL"),
        FreeSportsLeagueSpec("uefa.europa", "UEFA Europa League", "UEL"),
        FreeSportsLeagueSpec("caf.champions", "CAF Champions League", "CAF CL")
    )

    private const val WIKI_USER_AGENT = "NeliPlayAndroid/6.4 (https://nelitv.online; contact@nelitv.online)"
    private const val STANDINGS_CACHE_TTL_MS = 5 * 60_000L
    private const val TEAM_PROFILE_CACHE_TTL_MS = 10 * 60_000L
    private const val PLAYER_PROFILE_CACHE_TTL_MS = 30 * 60_000L

    private val summaryCache = ConcurrentHashMap<String, MatchDetailSummaryData>()
    private val standingsCache = ConcurrentHashMap<String, Pair<Long, List<LeagueStandingRow>>>()
    private val teamProfileCache = ConcurrentHashMap<String, TeamProfileData>()
    private val playerProfileCache = ConcurrentHashMap<String, PlayerProfileData>()
    private val wikiSummaryCache = ConcurrentHashMap<String, WikipediaSummaryData>()

    // Tracks real-world UTC time from ESPN HTTP Date headers so emulators/devices with drifted
    // clocks (e.g. 2026-12-31) still resolve real-time fixtures, "Today"/"Tomorrow" headers,
    // and recent ended matches accurately.
    @Volatile
    private var serverClockOffsetMs: Long = 0L

    @Volatile
    private var activeRefreshDeferred: kotlinx.coroutines.Deferred<List<FreeLiveScoreMatch>>? = null

    /**
     * Returns real-world UTC epoch ms. If the device clock differs from ESPN's HTTP server clock
     * by more than 2 hours (e.g. emulator date set in the future/past), automatically aligns to
     * real server time.
     */
    fun getEffectiveNowMs(): Long = System.currentTimeMillis() + serverClockOffsetMs

    private fun updateServerClockFromResponse(resp: okhttp3.Response) {
        val serverDate = runCatching { resp.headers.getDate("Date") }.getOrNull() ?: return
        val serverMs = serverDate.time
        if (serverMs <= 0L) return
        val diff = serverMs - System.currentTimeMillis()
        // Only apply offset if device clock is drifted by > 2 hours so normal phones stay exact.
        serverClockOffsetMs = if (kotlin.math.abs(diff) > 2L * 60L * 60L * 1000L) diff else 0L
    }

    fun startAutoRefresh() {
        if (autoRefreshJob?.isActive == true) return
        autoRefreshJob = scope.launch {
            while (isActive) {
                runCatching { refreshAllLeagues() }
                delay(AUTO_REFRESH_INTERVAL_MS)
            }
        }
    }

    suspend fun refreshAllLeagues(): List<FreeLiveScoreMatch> = withContext(Dispatchers.IO) {
        val inFlight = activeRefreshDeferred
        if (inFlight != null && inFlight.isActive) {
            return@withContext runCatching { inFlight.await() }.getOrDefault(_liveScores.value)
        }
        val deferred = scope.async {
            _isRefreshing.value = true
            try {
                val allMatches = coroutineScope {
                    SUPPORTED_LEAGUES.map { league ->
                        async {
                            fetchLeagueScoreboard(league)
                        }
                    }.awaitAll().flatten()
                }
                val dedupedSorted = allMatches
                    .distinctBy { "${it.leagueSlug}:${it.eventId}" }
                    .sortedWith(
                        compareBy<FreeLiveScoreMatch>(
                            {
                                when {
                                    it.isLive -> 0
                                    it.isUpcoming -> 1
                                    else -> 2
                                }
                            },
                            { it.kickoffEpochMs }
                        )
                    )
                if (dedupedSorted.isNotEmpty()) {
                    _liveScores.value = dedupedSorted
                    _lastUpdatedMs.value = getEffectiveNowMs()
                    // Immediately push into NeliMatchAlertsManager so Live / Upcoming / Ended
                    // counts and date-grouped match cards update with zero lag!
                    runCatching {
                        NeliMatchAlertsManager.ingestFreeSportsMatches(dedupedSorted)
                    }
                }
                dedupedSorted
            } catch (e: Exception) {
                Log.w(TAG, "Free live scores refresh skipped: ${e.message}")
                _liveScores.value
            } finally {
                _isRefreshing.value = false
            }
        }
        activeRefreshDeferred = deferred
        try {
            deferred.await()
        } finally {
            if (activeRefreshDeferred === deferred) {
                activeRefreshDeferred = null
            }
        }
    }

    private fun executeScoreboardRequest(
        url: String,
        league: FreeSportsLeagueSpec
    ): List<FreeLiveScoreMatch> {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Android; NeliPlaySports)")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                updateServerClockFromResponse(resp)
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.length < 20) return emptyList()
                parseEspnScoreboardJson(body, league.slug, league.displayName)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchLeagueScoreboard(league: FreeSportsLeagueSpec): List<FreeLiveScoreMatch> {
        // 1) ALWAYS fetch ESPN's bare default scoreboard endpoint FIRST (NO ?dates= param).
        // This guarantees real current live/upcoming/recent matches 24/7 regardless of device clock
        // (even on emulators with a future date like 2026-12-31) AND calibrates serverClockOffsetMs!
        val defaultUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/${league.slug}/scoreboard"
        val defaultMatches = executeScoreboardRequest(defaultUrl, league)

        // 2) Also fetch a 5-day rolling window (yesterday -> +3 days) using real server time so
        // upcoming fixtures for the next 3 days & recent ended scores are always richly populated.
        val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val effectiveNowMs = getEffectiveNowMs()
        val startDay = dayFmt.format(Date(effectiveNowMs - 24L * 60L * 60L * 1000L))
        val endDay = dayFmt.format(Date(effectiveNowMs + 3L * 24L * 60L * 60L * 1000L))
        val windowUrl = "$defaultUrl?dates=$startDay-$endDay"
        val windowMatches = executeScoreboardRequest(windowUrl, league)

        if (windowMatches.isEmpty()) return defaultMatches
        if (defaultMatches.isEmpty()) return windowMatches
        return (defaultMatches + windowMatches).distinctBy { it.eventId }
    }

    suspend fun fetchMatchSummary(
        leagueSlug: String,
        eventId: String,
        forceRefresh: Boolean = false
    ): MatchDetailSummaryData? = withContext(Dispatchers.IO) {
        val cleanSlug = leagueSlug.trim()
        val cleanEvent = eventId.trim()
        if (cleanSlug.isBlank() || cleanEvent.isBlank()) return@withContext null

        val cacheKey = "$cleanSlug:$cleanEvent"
        val cached = summaryCache[cacheKey]
        if (!forceRefresh && cached != null &&
            (System.currentTimeMillis() - cached.fetchedAtMs) < SUMMARY_CACHE_TTL_MS
        ) {
            return@withContext cached
        }

        val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/$cleanSlug/summary?event=$cleanEvent"
        try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Android; NeliPlaySports)")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext cached
                val body = resp.body?.string().orEmpty()
                if (body.length < 20) return@withContext cached
                val parsed = parseEspnSummaryJson(body, cleanEvent)
                summaryCache[cacheKey] = parsed
                parsed
            }
        } catch (e: Exception) {
            Log.w(TAG, "Match summary fetch failed ($cacheKey): ${e.message}")
            cached
        }
    }

    /**
     * Pure JSON parser for ESPN's public soccer scoreboard endpoint.
     */
    fun parseEspnScoreboardJson(
        rawJson: String,
        leagueSlug: String,
        fallbackLeagueName: String
    ): List<FreeLiveScoreMatch> {
        val result = mutableListOf<FreeLiveScoreMatch>()
        try {
            val root = JSONObject(rawJson)
            val leagueName = root.optJSONArray("leagues")
                ?.optJSONObject(0)
                ?.optString("name", "")
                ?.trim()
                ?.ifBlank { fallbackLeagueName }
                ?: fallbackLeagueName

            val events = root.optJSONArray("events") ?: return emptyList()
            val eatFmt = SimpleDateFormat("HH:mm", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Africa/Dar_es_Salaam")
            }

            for (i in 0 until events.length()) {
                val ev = events.optJSONObject(i) ?: continue
                val eventId = ev.optString("id", "").trim()
                if (eventId.isBlank()) continue
                val dateIso = ev.optString("date", "").trim()
                val kickoffMs = parseIsoUtcMillis(dateIso)

                val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                val competitors = comp.optJSONArray("competitors") ?: continue
                if (competitors.length() < 2) continue

                var homeObj: JSONObject? = null
                var awayObj: JSONObject? = null
                for (c in 0 until competitors.length()) {
                    val item = competitors.optJSONObject(c) ?: continue
                    val homeAway = item.optString("homeAway", "")
                    if (homeAway.equals("home", ignoreCase = true)) homeObj = item
                    else if (homeAway.equals("away", ignoreCase = true)) awayObj = item
                }
                if (homeObj == null) homeObj = competitors.optJSONObject(0)
                if (awayObj == null) awayObj = competitors.optJSONObject(1)
                if (homeObj == null || awayObj == null) continue

                val homeTeamObj = homeObj.optJSONObject("team")
                val awayTeamObj = awayObj.optJSONObject("team")
                val homeName = homeTeamObj?.optString("displayName", "")?.trim()
                    ?.ifBlank { homeTeamObj.optString("name", "") }
                    .orEmpty()
                val awayName = awayTeamObj?.optString("displayName", "")?.trim()
                    ?.ifBlank { awayTeamObj.optString("name", "") }
                    .orEmpty()
                if (homeName.isBlank() || awayName.isBlank()) continue

                val homeShort = homeTeamObj?.optString("shortDisplayName", "")?.trim()
                    ?.ifBlank { homeName } ?: homeName
                val awayShort = awayTeamObj?.optString("shortDisplayName", "")?.trim()
                    ?.ifBlank { awayName } ?: awayName
                val homeTeamId = homeTeamObj?.optString("id", "")?.trim().orEmpty()
                val awayTeamId = awayTeamObj?.optString("id", "")?.trim().orEmpty()
                val homeLogo = homeTeamObj?.optString("logo", "")?.trim().orEmpty()
                val awayLogo = awayTeamObj?.optString("logo", "")?.trim().orEmpty()

                val statusObj = comp.optJSONObject("status") ?: ev.optJSONObject("status")
                val statusType = statusObj?.optJSONObject("type")
                val state = statusType?.optString("state", "pre")?.lowercase(Locale.US) ?: "pre"
                val shortDetail = statusType?.optString("shortDetail", "")?.trim().orEmpty()
                val displayClock = statusObj?.optString("displayClock", "")?.trim().orEmpty()

                val homeScore = homeObj.optString("score", "").trim().toIntOrNull()
                    ?.takeIf { state != "pre" }
                val awayScore = awayObj.optString("score", "").trim().toIntOrNull()
                    ?.takeIf { state != "pre" }

                val clockLabel = when (state) {
                    "in" -> shortDetail.ifBlank { displayClock.ifBlank { "LIVE" } }
                    "post" -> shortDetail.ifBlank { "FT" }
                    else -> {
                        if (kickoffMs > 0L) "${eatFmt.format(Date(kickoffMs))} EAT"
                        else shortDetail.ifBlank { "UPCOMING" }
                    }
                }

                val venue = comp.optJSONObject("venue")?.optString("fullName", "")?.trim().orEmpty()

                result.add(
                    FreeLiveScoreMatch(
                        eventId = eventId,
                        leagueSlug = leagueSlug,
                        leagueName = leagueName,
                        homeTeam = homeName,
                        awayTeam = awayName,
                        homeShortName = homeShort,
                        awayShortName = awayShort,
                        homeLogo = homeLogo,
                        awayLogo = awayLogo,
                        homeScore = homeScore,
                        awayScore = awayScore,
                        statusState = state,
                        statusClock = clockLabel,
                        kickoffEpochMs = kickoffMs,
                        venue = venue,
                        homeTeamId = homeTeamId,
                        awayTeamId = awayTeamId
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing ESPN scoreboard JSON ($leagueSlug): ${e.message}")
        }
        return result
    }

    /**
     * Pure JSON parser for ESPN's public match summary endpoint (Line-Ups, Formations, Stats & Events).
     */
    fun parseEspnSummaryJson(rawJson: String, eventId: String): MatchDetailSummaryData {
        var homeLineup: TeamLineupSheet? = null
        var awayLineup: TeamLineupSheet? = null
        val statsRows = mutableListOf<MatchStatRow>()
        val keyEvents = mutableListOf<MatchKeyEvent>()

        try {
            val root = JSONObject(rawJson)

            // 1. Parse Rosters & Starting XI Formations
            val rosters = root.optJSONArray("rosters")
            if (rosters != null) {
                for (i in 0 until rosters.length()) {
                    val teamRoster = rosters.optJSONObject(i) ?: continue
                    val homeAway = teamRoster.optString("homeAway", "")
                    val teamObj = teamRoster.optJSONObject("team")
                    val teamId = teamObj?.optString("id", "")?.trim().orEmpty()
                    val teamName = teamObj?.optString("displayName", "")?.trim()
                        ?.ifBlank { teamObj.optString("name", "") }.orEmpty()
                    val teamLogo = teamObj?.optString("logo", "")?.trim().orEmpty()
                    val formation = teamRoster.optString("formation", "").trim()
                        .ifBlank { "4-3-3" }

                    val starters = mutableListOf<MatchPlayerLineupEntry>()
                    val subs = mutableListOf<MatchPlayerLineupEntry>()
                    val playersArr = teamRoster.optJSONArray("roster")
                    if (playersArr != null) {
                        for (p in 0 until playersArr.length()) {
                            val po = playersArr.optJSONObject(p) ?: continue
                            val athlete = po.optJSONObject("athlete") ?: continue
                            val fullName = athlete.optString("displayName", "").trim()
                            if (fullName.isBlank()) continue
                            val shortName = athlete.optString("shortName", "").trim()
                                .ifBlank { fullName.substringAfterLast(" ") }
                            val jersey = po.optString("jersey", "").trim()
                                .ifBlank { athlete.optString("jersey", "").trim() }
                            val pos = po.optJSONObject("position")?.optString("abbreviation", "")?.trim()
                                ?.ifBlank { athlete.optJSONObject("position")?.optString("abbreviation", "")?.trim() }
                                .orEmpty()
                            val place = po.optString("formationPlace", "").trim().toIntOrNull()
                                ?: po.optInt("formationPlace", 0)
                            val isStarter = po.optBoolean("starter", false)
                            val athleteId = athlete.optString("id", "").trim()
                            val headshot = athlete.optJSONObject("headshot")?.optString("href", "")?.trim().orEmpty()
                            val ageStr = athlete.optInt("age", 0).takeIf { it > 0 }?.toString().orEmpty()
                            val heightStr = athlete.optString("displayHeight", "").trim()
                            val natStr = athlete.optString("citizenship", "").trim()
                            val entry = MatchPlayerLineupEntry(
                                name = fullName,
                                shortName = shortName,
                                jersey = jersey,
                                position = pos,
                                formationPlace = place,
                                isStarter = isStarter,
                                athleteId = athleteId,
                                headshotUrl = headshot,
                                age = ageStr,
                                height = heightStr,
                                nationality = natStr
                            )
                            if (isStarter) starters.add(entry) else subs.add(entry)
                        }
                    }

                    val sheet = TeamLineupSheet(
                        teamName = teamName,
                        teamLogo = teamLogo,
                        formation = formation,
                        starters = starters.sortedBy { if (it.formationPlace > 0) it.formationPlace else 99 },
                        substitutes = subs,
                        teamId = teamId
                    )
                    if (homeAway.equals("home", ignoreCase = true) || (homeLineup == null && i == 0)) {
                        homeLineup = sheet
                    } else {
                        awayLineup = sheet
                    }
                }
            }

            // 2. Parse Boxscore Statistics (Possession, Shots, On Target, Corners, Fouls)
            val boxTeams = root.optJSONObject("boxscore")?.optJSONArray("teams")
            if (boxTeams != null && boxTeams.length() >= 2) {
                val t0Stats = extractStatMap(boxTeams.optJSONObject(0)?.optJSONArray("statistics"))
                val t1Stats = extractStatMap(boxTeams.optJSONObject(1)?.optJSONArray("statistics"))
                val wanted = listOf(
                    "possessionPct" to "Possession",
                    "totalShots" to "Total Shots",
                    "shotsOnTarget" to "Shots on Target",
                    "wonCorners" to "Corners",
                    "foulsCommitted" to "Fouls",
                    "yellowCards" to "Yellow Cards"
                )
                wanted.forEach { (key, label) ->
                    val hv = t0Stats[key]
                    val av = t1Stats[key]
                    if (!hv.isNullOrBlank() || !av.isNullOrBlank()) {
                        val suffix = if (key == "possessionPct" && hv?.endsWith("%") == false) "%" else ""
                        statsRows.add(
                            MatchStatRow(
                                label = label,
                                homeValue = "${hv ?: "0"}$suffix",
                                awayValue = "${av ?: "0"}$suffix"
                            )
                        )
                    }
                }
            }

            // 3. Parse Key Events (Goals, Cards)
            val eventsArr = root.optJSONArray("keyEvents")
            if (eventsArr != null) {
                for (e in 0 until eventsArr.length()) {
                    val eo = eventsArr.optJSONObject(e) ?: continue
                    val typeText = eo.optJSONObject("type")?.optString("text", "")?.trim().orEmpty()
                    val normalizedType = when {
                        typeText.contains("Goal", ignoreCase = true) ||
                            typeText.contains("Penalty - Scored", ignoreCase = true) -> "Goal"
                        typeText.contains("Yellow", ignoreCase = true) -> "Yellow Card"
                        typeText.contains("Red", ignoreCase = true) -> "Red Card"
                        else -> continue
                    }
                    val clock = eo.optJSONObject("clock")?.optString("displayValue", "")?.trim().orEmpty()
                    val teamName = eo.optJSONObject("team")?.optString("displayName", "")?.trim().orEmpty()
                    val participants = eo.optJSONArray("participants")
                    val playerName = participants?.optJSONObject(0)
                        ?.optJSONObject("athlete")
                        ?.optString("displayName", "")
                        ?.trim()
                        ?.ifBlank { eo.optString("shortText", "").trim() }
                        ?: eo.optString("shortText", "").trim()
                    if (clock.isNotBlank() || playerName.isNotBlank()) {
                        keyEvents.add(
                            MatchKeyEvent(
                                minute = clock.ifBlank { "•" },
                                teamName = teamName,
                                playerName = playerName,
                                type = normalizedType
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing ESPN summary JSON ($eventId): ${e.message}")
        }

        return MatchDetailSummaryData(
            eventId = eventId,
            homeLineup = homeLineup,
            awayLineup = awayLineup,
            stats = statsRows,
            keyEvents = keyEvents
        )
    }

    private fun extractStatMap(arr: JSONArray?): Map<String, String> {
        if (arr == null) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            val display = o.optString("displayValue", "").trim()
            if (name.isNotBlank() && display.isNotBlank()) {
                map[name] = display
            }
        }
        return map
    }

    /**
     * Automatically links any admin/Base44/GitHub scheduled match with its live ESPN scoreboard entry
     * so even manually added matches automatically get real-time live scores, minute clocks & Starting XI lineups!
     */
    fun findMatchingLiveScoreForSchedule(
        match: LiveMatchScheduleItem,
        scores: List<FreeLiveScoreMatch>
    ): FreeLiveScoreMatch? {
        if (scores.isEmpty()) return null
        if (match.espnEventId.isNotBlank()) {
            scores.firstOrNull { it.eventId == match.espnEventId }?.let { return it }
        }
        val normA = normalizeTeamKey(match.teamA)
        val normB = normalizeTeamKey(match.teamB)
        if (normA.isBlank() || normB.isBlank()) return null

        return scores.firstOrNull { candidate ->
            val candHome = normalizeTeamKey(candidate.homeTeam)
            val candAway = normalizeTeamKey(candidate.awayTeam)
            val directMatch = teamsRoughlyMatch(normA, candHome) && teamsRoughlyMatch(normB, candAway)
            val swappedMatch = teamsRoughlyMatch(normA, candAway) && teamsRoughlyMatch(normB, candHome)
            directMatch || swappedMatch
        }
    }

    private fun normalizeTeamKey(raw: String): String {
        val cleaned = raw.lowercase(Locale.US)
            .replace("manchester united", "man utd")
            .replace("manchester utd", "man utd")
            .replace("man u", "man utd")
            .replace("manchester city", "man city")
            .replace("paris saint-germain", "psg")
            .replace("paris saint germain", "psg")
            .replace("tottenham hotspur", "tottenham")
            .replace("spurs", "tottenham")
            .replace("fc barcelona", "barcelona")
            .replace("barca", "barcelona")
            .replace("inter milan", "internazionale")
            .replace("ac milan", "milan")
            .replace("bayern munich", "bayern")
            .replace("fc bayern", "bayern")
            .replace(" fc", "")
            .replace(" cf", "")
            .replace(" sc", "")
            .replace(" afc", "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned
    }

    private fun teamsRoughlyMatch(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length >= 4 && b.contains(a)) return true
        if (b.length >= 4 && a.contains(b)) return true
        val tokensA = a.split(" ").filter { it.length >= 3 }.toSet()
        val tokensB = b.split(" ").filter { it.length >= 3 }.toSet()
        return tokensA.isNotEmpty() && tokensA.intersect(tokensB).isNotEmpty()
    }

    // ── FREE LEAGUE STANDINGS, TEAM PROFILE & WIKIPEDIA PLAYER BIO ENGINE ──

    fun resolveLeagueSpec(slugOrName: String): FreeSportsLeagueSpec {
        val clean = slugOrName.trim()
        return SUPPORTED_LEAGUES.firstOrNull {
            it.slug.equals(clean, ignoreCase = true) ||
                it.displayName.equals(clean, ignoreCase = true) ||
                it.shortName.equals(clean, ignoreCase = true) ||
                clean.contains(it.displayName, ignoreCase = true)
        } ?: SUPPORTED_LEAGUES.first()
    }

    suspend fun fetchLeagueStandings(
        leagueSlug: String,
        forceRefresh: Boolean = false
    ): List<LeagueStandingRow> = withContext(Dispatchers.IO) {
        val spec = resolveLeagueSpec(leagueSlug)
        val cached = standingsCache[spec.slug]
        if (!forceRefresh && cached != null &&
            (System.currentTimeMillis() - cached.first) < STANDINGS_CACHE_TTL_MS
        ) {
            return@withContext cached.second
        }
        val url = "https://site.api.espn.com/apis/v2/sports/soccer/${spec.slug}/standings"
        try {
            val body = httpGetString(url) ?: return@withContext cached?.second.orEmpty()
            val parsed = parseEspnStandingsJson(body, spec.slug, spec.displayName)
            if (parsed.isNotEmpty()) {
                standingsCache[spec.slug] = System.currentTimeMillis() to parsed
            }
            parsed.ifEmpty { cached?.second.orEmpty() }
        } catch (e: Exception) {
            Log.w(TAG, "Standings fetch failed (${spec.slug}): ${e.message}")
            cached?.second.orEmpty()
        }
    }

    suspend fun fetchTeamProfile(
        request: TeamProfileRequest,
        forceRefresh: Boolean = false
    ): TeamProfileData = withContext(Dispatchers.IO) {
        val spec = resolveLeagueSpec(request.leagueSlug.ifBlank { "eng.1" })
        var resolvedTeamId = request.teamId.trim()
        var resolvedLogo = request.teamLogo.trim()
        val resolvedName = request.teamName.trim().ifBlank { "Football Club" }

        // If teamId wasn't passed, try finding it quickly from liveScores or league standings
        if (resolvedTeamId.isBlank()) {
            val normTarget = normalizeTeamKey(resolvedName)
            val fromScores = _liveScores.value.firstOrNull { m ->
                teamsRoughlyMatch(normalizeTeamKey(m.homeTeam), normTarget) ||
                    teamsRoughlyMatch(normalizeTeamKey(m.awayTeam), normTarget)
            }
            if (fromScores != null) {
                if (teamsRoughlyMatch(normalizeTeamKey(fromScores.homeTeam), normTarget)) {
                    resolvedTeamId = fromScores.homeTeamId
                    if (resolvedLogo.isBlank()) resolvedLogo = fromScores.homeLogo
                } else {
                    resolvedTeamId = fromScores.awayTeamId
                    if (resolvedLogo.isBlank()) resolvedLogo = fromScores.awayLogo
                }
            }
            if (resolvedTeamId.isBlank()) {
                val table = runCatching { fetchLeagueStandings(spec.slug) }.getOrDefault(emptyList())
                table.firstOrNull { teamsRoughlyMatch(normalizeTeamKey(it.teamName), normTarget) }?.let { row ->
                    resolvedTeamId = row.teamId
                    if (resolvedLogo.isBlank()) resolvedLogo = row.teamLogo
                }
            }
        }

        val cacheKey = "${spec.slug}:${resolvedTeamId.ifBlank { normalizeTeamKey(resolvedName) }}"
        val cached = teamProfileCache[cacheKey]
        if (!forceRefresh && cached != null &&
            (System.currentTimeMillis() - cached.fetchedAtMs) < TEAM_PROFILE_CACHE_TTL_MS
        ) {
            return@withContext cached
        }

        coroutineScope {
            val infoDeferred = async {
                if (resolvedTeamId.isBlank()) null
                else httpGetString("https://site.api.espn.com/apis/site/v2/sports/soccer/${spec.slug}/teams/$resolvedTeamId")
            }
            val rosterDeferred = async {
                if (resolvedTeamId.isBlank()) null
                else httpGetString("https://site.api.espn.com/apis/site/v2/sports/soccer/${spec.slug}/teams/$resolvedTeamId/roster")
            }
            val scheduleDeferred = async {
                if (resolvedTeamId.isBlank()) null
                else httpGetString("https://site.api.espn.com/apis/site/v2/sports/soccer/${spec.slug}/teams/$resolvedTeamId/schedule")
            }
            val wikiDeferred = async {
                fetchWikipediaSummary(resolvedName, isFootballer = false)
            }

            val infoJson = infoDeferred.await()
            val rosterJson = rosterDeferred.await()
            val scheduleJson = scheduleDeferred.await()
            val wiki = wikiDeferred.await()

            var officialName = resolvedName
            var shortName = resolvedName
            var clubLogo = resolvedLogo
            var recordSummary = ""
            var standingSummary = ""
            var venue = ""

            if (!infoJson.isNullOrBlank()) {
                runCatching {
                    val root = JSONObject(infoJson)
                    val teamObj = root.optJSONObject("team") ?: root
                    officialName = teamObj.optString("displayName", "").trim().ifBlank { officialName }
                    shortName = teamObj.optString("shortDisplayName", "").trim().ifBlank { officialName }
                    val logos = teamObj.optJSONArray("logos")
                    val firstLogo = logos?.optJSONObject(0)?.optString("href", "")?.trim().orEmpty()
                    if (firstLogo.isNotBlank()) clubLogo = firstLogo
                    standingSummary = teamObj.optString("standingSummary", "").trim()
                    recordSummary = teamObj.optJSONObject("record")
                        ?.optJSONArray("items")
                        ?.optJSONObject(0)
                        ?.optString("summary", "")
                        ?.trim()
                        .orEmpty()
                    venue = teamObj.optJSONObject("franchise")
                        ?.optJSONObject("venue")
                        ?.optString("fullName", "")
                        ?.trim()
                        .orEmpty()
                }
            }

            val squad = if (!rosterJson.isNullOrBlank()) {
                parseEspnTeamRosterJson(rosterJson)
            } else {
                emptyList()
            }

            val teamMatches = if (!scheduleJson.isNullOrBlank()) {
                parseEspnScoreboardJson(scheduleJson, spec.slug, spec.displayName)
            } else {
                _liveScores.value.filter {
                    teamsRoughlyMatch(normalizeTeamKey(it.homeTeam), normalizeTeamKey(officialName)) ||
                        teamsRoughlyMatch(normalizeTeamKey(it.awayTeam), normalizeTeamKey(officialName))
                }
            }

            val recent = teamMatches.filter { it.isEnded }.sortedByDescending { it.kickoffEpochMs }.take(8)
            val upcoming = teamMatches.filter { it.isLive || it.isUpcoming }.sortedBy { it.kickoffEpochMs }.take(8)

            val profile = TeamProfileData(
                teamId = resolvedTeamId,
                leagueSlug = spec.slug,
                leagueName = spec.displayName,
                name = officialName,
                shortName = shortName,
                logo = clubLogo.ifBlank { wiki?.imageUrl.orEmpty() },
                recordSummary = recordSummary,
                standingSummary = standingSummary,
                venue = venue,
                wikiDescription = wiki?.description.orEmpty(),
                wikiSummary = wiki?.extract.orEmpty(),
                squad = squad,
                recentMatches = recent,
                upcomingMatches = upcoming
            )
            teamProfileCache[cacheKey] = profile
            profile
        }
    }

    suspend fun fetchPlayerProfile(
        request: PlayerProfileRequest,
        forceRefresh: Boolean = false
    ): PlayerProfileData = withContext(Dispatchers.IO) {
        val cleanName = request.playerName.trim()
        val cacheKey = "${normalizeTeamKey(cleanName)}:${request.clubName.lowercase(Locale.US)}"
        val cached = playerProfileCache[cacheKey]
        if (!forceRefresh && cached != null &&
            (System.currentTimeMillis() - cached.fetchedAtMs) < PLAYER_PROFILE_CACHE_TTL_MS
        ) {
            return@withContext cached
        }

        val wiki = fetchWikipediaSummary(cleanName, isFootballer = true)

        // If jersey/age/height/nationality are missing and we know the club, try filling from cached team roster!
        var jersey = request.jersey.trim()
        var position = request.position.trim()
        var age = request.age.trim()
        var height = request.height.trim()
        var nationality = request.nationality.trim()
        var photo = request.headshotUrl.trim()

        val matchedCachedRosterPlayer = teamProfileCache.values
            .asSequence()
            .flatMap { it.squad.asSequence() }
            .firstOrNull { it.name.equals(cleanName, ignoreCase = true) }

        if (matchedCachedRosterPlayer != null) {
            if (jersey.isBlank()) jersey = matchedCachedRosterPlayer.jersey
            if (position.isBlank()) position = matchedCachedRosterPlayer.position
            if (age.isBlank()) age = matchedCachedRosterPlayer.age
            if (height.isBlank()) height = matchedCachedRosterPlayer.height
            if (nationality.isBlank()) nationality = matchedCachedRosterPlayer.nationality
            if (photo.isBlank()) photo = matchedCachedRosterPlayer.headshotUrl
        }

        if (photo.isBlank()) {
            photo = wiki?.imageUrl.orEmpty()
        }

        val data = PlayerProfileData(
            name = cleanName.ifBlank { wiki?.title.orEmpty() },
            jersey = jersey,
            position = position,
            clubName = request.clubName.trim(),
            clubId = request.clubId.trim(),
            clubLogo = request.clubLogo.trim(),
            leagueSlug = request.leagueSlug.trim().ifBlank { "eng.1" },
            age = age,
            height = height,
            nationality = nationality,
            photoUrl = photo,
            wikiDescription = wiki?.description.orEmpty(),
            wikiBioExtract = wiki?.extract.orEmpty(),
            wikipediaUrl = wiki?.pageUrl.orEmpty()
        )
        playerProfileCache[cacheKey] = data
        data
    }

    /**
     * Fetches a clean biography + portrait image from Wikipedia's 100% free public REST API.
     * Uses direct summary lookup first, then falls back to Wikimedia search API (`footballer` / `football club`)
     * to avoid disambiguation pages cleanly.
     */
    suspend fun fetchWikipediaSummary(
        query: String,
        isFootballer: Boolean = true
    ): WikipediaSummaryData? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext null
        val cacheKey = "${if (isFootballer) "p" else "c"}:${clean.lowercase(Locale.US)}"
        wikiSummaryCache[cacheKey]?.let { return@withContext it }

        // 1. Direct summary lookup
        val encodedDirect = URLEncoder.encode(clean.replace(" ", "_"), StandardCharsets.UTF_8.name())
        val directBody = httpGetString(
            url = "https://en.wikipedia.org/api/rest_v1/page/summary/$encodedDirect",
            userAgent = WIKI_USER_AGENT
        )
        val directParsed = directBody?.let { parseWikipediaSummaryJson(it) }
        val looksSportsRelated = directParsed != null && isRelevantFootballWiki(directParsed, isFootballer)
        if (looksSportsRelated && directParsed != null) {
            wikiSummaryCache[cacheKey] = directParsed
            return@withContext directParsed
        }

        // 2. Fallback: Wikimedia Open Search with domain qualifier ("footballer" or "football club")
        val suffix = if (isFootballer) "footballer" else "football club"
        val searchEncoded = URLEncoder.encode("$clean $suffix", StandardCharsets.UTF_8.name())
        val searchUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$searchEncoded&format=json&srlimit=2"
        val searchBody = httpGetString(searchUrl, userAgent = WIKI_USER_AGENT)
        if (!searchBody.isNullOrBlank()) {
            val foundTitle = runCatching {
                JSONObject(searchBody)
                    .optJSONObject("query")
                    ?.optJSONArray("search")
                    ?.optJSONObject(0)
                    ?.optString("title", "")
                    ?.trim()
            }.getOrNull().orEmpty()
            if (foundTitle.isNotBlank()) {
                val encTitle = URLEncoder.encode(foundTitle.replace(" ", "_"), StandardCharsets.UTF_8.name())
                val resolvedBody = httpGetString(
                    url = "https://en.wikipedia.org/api/rest_v1/page/summary/$encTitle",
                    userAgent = WIKI_USER_AGENT
                )
                val resolved = resolvedBody?.let { parseWikipediaSummaryJson(it) }
                if (resolved != null) {
                    wikiSummaryCache[cacheKey] = resolved
                    return@withContext resolved
                }
            }
        }

        if (directParsed != null && directParsed.extract.isNotBlank()) {
            wikiSummaryCache[cacheKey] = directParsed
            return@withContext directParsed
        }
        null
    }

    private fun isRelevantFootballWiki(data: WikipediaSummaryData, isFootballer: Boolean): Boolean {
        val text = "${data.description} ${data.extract}".lowercase(Locale.US)
        if (text.contains("may refer to:") || data.description.contains("disambiguation", ignoreCase = true)) {
            return false
        }
        return if (isFootballer) {
            text.contains("football") || text.contains("soccer") ||
                text.contains("midfielder") || text.contains("forward") ||
                text.contains("striker") || text.contains("defender") ||
                text.contains("goalkeeper") || text.contains("winger")
        } else {
            text.contains("football club") || text.contains("soccer club") ||
                text.contains("premier league") || text.contains("la liga") ||
                text.contains("serie a") || text.contains("bundesliga") ||
                text.contains("ligue 1") || text.contains("football team") ||
                text.contains("fc") || text.contains("stadium")
        }
    }

    /**
     * Pure JSON parser for ESPN's public soccer standings endpoint (`apis/v2/sports/soccer/{slug}/standings`).
     */
    fun parseEspnStandingsJson(
        rawJson: String,
        leagueSlug: String,
        fallbackLeagueName: String
    ): List<LeagueStandingRow> {
        val rows = mutableListOf<LeagueStandingRow>()
        try {
            val root = JSONObject(rawJson)
            val leagueName = root.optString("name", "").trim().ifBlank { fallbackLeagueName }
            val entriesLists = mutableListOf<JSONArray>()

            val children = root.optJSONArray("children")
            if (children != null && children.length() > 0) {
                for (c in 0 until children.length()) {
                    val child = children.optJSONObject(c) ?: continue
                    val entries = child.optJSONObject("standings")?.optJSONArray("entries")
                    if (entries != null && entries.length() > 0) {
                        entriesLists.add(entries)
                    }
                }
            }
            if (entriesLists.isEmpty()) {
                root.optJSONObject("standings")?.optJSONArray("entries")?.let { entriesLists.add(it) }
            }

            for (entries in entriesLists) {
                for (i in 0 until entries.length()) {
                    val entry = entries.optJSONObject(i) ?: continue
                    val teamObj = entry.optJSONObject("team") ?: continue
                    val teamId = teamObj.optString("id", "").trim()
                    val teamName = teamObj.optString("displayName", "").trim()
                        .ifBlank { teamObj.optString("name", "").trim() }
                    if (teamName.isBlank()) continue
                    val teamShort = teamObj.optString("shortDisplayName", "").trim()
                        .ifBlank { teamObj.optString("abbreviation", "").trim() }
                        .ifBlank { teamName }
                    val logos = teamObj.optJSONArray("logos")
                    val teamLogo = logos?.optJSONObject(0)?.optString("href", "")?.trim()
                        ?.ifBlank { teamObj.optString("logo", "").trim() }
                        .orEmpty()

                    val statMap = mutableMapOf<String, Int>()
                    val statsArr = entry.optJSONArray("stats")
                    if (statsArr != null) {
                        for (s in 0 until statsArr.length()) {
                            val so = statsArr.optJSONObject(s) ?: continue
                            val key = so.optString("name", "").trim()
                            val intVal = so.optString("displayValue", "").trim()
                                .replace("+", "")
                                .toIntOrNull()
                                ?: so.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
                            if (key.isNotBlank() && intVal != null) {
                                statMap[key] = intVal
                            }
                        }
                    }

                    rows.add(
                        LeagueStandingRow(
                            rank = statMap["rank"] ?: (rows.size + 1),
                            teamId = teamId,
                            teamName = teamName,
                            teamShortName = teamShort,
                            teamLogo = teamLogo,
                            played = statMap["gamesPlayed"] ?: 0,
                            wins = statMap["wins"] ?: 0,
                            draws = statMap["ties"] ?: statMap["draws"] ?: 0,
                            losses = statMap["losses"] ?: 0,
                            goalsFor = statMap["pointsFor"] ?: 0,
                            goalsAgainst = statMap["pointsAgainst"] ?: 0,
                            goalDiff = statMap["pointDifferential"] ?: 0,
                            points = statMap["points"] ?: 0,
                            leagueSlug = leagueSlug,
                            leagueName = leagueName
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing ESPN standings JSON ($leagueSlug): ${e.message}")
        }
        return rows
            .distinctBy { it.teamId.ifBlank { it.teamName } }
            .sortedWith(compareBy<LeagueStandingRow>({ it.rank }, { -it.points }, { -it.goalDiff }))
    }

    /**
     * Pure JSON parser for ESPN's public soccer team roster endpoint (`.../teams/{id}/roster`).
     */
    fun parseEspnTeamRosterJson(rawJson: String): List<MatchPlayerLineupEntry> {
        val players = mutableListOf<MatchPlayerLineupEntry>()
        try {
            val root = JSONObject(rawJson)
            val athletes = root.optJSONArray("athletes") ?: return emptyList()
            for (i in 0 until athletes.length()) {
                val a = athletes.optJSONObject(i) ?: continue
                // Some ESPN rosters nest grouped `items`, while soccer returns flat athlete objects
                val nestedItems = a.optJSONArray("items")
                if (nestedItems != null) {
                    for (j in 0 until nestedItems.length()) {
                        parseSingleRosterAthlete(nestedItems.optJSONObject(j))?.let { players.add(it) }
                    }
                } else {
                    parseSingleRosterAthlete(a)?.let { players.add(it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing ESPN team roster JSON: ${e.message}")
        }
        return players.distinctBy { it.athleteId.ifBlank { it.name } }
    }

    private fun parseSingleRosterAthlete(a: JSONObject?): MatchPlayerLineupEntry? {
        if (a == null) return null
        val fullName = a.optString("fullName", "").trim()
            .ifBlank { a.optString("displayName", "").trim() }
        if (fullName.isBlank()) return null
        val shortName = a.optString("shortName", "").trim()
            .ifBlank { fullName.substringAfterLast(" ") }
        val jersey = a.optString("jersey", "").trim()
        val posObj = a.optJSONObject("position")
        val pos = posObj?.optString("abbreviation", "")?.trim()
            ?.ifBlank { posObj.optString("name", "").trim() }
            .orEmpty()
        val athleteId = a.optString("id", "").trim()
        val headshot = a.optJSONObject("headshot")?.optString("href", "")?.trim().orEmpty()
        val age = a.optInt("age", 0).takeIf { it > 0 }?.toString().orEmpty()
        val height = a.optString("displayHeight", "").trim()
        val nationality = a.optString("citizenship", "").trim()
            .ifBlank { a.optJSONObject("birthPlace")?.optString("country", "")?.trim().orEmpty() }
        return MatchPlayerLineupEntry(
            name = fullName,
            shortName = shortName,
            jersey = jersey,
            position = pos,
            formationPlace = 0,
            isStarter = true,
            athleteId = athleteId,
            headshotUrl = headshot,
            age = age,
            height = height,
            nationality = nationality
        )
    }

    /**
     * Pure JSON parser for Wikipedia's public REST API (`/api/rest_v1/page/summary/{title}`).
     */
    fun parseWikipediaSummaryJson(rawJson: String): WikipediaSummaryData? {
        return try {
            val root = JSONObject(rawJson)
            val title = root.optString("title", "").trim()
            val extract = root.optString("extract", "").trim()
            if (title.isBlank() && extract.isBlank()) return null
            val description = root.optString("description", "").trim()
            val imageUrl = root.optJSONObject("thumbnail")?.optString("source", "")?.trim()
                ?.ifBlank { root.optJSONObject("originalimage")?.optString("source", "")?.trim() }
                .orEmpty()
            val pageUrl = root.optJSONObject("content_urls")
                ?.optJSONObject("mobile")
                ?.optString("page", "")
                ?.trim()
                ?.ifBlank {
                    root.optJSONObject("content_urls")
                        ?.optJSONObject("desktop")
                        ?.optString("page", "")
                        ?.trim()
                }
                .orEmpty()
            WikipediaSummaryData(
                title = title,
                description = description,
                extract = extract,
                imageUrl = imageUrl,
                pageUrl = pageUrl
            )
        } catch (_: Exception) {
            null
        }
    }

    private val sportsSearchCache = ConcurrentHashMap<String, Pair<Long, FootballUniversalSearchResult>>()

    /**
     * Universal free Football search across Live/Upcoming/Ended Matches, Clubs/Teams, and Players.
     * Combines live ESPN scoreboard matches with ESPN's public zero-key common search endpoint.
     */
    suspend fun searchSports(query: String): FootballUniversalSearchResult = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext FootballUniversalSearchResult()
        val cacheKey = clean.lowercase(Locale.ROOT)
        sportsSearchCache[cacheKey]?.let { (ts, cached) ->
            if (System.currentTimeMillis() - ts < 90_000L) return@withContext cached
        }

        if (_liveScores.value.isEmpty()) {
            runCatching { refreshAllLeagues() }
        }
        val scoresSnapshot = _liveScores.value
        val qLower = cacheKey
        val qTokens = qLower.split(Regex("\\s+")).filter { it.length >= 2 }

        fun matchesText(text: String): Boolean {
            if (text.isBlank()) return false
            val low = text.lowercase(Locale.ROOT)
            if (low.contains(qLower)) return true
            return qTokens.isNotEmpty() && qTokens.all { low.contains(it) }
        }

        val matchedMatches = scoresSnapshot.filter { m ->
            matchesText(m.homeTeam) ||
                matchesText(m.awayTeam) ||
                matchesText(m.homeShortName) ||
                matchesText(m.awayShortName) ||
                matchesText(m.leagueName) ||
                matchesText("${m.homeTeam} vs ${m.awayTeam}")
        }.sortedWith(
            compareBy<FreeLiveScoreMatch>(
                { when { it.isLive -> 0; it.isUpcoming -> 1; else -> 2 } },
                { it.kickoffEpochMs }
            )
        ).take(12)

        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.name())
        val searchUrl = "https://site.web.api.espn.com/apis/common/v3/search?query=$encoded&limit=16&sport=soccer"
        val rawJson = httpGetString(searchUrl)
        val parsed = if (!rawJson.isNullOrBlank()) {
            parseEspnUniversalSearchJson(rawJson)
        } else {
            FootballUniversalSearchResult()
        }

        // Merge any teams found in current scoreboard matches so local fixtures always surface clubs too
        val fallbackTeams = mutableListOf<FootballTeamSearchHit>()
        scoresSnapshot.forEach { m ->
            if (matchesText(m.homeTeam) || matchesText(m.homeShortName)) {
                fallbackTeams.add(
                    FootballTeamSearchHit(
                        teamId = m.homeTeamId,
                        name = m.homeTeam,
                        shortName = m.homeShortName.ifBlank { m.homeTeam.take(3).uppercase(Locale.ROOT) },
                        logoUrl = m.homeLogo,
                        leagueSlug = m.leagueSlug,
                        leagueName = m.leagueName
                    )
                )
            }
            if (matchesText(m.awayTeam) || matchesText(m.awayShortName)) {
                fallbackTeams.add(
                    FootballTeamSearchHit(
                        teamId = m.awayTeamId,
                        name = m.awayTeam,
                        shortName = m.awayShortName.ifBlank { m.awayTeam.take(3).uppercase(Locale.ROOT) },
                        logoUrl = m.awayLogo,
                        leagueSlug = m.leagueSlug,
                        leagueName = m.leagueName
                    )
                )
            }
        }

        val mergedTeams = (parsed.teams + fallbackTeams)
            .distinctBy { (it.teamId.ifBlank { it.name.lowercase(Locale.ROOT) }) }
            .take(10)

        val finalResult = FootballUniversalSearchResult(
            matches = matchedMatches,
            teams = mergedTeams,
            players = parsed.players.take(10)
        )
        sportsSearchCache[cacheKey] = System.currentTimeMillis() to finalResult
        finalResult
    }

    /**
     * Pure JSON parser for ESPN's public `/apis/common/v3/search` response (soccer teams & players).
     */
    fun parseEspnUniversalSearchJson(rawJson: String): FootballUniversalSearchResult {
        val teams = mutableListOf<FootballTeamSearchHit>()
        val players = mutableListOf<FootballPlayerSearchHit>()
        try {
            val root = JSONObject(rawJson)
            val allItems = mutableListOf<JSONObject>()
            root.optJSONArray("items")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { allItems.add(it) }
            }
            root.optJSONArray("results")?.let { groups ->
                for (i in 0 until groups.length()) {
                    val g = groups.optJSONObject(i) ?: continue
                    val gType = g.optString("type", "")
                    val contents = g.optJSONArray("contents") ?: continue
                    for (j in 0 until contents.length()) {
                        val c = contents.optJSONObject(j) ?: continue
                        if (!c.has("type") && gType.isNotBlank()) {
                            c.put("type", gType)
                        }
                        allItems.add(c)
                    }
                }
            }

            for (item in allItems) {
                val sport = item.optString("sport", "").lowercase(Locale.ROOT)
                if (sport.isNotBlank() && sport != "soccer" && sport != "football") continue
                val type = item.optString("type", "").lowercase(Locale.ROOT)
                val id = item.optString("id", "").trim()
                val name = item.optString("displayName", "").trim()
                    .ifBlank { item.optString("name", "").trim() }
                if (name.isBlank()) continue

                val img = item.optString("image", "").trim()
                    .ifBlank { item.optJSONObject("images")?.optString("default", "")?.trim().orEmpty() }
                    .ifBlank { item.optJSONArray("images")?.optJSONObject(0)?.optString("url", "")?.trim().orEmpty() }
                val leagueSlug = item.optString("defaultLeagueSlug", "").trim()
                    .ifBlank { item.optString("league", "").trim() }
                    .ifBlank { "eng.1" }
                val subtitle = item.optString("subtitle", "").trim()
                    .ifBlank { item.optString("description", "").trim() }

                when {
                    type == "team" -> {
                        teams.add(
                            FootballTeamSearchHit(
                                teamId = id,
                                name = name,
                                shortName = item.optString("abbreviation", "").trim()
                                    .ifBlank { name.take(3).uppercase(Locale.ROOT) },
                                logoUrl = img,
                                leagueSlug = leagueSlug,
                                leagueName = subtitle.ifBlank {
                                    SUPPORTED_LEAGUES.firstOrNull { it.slug == leagueSlug }?.displayName ?: "Football"
                                }
                            )
                        )
                    }
                    type == "player" || type == "athlete" -> {
                        val teamObj = item.optJSONObject("team")
                        val clubName = teamObj?.optString("displayName", "")?.trim()
                            ?.ifBlank { teamObj.optString("name", "").trim() }
                            .orEmpty()
                            .ifBlank { subtitle }
                        val clubId = teamObj?.optString("id", "")?.trim().orEmpty()
                        val pos = item.optJSONObject("position")?.optString("displayName", "")?.trim()
                            ?.ifBlank { item.optString("position", "").trim() }
                            .orEmpty()
                        players.add(
                            FootballPlayerSearchHit(
                                athleteId = id,
                                name = name,
                                clubName = clubName,
                                clubId = clubId,
                                leagueSlug = leagueSlug,
                                position = pos,
                                headshotUrl = img
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing ESPN universal search JSON: ${e.message}")
        }
        return FootballUniversalSearchResult(
            teams = teams.distinctBy { it.teamId.ifBlank { it.name.lowercase(Locale.ROOT) } },
            players = players.distinctBy { it.athleteId.ifBlank { it.name.lowercase(Locale.ROOT) } }
        )
    }

    private fun httpGetString(
        url: String,
        userAgent: String = "Mozilla/5.0 (Android; NeliPlaySports)"
    ): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", userAgent)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.length >= 12 }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseIsoUtcMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = fmt.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }
}
