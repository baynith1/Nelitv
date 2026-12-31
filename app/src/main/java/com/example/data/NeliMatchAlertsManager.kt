package com.example.data

import android.content.Context
import com.example.model.LiveChannel
import com.example.notifications.NeliNotificationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class LiveMatchScheduleItem(
    val id: String,
    val teamA: String,
    val teamB: String,
    val teamALogo: String,
    val teamBLogo: String,
    val date: String,           // "YYYY-MM-DD" in East Africa Time
    val time: String,           // "HH:mm" 24-hour English East Africa Time
    val channelName: String,
    val channelId: String = "",
    val leagueLabel: String = "LIVE MATCH",
    val durationMinutes: Int = 130,
    val kickoffEpochMs: Long,
    val countryCode: String = "",
    val streamUrl: String = "",
    val channelLogo: String = "",
    val streamFormat: String = "",
    val clearKeys: Map<String, String> = emptyMap(),
    val manualStatus: String = "auto", // "auto", "live", "ended", "upcoming"
    val extraMinutes: Int = 0,
    val scoreA: Int? = null,
    val scoreB: Int? = null,
    val liveClock: String = "",
    val venue: String = "",
    val espnEventId: String = "",
    val espnLeagueSlug: String = "",
    val teamAId: String = "",
    val teamBId: String = ""
) {
    val matchTitle: String
        get() = "$teamA vs $teamB"

    val kickoffLabelEat: String
        get() = "$time EAT"

    val effectiveDurationMinutes: Int
        get() = (durationMinutes + extraMinutes.coerceAtLeast(0)).coerceIn(30, 360)

    val endEpochMs: Long
        get() = kickoffEpochMs + (effectiveDurationMinutes * 60_000L)

    val hasTemporaryStreamUrl: Boolean
        get() = streamUrl.startsWith("http://", ignoreCase = true) ||
            streamUrl.startsWith("https://", ignoreCase = true)

    /**
     * Direct stream matches (with custom `streamUrl`) OR matches without an assigned Live TV `channelId`
     * open inside the dedicated Standalone Live Match Player screen (with 16:9 player, team logos,
     * live scores & pitch line-ups). Matches linked via `channelId` without direct `streamUrl` open
     * their assigned Live TV channel (e.g. Azam Sports 1 HD).
     */
    val usesStandaloneMatchPlayer: Boolean
        get() = hasTemporaryStreamUrl || channelId.isBlank()
}

/**
 * Fetches upcoming & live matches exclusively from the Base44 Admin Backend API
 * (`BuildConfig.BASE44_MATCHES_API_URL` from `.env` or runtime-saved Base44 URL — GitHub
 * `matches.json` is fully disconnected), parses East Africa Time (EAT, 24h) date+time entries,
 * auto-starts at kickoff and auto-ends after 130 minutes (or admin duration/manualStatus override),
 * persists 1-tap exact-time alarms, and resolves either the Standalone Live Match Player or Live TV `channelId`.
 */
object NeliMatchAlertsManager {

    private const val PREFS_NAME = "neli_live_match_alerts_prefs"
    private const val KEY_REMINDED_IDS = "reminded_match_ids_csv"
    private const val KEY_CACHED_MATCHES_JSON = "cached_base44_matches_json"
    private const val KEY_LAST_SYNC_MS = "last_base44_matches_sync_ms"
    private const val KEY_USER_MATCH_VOTES_JSON = "user_match_fan_votes_json"
    private const val KEY_CUSTOM_MATCHES_FEED_URL = "custom_base44_matches_feed_url"
    private const val AUTO_SYNC_THROTTLE_MS = 15_000L
    const val DEFAULT_MATCH_DURATION_MINUTES = 130

    data class MatchFanSupportStats(
        val teamAPercent: Int,
        val teamBPercent: Int,
        val totalSupporters: Int,
        val userVoteSide: String // "", "A", or "B"
    )

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _allParsedMatches = MutableStateFlow<List<LiveMatchScheduleItem>>(emptyList())
    val allParsedMatches: StateFlow<List<LiveMatchScheduleItem>> = _allParsedMatches.asStateFlow()

    private val _activeMatches = MutableStateFlow<List<LiveMatchScheduleItem>>(emptyList())
    val activeMatches: StateFlow<List<LiveMatchScheduleItem>> = _activeMatches.asStateFlow()

    private val _endedMatches = MutableStateFlow<List<LiveMatchScheduleItem>>(emptyList())
    val endedMatches: StateFlow<List<LiveMatchScheduleItem>> = _endedMatches.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _remindedMatchIds = MutableStateFlow<Set<String>>(emptySet())
    val remindedMatchIds: StateFlow<Set<String>> = _remindedMatchIds.asStateFlow()

    private val _userMatchVotes = MutableStateFlow<Map<String, String>>(emptyMap())
    val userMatchVotes: StateFlow<Map<String, String>> = _userMatchVotes.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var lastSyncAtMs = 0L

    @Volatile
    private var autoSyncLoopStarted = false

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (!initialized) {
            runCatching {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val rawReminded = prefs.getString(KEY_REMINDED_IDS, "").orEmpty()
                _remindedMatchIds.value = rawReminded.split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .toSet()

                val cachedJson = prefs.getString(KEY_CACHED_MATCHES_JSON, "").orEmpty()
                if (cachedJson.isNotBlank()) {
                    val parsed = parseMatchesJson(cachedJson)
                    val nowMs = System.currentTimeMillis()
                    _allParsedMatches.value = parsed
                    _activeMatches.value = filterActiveMatches(parsed, nowMs)
                    _endedMatches.value = filterRecentEndedMatches(parsed, nowMs)
                }
                val rawVotes = prefs.getString(KEY_USER_MATCH_VOTES_JSON, "").orEmpty()
                if (rawVotes.isNotBlank()) {
                    runCatching {
                        val obj = JSONObject(rawVotes)
                        val loaded = linkedMapOf<String, String>()
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = obj.optString(k, "").trim().uppercase(Locale.US)
                            if (v == "A" || v == "B") loaded[k] = v
                        }
                        _userMatchVotes.value = loaded
                    }
                }
                lastSyncAtMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
                initialized = true
            }
        } else {
            refreshVisibleMatchesNow(appContext)
        }
    }

    /**
     * Starts an automatic background polling loop (immediately on start, then every 20 seconds)
     * so new GitHub matches appear automatically with zero manual Refresh taps, and live status /
     * Ended transitions + the dedicated Android Match Notification Bar stay up to date in real time.
     */
    fun startContinuousAutoSync(context: Context) {
        val appContext = context.applicationContext
        initialize(appContext)
        if (autoSyncLoopStarted) {
            syncMatchesFromGitHubAsync(appContext, forceRefresh = true)
            return
        }
        autoSyncLoopStarted = true
        syncScope.launch {
            while (true) {
                runCatching {
                    syncMatchesFromGitHub(appContext, forceRefresh = true)
                }
                kotlinx.coroutines.delay(20_000L)
            }
        }
    }

    /**
     * Refreshes matches from the GitHub raw JSON feed off the main thread.
     * Automatically removes expired/finished matches and prunes stale reminders.
     */
    fun syncMatchesFromGitHubAsync(context: Context, forceRefresh: Boolean = false) {
        val appContext = context.applicationContext
        initialize(appContext)
        val now = System.currentTimeMillis()
        if (!forceRefresh && (now - lastSyncAtMs) < AUTO_SYNC_THROTTLE_MS && _allParsedMatches.value.isNotEmpty()) {
            refreshVisibleMatchesNow(appContext, now)
            return
        }
        syncScope.launch {
            syncMatchesFromGitHub(appContext, forceRefresh = forceRefresh)
        }
    }

    fun getBuildConfigBase44BackendUrl(): String {
        val raw = runCatching { com.example.BuildConfig.BASE44_MATCHES_API_URL }.getOrDefault("").trim()
        return if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else ""
    }

    private fun getBuildConfigBase44ApiKey(): String {
        val raw = runCatching { com.example.BuildConfig.BASE44_API_KEY }.getOrDefault("").trim()
        if (raw.startsWith("YOUR_", true)) return ""
        return raw
    }

    fun getCustomMatchesFeedUrl(context: Context): String {
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CUSTOM_MATCHES_FEED_URL, "")
                .orEmpty()
                .trim()
        }.getOrDefault("")
    }

    fun getEffectiveBase44BackendUrl(context: Context): String {
        val runtimeOverride = getCustomMatchesFeedUrl(context)
        if (runtimeOverride.startsWith("http://", true) || runtimeOverride.startsWith("https://", true)) {
            return runtimeOverride
        }
        return getBuildConfigBase44BackendUrl()
    }

    fun setCustomMatchesFeedUrl(context: Context, feedUrl: String) {
        val clean = feedUrl.trim()
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CUSTOM_MATCHES_FEED_URL, clean)
                .apply()
        }
        syncMatchesFromGitHubAsync(context.applicationContext, forceRefresh = true)
    }

    suspend fun syncMatchesFromGitHub(
        context: Context,
        forceRefresh: Boolean = false
    ): List<LiveMatchScheduleItem> = syncMatchesFromBase44(context, forceRefresh)

    /**
     * Immediately ingests fresh ESPN live/upcoming/ended matches pushed from
     * `NeliFreeSportsLiveEngine` so the Matches tab updates instantaneously with zero lag.
     */
    fun ingestFreeSportsMatches(
        freeMatches: List<FreeLiveScoreMatch>,
        context: Context? = null,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): List<LiveMatchScheduleItem> {
        if (freeMatches.isEmpty()) return _activeMatches.value
        val converted = freeMatches.map { it.toScheduleItem() }.distinctBy { it.id }
        _allParsedMatches.value = converted
        _lastSyncError.value = null
        lastSyncAtMs = System.currentTimeMillis()
        return refreshVisibleMatchesNow(context, nowMs)
    }

    /**
     * Fetches real Live, Upcoming, and Recently Ended matches 100% automatically from the
     * Free Forever ESPN Public Sports API (`NeliFreeSportsLiveEngine`) — zero Base44 or
     * GitHub `matches.json` maintenance needed! Automatically preserves live scores during play
     * and final scores after full time.
     */
    suspend fun syncMatchesFromBase44(
        context: Context,
        forceRefresh: Boolean = false
    ): List<LiveMatchScheduleItem> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        initialize(appContext)
        val now = System.currentTimeMillis()
        if (!forceRefresh && (now - lastSyncAtMs) < AUTO_SYNC_THROTTLE_MS && _allParsedMatches.value.isNotEmpty()) {
            return@withContext refreshVisibleMatchesNow(appContext, NeliFreeSportsLiveEngine.getEffectiveNowMs())
        }

        _isSyncing.value = true
        _lastSyncError.value = null
        try {
            val freeMatches = NeliFreeSportsLiveEngine.refreshAllLeagues()
                .ifEmpty { NeliFreeSportsLiveEngine.liveScores.value }
            if (freeMatches.isNotEmpty()) {
                return@withContext ingestFreeSportsMatches(
                    freeMatches = freeMatches,
                    context = appContext,
                    nowMs = NeliFreeSportsLiveEngine.getEffectiveNowMs()
                )
            } else {
                _lastSyncError.value = "Syncing live football fixtures..."
            }
        } catch (e: Exception) {
            _lastSyncError.value = e.message ?: e.javaClass.simpleName
        } finally {
            _isSyncing.value = false
        }
        refreshVisibleMatchesNow(appContext, NeliFreeSportsLiveEngine.getEffectiveNowMs())
    }

    fun formatCurrentEatDateTime(nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
            timeZone = NeliNotificationScheduler.EAT_TIME_ZONE
        }
        return "${fmt.format(Date(nowMs))} EAT"
    }

    /**
     * Re-evaluates all parsed matches against [nowMs], immediately hiding any finished match
     * and pruning expired reminders so finished games vanish automatically.
     */
    fun refreshVisibleMatchesNow(
        context: Context? = null,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): List<LiveMatchScheduleItem> {
        val all = _allParsedMatches.value
        val active = filterActiveMatches(all, nowMs)
        val ended = filterRecentEndedMatches(all, nowMs)
        _activeMatches.value = active
        _endedMatches.value = ended

        if (all.isNotEmpty() && _remindedMatchIds.value.isNotEmpty()) {
            val expiredIds = all.filter { nowMs >= it.endEpochMs }.map { it.id }.toSet()
            val cleaned = _remindedMatchIds.value - expiredIds
            if (cleaned.size != _remindedMatchIds.value.size) {
                _remindedMatchIds.value = cleaned
                if (context != null) {
                    persistRemindedIds(context.applicationContext, cleaned)
                }
            }
        }
        if (context != null) {
            runCatching {
                NeliNotificationScheduler.showOrUpdateLiveMatchNotificationBar(
                    context = context.applicationContext,
                    activeMatches = active,
                    nowMs = nowMs
                )
            }
        }
        return active
    }

    /**
     * Returns recently finished matches (ended within the last 48 hours, or up to 12 most recent)
     * so the Matches tab can show them cleanly under the "Ended" tab with an ENDED badge.
     */
    fun filterRecentEndedMatches(
        matches: List<LiveMatchScheduleItem>,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs(),
        maxAgeMs: Long = 48L * 60L * 60L * 1000L
    ): List<LiveMatchScheduleItem> {
        val recent = matches
            .filter { isMatchFinished(it, nowMs) && (nowMs - it.endEpochMs) <= maxAgeMs }
            .sortedByDescending { it.endEpochMs }
        if (recent.isNotEmpty()) return recent.take(20)
        return matches
            .filter { isMatchFinished(it, nowMs) }
            .sortedByDescending { it.endEpochMs }
            .take(10)
    }

    /**
     * Parses GitHub raw JSON or Base44 REST API JSON feeds.
     * Supports top-level array `[...]` or object `{ "matches": [...] }` / `{ "data": [...] }`,
     * and ignores malformed entries safely.
     */
    fun parseMatchesJson(rawJson: String): List<LiveMatchScheduleItem> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return emptyList()
        val array = try {
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    root.optJSONArray("matches")
                        ?: root.optJSONArray("data")
                        ?: root.optJSONArray("upcoming_matches")
                        ?: root.optJSONArray("fixtures")
                        ?: root.optJSONArray("items")
                        ?: JSONArray()
                }
                else -> JSONArray()
            }
        } catch (_: Exception) {
            return emptyList()
        }

        val parsed = mutableListOf<LiveMatchScheduleItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val teamA = obj.optStringFirst("teamA", "team_a", "homeTeam", "home_team", "team1").trim()
            val teamB = obj.optStringFirst("teamB", "team_b", "awayTeam", "away_team", "team2").trim()
            if (teamA.isBlank() || teamB.isBlank()) continue

            val teamALogo = obj.optStringFirst("teamALogo", "team_a_logo", "homeLogo", "home_logo", "logoA", "team1Logo").trim()
            val teamBLogo = obj.optStringFirst("teamBLogo", "team_b_logo", "awayLogo", "away_logo", "logoB", "team2Logo").trim()
            val dateRaw = obj.optStringFirst("date", "matchDate", "match_date").trim()
            val timeRaw = obj.optStringFirst("time", "kickoffTime", "kickoff_time", "timeEat", "time_eat").trim()
            val channelName = obj.optStringFirst("channelName", "channel_name", "channel").trim()
            val channelId = obj.optStringFirst("channelId", "channel_id", "liveChannelId", "live_channel_id").trim()
            val league = obj.optStringFirst("league", "competition", "leagueLabel", "tournament")
                .trim()
                .ifBlank { "LIVE MATCH" }
            val durationMinutes = obj.optInt("durationMinutes", obj.optInt("duration_minutes", DEFAULT_MATCH_DURATION_MINUTES))
                .coerceIn(30, 360)
            val rawCountry = obj.optStringFirst("countryCode", "country_code", "country", "region").trim()
            val normalizedCountry = normalizeCountryCode(rawCountry)
            val tempStreamUrl = obj.optStringFirst(
                "streamUrl",
                "stream_url",
                "videoUrl",
                "video_url",
                "streamLink",
                "stream_link",
                "videoLink",
                "link",
                "url"
            ).trim()
            val tempChannelLogo = obj.optStringFirst(
                "channelLogo",
                "channel_logo",
                "logoUrl",
                "logo_url",
                "logo"
            ).trim()
            val tempStreamFormat = obj.optStringFirst("streamFormat", "stream_format", "format", "streamType")
                .trim()
                .lowercase(Locale.US)
            val parsedClearKeys = linkedMapOf<String, String>()
            val ckObj = obj.optJSONObject("clearKeys") ?: obj.optJSONObject("clear_keys")
            if (ckObj != null) {
                val keysIt = ckObj.keys()
                while (keysIt.hasNext()) {
                    val k = keysIt.next().trim()
                    val v = ckObj.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) {
                        parsedClearKeys[k.replace("-", "").replace(" ", "").lowercase(Locale.US)] =
                            v.replace("-", "").replace(" ", "").lowercase(Locale.US)
                    }
                }
            }

            val manualStatus = obj.optStringFirst("manualStatus", "manual_status", "statusOverride", "status_override", "status")
                .trim()
                .lowercase(Locale.US)
                .let { raw ->
                    when (raw) {
                        "live", "ended", "upcoming", "auto" -> raw
                        "finished", "ft", "completed" -> "ended"
                        else -> "auto"
                    }
                }
            val extraMinutes = obj.optInt("extraMinutes", obj.optInt("extra_minutes", 0)).coerceIn(0, 120)
            val scoreA = when {
                obj.has("scoreA") && !obj.isNull("scoreA") -> obj.optString("scoreA", "").trim().toIntOrNull()
                obj.has("score_a") && !obj.isNull("score_a") -> obj.optString("score_a", "").trim().toIntOrNull()
                obj.has("homeScore") && !obj.isNull("homeScore") -> obj.optString("homeScore", "").trim().toIntOrNull()
                else -> null
            }
            val scoreB = when {
                obj.has("scoreB") && !obj.isNull("scoreB") -> obj.optString("scoreB", "").trim().toIntOrNull()
                obj.has("score_b") && !obj.isNull("score_b") -> obj.optString("score_b", "").trim().toIntOrNull()
                obj.has("awayScore") && !obj.isNull("awayScore") -> obj.optString("awayScore", "").trim().toIntOrNull()
                else -> null
            }
            val venue = obj.optStringFirst("venue", "stadium").trim()
            val espnEventId = obj.optStringFirst("espnEventId", "espn_event_id").trim()
            val espnLeagueSlug = obj.optStringFirst("espnLeagueSlug", "espn_league_slug").trim()

            val parsedKickoff = parseEatDateTimeToEpochMs(dateRaw, timeRaw) ?: continue
            val (normalizedDate, normalizedTime, kickoffEpochMs) = parsedKickoff
            val explicitId = obj.optString("id").trim()
            val stableId = explicitId.ifBlank {
                "${normalizedDate}_${normalizedTime}_${teamA}_vs_${teamB}"
                    .lowercase(Locale.ROOT)
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
            }

            parsed.add(
                LiveMatchScheduleItem(
                    id = stableId,
                    teamA = teamA,
                    teamB = teamB,
                    teamALogo = teamALogo,
                    teamBLogo = teamBLogo,
                    date = normalizedDate,
                    time = normalizedTime,
                    channelName = channelName.ifBlank { if (tempStreamUrl.isNotBlank()) "Direct Live Stream" else "" },
                    channelId = channelId,
                    leagueLabel = league,
                    durationMinutes = durationMinutes,
                    kickoffEpochMs = kickoffEpochMs,
                    countryCode = normalizedCountry,
                    streamUrl = tempStreamUrl,
                    channelLogo = tempChannelLogo,
                    streamFormat = tempStreamFormat,
                    clearKeys = parsedClearKeys,
                    manualStatus = manualStatus,
                    extraMinutes = extraMinutes,
                    scoreA = scoreA,
                    scoreB = scoreB,
                    venue = venue,
                    espnEventId = espnEventId,
                    espnLeagueSlug = espnLeagueSlug
                )
            )
        }
        return parsed.distinctBy { it.id }.sortedBy { it.kickoffEpochMs }
    }

    /**
     * Parses date (`YYYY-MM-DD`, `DD/MM/YYYY`, or `DD-MM-YYYY`) + 24-hour English EAT time (`HH:mm`)
     * into exact UTC epoch milliseconds in `Africa/Dar_es_Salaam` (UTC+3).
     */
    fun parseEatDateTimeToEpochMs(dateRaw: String, timeRaw: String): Triple<String, String, Long>? {
        val cleanDate = dateRaw.trim()
        val cleanTime = timeRaw.trim().replace("EAT", "", ignoreCase = true).trim()
        if (cleanDate.isBlank() || cleanTime.isBlank()) return null

        val dateParts = cleanDate.split("-", "/")
        if (dateParts.size != 3) return null
        val (year, month, day) = if (dateParts[0].length == 4) {
            Triple(
                dateParts[0].toIntOrNull() ?: return null,
                dateParts[1].toIntOrNull() ?: return null,
                dateParts[2].toIntOrNull() ?: return null
            )
        } else {
            Triple(
                dateParts[2].toIntOrNull() ?: return null,
                dateParts[1].toIntOrNull() ?: return null,
                dateParts[0].toIntOrNull() ?: return null
            )
        }
        if (month !in 1..12 || day !in 1..31 || year < 2024) return null

        val timeParts = cleanTime.split(":")
        if (timeParts.size < 2) return null
        val hour = timeParts[0].trim().toIntOrNull() ?: return null
        val minute = timeParts[1].trim().take(2).toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null

        val cal = Calendar.getInstance(NeliNotificationScheduler.EAT_TIME_ZONE).apply {
            isLenient = false
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val epochMs = runCatching { cal.timeInMillis }.getOrNull() ?: return null
        val normDate = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
        val normTime = String.format(Locale.US, "%02d:%02d", hour, minute)
        return Triple(normDate, normTime, epochMs)
    }

    /**
     * Strictly hides any match that has already finished (via 130m auto-end OR admin `manualStatus="ended"`)
     * so completed matches vanish from active rails automatically.
     */
    fun filterActiveMatches(
        matches: List<LiveMatchScheduleItem>,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): List<LiveMatchScheduleItem> {
        return matches
            .filter { !isMatchFinished(it, nowMs) }
            .sortedWith(
                compareByDescending<LiveMatchScheduleItem> { isMatchLiveNow(it, nowMs) }
                    .thenBy { it.kickoffEpochMs }
            )
    }

    fun isMatchLiveNow(
        item: LiveMatchScheduleItem,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): Boolean {
        return when (item.manualStatus.lowercase(Locale.US)) {
            "live" -> true
            "ended", "upcoming" -> false
            else -> nowMs in item.kickoffEpochMs until item.endEpochMs
        }
    }

    fun isMatchFinished(
        item: LiveMatchScheduleItem,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): Boolean {
        return when (item.manualStatus.lowercase(Locale.US)) {
            "ended" -> true
            "live", "upcoming" -> false
            else -> nowMs >= item.endEpochMs
        }
    }

    fun formatMatchDateLabel(
        item: LiveMatchScheduleItem,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): String {
        val eatTz = NeliNotificationScheduler.EAT_TIME_ZONE
        val nowCal = Calendar.getInstance(eatTz).apply { timeInMillis = nowMs }
        val matchCal = Calendar.getInstance(eatTz).apply { timeInMillis = item.kickoffEpochMs }
        val sameYear = nowCal.get(Calendar.YEAR) == matchCal.get(Calendar.YEAR)
        val dayDiff = if (sameYear) {
            matchCal.get(Calendar.DAY_OF_YEAR) - nowCal.get(Calendar.DAY_OF_YEAR)
        } else 99

        return when (dayDiff) {
            0 -> "Today • ${item.time} EAT"
            1 -> "Tomorrow • ${item.time} EAT"
            else -> {
                val fmt = SimpleDateFormat("EEE, dd MMM", Locale.ENGLISH).apply {
                    timeZone = eatTz
                }
                "${fmt.format(Date(item.kickoffEpochMs))} • ${item.time} EAT"
            }
        }
    }

    fun formatMatchStatusLabel(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        if (isMatchLiveNow(item, nowMs)) return "LIVE NOW"
        val diffMs = item.kickoffEpochMs - nowMs
        if (diffMs <= 0L) return "LIVE NOW"
        val totalMinutes = (diffMs / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            totalMinutes < 60 -> "Starts in ${totalMinutes.coerceAtLeast(1)}m"
            hours < 24 -> if (mins > 0) "In ${hours}h ${mins}m" else "In ${hours}h"
            else -> formatMatchDateLabel(item, nowMs)
        }
    }

    /**
     * Crisp live countdown formatted as `HH:MM:SS` (e.g. `03:43:33`) for Trending Live cards,
     * falling back to `Xd Yh` when kickoff is more than 99 hours away.
     */
    fun formatLiveCountdownHms(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        if (isMatchFinished(item, nowMs)) return "Ended"
        if (isMatchLiveNow(item, nowMs)) return "LIVE NOW"
        val diffSec = ((item.kickoffEpochMs - nowMs).coerceAtLeast(0L)) / 1_000L
        val hours = diffSec / 3_600L
        val mins = (diffSec % 3_600L) / 60L
        val secs = diffSec % 60L
        return if (hours >= 100L) {
            val days = hours / 24L
            val remHours = hours % 24L
            "${days}d ${remHours}h"
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        }
    }

    /**
     * Formats clean date group headers for the LIVE / Matches tab (e.g. `Today • Dec 30, 2026`,
     * `Tomorrow • Dec 31, 2026`, or `Jan 02, 2027`).
     */
    /**
     * Returns true ONLY while a match is upcoming or currently live.
     * Ended matches can NEVER be played even when tapped.
     */
    fun canPlayMatch(
        item: LiveMatchScheduleItem,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): Boolean {
        return !isMatchFinished(item, nowMs)
    }

    fun formatDateGroupHeader(
        item: LiveMatchScheduleItem,
        nowMs: Long = NeliFreeSportsLiveEngine.getEffectiveNowMs()
    ): String {
        val eatTz = NeliNotificationScheduler.EAT_TIME_ZONE
        val nowCal = Calendar.getInstance(eatTz).apply { timeInMillis = nowMs }
        val matchCal = Calendar.getInstance(eatTz).apply { timeInMillis = item.kickoffEpochMs }
        val dateText = SimpleDateFormat("MMM dd, yyyy", Locale.ENGLISH).apply {
            timeZone = eatTz
        }.format(Date(item.kickoffEpochMs))
        val sameYear = nowCal.get(Calendar.YEAR) == matchCal.get(Calendar.YEAR)
        val dayDiff = if (sameYear) {
            matchCal.get(Calendar.DAY_OF_YEAR) - nowCal.get(Calendar.DAY_OF_YEAR)
        } else 99
        return when (dayDiff) {
            0 -> "Today • $dateText"
            1 -> "Tomorrow • $dateText"
            -1 -> "Yesterday • $dateText"
            else -> dateText
        }
    }

    /**
     * Returns fan support vote split (`teamAPercent`, `teamBPercent`, `totalSupporters`, and
     * current user's chosen side `"A"`, `"B"`, or `""`) for the interactive Live tab vote bar.
     */
    fun getFanSupportStats(
        item: LiveMatchScheduleItem,
        votesMap: Map<String, String> = _userMatchVotes.value
    ): MatchFanSupportStats {
        val seed = (item.id.hashCode().toLong() and 0x7FFFFFFFL)
        val baseTotal = 180 + (seed % 740L).toInt()
        val baseRatioA = 36 + ((seed / 7L) % 29L).toInt() // 36%..64% natural initial balance
        var votesA = ((baseTotal * baseRatioA) / 100).coerceAtLeast(1)
        var votesB = (baseTotal - votesA).coerceAtLeast(1)
        val userSide = votesMap[item.id].orEmpty()
        when (userSide) {
            "A" -> votesA += 12
            "B" -> votesB += 12
        }
        val total = votesA + votesB
        val pctA = ((votesA * 100) / total).coerceIn(5, 95)
        val pctB = (100 - pctA).coerceIn(5, 95)
        val displayTotal = baseTotal + if (userSide.isNotBlank()) 1 else 0
        return MatchFanSupportStats(
            teamAPercent = pctA,
            teamBPercent = pctB,
            totalSupporters = displayTotal,
            userVoteSide = userSide
        )
    }

    /**
     * Records or switches the user's fan support vote for Team A (`isTeamA = true`) or Team B (`false`)
     * and persists it locally in SharedPreferences.
     */
    fun voteForMatchTeam(context: Context, matchId: String, isTeamA: Boolean): String {
        initialize(context)
        val targetSide = if (isTeamA) "A" else "B"
        val updated = _userMatchVotes.value.toMutableMap()
        updated[matchId] = targetSide
        _userMatchVotes.value = updated.toMap()
        runCatching {
            val json = JSONObject()
            updated.forEach { (k, v) -> json.put(k, v) }
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_USER_MATCH_VOTES_JSON, json.toString())
                .apply()
        }
        return targetSide
    }

    fun isMatchReminded(matchId: String): Boolean {
        return matchId in _remindedMatchIds.value
    }

    /**
     * Toggles a 1-time exact date & time alarm for this match (never repeats on other days).
     * When the exact kickoff arrives, the alarm rings and opens the specific channel.
     */
    fun toggleMatchReminder(context: Context, matchItem: LiveMatchScheduleItem): Boolean {
        initialize(context)
        val appContext = context.applicationContext
        val current = _remindedMatchIds.value.toMutableSet()
        val enabledNow = if (matchItem.id in current) {
            current.remove(matchItem.id)
            NeliNotificationScheduler.cancelMatchReminderAlert(appContext, matchItem.id)
            false
        } else {
            if (isMatchFinished(matchItem)) return false
            current.add(matchItem.id)
            NeliNotificationScheduler.scheduleMatchReminderAlert(appContext, matchItem)
            true
        }
        _remindedMatchIds.value = current.toSet()
        persistRemindedIds(appContext, current)
        return enabledNow
    }

    fun normalizeCountryCode(raw: String): String {
        val clean = raw.trim().uppercase(Locale.US)
        if (clean.isBlank()) return ""
        return when (clean) {
            "TZ", "TZA", "TANZANIA" -> "TZ"
            "US", "USA", "UNITED STATES", "UNITED STATES OF AMERICA", "AMERICA" -> "US"
            "GB", "UK", "UNITED KINGDOM", "ENGLAND", "BRITAIN" -> "GB"
            "KE", "KEN", "KENYA" -> "KE"
            "UG", "UGA", "UGANDA" -> "UG"
            "RW", "RWA", "RWANDA" -> "RW"
            "ZA", "ZAF", "SOUTH AFRICA" -> "ZA"
            "NG", "NGA", "NIGERIA" -> "NG"
            "GH", "GHA", "GHANA" -> "GH"
            "EG", "EGY", "EGYPT" -> "EG"
            "FR", "FRA", "FRANCE" -> "FR"
            "ES", "ESP", "SPAIN" -> "ES"
            "DE", "DEU", "GERMANY" -> "DE"
            "IT", "ITA", "ITALY" -> "IT"
            "IN", "IND", "INDIA" -> "IN"
            "CA", "CAN", "CANADA" -> "CA"
            "AU", "AUS", "AUSTRALIA" -> "AU"
            "ALL", "GLOBAL", "INTERNATIONAL", "WORLD" -> "ALL"
            else -> if (clean.length == 2 && clean.all { it.isLetter() }) clean else ""
        }
    }

    /**
     * Resolves which country a match belongs to:
     * 1) Explicit `country` / `countryCode` in `matches.json`
     * 2) Country metadata of the linked Live TV channel in `channels`
     * 3) Broadcast network heuristics (e.g. Azam Sports -> TZ, ESPN/NBC/FOX -> US, Sky/TNT -> GB).
     */
    fun inferCountryCodeForMatch(
        matchItem: LiveMatchScheduleItem,
        channels: List<LiveChannel>
    ): String {
        if (matchItem.countryCode.isNotBlank()) return matchItem.countryCode
        val matchedChannel = findMatchingChannel(channels, matchItem)
        if (matchedChannel != null) {
            val chCountry = normalizeCountryCode(matchedChannel.countryCode.ifBlank { matchedChannel.country })
            if (chCountry.isNotBlank() && chCountry != "ALL") return chCountry
            if (matchedChannel.isAzam || matchedChannel.isTanzaniaChannel) return "TZ"
        }
        val chLow = "${matchItem.channelName} ${matchItem.leagueLabel}".lowercase(Locale.US)
        return when {
            chLow.contains("azam") || chLow.contains("sinema zetu") || chLow.contains("tbc") ||
                chLow.contains("zbc") || chLow.contains("wasafi") || chLow.contains("nbc premier league") ||
                chLow.contains("tanzania") -> "TZ"
            chLow.contains("espn") || chLow.contains("fox sports") || chLow.contains("nbc sports") ||
                chLow.contains("cbs sports") || chLow.contains("fs1") || chLow.contains("fs2") ||
                chLow.contains("mls") || chLow.contains("nba tv") || chLow.contains("nfl") ||
                chLow.contains("peacock") || chLow.contains("usa network") -> "US"
            chLow.contains("sky sports") || chLow.contains("tnt sports") || chLow.contains("bt sport") ||
                chLow.contains("bbc sport") -> "GB"
            chLow.contains("kbc") || chLow.contains("citizen") || chLow.contains("kenya") -> "KE"
            chLow.contains("uganda") || chLow.contains("fufa") -> "UG"
            chLow.contains("sabc") || chLow.contains("dstv") -> "ZA"
            else -> "ALL"
        }
    }

    /**
     * Orders active matches by the user's current country FIRST (e.g. TZ users see Azam Sports / TZ
     * matches at the top; US users see US channel matches at the top), followed by Global/ALL matches,
     * then other countries. Within each country tier, LIVE NOW comes before upcoming kickoffs.
     */
    fun sortMatchesForUserCountry(
        matches: List<LiveMatchScheduleItem>,
        channels: List<LiveChannel>,
        userCountryCode: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<LiveMatchScheduleItem> {
        val targetCountry = normalizeCountryCode(userCountryCode)
        return matches.sortedWith(
            compareBy<LiveMatchScheduleItem> { item ->
                val matchCountry = inferCountryCodeForMatch(item, channels)
                when {
                    targetCountry.isNotBlank() && matchCountry == targetCountry -> 0
                    matchCountry.isBlank() || matchCountry == "ALL" -> 1
                    else -> 2
                }
            }.thenBy { item ->
                if (isMatchLiveNow(item, nowMs)) 0 else 1
            }.thenBy { item ->
                item.kickoffEpochMs
            }
        )
    }

    /**
     * Resolves a playable LiveChannel for a match:
     * - If the match specifies its own temporary `streamUrl` in `matches.json`, builds a temporary
     *   playable LiveChannel immediately (even if no channel exists in `ChannelRepository`).
     * - Otherwise looks up the matching channel from `ChannelRepository` / `channels.json`.
     */
    fun resolvePlayableChannelForMatch(
        channels: List<LiveChannel>,
        matchItem: LiveMatchScheduleItem
    ): LiveChannel? {
        if (matchItem.hasTemporaryStreamUrl) {
            val url = matchItem.streamUrl.trim()
            val detectedFormat = matchItem.streamFormat.ifBlank {
                when {
                    url.contains(".mpd", ignoreCase = true) || url.contains("/dash/", ignoreCase = true) -> "dash"
                    url.contains(".mp4", ignoreCase = true) || url.contains(".mkv", ignoreCase = true) -> "mp4"
                    url.contains("/embed", ignoreCase = true) || url.contains("iframe", ignoreCase = true) -> "embedded"
                    else -> "hls"
                }
            }
            val matchCountry = matchItem.countryCode.ifBlank { "ALL" }
            val resolvedName = matchItem.channelName.ifBlank { matchItem.matchTitle }
            val resolvedLogo = matchItem.channelLogo.ifBlank { matchItem.teamALogo }
            return LiveChannel(
                id = "match_temp_${matchItem.id}",
                slug = matchItem.id,
                name = resolvedName,
                description = "${matchItem.matchTitle} • ${matchItem.leagueLabel}",
                streamUrl = url,
                backupStreamUrl = url,
                backupStreamUrls = listOf(url),
                streamFormat = detectedFormat,
                thumbnailUrl = resolvedLogo,
                categories = listOf("sports", "live"),
                language = if (matchCountry == "TZ") "sw" else "en",
                encryptionType = if (matchItem.clearKeys.isNotEmpty()) "clearkey" else "none",
                clearKeys = matchItem.clearKeys,
                country = if (matchCountry == "TZ") "Tanzania" else "International",
                countryCode = matchCountry,
                featured = true,
                isLiveBroadcast = true,
                isAzam = resolvedName.contains("azam", ignoreCase = true),
                embedUrl = if (detectedFormat == "embedded") url else "",
                isUniversalAllNations = true
            )
        }
        val mergedChannels = buildMergedChannelPool(channels)
        return findMatchingChannel(mergedChannels, matchItem)
    }

    private fun buildMergedChannelPool(passed: List<LiveChannel>): List<LiveChannel> {
        val combined = LinkedHashMap<String, LiveChannel>()
        passed.forEach { combined.putIfAbsent(it.id, it) }
        runCatching { ChannelRepository.liveChannelsFlow.value }.getOrDefault(emptyList())
            .forEach { combined.putIfAbsent(it.id, it) }
        runCatching { ChannelRepository.getPrioritizedAllChannels() }.getOrDefault(emptyList())
            .forEach { combined.putIfAbsent(it.id, it) }
        return combined.values.toList()
    }

    fun findMatchByChannelOrId(token: String): LiveMatchScheduleItem? {
        val norm = normalizeChannelKey(token)
        if (norm.isBlank()) return null
        val pool = _activeMatches.value.ifEmpty { _allParsedMatches.value }
        return pool.firstOrNull { m ->
            normalizeChannelKey(m.id) == norm ||
                normalizeChannelKey(m.channelId) == norm ||
                normalizeChannelKey(m.channelName) == norm
        }
    }

    fun findMatchingChannel(
        channels: List<LiveChannel>,
        matchItem: LiveMatchScheduleItem
    ): LiveChannel? {
        return findMatchingChannelByNameOrId(
            channels = channels,
            channelName = matchItem.channelName,
            channelId = matchItem.channelId
        )
    }

    fun findMatchingChannelByNameOrId(
        channels: List<LiveChannel>,
        channelName: String,
        channelId: String = ""
    ): LiveChannel? {
        if (channels.isEmpty()) return null
        val rawId = channelId.trim()
        val normId = normalizeChannelKey(rawId)
        val normName = normalizeCanonicalChannelName(channelName)

        // 1. EXACT channelId match first (matches channels.json `id`, `slug`, or Base44 ID)
        if (rawId.isNotBlank()) {
            channels.firstOrNull { ch ->
                ch.id.equals(rawId, ignoreCase = true) ||
                    ch.slug.equals(rawId, ignoreCase = true) ||
                    BaynithLiveChannelsClient.resolveBase44ChannelId(ch).equals(rawId, ignoreCase = true)
            }?.let { return it }
            if (normId.isNotBlank()) {
                channels.firstOrNull { ch ->
                    normalizeChannelKey(ch.id) == normId ||
                        normalizeChannelKey(ch.slug) == normId ||
                        normalizeChannelKey(BaynithLiveChannelsClient.resolveBase44ChannelId(ch).orEmpty()) == normId
                }?.let { return it }
            }
        }

        // 2. Canonical exact / normalized channelName match (handles "Azam Sports 1 HD" == "Azam Sport 1")
        if (normName.isNotBlank()) {
            channels.firstOrNull { normalizeCanonicalChannelName(it.name) == normName }?.let { return it }
            channels.firstOrNull { normalizeChannelKey(it.id) == normName }?.let { return it }

            val targetTokens = tokenizeCanonicalChannelName(channelName)
            val targetDigits = targetTokens.filter { it.all { c -> c.isDigit() } }.toSet()

            // Containment match ONLY when channel numbers also match (prevents "Azam Sport 1" matching "Azam Sport 2")
            channels.firstOrNull { ch ->
                val candName = normalizeCanonicalChannelName(ch.name)
                val candDigits = tokenizeCanonicalChannelName(ch.name).filter { it.all { c -> c.isDigit() } }.toSet()
                val numbersCompatible = targetDigits.isEmpty() || candDigits == targetDigits
                numbersCompatible && (candName == normName || candName.contains(normName) || normName.contains(candName))
            }?.let { return it }

            if (targetTokens.isNotEmpty()) {
                val scored = channels.mapNotNull { ch ->
                    val candTokens = tokenizeCanonicalChannelName(ch.name)
                    val candDigits = candTokens.filter { it.all { c -> c.isDigit() } }.toSet()
                    if (targetDigits.isNotEmpty() && candDigits != targetDigits) {
                        return@mapNotNull null
                    }
                    val overlap = targetTokens.count { tok -> tok in candTokens }
                    if (overlap == 0) return@mapNotNull null
                    ch to overlap
                }
                val best = scored.maxByOrNull { it.second }
                val requiredMatches = targetTokens.size.coerceAtMost(2)
                if (best != null && best.second >= requiredMatches) {
                    return best.first
                }
            }
        }
        return null
    }

    private fun tokenizeCanonicalChannelName(raw: String): List<String> {
        return raw.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() && it !in setOf("hd", "fhd", "uhd", "4k", "tv", "live", "channel", "stream") }
            .map { tok ->
                when (tok) {
                    "sports" -> "sport"
                    "movies" -> "movie"
                    "channels" -> "channel"
                    else -> tok
                }
            }
    }

    private fun normalizeCanonicalChannelName(raw: String): String {
        return tokenizeCanonicalChannelName(raw).joinToString("")
    }

    fun setMatchesForTesting(matches: List<LiveMatchScheduleItem>, nowMs: Long = System.currentTimeMillis()) {
        _allParsedMatches.value = matches
        _activeMatches.value = filterActiveMatches(matches, nowMs)
        _endedMatches.value = filterRecentEndedMatches(matches, nowMs)
    }

    fun resetForTesting(context: Context? = null) {
        _allParsedMatches.value = emptyList()
        _activeMatches.value = emptyList()
        _endedMatches.value = emptyList()
        _remindedMatchIds.value = emptySet()
        _userMatchVotes.value = emptyMap()
        _isSyncing.value = false
        _lastSyncError.value = null
        initialized = false
        lastSyncAtMs = 0L
        autoSyncLoopStarted = false
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.clear()
            ?.apply()
    }

    private fun normalizeChannelKey(raw: String): String {
        return raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
    }

    private fun JSONObject.optStringFirst(vararg keys: String): String {
        for (key in keys) {
            val v = optString(key, "").trim()
            if (v.isNotBlank() && !v.equals("null", ignoreCase = true)) return v
        }
        return ""
    }

    private fun persistRemindedIds(appContext: Context, ids: Set<String>) {
        runCatching {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_REMINDED_IDS, ids.joinToString(","))
                .apply()
        }
    }
}
