package com.example.data

import android.content.Context
import com.example.model.LiveChannel
import com.example.notifications.NeliNotificationScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.Locale

data class LiveMatchScheduleItem(
    val id: String,
    val leagueLabel: String,
    val matchTitle: String,
    val channelName: String,
    val channelIdMatchTokens: List<String>,
    val kickoffHour24Eat: Int,
    val kickoffMinuteEat: Int,
    val kickoffLabelEat: String
)

/**
 * Manages Live TV sports schedule slots and persisted 1-tap match kickoff reminders
 * backed by AlarmManager alerts via [NeliNotificationScheduler].
 */
object NeliMatchAlertsManager {

    private const val PREFS_NAME = "neli_live_match_alerts_prefs"
    private const val KEY_REMINDED_IDS = "reminded_match_ids_csv"
    private const val MATCH_WINDOW_MINUTES = 115

    private val _remindedMatchIds = MutableStateFlow<Set<String>>(emptySet())
    val remindedMatchIds: StateFlow<Set<String>> = _remindedMatchIds.asStateFlow()

    @Volatile
    private var initialized = false

    val dailySportsSchedule: List<LiveMatchScheduleItem> = listOf(
        LiveMatchScheduleItem(
            id = "nbc_premier_afternoon",
            leagueLabel = "NBC PREMIER LEAGUE",
            matchTitle = "Live Tanzania Football Coverage",
            channelName = "Azam Sports 1 HD",
            channelIdMatchTokens = listOf("azam sports 1", "azam_sports_1", "azamsports1"),
            kickoffHour24Eat = 16,
            kickoffMinuteEat = 0,
            kickoffLabelEat = "16:00 EAT"
        ),
        LiveMatchScheduleItem(
            id = "zbc2_intl_matchday",
            leagueLabel = "INTERNATIONAL FOOTBALL",
            matchTitle = "World Club & Cup Live Match",
            channelName = "ZBC 2",
            channelIdMatchTokens = listOf("zbc 2", "zbc2", "zbc_2"),
            kickoffHour24Eat = 16,
            kickoffMinuteEat = 30,
            kickoffLabelEat = "16:30 EAT"
        ),
        LiveMatchScheduleItem(
            id = "azam_sports2_evening",
            leagueLabel = "CAF & EAST AFRICA CUP",
            matchTitle = "Evening Football & Studio Build-Up",
            channelName = "Azam Sports 2 HD",
            channelIdMatchTokens = listOf("azam sports 2", "azam_sports_2", "azamsports2"),
            kickoffHour24Eat = 19,
            kickoffMinuteEat = 0,
            kickoffLabelEat = "19:00 EAT"
        ),
        LiveMatchScheduleItem(
            id = "azam_sports3_primetime",
            leagueLabel = "EUROPEAN NIGHT LIVE",
            matchTitle = "Prime Time Top-Flight Kickoff",
            channelName = "Azam Sports 3 HD",
            channelIdMatchTokens = listOf("azam sports 3", "azam_sports_3", "azamsports3"),
            kickoffHour24Eat = 21,
            kickoffMinuteEat = 0,
            kickoffLabelEat = "21:00 EAT"
        ),
        LiveMatchScheduleItem(
            id = "azam_sports4_late",
            leagueLabel = "LATE NIGHT SPORTS",
            matchTitle = "Highlights, Boxing & Live Replay",
            channelName = "Azam Sports 4 HD",
            channelIdMatchTokens = listOf("azam sports 4", "azam_sports_4", "azamsports4"),
            kickoffHour24Eat = 22,
            kickoffMinuteEat = 30,
            kickoffLabelEat = "22:30 EAT"
        )
    )

    fun initialize(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        runCatching {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_REMINDED_IDS, "").orEmpty()
            val ids = raw.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
            _remindedMatchIds.value = ids
            initialized = true
        }
    }

    fun isMatchReminded(matchId: String): Boolean {
        return matchId in _remindedMatchIds.value
    }

    /**
     * Toggles a match kickoff reminder on or off, persisting the choice and scheduling
     * or canceling the corresponding AlarmManager notification.
     *
     * @return true if the reminder is now enabled, false if canceled.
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
            current.add(matchItem.id)
            NeliNotificationScheduler.scheduleMatchReminderAlert(appContext, matchItem)
            true
        }
        _remindedMatchIds.value = current.toSet()
        persistRemindedIds(appContext, current)
        return enabledNow
    }

    fun isMatchLiveNow(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val cal = Calendar.getInstance(NeliNotificationScheduler.EAT_TIME_ZONE).apply {
            timeInMillis = nowMs
        }
        val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val kickoffMinutes = item.kickoffHour24Eat * 60 + item.kickoffMinuteEat
        val elapsed = nowMinutes - kickoffMinutes
        return elapsed in 0..MATCH_WINDOW_MINUTES
    }

    fun formatMatchStatusLabel(
        item: LiveMatchScheduleItem,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        if (isMatchLiveNow(item, nowMs)) return "LIVE NOW • ${item.kickoffLabelEat}"
        val cal = Calendar.getInstance(NeliNotificationScheduler.EAT_TIME_ZONE).apply {
            timeInMillis = nowMs
        }
        val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val kickoffMinutes = item.kickoffHour24Eat * 60 + item.kickoffMinuteEat
        val diff = kickoffMinutes - nowMinutes
        return when {
            diff in 1..180 -> {
                val hrs = diff / 60
                val mins = diff % 60
                if (hrs > 0) "Starts in ${hrs}h ${mins}m" else "Starts in ${mins}m"
            }
            diff > 180 -> "Today • ${item.kickoffLabelEat}"
            else -> "Tomorrow • ${item.kickoffLabelEat}"
        }
    }

    fun findMatchingChannel(channels: List<LiveChannel>, matchItem: LiveMatchScheduleItem): LiveChannel? {
        if (channels.isEmpty()) return null
        val tokens = matchItem.channelIdMatchTokens.map { it.lowercase(Locale.ROOT) }
        return channels.firstOrNull { ch ->
            val idLow = ch.id.lowercase(Locale.ROOT)
            val nameLow = ch.name.lowercase(Locale.ROOT)
            tokens.any { token -> idLow.contains(token) || nameLow.contains(token) }
        } ?: channels.firstOrNull { ch ->
            ch.name.contains("azam sports", ignoreCase = true) ||
                ch.categories.any { it.contains("sport", ignoreCase = true) }
        }
    }

    fun resetForTesting(context: Context? = null) {
        _remindedMatchIds.value = emptySet()
        initialized = false
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.clear()
            ?.apply()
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
