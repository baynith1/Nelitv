package com.example.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.MediaContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Persistent Coming Soon Reminder Manager:
 * - Saves user reminders to SharedPreferences across app restarts.
 * - Whenever the catalog syncs or updates, automatically checks if any reminded title has
 *   now become playable (`hasPlayableStream == true`) and dispatches a real Android notification
 *   deep-linking directly to the newly released movie/series.
 */
object ComingSoonReminderManager {
    private const val PREFS_NAME = "neli_coming_soon_reminders_prefs"
    private const val KEY_REMINDED_MAP_JSON = "reminded_titles_map_json"
    private const val KEY_NOTIFIED_IDS = "notified_released_ids"
    private const val NOTIFICATION_CHANNEL_ID = "neli_coming_soon_releases"

    private val _remindedMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val remindedMediaIds: StateFlow<Set<String>> = _remindedMediaIds.asStateFlow()

    @Volatile
    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val map = readRemindedTitlesMap(context)
            _remindedMediaIds.value = map.keys.toSet()
            initialized = true
        }
    }

    fun toggleReminder(context: Context, media: MediaContent): Boolean {
        val appCtx = context.applicationContext ?: context
        initialize(appCtx)
        val currentMap = readRemindedTitlesMap(appCtx).toMutableMap()
        val nowReminded = if (currentMap.containsKey(media.id)) {
            currentMap.remove(media.id)
            false
        } else {
            currentMap[media.id] = media.title.trim().ifBlank { "Upcoming Release" }
            true
        }
        saveRemindedTitlesMap(appCtx, currentMap)
        _remindedMediaIds.value = currentMap.keys.toSet()
        return nowReminded
    }

    fun checkAndNotifyReleasedReminders(context: Context, catalog: List<MediaContent>) {
        if (catalog.isEmpty()) return
        val appCtx = context.applicationContext ?: context
        initialize(appCtx)
        val remindedMap = readRemindedTitlesMap(appCtx)
        if (remindedMap.isEmpty()) return

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val alreadyNotified = prefs.getStringSet(KEY_NOTIFIED_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        val updatedReminded = remindedMap.toMutableMap()
        var changed = false

        val catalogById = catalog.associateBy { it.id }
        val catalogByNormTitle = catalog
            .filter { it.hasPlayableStream && it.title.isNotBlank() }
            .associateBy { it.title.trim().lowercase() }

        remindedMap.forEach { (mediaId, savedTitle) ->
            if (mediaId in alreadyNotified) return@forEach
            val matched = catalogById[mediaId]?.takeIf { it.hasPlayableStream }
                ?: catalogByNormTitle[savedTitle.trim().lowercase()]
            if (matched != null) {
                postReleasedNotification(appCtx, matched)
                alreadyNotified.add(mediaId)
                updatedReminded.remove(mediaId)
                changed = true
            }
        }

        if (changed) {
            prefs.edit().putStringSet(KEY_NOTIFIED_IDS, alreadyNotified).apply()
            saveRemindedTitlesMap(appCtx, updatedReminded)
            _remindedMediaIds.value = updatedReminded.keys.toSet()
        }
    }

    private fun postReleasedNotification(context: Context, media: MediaContent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        try {
            ensureNotificationChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_LAUNCH_MEDIA_ID, media.id)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                media.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Imefika Sasa! • ${media.title}")
                .setContentText("Filamu uliyoweka ukumbusho sasa inapatikana. Bonyeza kuanza kutazama.")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            NotificationManagerCompat.from(context).notify(
                4200 + (media.id.hashCode() and 0x0FFF),
                notification
            )
        } catch (_: Throwable) {
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Coming Soon Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alerts you as soon as a reminded upcoming movie or series is available to watch."
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun readRemindedTitlesMap(context: Context): Map<String, String> {
        return try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_REMINDED_MAP_JSON, null)
                ?: return emptyMap()
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = obj.optString(k, "")
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveRemindedTitlesMap(context: Context, map: Map<String, String>) {
        try {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_REMINDED_MAP_JSON, obj.toString())
                .apply()
        } catch (_: Exception) {
        }
    }
}
