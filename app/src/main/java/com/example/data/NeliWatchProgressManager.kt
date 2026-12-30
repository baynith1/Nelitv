package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ContinueWatchingEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val posterUrl: String,
    val genre: String,
    val isLiveBroadcast: Boolean,
    val lastPositionMs: Long,
    val durationMs: Long,
    val progressPercent: Int,
    val lastLineLabel: String,
    val updatedAtMs: Long,
    val streamUrl: String = "",
    val seriesId: String = "",
    val isSeries: Boolean = false
)

data class UserMediaRating(
    val mediaId: String,
    val title: String,
    val stars: Int,
    val updatedAtMs: Long
)

data class EpisodeProgressSnapshot(
    val episodeId: String,
    val seriesId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val positionMs: Long,
    val durationMs: Long,
    val progressPercent: Int,
    val completed: Boolean,
    val updatedAtMs: Long
)

data class AccountPreferencesState(
    val audioPreference: String = "AUTO", // "AUTO", "SWAHILI", "ORIGINAL"
    val dailyMovieNotificationsEnabled: Boolean = true,
    val liveSportsNotificationsEnabled: Boolean = true,
    val notificationSoundEnabled: Boolean = true,
    val tvAutoNextEpisodeEnabled: Boolean = true
)

/**
 * Tracks real Continue Watching history (with exact last timestamp line + percentage),
 * user media ratings, loyalty points, audio preferences, and notification sound/category toggles.
 */
object NeliWatchProgressManager {

    private const val PREFS_NAME = "neli_watch_progress_prefs"
    private const val KEY_CONTINUE_WATCHING = "continue_watching_json"
    private const val KEY_EPISODE_PROGRESS = "episode_progress_json"
    private const val KEY_RATINGS = "user_ratings_json"
    private const val KEY_AUDIO_PREF = "audio_preference"
    private const val KEY_NOTIF_MOVIES = "notif_daily_movies_enabled"
    private const val KEY_NOTIF_SPORTS = "notif_live_sports_enabled"
    private const val KEY_NOTIF_SOUND = "notif_sound_enabled"
    private const val KEY_TV_AUTO_NEXT = "tv_auto_next_episode_enabled"
    private const val MAX_CONTINUE_ITEMS = 40
    private const val MAX_EPISODE_PROGRESS_ITEMS = 250
    const val HOME_CONTINUE_WATCHING_TTL_MS = 14L * 24L * 60L * 60L * 1000L

    private val _continueWatching = MutableStateFlow<List<ContinueWatchingEntry>>(emptyList())
    val continueWatching: StateFlow<List<ContinueWatchingEntry>> = _continueWatching.asStateFlow()

    private val _episodeProgressMap = MutableStateFlow<Map<String, EpisodeProgressSnapshot>>(emptyMap())
    val episodeProgressMap: StateFlow<Map<String, EpisodeProgressSnapshot>> = _episodeProgressMap.asStateFlow()

    /**
     * Strict user privacy guard: Midnight / 18+ content must NEVER be recorded, resumed,
     * or displayed in Continue Watching or Watch History on either Android TV or Mobile.
     */
    fun isMidnightEntry(
        id: String,
        seriesId: String = "",
        genre: String = "",
        isAdultFlag: Boolean = false
    ): Boolean {
        if (isAdultFlag) return true
        val normalizedId = id.trim().removePrefix("dl_").removePrefix("ep_")
        val normalizedSeriesId = seriesId.trim().removePrefix("dl_").removePrefix("ep_")
        if (normalizedId.startsWith("adult_", ignoreCase = true) ||
            normalizedSeriesId.startsWith("adult_", ignoreCase = true)
        ) {
            return true
        }
        if (genre.isNotBlank() && MediaContentRepository.isAdultKeywordOrQuery(genre)) {
            return true
        }
        if (normalizedId.isNotBlank()) {
            val matched = MediaContentRepository.getMediaById(normalizedId)
                ?: MediaContentRepository.getMediaById(id.trim())
            if (matched != null && MediaContentRepository.isMidnightMedia(matched)) {
                return true
            }
        }
        if (normalizedSeriesId.isNotBlank()) {
            val matchedSeries = MediaContentRepository.getMediaById(normalizedSeriesId)
                ?: MediaContentRepository.getMediaById(seriesId.trim())
            if (matchedSeries != null && MediaContentRepository.isMidnightMedia(matchedSeries)) {
                return true
            }
        }
        return false
    }

    fun isMidnightEntry(entry: ContinueWatchingEntry): Boolean {
        return isMidnightEntry(
            id = entry.id,
            seriesId = entry.seriesId,
            genre = entry.genre,
            isAdultFlag = false
        )
    }

    /**
     * Removes any previously stored Midnight/18+ entries from Continue Watching and episode progress.
     */
    fun purgeMidnightHistory(context: Context) {
        initialize(context)
        val currentContinue = _continueWatching.value
        val cleanedContinue = currentContinue.filterNot { isMidnightEntry(it) }
        if (cleanedContinue.size != currentContinue.size) {
            _continueWatching.value = cleanedContinue
            persistContinueWatching(context.applicationContext, cleanedContinue)
        }
        val currentEpisodes = _episodeProgressMap.value
        val cleanedEpisodes = currentEpisodes.filterValues { ep ->
            !isMidnightEntry(id = ep.episodeId, seriesId = ep.seriesId)
        }
        if (cleanedEpisodes.size != currentEpisodes.size) {
            _episodeProgressMap.value = cleanedEpisodes
            persistEpisodeProgress(context.applicationContext, cleanedEpisodes.values.toList())
        }
    }

    /**
     * Home Page Continue Watching keeps entries active for 14 days
     * and strictly excludes Midnight / 18+ content for user privacy.
     */
    fun filterRecentForHomeContinueWatching(
        entries: List<ContinueWatchingEntry>,
        nowMs: Long = System.currentTimeMillis()
    ): List<ContinueWatchingEntry> {
        return entries.filter { entry ->
            !entry.isLiveBroadcast &&
                !isMidnightEntry(entry) &&
                entry.updatedAtMs > 0L &&
                (nowMs - entry.updatedAtMs) <= HOME_CONTINUE_WATCHING_TTL_MS
        }
    }

    private val _userRatings = MutableStateFlow<List<UserMediaRating>>(emptyList())
    val userRatings: StateFlow<List<UserMediaRating>> = _userRatings.asStateFlow()

    private val _preferences = MutableStateFlow(AccountPreferencesState())
    val preferences: StateFlow<AccountPreferencesState> = _preferences.asStateFlow()

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        try {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val parsedContinue = parseContinueWatching(prefs.getString(KEY_CONTINUE_WATCHING, null))
            val sanitizedContinue = parsedContinue.filterNot { isMidnightEntry(it) }
            _continueWatching.value = sanitizedContinue
            if (sanitizedContinue.size != parsedContinue.size) {
                persistContinueWatching(appContext, sanitizedContinue)
            }
            val parsedEpisodes = parseEpisodeProgress(prefs.getString(KEY_EPISODE_PROGRESS, null))
            val sanitizedEpisodes = parsedEpisodes.filterValues { ep ->
                !isMidnightEntry(id = ep.episodeId, seriesId = ep.seriesId)
            }
            _episodeProgressMap.value = sanitizedEpisodes
            if (sanitizedEpisodes.size != parsedEpisodes.size) {
                persistEpisodeProgress(appContext, sanitizedEpisodes.values.toList())
            }
            _userRatings.value = parseRatings(prefs.getString(KEY_RATINGS, null))
            _preferences.value = AccountPreferencesState(
                audioPreference = prefs.getString(KEY_AUDIO_PREF, "AUTO") ?: "AUTO",
                dailyMovieNotificationsEnabled = prefs.getBoolean(KEY_NOTIF_MOVIES, true),
                liveSportsNotificationsEnabled = prefs.getBoolean(KEY_NOTIF_SPORTS, true),
                notificationSoundEnabled = prefs.getBoolean(KEY_NOTIF_SOUND, true),
                tvAutoNextEpisodeEnabled = prefs.getBoolean(KEY_TV_AUTO_NEXT, true)
            )
            initialized = true
        } catch (_: Exception) {
        }
    }

    fun recordPlaybackProgress(
        context: Context,
        id: String,
        title: String,
        subtitle: String = "",
        posterUrl: String,
        genre: String = "",
        isLiveBroadcast: Boolean = false,
        positionMs: Long,
        durationMs: Long,
        streamUrl: String = "",
        seriesId: String = "",
        isSeries: Boolean = false,
        isMidnightContent: Boolean = false
    ) {
        if (id.isBlank() || title.isBlank()) return
        if (isMidnightEntry(id = id, seriesId = seriesId, genre = genre, isAdultFlag = isMidnightContent)) {
            return
        }
        initialize(context)
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val pct = when {
            isLiveBroadcast -> 100
            safeDur > 1_000L -> ((safePos * 100L) / safeDur).toInt().coerceIn(1, 99)
            safePos > 0L -> 5
            else -> 1
        }
        val lastLine = if (isLiveBroadcast) {
            "Live TV • Watched recently"
        } else if (safeDur > 1_000L) {
            "Stopped at ${formatTimeMs(safePos)} / ${formatTimeMs(safeDur)} • $pct%"
        } else {
            "Stopped at ${formatTimeMs(safePos)} • $pct%"
        }

        val entry = ContinueWatchingEntry(
            id = id,
            title = title,
            subtitle = subtitle,
            posterUrl = posterUrl,
            genre = genre.ifBlank { if (isLiveBroadcast) "Live TV" else if (isSeries) "Series" else "Movie" },
            isLiveBroadcast = isLiveBroadcast,
            lastPositionMs = safePos,
            durationMs = safeDur,
            progressPercent = pct,
            lastLineLabel = lastLine,
            updatedAtMs = System.currentTimeMillis(),
            streamUrl = streamUrl,
            seriesId = seriesId,
            isSeries = isSeries
        )

        val updated = buildList {
            add(entry)
            addAll(_continueWatching.value.filterNot { it.id == id })
        }.take(MAX_CONTINUE_ITEMS)

        _continueWatching.value = updated
        persistContinueWatching(context.applicationContext, updated)

        if (!isLiveBroadcast) {
            NeliUserTasteEngine.recordWatchProgressSignal(
                context = context.applicationContext,
                id = seriesId.ifBlank { id },
                title = title,
                genre = entry.genre,
                isSeries = isSeries || seriesId.isNotBlank(),
                progressPercent = pct
            )
        }
    }

    fun removeContinueWatching(context: Context, id: String) {
        if (id.isBlank()) return
        initialize(context)
        val updated = _continueWatching.value.filterNot { it.id == id }
        _continueWatching.value = updated
        persistContinueWatching(context.applicationContext, updated)
    }

    fun clearAllWatchHistory(context: Context) {
        initialize(context)
        _continueWatching.value = emptyList()
        persistContinueWatching(context.applicationContext, emptyList())
    }

    fun getResumePositionMs(context: Context, id: String): Long {
        if (id.isBlank() || isMidnightEntry(id = id)) return 0L
        initialize(context)
        val entry = _continueWatching.value.firstOrNull { it.id == id && !it.isLiveBroadcast }
            ?: return 0L
        if (isMidnightEntry(entry)) return 0L
        if (entry.progressPercent >= 96) return 0L
        return entry.lastPositionMs.coerceAtLeast(0L)
    }

    fun recordEpisodeProgress(
        context: Context,
        episodeId: String,
        seriesId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        positionMs: Long,
        durationMs: Long,
        isMidnightContent: Boolean = false
    ) {
        if (episodeId.isBlank()) return
        if (isMidnightEntry(id = episodeId, seriesId = seriesId, isAdultFlag = isMidnightContent)) {
            return
        }
        initialize(context)
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val pct = when {
            safeDur > 1_000L -> ((safePos * 100L) / safeDur).toInt().coerceIn(1, 100)
            safePos > 0L -> 5
            else -> 1
        }
        val completed = pct >= 92
        val snapshot = EpisodeProgressSnapshot(
            episodeId = episodeId,
            seriesId = seriesId,
            seasonNumber = seasonNumber.coerceAtLeast(1),
            episodeNumber = episodeNumber.coerceAtLeast(1),
            positionMs = safePos,
            durationMs = safeDur,
            progressPercent = if (completed) 100 else pct,
            completed = completed,
            updatedAtMs = System.currentTimeMillis()
        )
        val merged = _episodeProgressMap.value.toMutableMap()
        merged[episodeId] = snapshot
        val trimmed = if (merged.size > MAX_EPISODE_PROGRESS_ITEMS) {
            merged.values
                .sortedByDescending { it.updatedAtMs }
                .take(MAX_EPISODE_PROGRESS_ITEMS)
                .associateBy { it.episodeId }
        } else {
            merged.toMap()
        }
        _episodeProgressMap.value = trimmed
        persistEpisodeProgress(context.applicationContext, trimmed.values.toList())
    }

    fun getEpisodeProgress(episodeId: String): EpisodeProgressSnapshot? {
        if (episodeId.isBlank()) return null
        return _episodeProgressMap.value[episodeId]
    }

    fun getEpisodeResumePositionMs(context: Context, episodeId: String): Long {
        if (episodeId.isBlank() || isMidnightEntry(id = episodeId)) return 0L
        initialize(context)
        val ep = _episodeProgressMap.value[episodeId] ?: return 0L
        if (isMidnightEntry(id = ep.episodeId, seriesId = ep.seriesId)) return 0L
        if (ep.completed || ep.progressPercent >= 95) return 0L
        return ep.positionMs.coerceAtLeast(0L)
    }

    /**
     * When a user finishes an episode (>= 92% watched or natural completion), automatically
     * advances the Continue Watching rail entry to the next episode ("Up Next") so tapping
     * Continue Watching launches the next unwatched episode immediately.
     */
    fun promoteNextEpisodeInContinueWatching(
        context: Context,
        finishedEpisodeId: String,
        seriesId: String,
        seriesTitle: String,
        nextEpisodeId: String,
        nextEpisodeLabel: String,
        posterUrl: String,
        genre: String = "Series",
        nextStreamUrl: String = "",
        isMidnightContent: Boolean = false
    ) {
        if (nextEpisodeId.isBlank() || seriesTitle.isBlank()) return
        if (isMidnightEntry(id = nextEpisodeId, seriesId = seriesId, genre = genre, isAdultFlag = isMidnightContent)) {
            return
        }
        initialize(context)
        val cleanSeriesTitle = seriesTitle.substringBefore(" •").trim().ifBlank { seriesTitle.trim() }
        val cleanLabel = nextEpisodeLabel.trim().ifBlank { "Next Episode" }
        val promotedEntry = ContinueWatchingEntry(
            id = nextEpisodeId,
            title = "$cleanSeriesTitle • $cleanLabel",
            subtitle = "Ready to watch next",
            posterUrl = posterUrl,
            genre = genre.ifBlank { "Series" },
            isLiveBroadcast = false,
            lastPositionMs = 0L,
            durationMs = 0L,
            progressPercent = 1,
            lastLineLabel = "Up Next • $cleanLabel",
            updatedAtMs = System.currentTimeMillis(),
            streamUrl = nextStreamUrl,
            seriesId = seriesId,
            isSeries = true
        )
        val updated = buildList {
            add(promotedEntry)
            addAll(
                _continueWatching.value.filterNot { existing ->
                    existing.id == finishedEpisodeId ||
                        existing.id == nextEpisodeId ||
                        (seriesId.isNotBlank() && existing.seriesId == seriesId)
                }
            )
        }.take(MAX_CONTINUE_ITEMS)
        _continueWatching.value = updated
        persistContinueWatching(context.applicationContext, updated)
    }

    fun setAutoNextEpisodeEnabled(context: Context, enabled: Boolean) {
        setTvAutoNextEpisodeEnabled(context, enabled)
    }

    fun setTvAutoNextEpisodeEnabled(context: Context, enabled: Boolean) {
        initialize(context)
        _preferences.value = _preferences.value.copy(tvAutoNextEpisodeEnabled = enabled)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TV_AUTO_NEXT, enabled)
            .apply()
    }

    fun saveUserRating(context: Context, mediaId: String, title: String, stars: Int) {
        if (mediaId.isBlank()) return
        initialize(context)
        val clamped = stars.coerceIn(1, 5)
        val item = UserMediaRating(
            mediaId = mediaId,
            title = title,
            stars = clamped,
            updatedAtMs = System.currentTimeMillis()
        )
        val updated = buildList {
            add(item)
            addAll(_userRatings.value.filterNot { it.mediaId == mediaId })
        }.take(25)
        _userRatings.value = updated
        persistRatings(context.applicationContext, updated)
    }

    fun setAudioPreference(context: Context, pref: String) {
        initialize(context)
        val updated = _preferences.value.copy(audioPreference = pref)
        _preferences.value = updated
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUDIO_PREF, pref)
            .apply()
    }

    fun setNotificationToggles(
        context: Context,
        dailyMovies: Boolean = _preferences.value.dailyMovieNotificationsEnabled,
        liveSports: Boolean = _preferences.value.liveSportsNotificationsEnabled,
        soundEnabled: Boolean = _preferences.value.notificationSoundEnabled
    ) {
        initialize(context)
        val updated = _preferences.value.copy(
            dailyMovieNotificationsEnabled = dailyMovies,
            liveSportsNotificationsEnabled = liveSports,
            notificationSoundEnabled = soundEnabled
        )
        _preferences.value = updated
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_NOTIF_MOVIES, dailyMovies)
            .putBoolean(KEY_NOTIF_SPORTS, liveSports)
            .putBoolean(KEY_NOTIF_SOUND, soundEnabled)
            .apply()
    }

    fun computeLoyaltyPoints(
        watchlistCount: Int,
        downloadsCount: Int,
        continueWatchingCount: Int = _continueWatching.value.size,
        ratingsCount: Int = _userRatings.value.size,
        isPremium: Boolean
    ): Int {
        val base = 120
        val activityPoints = (continueWatchingCount * 45) +
            (watchlistCount * 20) +
            (downloadsCount * 35) +
            (ratingsCount * 30)
        val bonus = if (isPremium) 500 else 0
        return base + activityPoints + bonus
    }

    fun resolveLoyaltyTierLabel(points: Int, isPremium: Boolean): String = when {
        isPremium -> "VIP Gold Member"
        points >= 600 -> "Cinema Gold"
        points >= 300 -> "Cinema Silver"
        else -> "Neli Explorer"
    }

    fun formatTimeMs(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    private fun persistContinueWatching(context: Context, items: List<ContinueWatchingEntry>) {
        try {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("subtitle", item.subtitle)
                        put("posterUrl", item.posterUrl)
                        put("genre", item.genre)
                        put("isLiveBroadcast", item.isLiveBroadcast)
                        put("lastPositionMs", item.lastPositionMs)
                        put("durationMs", item.durationMs)
                        put("progressPercent", item.progressPercent)
                        put("lastLineLabel", item.lastLineLabel)
                        put("updatedAtMs", item.updatedAtMs)
                        put("streamUrl", item.streamUrl)
                        put("seriesId", item.seriesId)
                        put("isSeries", item.isSeries)
                    }
                )
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CONTINUE_WATCHING, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun parseContinueWatching(raw: String?): List<ContinueWatchingEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    if (id.isNotBlank() && title.isNotBlank()) {
                        add(
                            ContinueWatchingEntry(
                                id = id,
                                title = title,
                                subtitle = obj.optString("subtitle"),
                                posterUrl = obj.optString("posterUrl"),
                                genre = obj.optString("genre", "Movie"),
                                isLiveBroadcast = obj.optBoolean("isLiveBroadcast", false),
                                lastPositionMs = obj.optLong("lastPositionMs", 0L),
                                durationMs = obj.optLong("durationMs", 0L),
                                progressPercent = obj.optInt("progressPercent", 1).coerceIn(1, 100),
                                lastLineLabel = obj.optString("lastLineLabel"),
                                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                                streamUrl = obj.optString("streamUrl"),
                                seriesId = obj.optString("seriesId"),
                                isSeries = obj.optBoolean("isSeries", false)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistRatings(context: Context, items: List<UserMediaRating>) {
        try {
            val arr = JSONArray()
            items.forEach { r ->
                arr.put(
                    JSONObject().apply {
                        put("mediaId", r.mediaId)
                        put("title", r.title)
                        put("stars", r.stars)
                        put("updatedAtMs", r.updatedAtMs)
                    }
                )
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RATINGS, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun persistEpisodeProgress(context: Context, items: List<EpisodeProgressSnapshot>) {
        try {
            val arr = JSONArray()
            items.forEach { ep ->
                arr.put(
                    JSONObject().apply {
                        put("episodeId", ep.episodeId)
                        put("seriesId", ep.seriesId)
                        put("seasonNumber", ep.seasonNumber)
                        put("episodeNumber", ep.episodeNumber)
                        put("positionMs", ep.positionMs)
                        put("durationMs", ep.durationMs)
                        put("progressPercent", ep.progressPercent)
                        put("completed", ep.completed)
                        put("updatedAtMs", ep.updatedAtMs)
                    }
                )
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_EPISODE_PROGRESS, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun parseEpisodeProgress(raw: String?): Map<String, EpisodeProgressSnapshot> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("episodeId")
                    if (id.isNotBlank()) {
                        put(
                            id,
                            EpisodeProgressSnapshot(
                                episodeId = id,
                                seriesId = obj.optString("seriesId"),
                                seasonNumber = obj.optInt("seasonNumber", 1).coerceAtLeast(1),
                                episodeNumber = obj.optInt("episodeNumber", 1).coerceAtLeast(1),
                                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                                progressPercent = obj.optInt("progressPercent", 1).coerceIn(1, 100),
                                completed = obj.optBoolean("completed", false),
                                updatedAtMs = obj.optLong("updatedAtMs", 0L)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun parseRatings(raw: String?): List<UserMediaRating> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("mediaId")
                    if (id.isNotBlank()) {
                        add(
                            UserMediaRating(
                                mediaId = id,
                                title = obj.optString("title"),
                                stars = obj.optInt("stars", 5).coerceIn(1, 5),
                                updatedAtMs = obj.optLong("updatedAtMs", 0L)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
