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
    val durationMinutes: Int = 120,
    val kickoffEpochMs: Long,
    val countryCode: String = "",
    val streamUrl: String = "",
    val channelLogo: String = "",
    val streamFormat: String = "",
    val clearKeys: Map<String, String> = emptyMap()
) {
    val matchTitle: String
        get() = "$teamA vs $teamB"

    val kickoffLabelEat: String
        get() = "$time EAT"

    val endEpochMs: Long
        get() = kickoffEpochMs + (durationMinutes.coerceIn(30, 360) * 60_000L)

    val hasTemporaryStreamUrl: Boolean
        get() = streamUrl.startsWith("http://", ignoreCase = true) ||
            streamUrl.startsWith("https://", ignoreCase = true)
}

/**
 * Fetches upcoming & live matches from the user's GitHub raw `matches.json`,
 * parses exact East Africa Time (EAT, 24h) date+time entries so matches never repeat,
 * automatically hides finished matches once they end, persists 1-tap exact-time alarms,
 * and resolves the exact Live TV channel on tap or alarm trigger.
 */
object NeliMatchAlertsManager {

    const val MATCHES_GITHUB_RAW_URL =
        "https://raw.githubusercontent.com/baynithromanapp-design/matches/refs/heads/main/matches.json"

    private const val PREFS_NAME = "neli_live_match_alerts_prefs"
    private const val KEY_REMINDED_IDS = "reminded_match_ids_csv"
    private const val KEY_CACHED_MATCHES_JSON = "cached_github_matches_json"
    private const val KEY_LAST_SYNC_MS = "last_github_matches_sync_ms"
    private const val AUTO_SYNC_THROTTLE_MS = 45_000L
    const val DEFAULT_MATCH_DURATION_MINUTES = 120

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _allParsedMatches = MutableStateFlow<List<LiveMatchScheduleItem>>(emptyList())
    private val _activeMatches = MutableStateFlow<List<LiveMatchScheduleItem>>(emptyList())
    val activeMatches: StateFlow<List<LiveMatchScheduleItem>> = _activeMatches.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _remindedMatchIds = MutableStateFlow<Set<String>>(emptySet())
    val remindedMatchIds: StateFlow<Set<String>> = _remindedMatchIds.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var lastSyncAtMs = 0L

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
                    _allParsedMatches.value = parsed
                    _activeMatches.value = filterActiveMatches(parsed)
                }
                lastSyncAtMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
                initialized = true
            }
        } else {
            refreshVisibleMatchesNow(appContext)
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

    suspend fun syncMatchesFromGitHub(
        context: Context,
        forceRefresh: Boolean = false
    ): List<LiveMatchScheduleItem> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        initialize(appContext)
        val now = System.currentTimeMillis()
        if (!forceRefresh && (now - lastSyncAtMs) < AUTO_SYNC_THROTTLE_MS && _allParsedMatches.value.isNotEmpty()) {
            return@withContext refreshVisibleMatchesNow(appContext, now)
        }
        _isSyncing.value = true
        try {
            val bustUrl = "$MATCHES_GITHUB_RAW_URL?t=$now"
            val conn = (URL(bustUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9_000
                readTimeout = 9_000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseMatchesJson(body)
                    _allParsedMatches.value = parsed
                    lastSyncAtMs = System.currentTimeMillis()
                    appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_CACHED_MATCHES_JSON, body)
                        .putLong(KEY_LAST_SYNC_MS, lastSyncAtMs)
                        .apply()
                    return@withContext refreshVisibleMatchesNow(appContext, lastSyncAtMs)
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
        } finally {
            _isSyncing.value = false
        }
        refreshVisibleMatchesNow(appContext)
    }

    /**
     * Re-evaluates all parsed matches against [nowMs], immediately hiding any finished match
     * and pruning expired reminders so finished games vanish automatically.
     */
    fun refreshVisibleMatchesNow(
        context: Context? = null,
        nowMs: Long = System.currentTimeMillis()
    ): List<LiveMatchScheduleItem> {
        val all = _allParsedMatches.value
        val active = filterActiveMatches(all, nowMs)
        _activeMatches.value = active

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
        return active
    }

    /**
     * Parses the GitHub raw JSON feed. Supports either a top-level array `[...]`
     * or an object `{ "matches": [...] }`, and ignores malformed entries safely.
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
            val channelId = obj.optStringFirst("channelId", "channel_id").trim()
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
                    channelName = channelName.ifBlank { "Live Match Stream" },
                    channelId = channelId,
                    leagueLabel = league,
                    durationMinutes = durationMinutes,
                    kickoffEpochMs = kickoffEpochMs,
                    countryCode = normalizedCountry,
                    streamUrl = tempStreamUrl,
                    channelLogo = tempChannelLogo,
                    streamFormat = tempStreamFormat,
                    clearKeys = parsedClearKeys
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
     * Strictly hides any match that has already finished (`nowMs >= endEpochMs`)
     * so completed matches vanish automatically.
     */
    fun filterActiveMatches(
        matches: List<LiveMatchScheduleItem>,
        nowMs: Long = System.currentTimeMillis()
    ): List<LiveMatchScheduleItem> {
        return matches
            .filter { nowMs < it.endEpochMs }
            .sortedWith(
                compareByDescending<LiveMatchScheduleItem> { isMatchLiveNow(it, nowMs) }
                    .thenBy { it.kickoffEpochMs }
            )
    }

    fun isMatchLiveNow(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        return nowMs in item.kickoffEpochMs until item.endEpochMs
    }

    fun isMatchFinished(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        return nowMs >= item.endEpochMs
    }

    fun formatMatchDateLabel(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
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
        return findMatchingChannel(channels, matchItem)
    }

    fun findMatchByChannelOrId(token: String): LiveMatchScheduleItem? {
        val norm = normalizeChannelKey(token)
        if (norm.isBlank()) return null
        return _activeMatches.value.firstOrNull { m ->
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
        val normId = normalizeChannelKey(channelId)
        val normName = normalizeChannelKey(channelName)

        if (normId.isNotBlank()) {
            channels.firstOrNull { normalizeChannelKey(it.id) == normId }?.let { return it }
            channels.firstOrNull { normalizeChannelKey(it.name) == normId }?.let { return it }
        }
        if (normName.isNotBlank()) {
            channels.firstOrNull { normalizeChannelKey(it.name) == normName }?.let { return it }
            channels.firstOrNull { normalizeChannelKey(it.id) == normName }?.let { return it }
            channels.firstOrNull {
                val candName = normalizeChannelKey(it.name)
                candName.contains(normName) || normName.contains(candName)
            }?.let { return it }

            val targetTokens = channelName.lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9]+"))
                .filter { it.isNotBlank() && it != "hd" && it != "tv" }
            if (targetTokens.isNotEmpty()) {
                val best = channels.maxByOrNull { ch ->
                    val chLow = "${ch.name} ${ch.id}".lowercase(Locale.ROOT)
                    targetTokens.count { tok -> chLow.contains(tok) }
                }
                if (best != null) {
                    val chLow = "${best.name} ${best.id}".lowercase(Locale.ROOT)
                    if (targetTokens.count { chLow.contains(it) } >= targetTokens.size.coerceAtMost(2)) {
                        return best
                    }
                }
            }
        }
        return null
    }

    fun setMatchesForTesting(matches: List<LiveMatchScheduleItem>, nowMs: Long = System.currentTimeMillis()) {
        _allParsedMatches.value = matches
        _activeMatches.value = filterActiveMatches(matches, nowMs)
    }

    fun resetForTesting(context: Context? = null) {
        _allParsedMatches.value = emptyList()
        _activeMatches.value = emptyList()
        _remindedMatchIds.value = emptySet()
        _isSyncing.value = false
        initialized = false
        lastSyncAtMs = 0L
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
