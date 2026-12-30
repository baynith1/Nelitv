package com.example.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.data.NeliWatchProgressManager
import com.example.data.TmdbRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.TimeZone

/**
 * Daily Notification Scheduler for Neli TV in East Africa Time (`Africa/Dar_es_Salaam`, UTC+3):
 *
 * 1. Saa 1:00 Asubuhi (07:00 EAT): New Movie & Series notification (`SLOT_MORNING_MOVIE_SERIES`)
 *    -> Uses the real TMDB Movie/Series Poster (`posterUrl` / `backdropUrl`) synced in the app.
 * 2. Saa 7:00 Mchana (13:00 EAT): Azam TV & Live Channels (`SLOT_MIDDAY_AZAM_LIVE`)
 *    -> Rotates across the 6 official channel logos (Azam Sports 1 HD, Sinema Zetu, Azam Two, Crown TV, Wasafi TV, ZBC2).
 * 3. Saa 10:00 Jioni (16:00 EAT): Live Football & ZBC2 International Matches (`SLOT_AFTERNOON_AZAM_LIVE`)
 *    -> Sends Azam Sports 1 HD live match alert AND ZBC2 International Football match notification at 16:00 EAT every day.
 * 4. Saa 1:30 Usiku (19:30 EAT): Azam Two & Sinema Zetu (`SLOT_EVENING_AZAM_TWO_SINEMA`)
 *    -> Uses the official Azam Two (Image #3) and Sinema Zetu (Image #2) channel logos for evening Tamthilia & Filamu.
 */
object NeliNotificationScheduler {

    // Fresh v3 channel ID guarantees Android refreshes notification sound + vibration on existing installs
    const val DAILY_NOTIFICATION_CHANNEL_ID = "neliplay_alerts_sound_v3"
    const val DAILY_NOTIFICATION_CHANNEL_NAME = "NeliPlay Movies, AI Drama & Swahili Alerts"

    const val ACTION_DAILY_NOTIFICATION = "com.example.notifications.ACTION_DAILY_NOTIFICATION"
    const val EXTRA_SLOT_ID = "extra_slot_id"
    private const val PREFS_NEW_RELEASE_NOTIFS = "neli_new_release_notif_prefs"
    private const val KEY_NOTIFIED_MEDIA_IDS = "notified_media_ids_csv"
    private const val KEY_LAST_NEW_RELEASE_AT_MS = "last_new_release_notif_ms"
    private const val NEW_RELEASE_COOLDOWN_MS = 2L * 60L * 60L * 1000L
    const val NOTIFICATION_ID_NEW_RELEASE = 310
    const val SLOT_HALF_HOUR_DUAL_CYCLE = 320
    const val NOTIFICATION_ID_HALF_HOUR_PICK_1 = 320
    const val NOTIFICATION_ID_HALF_HOUR_PICK_2 = 321
    const val HALF_HOUR_INTERVAL_MS = 30L * 60L * 1000L
    private const val KEY_HALF_HOUR_CYCLE_INDEX = "half_hour_dual_cycle_index"

    const val ONGOING_SPOTLIGHT_CHANNEL_ID = "neliplay_ongoing_spotlight_v1"
    const val ONGOING_SPOTLIGHT_CHANNEL_NAME = "NeliPlay Movie Spotlight Bar"
    const val NOTIFICATION_ID_ONGOING_SPOTLIGHT = 409
    const val ACTION_NEXT_ONGOING_MOVIE = "com.example.notifications.ACTION_NEXT_ONGOING_MOVIE"
    const val ACTION_LIVE_MATCH_ALERT = "com.example.notifications.ACTION_LIVE_MATCH_ALERT"
    const val MATCH_ALARM_CHANNEL_ID = "neliplay_match_kickoff_alarm_v1"
    const val MATCH_ALARM_CHANNEL_NAME = "NeliPlay Live Match Kickoff Alarms"
    const val LIVE_MATCH_BAR_CHANNEL_ID = "neliplay_live_match_bar_panel_v1"
    const val LIVE_MATCH_BAR_CHANNEL_NAME = "NeliPlay Live & Upcoming Match Panel"
    const val NOTIFICATION_ID_LIVE_MATCH_BAR = 4195
    const val EXTRA_MATCH_ID = "extra_match_id"
    const val EXTRA_MATCH_TITLE = "extra_match_title"
    const val EXTRA_MATCH_LEAGUE = "extra_match_league"
    const val EXTRA_MATCH_CHANNEL_NAME = "extra_match_channel_name"
    const val EXTRA_MATCH_CHANNEL_ID = "extra_match_channel_id"
    private const val KEY_ONGOING_MOVIE_INDEX = "ongoing_spotlight_movie_index"

    const val SLOT_MORNING_NEWS = 101                   // 07:00 -> Morning New Movies
    const val SLOT_AI_DRAMA_MORNING = 111               // 09:00 -> 9:16 AI Drama & Short Series
    const val SLOT_MORNING_MOVIE = 102                  // 10:30 -> Country-Matched Blockbuster #1
    const val SLOT_SWAHILI_MIDDAY = 112                 // 12:30 -> Swahili Narrated Movie (TZ/KE) or Regional Hit
    const val SLOT_MIDDAY_MOVIE = 103                   // 14:30 -> Trending Series & Drama Spotlight
    const val SLOT_AFTERNOON_SPORTS = 104               // 16:30 -> Afternoon Action Blockbuster
    const val SLOT_AI_DRAMA_EVENING = 113               // 18:30 -> Evening 9:16 AI Drama Spotlight
    const val SLOT_NIGHT_MOVIE_AZAM_TWO = 105           // 20:00 -> Prime Time Movie & Series
    const val SLOT_SWAHILI_NIGHT = 114                  // 21:15 -> Swahili Cinema Night (TZ/KE) or Regional Thriller
    const val SLOT_LATE_NIGHT_SINEMA_ZETU = 106         // 22:30 -> Late Night Cinema & Short Dramas

    // Missed Movie Popup Fallback Notification Slots
    const val SLOT_MISSED_MOVIE_POPUP_10_EAT = 210
    const val SLOT_MISSED_MOVIE_POPUP_14_EAT = 214
    const val SLOT_MISSED_MOVIE_POPUP_16_EAT = 216
    const val SLOT_MISSED_MOVIE_POPUP_20_EAT = 220

    // Backward-compatible slot aliases
    const val SLOT_MORNING_MOVIE_SERIES = SLOT_MORNING_MOVIE
    const val SLOT_MIDDAY_AZAM_LIVE = SLOT_MIDDAY_MOVIE
    const val SLOT_AFTERNOON_AZAM_LIVE = SLOT_AFTERNOON_SPORTS
    const val SLOT_EVENING_AZAM_TWO_SINEMA = SLOT_NIGHT_MOVIE_AZAM_TWO
    const val NOTIFICATION_ID_ZBC2_INTERNATIONAL = 107
    const val NOTIFICATION_ID_ADMIN_SMS = 109

    val EAT_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Africa/Dar_es_Salaam")
    private val notificationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Represents the 6 Live TV channel logo specifications in the exact order provided by the user:
     * 1. Image 1: Azam Sports 1 HD
     * 2. Image 2: Sinema Zetu
     * 3. Image 3: Azam Two
     * 4. Image 4: Crown TV
     * 5. Image 5: Wasafi TV
     * 6. Image 6: ZBC2 (International Matches at Saa 10:00 Jioni / 16:00 EAT)
     */
    data class ChannelLogoNotificationSpec(
        val imageOrder: Int,
        val channelId: String,
        val channelName: String,
        val badgeText: String,
        val logoUrl: String,
        val primaryColorHex: Int,
        val secondaryColorHex: Int,
        val accentColorHex: Int
    )

    val liveChannelLogoSpecs: List<ChannelLogoNotificationSpec> = listOf(
        // 1st Image: Azam Sports 1 HD
        ChannelLogoNotificationSpec(
            imageOrder = 1,
            channelId = "R17JUvbCEzu2eTbjnE74",
            channelName = "Azam Sports 1 HD",
            badgeText = "AZAM SPORTS 1 HD • MPIRA LIVE",
            logoUrl = "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
            primaryColorHex = 0xFF0A1931.toInt(),
            secondaryColorHex = 0xFF1E3A8A.toInt(),
            accentColorHex = 0xFFE11D48.toInt()
        ),
        // 2nd Image: Sinema Zetu
        ChannelLogoNotificationSpec(
            imageOrder = 2,
            channelId = "f56ca8c1-3d3f-4dd2-8d9d-b0b54b559f6e",
            channelName = "Sinema Zetu",
            badgeText = "SINEMA ZETU • BONGO MOVIES 24/7",
            logoUrl = "https://i.ibb.co/twBGTs4s/1000221073.jpg",
            primaryColorHex = 0xFF062C1E.toInt(),
            secondaryColorHex = 0xFF047857.toInt(),
            accentColorHex = 0xFFF59E0B.toInt()
        ),
        // 3rd Image: Azam Two
        ChannelLogoNotificationSpec(
            imageOrder = 3,
            channelId = "008ffe6e-a30f-4ed1-9ddb-4033dde18576",
            channelName = "Azam Two",
            badgeText = "AZAM TWO • TAMTHILIA & BURUDANI",
            logoUrl = "https://i.ibb.co/Z6sdp2tg/1000221074.jpg",
            primaryColorHex = 0xFF17103A.toInt(),
            secondaryColorHex = 0xFF3730A3.toInt(),
            accentColorHex = 0xFFF97316.toInt()
        ),
        // 4th Image: Crown TV
        ChannelLogoNotificationSpec(
            imageOrder = 4,
            channelId = "bba104f4-f5ac-41c9-aa36-7af71aaa1993",
            channelName = "Crown Tv",
            badgeText = "CROWN TV • MUZIKI & VIPINDI LIVE",
            logoUrl = "https://i.ibb.co/GfWDtdQT/1000221075.png",
            primaryColorHex = 0xFF1F1608.toInt(),
            secondaryColorHex = 0xFF78350F.toInt(),
            accentColorHex = 0xFFFBBF24.toInt()
        ),
        // 5th Image: Wasafi TV
        ChannelLogoNotificationSpec(
            imageOrder = 5,
            channelId = "80e54146-1d9b-4c91-8f71-de0ea4866833",
            channelName = "Wasafi",
            badgeText = "WASAFI TV • BURUDANI & MUZIKI LIVE",
            logoUrl = "https://i.ibb.co/W4PYYhRV/157731247083407-Y3-Jvc-Cwx-MTQ0-LDg5-NCww-LDU4-OA.png",
            primaryColorHex = 0xFF082026.toInt(),
            secondaryColorHex = 0xFF0F766E.toInt(),
            accentColorHex = 0xFF2DD4BF.toInt()
        ),
        // 6th Image: ZBC2 (International Football Matches at Saa 10:00 Jioni / 16:00 EAT)
        ChannelLogoNotificationSpec(
            imageOrder = 6,
            channelId = "b502217f-a9d0-4aef-99e6-8a784adedc65",
            channelName = "ZBC2",
            badgeText = "ZBC2 • INTERNATIONAL MATCHES LIVE",
            logoUrl = "https://i.imgur.com/5HqOXH0.jpeg",
            primaryColorHex = 0xFF071E26.toInt(),
            secondaryColorHex = 0xFF0369A1.toInt(),
            accentColorHex = 0xFF10B981.toInt()
        )
    )

    fun getLogoSpecForChannel(channelIdOrName: String): ChannelLogoNotificationSpec {
        val clean = channelIdOrName.trim()
        return liveChannelLogoSpecs.firstOrNull {
            it.channelId.equals(clean, ignoreCase = true) ||
                it.channelName.equals(clean, ignoreCase = true) ||
                clean.contains(it.channelName, ignoreCase = true)
        } ?: liveChannelLogoSpecs.first()
    }

    data class DailySlotSpec(
        val slotId: Int,
        val hour24Eat: Int,
        val minuteEat: Int,
        val swahiliLabel: String
    )

    val dailySlots: List<DailySlotSpec> = listOf(
        DailySlotSpec(
            slotId = SLOT_MORNING_NEWS,
            hour24Eat = 7,
            minuteEat = 0,
            swahiliLabel = "07:00 • NeliPlay Morning New Movies"
        ),
        DailySlotSpec(
            slotId = SLOT_AI_DRAMA_MORNING,
            hour24Eat = 9,
            minuteEat = 0,
            swahiliLabel = "09:00 • Morning AI Drama & 9:16 Short Series"
        ),
        DailySlotSpec(
            slotId = SLOT_MORNING_MOVIE,
            hour24Eat = 10,
            minuteEat = 30,
            swahiliLabel = "10:30 • Top Featured Movie"
        ),
        DailySlotSpec(
            slotId = SLOT_SWAHILI_MIDDAY,
            hour24Eat = 12,
            minuteEat = 30,
            swahiliLabel = "12:30 • Swahili Narrated & Regional Cinema"
        ),
        DailySlotSpec(
            slotId = SLOT_MIDDAY_MOVIE,
            hour24Eat = 14,
            minuteEat = 30,
            swahiliLabel = "14:30 • Trending Series & Drama"
        ),
        DailySlotSpec(
            slotId = SLOT_AFTERNOON_SPORTS,
            hour24Eat = 16,
            minuteEat = 30,
            swahiliLabel = "16:30 • Afternoon Action Blockbuster"
        ),
        DailySlotSpec(
            slotId = SLOT_AI_DRAMA_EVENING,
            hour24Eat = 18,
            minuteEat = 30,
            swahiliLabel = "18:30 • Evening AI Drama & Vertical Shorts"
        ),
        DailySlotSpec(
            slotId = SLOT_NIGHT_MOVIE_AZAM_TWO,
            hour24Eat = 20,
            minuteEat = 0,
            swahiliLabel = "20:00 • Prime Time Cinema Night"
        ),
        DailySlotSpec(
            slotId = SLOT_SWAHILI_NIGHT,
            hour24Eat = 21,
            minuteEat = 15,
            swahiliLabel = "21:15 • Swahili Movies & Prime Thriller"
        ),
        DailySlotSpec(
            slotId = SLOT_LATE_NIGHT_SINEMA_ZETU,
            hour24Eat = 22,
            minuteEat = 30,
            swahiliLabel = "22:30 • Late Night Movies & Short Dramas"
        ),
        // Missed Movie Popup fallback notifications
        DailySlotSpec(
            slotId = SLOT_MISSED_MOVIE_POPUP_10_EAT,
            hour24Eat = 10,
            minuteEat = 15,
            swahiliLabel = "10:15 • Recommended Movie Alert"
        ),
        DailySlotSpec(
            slotId = SLOT_MISSED_MOVIE_POPUP_14_EAT,
            hour24Eat = 14,
            minuteEat = 15,
            swahiliLabel = "14:15 • Recommended Movie Alert"
        ),
        DailySlotSpec(
            slotId = SLOT_MISSED_MOVIE_POPUP_16_EAT,
            hour24Eat = 16,
            minuteEat = 15,
            swahiliLabel = "16:15 • Recommended Movie Alert"
        ),
        DailySlotSpec(
            slotId = SLOT_MISSED_MOVIE_POPUP_20_EAT,
            hour24Eat = 20,
            minuteEat = 15,
            swahiliLabel = "20:15 • Recommended Movie Alert"
        )
    )

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                DAILY_NOTIFICATION_CHANNEL_ID,
                DAILY_NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Daily movie posters, lockscreen showcases and Live TV alerts with notification sound and vibration"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 220L, 120L, 220L)
                enableLights(true)
                setSound(defaultSoundUri, audioAttrs)
            }
            nm.createNotificationChannel(channel)
            ensureOngoingSpotlightChannel(context)
        }
    }

    fun ensureOngoingSpotlightChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(ONGOING_SPOTLIGHT_CHANNEL_ID)
            if (existing == null) {
                val ongoingChannel = NotificationChannel(
                    ONGOING_SPOTLIGHT_CHANNEL_ID,
                    ONGOING_SPOTLIGHT_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Pinned NeliPlay movie spotlight bar that rotates automatically"
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ongoingChannel)
            }
        }
    }

    /**
     * Unclosed / Persistent Movie Spotlight Notification Bar (`setOngoing(true)`, `setAutoCancel(false)`).
     * Automatically changes movies on each cycle or "Next Movie" tap even when offline using prewarmed catalog.
     * Strictly excludes Midnight / Adult (18+) and Sports titles.
     */
    fun showOrRotateOngoingSpotlightBar(
        context: Context,
        advanceIndex: Boolean = false
    ) {
        try {
            val appContext = context.applicationContext
            ensureOngoingSpotlightChannel(appContext)
            NeliWatchProgressManager.initialize(appContext)
            if (!NeliWatchProgressManager.preferences.value.dailyMovieNotificationsEnabled) return
            if (MediaContentRepository.mediaCatalog.value.isEmpty()) {
                MediaContentRepository.initializeAndPrewarmFromCache(appContext)
            }
            com.example.data.UserLocationManager.initialize(appContext)
            val regionInfo = com.example.data.UserLocationManager.regionInfo.value

            val allSafe = MediaContentRepository.mediaCatalog.value.filter { item ->
                item.published &&
                    !item.isAdult &&
                    !item.isAdultContent &&
                    item.contentTypeTag != "mature_romance" &&
                    !item.rating.equals("18+", true) &&
                    !item.isSportsCategory
            }
            val regionalSafe = if (regionInfo.isSwahiliRegion) {
                allSafe
            } else {
                allSafe.filter { !it.narrated && !it.isSwahiliNarratedMovie }.ifEmpty { allSafe }
            }
            val pool = com.example.data.UserLocationManager.prioritizeByCountry(
                regionalSafe.filter { it.isMovie }.ifEmpty { regionalSafe },
                regionInfo.countryCode
            ).distinctBy { it.id }

            if (pool.isEmpty()) return

            val prefs = appContext.getSharedPreferences(PREFS_NEW_RELEASE_NOTIFS, Context.MODE_PRIVATE)
            val currentIdx = prefs.getInt(KEY_ONGOING_MOVIE_INDEX, 0).coerceAtLeast(0)
            val nextIdx = if (advanceIndex) (currentIdx + 1) % pool.size else currentIdx % pool.size
            if (advanceIndex) {
                prefs.edit().putInt(KEY_ONGOING_MOVIE_INDEX, nextIdx).apply()
            }
            val pick = pool[nextIdx]

            val watchIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_LAUNCH_MEDIA_ID, pick.id)
            }
            val watchPendingIntent = PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID_ONGOING_SPOTLIGHT,
                watchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val nextIntent = Intent(appContext, DailyNotificationReceiver::class.java).apply {
                action = ACTION_NEXT_ONGOING_MOVIE
            }
            val nextPendingIntent = PendingIntent.getBroadcast(
                appContext,
                NOTIFICATION_ID_ONGOING_SPOTLIGHT + 1,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val downloadIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DOWNLOAD_MEDIA_ID, pick.id)
            }
            val downloadPendingIntent = PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID_ONGOING_SPOTLIGHT + 2,
                downloadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val posterBitmap = loadAppLogoBitmap(appContext)

            fun postOngoing(artBmp: Bitmap?) {
                val safeBmp = artBmp ?: posterBitmap
                val builder = NotificationCompat.Builder(appContext, ONGOING_SPOTLIGHT_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_neli_notification)
                    .setColor(0xFFFF2E93.toInt())
                    .setContentTitle("NeliPlay • ${pick.title}")
                    .setContentText(
                        buildString {
                            append(pick.primaryGenre.ifBlank { "Movie" })
                            if (pick.releaseYear.isNotBlank()) append(" • ${pick.releaseYear.take(4)}")
                            if (pick.rating.isNotBlank()) append(" • ★ ${pick.rating}")
                            append(" • Play or Download")
                        }
                    )
                    .setSubText("NeliPlay Spotlight")
                    .setLargeIcon(safeBmp)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(watchPendingIntent)
                    .addAction(android.R.drawable.ic_media_play, "Play", watchPendingIntent)
                    .addAction(android.R.drawable.stat_sys_download, "Download", downloadPendingIntent)
                    .addAction(android.R.drawable.ic_media_next, "Next", nextPendingIntent)

                if (canPostNotifications(appContext)) {
                    nm.notify(NOTIFICATION_ID_ONGOING_SPOTLIGHT, builder.build())
                }
            }

            val imageUrl = MediaContentRepository.resolveGuaranteedMediaImageUrl(
                pick.posterUrl,
                pick.backdropUrl,
                pick.streamUrl
            )
            if (com.example.ads.NeliAdManager.isDeviceOnline(appContext) && imageUrl.startsWith("http", ignoreCase = true)) {
                notificationScope.launch {
                    val fetched = runCatching { downloadBitmap(imageUrl) }.getOrNull()
                    postOngoing(fetched)
                }
            } else {
                // Offline fast path — updates immediately without requiring internet
                postOngoing(posterBitmap)
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Schedules all 4 daily EAT notification windows using AlarmManager and automatically starts
     * notifications immediately upon app install / first launch of the day without requiring manual user triggers.
     */
    fun scheduleAllDailyNotifications(context: Context) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        for (slot in dailySlots) {
            scheduleSingleSlot(appContext, slot)
        }
        scheduleHalfHourDualAlerts(appContext)
        dispatchAutoInstallOrDailyStartupNotificationIfNeeded(appContext)
    }

    /**
     * Schedules an automatic 30-minute repeating AlarmManager cycle that delivers 2 distinct
     * sound-enabled notifications every 30 minutes (Movie Spotlight + Series/AI Drama/Swahili pick).
     */
    fun scheduleHalfHourDualAlerts(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        try {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val nextTriggerMs = nowMillis + HALF_HOUR_INTERVAL_MS
            val intent = Intent(appContext, DailyNotificationReceiver::class.java).apply {
                action = ACTION_DAILY_NOTIFICATION
                putExtra(EXTRA_SLOT_ID, SLOT_HALF_HOUR_DUAL_CYCLE)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                SLOT_HALF_HOUR_DUAL_CYCLE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMs,
                    pendingIntent
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMs,
                    pendingIntent
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun dispatchAutoInstallOrDailyStartupNotificationIfNeeded(context: Context) {
        try {
            val prefs = context.getSharedPreferences("neli_auto_alerts_prefs", Context.MODE_PRIVATE)
            val eatCal = Calendar.getInstance(EAT_TIME_ZONE)
            val todayKey = "${eatCal.get(Calendar.YEAR)}_${eatCal.get(Calendar.DAY_OF_YEAR)}"
            val lastAutoDate = prefs.getString("last_auto_notification_day", "")
            if (lastAutoDate != todayKey) {
                prefs.edit().putString("last_auto_notification_day", todayKey).apply()
                triggerInstantPreviewNotification(context)
            }
        } catch (_: Exception) {
        }
    }

    fun scheduleSingleSlot(
        context: Context,
        slot: DailySlotSpec,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val nextTriggerMs = computeNextTriggerTimeMillis(
                nowMillis = nowMillis,
                hour24Eat = slot.hour24Eat,
                minuteEat = slot.minuteEat
            )

            val intent = Intent(context, DailyNotificationReceiver::class.java).apply {
                action = ACTION_DAILY_NOTIFICATION
                putExtra(EXTRA_SLOT_ID, slot.slotId)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                slot.slotId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMs,
                    pendingIntent
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerMs,
                    pendingIntent
                )
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Computes the next occurrence in milliseconds for the given 24-hour time in East Africa Time (`Africa/Dar_es_Salaam`).
     */
    fun computeNextTriggerTimeMillis(
        nowMillis: Long,
        hour24Eat: Int,
        minuteEat: Int
    ): Long {
        val calendar = Calendar.getInstance(EAT_TIME_ZONE).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour24Eat)
            set(Calendar.MINUTE, minuteEat)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= nowMillis + 5_000L) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return calendar.timeInMillis
    }

    /**
     * Dispatches the notification for the specified [slotId] and automatically schedules tomorrow's alarm.
     */
    fun dispatchNotificationForSlot(
        context: Context,
        slotId: Int,
        onComplete: (() -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        NeliWatchProgressManager.initialize(appContext)
        // Always prewarm cached movie catalog first so background alarms have real TMDB posters ready!
        MediaContentRepository.initializeAndPrewarmFromCache(appContext)
        // Automatically pull new movies & series once every 24h in background production mode
        notificationScope.launch {
            runCatching { MediaContentRepository.syncDailyFreshCatalog(appContext, force = false) }
        }

        val notifPrefs = NeliWatchProgressManager.preferences.value
        com.example.data.UserLocationManager.initialize(appContext)
        val regionInfo = com.example.data.UserLocationManager.regionInfo.value
        val isMissedPopupSlot = slotId == SLOT_MISSED_MOVIE_POPUP_10_EAT ||
            slotId == SLOT_MISSED_MOVIE_POPUP_14_EAT ||
            slotId == SLOT_MISSED_MOVIE_POPUP_16_EAT ||
            slotId == SLOT_MISSED_MOVIE_POPUP_20_EAT
        val isMovieSlot = isMissedPopupSlot ||
            slotId == SLOT_HALF_HOUR_DUAL_CYCLE ||
            slotId == SLOT_MORNING_NEWS ||
            slotId == SLOT_AI_DRAMA_MORNING ||
            slotId == SLOT_MORNING_MOVIE ||
            slotId == SLOT_SWAHILI_MIDDAY ||
            slotId == SLOT_MIDDAY_MOVIE ||
            slotId == SLOT_AFTERNOON_SPORTS ||
            slotId == SLOT_AI_DRAMA_EVENING ||
            slotId == SLOT_NIGHT_MOVIE_AZAM_TWO ||
            slotId == SLOT_SWAHILI_NIGHT ||
            slotId == SLOT_LATE_NIGHT_SINEMA_ZETU
        if (isMovieSlot && !notifPrefs.dailyMovieNotificationsEnabled) {
            if (slotId == SLOT_HALF_HOUR_DUAL_CYCLE) {
                scheduleHalfHourDualAlerts(appContext)
            } else {
                dailySlots.find { it.slotId == slotId }?.let { spec -> scheduleSingleSlot(appContext, spec) }
            }
            onComplete?.invoke()
            return
        }

        val dayOfYear = Calendar.getInstance(EAT_TIME_ZONE).get(Calendar.DAY_OF_YEAR)
        val baseCatalog = MediaContentRepository.mediaCatalog.value.filter {
            it.published && !it.isAdultContent && !it.isSportsCategory &&
                (regionInfo.isSwahiliRegion || (!it.narrated && !it.isSwahiliNarratedMovie))
        }
        val countryRankedMovies = com.example.data.UserLocationManager.prioritizeByCountry(
            baseCatalog.filter { it.isMovie && !it.narrated && it.posterUrl.isNotBlank() }
                .ifEmpty { baseCatalog.filter { it.isMovie && !it.narrated } },
            regionInfo.countryCode
        )

        when (slotId) {
            SLOT_MORNING_NEWS -> {
                // 1. 07:00: Morning Fresh Movie Arrival (Country-Matched)
                val pick = if (countryRankedMovies.isNotEmpty()) {
                    countryRankedMovies[(dayOfYear * 2) % countryRankedMovies.size]
                } else null
                val poster = pick?.posterUrl?.ifBlank { pick.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = SLOT_MORNING_NEWS,
                    title = if (pick != null) "Morning Pick on NeliPlay: ${pick.title}" else "NeliPlay: Fresh Movies Ready Today",
                    message = if (pick != null) {
                        pick.synopsis.takeIf { it.isNotBlank() }?.take(105)
                            ?: "Start your day with ${pick.title} (${pick.releaseYear}) in HD on NeliPlay."
                    } else {
                        "New movies, AI dramas and trending series are streaming now on NeliPlay!"
                    },
                    badgeLabel = "MORNING CINEMA • NELIPLAY",
                    subtitleLabel = pick?.let { "${it.primaryGenre} • ${it.releaseYear} • ★ ${it.rating}" } ?: "NeliPlay HD",
                    primaryImageUrl = poster,
                    backdropImageUrl = pick?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF0A1B2A.toInt(),
                    secondaryColorHex = 0xFF0284C7.toInt(),
                    accentColorHex = 0xFFFF007A.toInt(),
                    isChannelLogo = false,
                    launchMediaId = pick?.id,
                    launchChannelId = null
                )
            }

            SLOT_AI_DRAMA_MORNING,
            SLOT_AI_DRAMA_EVENING -> {
                // 9:16 AI Drama & Short Drama Spotlight (Morning 09:00 & Evening 18:30)
                val aiDramas = baseCatalog
                    .filter { it.isVerticalShortDrama && it.posterUrl.isNotBlank() }
                    .ifEmpty { baseCatalog.filter { it.isVerticalShortDrama || it.isSeries } }
                val offset = if (slotId == SLOT_AI_DRAMA_MORNING) 0 else 1
                val dramaPick = if (aiDramas.isNotEmpty()) {
                    aiDramas[(dayOfYear * 3 + offset) % aiDramas.size]
                } else null
                val poster = dramaPick?.posterUrl?.ifBlank { dramaPick.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = slotId,
                    title = if (dramaPick != null) "AI Short Drama: ${dramaPick.title}" else "New 9:16 AI Dramas on NeliPlay",
                    message = if (dramaPick != null) {
                        "Binge ${dramaPick.title} in vertical 9:16 cinema with instant auto-next episodes!"
                    } else {
                        "Swipe through trending 9:16 AI short dramas now on NeliPlay."
                    },
                    badgeLabel = "AI DRAMA • 9:16 SHORTS",
                    subtitleLabel = dramaPick?.let { "${it.primaryGenre} • ${it.releaseYear}" } ?: "Vertical Cinema",
                    primaryImageUrl = poster,
                    backdropImageUrl = dramaPick?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF1A0826.toInt(),
                    secondaryColorHex = 0xFFDB2777.toInt(),
                    accentColorHex = 0xFF00E5FF.toInt(),
                    isChannelLogo = false,
                    launchMediaId = dramaPick?.id,
                    launchChannelId = null
                )
            }

            SLOT_SWAHILI_MIDDAY,
            SLOT_SWAHILI_NIGHT -> {
                // Swahili Narrated Movies for TZ & KE users ONLY; country-matched cinema for other regions
                val offset = if (slotId == SLOT_SWAHILI_MIDDAY) 0 else 2
                if (regionInfo.isSwahiliRegion) {
                    val swahiliMovies = baseCatalog
                        .filter { (it.narrated || it.isSwahiliNarratedMovie) && it.posterUrl.isNotBlank() }
                        .ifEmpty { baseCatalog.filter { it.narrated || it.isSwahiliNarratedMovie } }
                    val swPick = if (swahiliMovies.isNotEmpty()) {
                        swahiliMovies[(dayOfYear * 3 + offset) % swahiliMovies.size]
                    } else null
                    val poster = swPick?.posterUrl?.ifBlank { swPick.backdropUrl }.orEmpty()
                    postRichMediaNotification(
                        context = appContext,
                        notificationId = slotId,
                        title = if (swPick != null) "Movie ya Kiswahili: ${swPick.title}" else "NeliPlay: Filamu za Kiswahili Leo",
                        message = if (swPick != null) {
                            "Tazama ${swPick.title} (Imetafsiriwa kwa Kiswahili) sasa kwenye NeliPlay!"
                        } else {
                            "Filamu mpya zilizotafsiriwa kwa Kiswahili zinakusubiri kwenye NeliPlay."
                        },
                        badgeLabel = "SWAHILI CINEMA • NELIPLAY",
                        subtitleLabel = swPick?.let { "${it.primaryGenre} • ${it.releaseYear} • ★ ${it.rating}" } ?: "Imetafsiriwa Kiswahili",
                        primaryImageUrl = poster,
                        backdropImageUrl = swPick?.backdropUrl.orEmpty(),
                        primaryColorHex = 0xFF140B29.toInt(),
                        secondaryColorHex = 0xFF8B00FF.toInt(),
                        accentColorHex = 0xFFFF007A.toInt(),
                        isChannelLogo = false,
                        launchMediaId = swPick?.id,
                        launchChannelId = null
                    )
                } else {
                    val regionalPick = if (countryRankedMovies.isNotEmpty()) {
                        countryRankedMovies[(dayOfYear * 4 + offset + 1) % countryRankedMovies.size]
                    } else null
                    val poster = regionalPick?.posterUrl?.ifBlank { regionalPick.backdropUrl }.orEmpty()
                    postRichMediaNotification(
                        context = appContext,
                        notificationId = slotId,
                        title = if (regionalPick != null) "Top in ${regionInfo.countryName}: ${regionalPick.title}" else "Trending Movies on NeliPlay",
                        message = if (regionalPick != null) {
                            "Popular right now in ${regionInfo.countryName} — stream ${regionalPick.title} in HD!"
                        } else {
                            "Watch top-rated movies handpicked for ${regionInfo.countryName} on NeliPlay."
                        },
                        badgeLabel = "TRENDING IN ${regionInfo.countryCode} • HD",
                        subtitleLabel = regionalPick?.let { "${it.primaryGenre} • ★ ${it.rating}" } ?: "NeliPlay Cinema",
                        primaryImageUrl = poster,
                        backdropImageUrl = regionalPick?.backdropUrl.orEmpty(),
                        primaryColorHex = 0xFF120C24.toInt(),
                        secondaryColorHex = 0xFF7C3AED.toInt(),
                        accentColorHex = 0xFFFF007A.toInt(),
                        isChannelLogo = false,
                        launchMediaId = regionalPick?.id,
                        launchChannelId = null
                    )
                }
            }

            SLOT_MORNING_MOVIE -> {
                // 2. 10:00 EAT: New International Movie Spotlight
                val movies = MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && !it.isSportsCategory && it.isMovie && it.posterUrl.isNotBlank() }
                    .ifEmpty { MediaContentRepository.mediaCatalog.value.filter { it.published && !it.isAdultContent && !it.isSportsCategory } }
                val movie1 = if (movies.isNotEmpty()) {
                    movies[(dayOfYear * 3) % movies.size]
                } else null

                val title = if (movie1 != null) "New Movie on Neliplay: ${movie1.title}" else "Neliplay: Fresh Movies Added Today"
                val body = if (movie1 != null) {
                    val syn = movie1.synopsis.takeIf { it.isNotBlank() }?.take(110)
                        ?: "Stream ${movie1.title} (${movie1.releaseYear}) in crisp HD now on Neliplay."
                    syn
                } else {
                    "Discover new international action, drama & sci-fi movies added today on Neliplay."
                }
                val poster = movie1?.posterUrl?.ifBlank { movie1.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = SLOT_MORNING_MOVIE,
                    title = title,
                    message = body,
                    badgeLabel = "NEW MOVIE • NELIPLAY",
                    subtitleLabel = movie1?.let { "${it.primaryGenre} • ${it.releaseYear} • ★ ${it.rating}" } ?: "Cinema HD",
                    primaryImageUrl = poster,
                    backdropImageUrl = movie1?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF140D26.toInt(),
                    secondaryColorHex = 0xFF7C3AED.toInt(),
                    accentColorHex = 0xFFFF007A.toInt(),
                    isChannelLogo = false,
                    launchMediaId = movie1?.id,
                    launchChannelId = null
                )
            }

            SLOT_MIDDAY_MOVIE -> {
                // 3. 13:00 EAT: New Series & Drama Spotlight
                val seriesPool = MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && !it.isSportsCategory && (it.isSeries || it.isVerticalShortDrama) && it.posterUrl.isNotBlank() }
                    .ifEmpty { MediaContentRepository.mediaCatalog.value.filter { it.published && !it.isAdultContent && !it.isSportsCategory } }
                val seriesPick = if (seriesPool.isNotEmpty()) {
                    seriesPool[(dayOfYear * 3 + 1) % seriesPool.size]
                } else null

                val title = if (seriesPick != null) "New Series Drop: ${seriesPick.title}" else "Neliplay: Binge-Worthy New Series"
                val body = if (seriesPick != null) {
                    "New episodes streaming now — ${seriesPick.title} (${seriesPick.primaryGenre} • ★ ${seriesPick.rating}). Tap to watch!"
                } else {
                    "Fresh dramas, anime & 9:16 vertical short series are waiting on Neliplay."
                }
                val poster = seriesPick?.posterUrl?.ifBlank { seriesPick.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = SLOT_MIDDAY_MOVIE,
                    title = title,
                    message = body,
                    badgeLabel = "NEW SERIES • NELIPLAY",
                    subtitleLabel = seriesPick?.let { "${it.primaryGenre} • ${it.releaseYear}" } ?: "Neliplay Series",
                    primaryImageUrl = poster,
                    backdropImageUrl = seriesPick?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF1F0D1E.toInt(),
                    secondaryColorHex = 0xFFDB2777.toInt(),
                    accentColorHex = 0xFFFF7A00.toInt(),
                    isChannelLogo = false,
                    launchMediaId = seriesPick?.id,
                    launchChannelId = null
                )
            }

            SLOT_AFTERNOON_SPORTS -> {
                // 4. 16:00 EAT: Afternoon Action Blockbuster Movie (sports notifications removed)
                val actionMovies = MediaContentRepository.mediaCatalog.value
                    .filter {
                        it.published && !it.isAdultContent && !it.isSportsCategory &&
                            it.isMovie && !it.narrated && it.posterUrl.isNotBlank()
                    }
                    .ifEmpty { MediaContentRepository.mediaCatalog.value.filter { it.published && !it.isAdultContent && !it.isSportsCategory } }
                val pick = if (actionMovies.isNotEmpty()) {
                    actionMovies[(dayOfYear * 5 + 2) % actionMovies.size]
                } else null
                val poster = pick?.posterUrl?.ifBlank { pick.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = SLOT_AFTERNOON_SPORTS,
                    title = if (pick != null) "Featured Pick: ${pick.title}" else "Neliplay: Trending Action & Cinema",
                    message = if (pick != null) {
                        "Ready to stream in HD: ${pick.title} (${pick.primaryGenre}, ${pick.releaseYear}). Tap to watch now!"
                    } else {
                        "Explore trending action blockbusters and new arrivals now on Neliplay."
                    },
                    badgeLabel = "TRENDING MOVIE • HD",
                    subtitleLabel = pick?.let { "${it.primaryGenre} • ★ ${it.rating}" } ?: "Neliplay Cinema",
                    primaryImageUrl = poster,
                    backdropImageUrl = pick?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF120C24.toInt(),
                    secondaryColorHex = 0xFFE11D48.toInt(),
                    accentColorHex = 0xFFFF007A.toInt(),
                    isChannelLogo = false,
                    launchMediaId = pick?.id,
                    launchChannelId = null
                )
            }

            SLOT_NIGHT_MOVIE_AZAM_TWO -> {
                // 5. 20:00 EAT: Prime Time Movie & Series Night
                val nonAdultCatalog = MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && !it.isSportsCategory && it.posterUrl.isNotBlank() }
                    .ifEmpty { MediaContentRepository.mediaCatalog.value.filter { it.published && !it.isAdultContent && !it.isSportsCategory } }
                val movie3 = if (nonAdultCatalog.isNotEmpty()) {
                    nonAdultCatalog[(dayOfYear * 3 + 2) % nonAdultCatalog.size]
                } else null

                val title = if (movie3 != null) "Prime Time Cinema: ${movie3.title}" else "Neliplay Prime Time Movie Night"
                val body = if (movie3 != null) {
                    "Tonight's top pick: ${movie3.title} (${movie3.primaryGenre} • ${movie3.releaseYear}). Start streaming now!"
                } else {
                    "Unwind with tonight's top trending movies & series on Neliplay."
                }
                val poster = movie3?.posterUrl?.ifBlank { movie3.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = SLOT_NIGHT_MOVIE_AZAM_TWO,
                    title = title,
                    message = body,
                    badgeLabel = "PRIME TIME • NELIPLAY",
                    subtitleLabel = movie3?.let { "${it.primaryGenre} • ★ ${it.rating}" } ?: "Neliplay Tonight",
                    primaryImageUrl = poster,
                    backdropImageUrl = movie3?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF17103A.toInt(),
                    secondaryColorHex = 0xFF3730A3.toInt(),
                    accentColorHex = 0xFFFF007A.toInt(),
                    isChannelLogo = false,
                    launchMediaId = movie3?.id,
                    launchChannelId = null
                )
            }

            SLOT_LATE_NIGHT_SINEMA_ZETU -> {
                // 6. 22:00 EAT: Late Night Short Dramas & Cinema
                val latePool = MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && !it.isSportsCategory && it.posterUrl.isNotBlank() }
                val latePick = if (latePool.isNotEmpty()) latePool[(dayOfYear * 7 + 4) % latePool.size] else null
                val poster = latePick?.posterUrl?.ifBlank { latePick.backdropUrl }.orEmpty()
                postRichMediaNotification(
                    context = appContext,
                    notificationId = SLOT_LATE_NIGHT_SINEMA_ZETU,
                    title = if (latePick != null) "Tonight on Neliplay: ${latePick.title}" else "Late Night Cinema on Neliplay",
                    message = if (latePick != null) {
                        "Watch ${latePick.title} and more late-night hits in crisp HD."
                    } else {
                        "Stream movies, series & vertical short dramas tonight on Neliplay."
                    },
                    badgeLabel = "LATE NIGHT • NELIPLAY",
                    subtitleLabel = latePick?.let { "${it.primaryGenre} • ${it.releaseYear}" } ?: "Movies & Series",
                    primaryImageUrl = poster,
                    backdropImageUrl = latePick?.backdropUrl.orEmpty(),
                    primaryColorHex = 0xFF0E111E.toInt(),
                    secondaryColorHex = 0xFF7C3AED.toInt(),
                    accentColorHex = 0xFFFF007A.toInt(),
                    isChannelLogo = false,
                    launchMediaId = latePick?.id,
                    launchChannelId = null
                )
            }

            SLOT_MISSED_MOVIE_POPUP_10_EAT,
            SLOT_MISSED_MOVIE_POPUP_14_EAT,
            SLOT_MISSED_MOVIE_POPUP_16_EAT,
            SLOT_MISSED_MOVIE_POPUP_20_EAT -> {
                val popupHourEat = when (slotId) {
                    SLOT_MISSED_MOVIE_POPUP_10_EAT -> 10
                    SLOT_MISSED_MOVIE_POPUP_14_EAT -> 14
                    SLOT_MISSED_MOVIE_POPUP_16_EAT -> 16
                    else -> 20
                }
                // Only send notification if the scheduled window passed AND user has NOT opened the app to see the popup!
                if (!com.example.ui.components.NeliRecommendedEntryManager.hasHandledSlotToday(appContext, popupHourEat)) {
                    val saltKey = com.example.ui.components.NeliRecommendedEntryManager.getOrCreateDeviceSalt(appContext).toString()
                    val pickedMovie = com.example.ui.components.NeliRecommendedEntryManager.pickRecommendedMovieForUser(
                        context = appContext,
                        catalog = MediaContentRepository.mediaCatalog.value,
                        userIdentifier = saltKey,
                        slotHourEat = popupHourEat
                    )
                    if (pickedMovie != null) {
                        val slotLabel = com.example.ui.components.NeliRecommendedEntryManager.getSlotSwahiliLabel(popupHourEat)
                        val poster = pickedMovie.posterUrl.ifBlank { pickedMovie.backdropUrl }
                        com.example.ui.components.NeliRecommendedEntryManager.markSlotHandled(
                            context = appContext,
                            slotHourEat = popupHourEat,
                            movieId = pickedMovie.id
                        )
                        postRichMediaNotification(
                            context = appContext,
                            notificationId = slotId,
                            title = "🎬 Pendekezo la Movie: ${pickedMovie.title}",
                            message = "Usikose ${pickedMovie.title} (${pickedMovie.releaseYear}) — $slotLabel. Gusa kutazama sasa!",
                            badgeLabel = "RECOMMENDED • ${slotLabel.uppercase()}",
                            subtitleLabel = "${pickedMovie.genre} • ★ ${pickedMovie.rating}",
                            primaryImageUrl = poster,
                            backdropImageUrl = pickedMovie.backdropUrl,
                            primaryColorHex = 0xFF140B29.toInt(),
                            secondaryColorHex = 0xFF8B00FF.toInt(),
                            accentColorHex = 0xFFFF007A.toInt(),
                            isChannelLogo = false,
                            launchMediaId = pickedMovie.id,
                            launchChannelId = null
                        )
                    }
                }
            }
            SLOT_HALF_HOUR_DUAL_CYCLE -> {
                // Automatic 30-Minute Dual Notifications: 2 rich sound-enabled picks per cycle
                val cyclePrefs = appContext.getSharedPreferences(PREFS_NEW_RELEASE_NOTIFS, Context.MODE_PRIVATE)
                val cycleIdx = cyclePrefs.getInt(KEY_HALF_HOUR_CYCLE_INDEX, 0)
                cyclePrefs.edit().putInt(KEY_HALF_HOUR_CYCLE_INDEX, (cycleIdx + 1) % 10_000).apply()

                val spotlight = TmdbRepository.tmdbTrendingSpotlight.value
                val latestMovies = countryRankedMovies.sortedByDescending { item ->
                    TmdbRepository.tmdbLatestAndTrendingBoost(item, spotlight)
                }
                val pick1 = if (latestMovies.isNotEmpty()) {
                    latestMovies[cycleIdx % latestMovies.size]
                } else baseCatalog.firstOrNull()

                // Notification #1: Latest / Trending Movie Pick
                if (pick1 != null) {
                    val poster1 = pick1.posterUrl.ifBlank { pick1.backdropUrl }
                    postRichMediaNotification(
                        context = appContext,
                        notificationId = NOTIFICATION_ID_HALF_HOUR_PICK_1,
                        title = "Now Trending on NeliPlay: ${pick1.title}",
                        message = pick1.synopsis.takeIf { it.isNotBlank() }?.take(105)
                            ?: "Watch ${pick1.title} (${pick1.releaseYear}) in crisp HD now on NeliPlay.",
                        badgeLabel = "TRENDING MOVIE • NELIPLAY",
                        subtitleLabel = "${pick1.primaryGenre.ifBlank { "Cinema" }} • ${pick1.releaseYear} • ★ ${pick1.rating}",
                        primaryImageUrl = poster1,
                        backdropImageUrl = pick1.backdropUrl,
                        primaryColorHex = 0xFF140B29.toInt(),
                        secondaryColorHex = 0xFF7C3AED.toInt(),
                        accentColorHex = 0xFFFF007A.toInt(),
                        isChannelLogo = false,
                        launchMediaId = pick1.id,
                        launchChannelId = null
                    )
                }

                // Notification #2: Rotating Series / 9:16 AI Short Drama / TZ-KE Swahili Pick
                val secondaryPool = when {
                    regionInfo.isSwahiliRegion && cycleIdx % 3 == 0 ->
                        baseCatalog.filter { (it.narrated || it.isSwahiliNarratedMovie) && it.id != pick1?.id }
                            .ifEmpty { baseCatalog.filter { it.isSeries && it.id != pick1?.id } }
                    cycleIdx % 2 == 0 ->
                        baseCatalog.filter { it.isVerticalShortDrama && it.id != pick1?.id }
                            .ifEmpty { baseCatalog.filter { it.isSeries && it.id != pick1?.id } }
                    else ->
                        baseCatalog.filter { it.isSeries && it.id != pick1?.id }
                            .ifEmpty { baseCatalog.filter { it.id != pick1?.id } }
                }
                val pick2 = if (secondaryPool.isNotEmpty()) {
                    secondaryPool[(cycleIdx * 2 + 1) % secondaryPool.size]
                } else null
                if (pick2 != null) {
                    val poster2 = pick2.posterUrl.ifBlank { pick2.backdropUrl }
                    val label2 = when {
                        pick2.narrated || pick2.isSwahiliNarratedMovie -> "SWAHILI CINEMA • NELIPLAY"
                        pick2.isVerticalShortDrama -> "AI SHORT DRAMA • 9:16"
                        else -> "NEW SERIES • NELIPLAY"
                    }
                    val title2 = when {
                        pick2.narrated || pick2.isSwahiliNarratedMovie -> "Movie ya Kiswahili: ${pick2.title}"
                        pick2.isVerticalShortDrama -> "9:16 Short Drama: ${pick2.title}"
                        else -> "Binge Series: ${pick2.title}"
                    }
                    postRichMediaNotification(
                        context = appContext,
                        notificationId = NOTIFICATION_ID_HALF_HOUR_PICK_2,
                        title = title2,
                        message = pick2.synopsis.takeIf { it.isNotBlank() }?.take(105)
                            ?: "Tap to watch ${pick2.title} now on NeliPlay!",
                        badgeLabel = label2,
                        subtitleLabel = "${pick2.primaryGenre.ifBlank { "Series" }} • ${pick2.releaseYear}",
                        primaryImageUrl = poster2,
                        backdropImageUrl = pick2.backdropUrl,
                        primaryColorHex = 0xFF1A0826.toInt(),
                        secondaryColorHex = 0xFFDB2777.toInt(),
                        accentColorHex = 0xFF00E5FF.toInt(),
                        isChannelLogo = false,
                        launchMediaId = pick2.id,
                        launchChannelId = null
                    )
                }
                // Schedule next 30-minute dual cycle automatically
                scheduleHalfHourDualAlerts(appContext)
            }
        }

        // Keep ongoing movie bar rotating cleanly even when offline
        showOrRotateOngoingSpotlightBar(appContext, advanceIndex = true)

        // Reschedule the next day's alarm for this slot
        if (slotId != SLOT_HALF_HOUR_DUAL_CYCLE) {
            dailySlots.find { it.slotId == slotId }?.let { spec ->
                scheduleSingleSlot(appContext, spec)
            }
        }
        if (onComplete != null) {
            notificationScope.launch {
                kotlinx.coroutines.delay(4_500L)
                onComplete()
            }
        }
    }

    /**
     * Sends a high-craft rich poster notification when fresh Movies or Series arrive from the catalog sync.
     * Enforces smart deduplication (never notifies the same title twice) and a 6-hour anti-spam cooldown.
     */
    fun notifyNewCatalogReleases(
        context: Context,
        freshItems: List<com.example.model.MediaContent>,
        bypassCooldown: Boolean = false
    ) {
        val appContext = context.applicationContext
        NeliWatchProgressManager.initialize(appContext)
        if (!NeliWatchProgressManager.preferences.value.dailyMovieNotificationsEnabled) return
        if (freshItems.isEmpty()) return

        val prefs = appContext.getSharedPreferences(PREFS_NEW_RELEASE_NOTIFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastAt = prefs.getLong(KEY_LAST_NEW_RELEASE_AT_MS, 0L)
        if (!bypassCooldown && lastAt > 0L && (now - lastAt) < NEW_RELEASE_COOLDOWN_MS) return

        val alreadyNotified = prefs.getString(KEY_NOTIFIED_MEDIA_IDS, "").orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableSet()

        com.example.data.UserLocationManager.initialize(appContext)
        val regionInfo = com.example.data.UserLocationManager.regionInfo.value
        val eligible = com.example.data.UserLocationManager.prioritizeByCountry(
            freshItems.filter { item ->
                item.published &&
                    !item.isAdultContent &&
                    !item.isSportsCategory &&
                    (regionInfo.isSwahiliRegion || (!item.narrated && !item.isSwahiliNarratedMovie)) &&
                    !alreadyNotified.contains(item.id) &&
                    (item.posterUrl.isNotBlank() || item.backdropUrl.isNotBlank())
            },
            regionInfo.countryCode
        )
        val featured = eligible.firstOrNull { it.isMovie && !it.narrated }
            ?: eligible.firstOrNull { it.isVerticalShortDrama }
            ?: eligible.firstOrNull { it.isSeries }
            ?: eligible.firstOrNull()
            ?: return

        alreadyNotified.add(featured.id)
        prefs.edit()
            .putString(KEY_NOTIFIED_MEDIA_IDS, alreadyNotified.toList().takeLast(80).joinToString(","))
            .putLong(KEY_LAST_NEW_RELEASE_AT_MS, now)
            .apply()

        val extraCount = (eligible.size - 1).coerceAtLeast(0)
        val kindLabel = when {
            featured.isVerticalShortDrama -> "NEW 9:16 SHORT DRAMA"
            featured.isSeries -> "NEW SERIES"
            else -> "NEW MOVIE"
        }
        val title = if (extraCount > 0) {
            "New on Neliplay: ${featured.title} (+$extraCount more)"
        } else {
            "New on Neliplay: ${featured.title}"
        }
        val body = buildString {
            append(featured.primaryGenre.ifBlank { "Cinema" })
            if (featured.releaseYear.isNotBlank()) append(" • ${featured.releaseYear}")
            if (featured.rating.isNotBlank()) append(" • ★ ${featured.rating}")
            if (featured.synopsis.isNotBlank()) {
                append(" — ")
                append(featured.synopsis.take(100))
            } else {
                append(" — Tap to watch now in crisp HD.")
            }
        }
        ensureNotificationChannel(appContext)
        postRichMediaNotification(
            context = appContext,
            notificationId = NOTIFICATION_ID_NEW_RELEASE,
            title = title,
            message = body,
            badgeLabel = "$kindLabel • NELIPLAY",
            subtitleLabel = "${featured.primaryGenre.ifBlank { "Featured" }} • ${featured.releaseYear.ifBlank { "New" }}",
            primaryImageUrl = featured.posterUrl.ifBlank { featured.backdropUrl },
            backdropImageUrl = featured.backdropUrl.ifBlank { featured.posterUrl },
            primaryColorHex = 0xFF140B29.toInt(),
            secondaryColorHex = 0xFF7C3AED.toInt(),
            accentColorHex = 0xFFFF007A.toInt(),
            isChannelLogo = false,
            launchMediaId = featured.id,
            launchChannelId = null
        )
    }

    const val NOTIFICATION_ID_POSTER_GRID_SHOWCASE = 330

    /**
     * Triggers an immediate notification preview (MovieBox-style 2x5 TMDB poster grid showcase + featured movie alert)
     * and ensures all daily EAT alarms are scheduled.
     */
    fun triggerInstantPreviewNotification(context: Context) {
        val appContext = context.applicationContext
        scheduleAllDailyNotifications(appContext)
        val activeAdminSms = com.example.data.NeliAdminManager.activeAdminSms.value
        if (activeAdminSms != null && activeAdminSms.message.isNotBlank()) {
            sendAdminBroadcastNotification(appContext, activeAdminSms.message)
        }
        postMovieBoxPosterGridNotification(appContext)
        dispatchNotificationForSlot(appContext, SLOT_MORNING_MOVIE)
    }

    /**
     * Renders and posts a MovieBox-style Lock Screen & Notification Bar 2x5 TMDB Poster Showcase Grid
     * ("Free Movie & Hot TV Series" + 10 movie posters + "More >" overlay on the 10th card + Real App Logo + Play/Download buttons).
     */
    fun postMovieBoxPosterGridNotification(context: Context) {
        try {
            val appContext = context.applicationContext
            ensureNotificationChannel(appContext)
            NeliWatchProgressManager.initialize(appContext)
            if (!NeliWatchProgressManager.preferences.value.dailyMovieNotificationsEnabled) return
            if (MediaContentRepository.mediaCatalog.value.isEmpty()) {
                MediaContentRepository.initializeAndPrewarmFromCache(appContext)
            }
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val spotlight = TmdbRepository.tmdbTrendingSpotlight.value
            val candidates = MediaContentRepository.mediaCatalog.value
                .filter {
                    it.published && !it.isAdultContent && !it.isAdult && !it.isSportsCategory &&
                        (it.posterUrl.startsWith("http", true) || it.backdropUrl.startsWith("http", true))
                }
                .sortedByDescending { item -> TmdbRepository.tmdbLatestAndTrendingBoost(item, spotlight) }
                .distinctBy { it.id }
                .take(10)
            if (candidates.isEmpty()) return

            val featured = candidates.first()
            val playIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_LAUNCH_MEDIA_ID, featured.id)
            }
            val playPendingIntent = PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID_POSTER_GRID_SHOWCASE,
                playIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val downloadIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DOWNLOAD_MEDIA_ID, featured.id)
            }
            val downloadPendingIntent = PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID_POSTER_GRID_SHOWCASE + 1,
                downloadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            notificationScope.launch {
                val downloadedPosters = mutableListOf<Bitmap?>()
                if (com.example.ads.NeliAdManager.isDeviceOnline(appContext)) {
                    for (item in candidates.take(10)) {
                        val url = item.posterUrl.ifBlank { item.backdropUrl }
                        val bmp = if (url.startsWith("http", true)) {
                            runCatching { downloadBitmap(url) }.getOrNull()
                        } else null
                        downloadedPosters.add(bmp)
                    }
                }
                val appLogo = loadAppLogoBitmap(appContext)
                val gridBanner = renderPosterShowcaseGridBitmap(
                    posters = downloadedPosters,
                    titles = candidates.map { it.title },
                    fallbackLogo = appLogo
                )
                val soundEnabled = NeliWatchProgressManager.preferences.value.notificationSoundEnabled
                val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

                val builder = NotificationCompat.Builder(appContext, DAILY_NOTIFICATION_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_neli_notification)
                    .setColor(0xFFFF2E93.toInt())
                    .setLargeIcon(appLogo)
                    .setContentTitle("NeliPlay • Free Movies & Series")
                    .setContentText("Trending now: ${featured.title} & more — tap Play or Download")
                    .setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(gridBanner)
                            .bigLargeIcon(appLogo)
                            .setBigContentTitle("NeliPlay • Free Movies & Series")
                            .setSummaryText("Tap Play to watch ${featured.title} or Download in background")
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setContentIntent(playPendingIntent)
                    .addAction(android.R.drawable.ic_media_play, "Play", playPendingIntent)
                    .addAction(android.R.drawable.stat_sys_download, "Download", downloadPendingIntent)

                if (soundEnabled) {
                    builder
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setSound(defaultSoundUri)
                } else {
                    builder.setSilent(true)
                }

                if (canPostNotifications(appContext)) {
                    nm.notify(NOTIFICATION_ID_POSTER_GRID_SHOWCASE, builder.build())
                }
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Renders a crisp MovieBox-style 2x5 poster showcase grid (1000x520) with rounded poster cards
     * and a dark "More >" overlay on the 10th poster tile.
     */
    private fun renderPosterShowcaseGridBitmap(
        posters: List<Bitmap?>,
        titles: List<String>,
        fallbackLogo: Bitmap
    ): Bitmap {
        val width = 1000
        val height = 520
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(16, 17, 24))

        val cols = 5
        val rows = 2
        val outerPad = 18f
        val gap = 12f
        val tileW = (width - outerPad * 2 - gap * (cols - 1)) / cols
        val tileH = (height - outerPad * 2 - gap * (rows - 1)) / rows
        val radius = 16f

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 30, 42) }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.argb(45, 255, 255, 255)
        }

        for (i in 0 until 10) {
            val row = i / cols
            val col = i % cols
            val left = outerPad + col * (tileW + gap)
            val top = outerPad + row * (tileH + gap)
            val right = left + tileW
            val bottom = top + tileH
            val tileRect = RectF(left, top, right, bottom)

            canvas.save()
            val clipPath = android.graphics.Path().apply {
                addRoundRect(tileRect, radius, radius, android.graphics.Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
            canvas.drawRect(tileRect, cardBgPaint)

            val bmp = posters.getOrNull(i) ?: fallbackLogo
            val dst = computeCenterFitRect(
                srcW = bmp.width,
                srcH = bmp.height,
                boxLeft = left.toInt(),
                boxTop = top.toInt(),
                boxRight = right.toInt(),
                boxBottom = bottom.toInt(),
                crop = posters.getOrNull(i) != null
            )
            canvas.drawBitmap(bmp, null, dst, bmpPaint)

            if (i == 9) {
                // "More >" overlay on the 10th poster tile (matching the reference screenshot)
                val moreScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 8, 9, 14) }
                canvas.drawRect(tileRect, moreScrim)
                val moreTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 30f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("More >", left + tileW / 2f, top + tileH / 2f + 10f, moreTextPaint)
            } else if (posters.getOrNull(i) == null) {
                val labelScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(165, 8, 9, 14) }
                canvas.drawRect(RectF(left, bottom - 48f, right, bottom), labelScrim)
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 18f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(
                    titles.getOrNull(i)?.take(12).orEmpty(),
                    left + tileW / 2f,
                    bottom - 18f,
                    titlePaint
                )
            }
            canvas.restore()
            canvas.drawRoundRect(tileRect, radius, radius, borderPaint)
        }
        return out
    }

    /**
     * Drawable resource ID of the official NeliPlay app logo used for notifications.
     */
    val adminNotificationAppLogoResId: Int = R.mipmap.ic_launcher

    /**
     * Loads the real NeliPlay launcher app logo bitmap (`R.mipmap.ic_launcher`, falling back to `R.drawable.neli_logo`)
     * so every notification header and large icon matches the exact installed app icon.
     */
    fun loadAppLogoBitmap(context: Context): Bitmap {
        val drawable = try {
            androidx.core.content.ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?: androidx.core.content.ContextCompat.getDrawable(context, R.drawable.neli_logo)
        } catch (_: Throwable) {
            null
        }
        if (drawable != null) {
            val size = 192
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            return bmp
        }
        val decoded = try {
            BitmapFactory.decodeResource(context.resources, R.drawable.neli_logo)
                ?: BitmapFactory.decodeResource(context.resources, R.drawable.img_nelitv_app_logo_1790873809763)
        } catch (_: Exception) {
            null
        }
        if (decoded != null && decoded.width > 0 && decoded.height > 0) {
            return decoded
        }
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        return bmp
    }

    /**
     * Checks both Android 13+ runtime POST_NOTIFICATIONS permission and system notification channel enablement.
     */
    fun canPostNotifications(context: Context): Boolean {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null && !nm.areNotificationsEnabled()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        } catch (_: Throwable) {
            true
        }
    }

    /**
     * Sends a cleanly styled Android system notification for Admin Broadcasts.
     * - Uses monochrome [R.drawable.ic_neli_notification] tinted in NeliPlay Pink (#FF2E93).
     * - Uses clean, fully readable [NotificationCompat.BigTextStyle] for text announcements
     *   (and rich [NotificationCompat.BigPictureStyle] when an optional image URL is provided).
     * - Returns `true` if posted to the system tray, `false` if blocked by missing permission.
     */
    fun sendAdminBroadcastNotification(
        context: Context,
        smsMessage: String,
        title: String = "Taarifa Muhimu • NeliPlay",
        categoryLabel: String = "NELIPLAY • TAARIFA",
        imageUrl: String = ""
    ): Boolean {
        val cleanMsg = smsMessage.trim()
        if (cleanMsg.isBlank()) return false
        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)
        if (!canPostNotifications(appContext)) return false

        val cleanTitle = title.trim().ifBlank { "Taarifa Muhimu • NeliPlay" }
        val cleanBadge = categoryLabel.trim().ifBlank { "NELIPLAY • TAARIFA" }
        val appLogoBitmap = loadAppLogoBitmap(appContext)

        if (imageUrl.startsWith("http", ignoreCase = true)) {
            postRichMediaNotification(
                context = appContext,
                notificationId = NOTIFICATION_ID_ADMIN_SMS,
                title = cleanTitle,
                message = cleanMsg,
                badgeLabel = cleanBadge,
                subtitleLabel = cleanMsg,
                primaryImageUrl = imageUrl,
                backdropImageUrl = imageUrl,
                primaryColorHex = 0xFF070B18.toInt(),
                secondaryColorHex = 0xFF151E3A.toInt(),
                accentColorHex = 0xFFFF2E93.toInt(),
                isChannelLogo = false,
                launchMediaId = null,
                launchChannelId = null,
                localLogoBitmap = appLogoBitmap
            )
            return true
        }

        return try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            NeliWatchProgressManager.initialize(appContext)
            val soundEnabled = NeliWatchProgressManager.preferences.value.notificationSoundEnabled
            val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID_ADMIN_SMS,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val largeIcon = renderNotificationIconBitmap(
                sourceBitmap = appLogoBitmap,
                title = cleanTitle,
                primaryColorHex = 0xFF0B1226.toInt(),
                secondaryColorHex = 0xFF1A1030.toInt(),
                accentColorHex = 0xFFFF7A1A.toInt(),
                isChannelLogo = true
            )

            val builder = NotificationCompat.Builder(appContext, DAILY_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_neli_notification)
                .setColor(0xFFFF2E93.toInt())
                .setLargeIcon(largeIcon)
                .setContentTitle(cleanTitle)
                .setContentText(cleanMsg)
                .setSubText(cleanBadge)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle(cleanTitle)
                        .bigText(cleanMsg)
                        .setSummaryText(cleanBadge)
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .addAction(android.R.drawable.ic_menu_view, "Fungua NeliPlay", pendingIntent)

            if (soundEnabled) {
                builder
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setSound(defaultSoundUri)
                    .setVibrate(longArrayOf(0L, 220L, 120L, 220L))
            } else {
                builder.setSilent(true)
            }

            nm.notify(NOTIFICATION_ID_ADMIN_SMS, builder.build())
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun postRichMediaNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        badgeLabel: String,
        subtitleLabel: String,
        primaryImageUrl: String,
        backdropImageUrl: String,
        primaryColorHex: Int,
        secondaryColorHex: Int,
        accentColorHex: Int,
        isChannelLogo: Boolean,
        launchMediaId: String?,
        launchChannelId: String?,
        localLogoBitmap: Bitmap? = null
    ) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            NeliWatchProgressManager.initialize(context)
            val soundEnabled = NeliWatchProgressManager.preferences.value.notificationSoundEnabled
            val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (!launchChannelId.isNullOrBlank()) {
                    putExtra(MainActivity.EXTRA_LAUNCH_CHANNEL_ID, launchChannelId)
                }
                if (!launchMediaId.isNullOrBlank()) {
                    putExtra(MainActivity.EXTRA_LAUNCH_MEDIA_ID, launchMediaId)
                }
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val downloadPendingIntent = if (!launchMediaId.isNullOrBlank()) {
                val dlIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_DOWNLOAD_MEDIA_ID, launchMediaId)
                }
                PendingIntent.getActivity(
                    context,
                    notificationId + 10_000,
                    dlIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else null

            fun emitNotification(primaryBmp: Bitmap?, backdropBmp: Bitmap?) {
                val safePrimary = primaryBmp ?: localLogoBitmap ?: loadAppLogoBitmap(context)
                val safeBackdrop = backdropBmp ?: safePrimary

                val largeIcon = renderNotificationIconBitmap(
                    sourceBitmap = safePrimary,
                    title = title,
                    primaryColorHex = primaryColorHex,
                    secondaryColorHex = secondaryColorHex,
                    accentColorHex = accentColorHex,
                    isChannelLogo = isChannelLogo
                )
                val bigBanner = renderNotificationBannerBitmap(
                    logoOrPosterBitmap = safePrimary,
                    backdropBitmap = safeBackdrop,
                    title = title,
                    badgeLabel = badgeLabel,
                    subtitleLabel = subtitleLabel,
                    primaryColorHex = primaryColorHex,
                    secondaryColorHex = secondaryColorHex,
                    accentColorHex = accentColorHex,
                    isChannelLogo = isChannelLogo
                )

                val builder = NotificationCompat.Builder(context, DAILY_NOTIFICATION_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_neli_notification)
                    .setColor(0xFFFF2E93.toInt())
                    .setContentTitle(title)
                    .setContentText(message)
                    .setSubText(badgeLabel)
                    .setLargeIcon(largeIcon)
                    .setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bigBanner)
                            .bigLargeIcon(largeIcon)
                            .setBigContentTitle(title)
                            .setSummaryText(message)
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .addAction(android.R.drawable.ic_media_play, "Watch Now", pendingIntent)
                    .apply {
                        if (downloadPendingIntent != null) {
                            addAction(android.R.drawable.stat_sys_download, "Download", downloadPendingIntent)
                        }
                    }
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)

                if (soundEnabled) {
                    builder
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setSound(defaultSoundUri)
                        .setVibrate(longArrayOf(0L, 220L, 120L, 220L))
                } else {
                    builder.setSilent(true)
                }

                if (canPostNotifications(context)) {
                    nm.notify(notificationId, builder.build())
                }
            }

            val isOnlineNow = com.example.ads.NeliAdManager.isDeviceOnline(context)
            val hasRemoteArtwork = isOnlineNow && (
                primaryImageUrl.startsWith("http", ignoreCase = true) ||
                    backdropImageUrl.startsWith("http", ignoreCase = true) ||
                    !launchMediaId.isNullOrBlank()
                )

            if (!hasRemoteArtwork) {
                emitNotification(localLogoBitmap, localLogoBitmap)
            } else {
                // Download the REAL movie poster / channel logo FIRST so the user NEVER sees a poster-less notification!
                notificationScope.launch {
                    var resolvedPrimaryBmp: Bitmap? = null
                    var resolvedBackdropBmp: Bitmap? = null
                    try {
                        var resolvedPrimaryUrl = primaryImageUrl
                        var resolvedBackdropUrl = backdropImageUrl

                        if (!launchMediaId.isNullOrBlank()) {
                            MediaContentRepository.getMediaById(launchMediaId)?.let { media ->
                                if (!resolvedPrimaryUrl.startsWith("http", ignoreCase = true)) {
                                    resolvedPrimaryUrl = MediaContentRepository.resolveGuaranteedMediaImageUrl(
                                        media.posterUrl,
                                        media.backdropUrl,
                                        media.streamUrl
                                    )
                                }
                                if (!resolvedPrimaryUrl.startsWith("http", ignoreCase = true) &&
                                    com.example.ads.NeliAdManager.isDeviceOnline(context)
                                ) {
                                    val enriched = TmdbRepository.enrichMediaContent(media)
                                    resolvedPrimaryUrl = enriched.posterUrl.ifBlank { enriched.backdropUrl }
                                    resolvedBackdropUrl = enriched.backdropUrl.ifBlank { resolvedPrimaryUrl }
                                }
                            }
                        }

                        if (resolvedPrimaryUrl.startsWith("http", ignoreCase = true)) {
                            resolvedPrimaryBmp = downloadBitmap(resolvedPrimaryUrl)
                        }
                        if (resolvedPrimaryBmp == null && resolvedBackdropUrl.startsWith("http", ignoreCase = true)) {
                            resolvedPrimaryBmp = downloadBitmap(resolvedBackdropUrl)
                        }
                        if (resolvedBackdropUrl.startsWith("http", ignoreCase = true) && resolvedBackdropUrl != resolvedPrimaryUrl) {
                            resolvedBackdropBmp = downloadBitmap(resolvedBackdropUrl) ?: resolvedPrimaryBmp
                        } else {
                            resolvedBackdropBmp = resolvedPrimaryBmp
                        }
                    } catch (_: Exception) {
                    }

                    emitNotification(resolvedPrimaryBmp, resolvedBackdropBmp)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun downloadBitmap(urlStr: String): Bitmap? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 7000
                requestMethod = "GET"
                doInput = true
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Renders a crisp 192x192 square LargeIcon featuring either the downloaded Channel Logo / TMDB Movie Poster
     * or a stylized monogram badge.
     */
    fun renderNotificationIconBitmap(
        sourceBitmap: Bitmap?,
        title: String,
        primaryColorHex: Int,
        secondaryColorHex: Int,
        accentColorHex: Int,
        isChannelLogo: Boolean
    ): Bitmap {
        val size = 192
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                primaryColorHex, secondaryColorHex, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 32f, 32f, bgPaint)

        if (sourceBitmap != null) {
            val pad = if (isChannelLogo) 18 else 0
            val dst = computeCenterFitRect(
                srcW = sourceBitmap.width,
                srcH = sourceBitmap.height,
                boxLeft = pad,
                boxTop = pad,
                boxRight = size - pad,
                boxBottom = size - pad,
                crop = !isChannelLogo
            )
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(sourceBitmap, null, dst, bmpPaint)
        } else {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 48f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val cleanInitials = title.replace(Regex("[^A-Za-z0-9 ]"), "").trim().take(4).uppercase()
            canvas.drawText(cleanInitials.ifEmpty { "NELI" }, size / 2f, size / 2f + 16f, textPaint)
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = accentColorHex
        }
        canvas.drawRoundRect(RectF(2f, 2f, size - 2f, size - 2f), 32f, 32f, borderPaint)
        return out
    }

    /**
     * Renders a 960x480 widescreen BigPicture notification banner containing:
     * - For Movies/Series: The TMDB Backdrop + TMDB Poster card on the left + Title/Genre/Rating on the right.
     * - For Live TV (Azam Sports 1, Sinema Zetu, Azam Two, Crown TV, Wasafi TV, ZBC2):
     *   The official Channel Logo prominently displayed on a broadcast stage with LIVE badge and channel details.
     */
    fun renderNotificationBannerBitmap(
        logoOrPosterBitmap: Bitmap?,
        backdropBitmap: Bitmap?,
        title: String,
        badgeLabel: String,
        subtitleLabel: String,
        primaryColorHex: Int,
        secondaryColorHex: Int,
        accentColorHex: Int,
        isChannelLogo: Boolean
    ): Bitmap {
        val width = 960
        val height = 480
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                primaryColorHex, secondaryColorHex, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // If Movie/Series has a TMDB backdrop, draw it across the background with a dark cinema scrim
        if (!isChannelLogo && backdropBitmap != null) {
            val bgRect = computeCenterFitRect(
                srcW = backdropBitmap.width,
                srcH = backdropBitmap.height,
                boxLeft = 0,
                boxTop = 0,
                boxRight = width,
                boxBottom = height,
                crop = true
            )
            canvas.drawBitmap(backdropBitmap, null, bgRect, bmpPaint)
            val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), 0f,
                    Color.argb(235, 9, 10, 15),
                    Color.argb(175, 9, 10, 15),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
        }

        // Left visual stage for Channel Logo or TMDB Movie Poster
        val cardLeft = 40f
        val cardTop = 44f
        val cardRight = if (isChannelLogo) 360f else 310f
        val cardBottom = height - 44f
        val stagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 12, 16, 28)
        }
        canvas.drawRoundRect(RectF(cardLeft, cardTop, cardRight, cardBottom), 28f, 28f, stagePaint)

        if (logoOrPosterBitmap != null) {
            val innerPad = if (isChannelLogo) 24 else 8
            val dstRect = computeCenterFitRect(
                srcW = logoOrPosterBitmap.width,
                srcH = logoOrPosterBitmap.height,
                boxLeft = (cardLeft + innerPad).toInt(),
                boxTop = (cardTop + innerPad).toInt(),
                boxRight = (cardRight - innerPad).toInt(),
                boxBottom = (cardBottom - innerPad).toInt(),
                crop = !isChannelLogo
            )
            canvas.drawBitmap(logoOrPosterBitmap, null, dstRect, bmpPaint)
        }

        val stageBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = accentColorHex
        }
        canvas.drawRoundRect(RectF(cardLeft, cardTop, cardRight, cardBottom), 28f, 28f, stageBorder)

        // Right side text details — Pink & Orange NeliPlay cinema palette with clean multi-line wrapping
        val textStartX = cardRight + 36f
        val maxTextWidth = (width - textStartX - 36f).coerceAtLeast(240f)
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                textStartX, 74f, textStartX + 380f, 120f,
                0xFFFF2E93.toInt(), 0xFFFF7A1A.toInt(), Shader.TileMode.CLAMP
            )
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cleanBadge = badgeLabel.take(30)
        val badgeW = (badgeTextPaint.measureText(cleanBadge) + 36f).coerceAtMost(maxTextWidth)
        canvas.drawRoundRect(RectF(textStartX, 74f, textStartX + badgeW, 118f), 14f, 14f, pillPaint)
        canvas.drawText(cleanBadge, textStartX + 18f, 104f, badgeTextPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cleanTitle = title.replace(Regex("^[^A-Za-z0-9]+"), "").trim()
        val titleLines = wrapNotificationLines(cleanTitle, titlePaint, maxTextWidth, maxLines = 2)
        var cursorY = 176f
        for (line in titleLines) {
            canvas.drawText(line, textStartX, cursorY, titlePaint)
            cursorY += 44f
        }

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 179, 107)
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val subLines = wrapNotificationLines(subtitleLabel, subPaint, maxTextWidth, maxLines = 2)
        cursorY += 8f
        for (line in subLines) {
            canvas.drawText(line, textStartX, cursorY, subPaint)
            cursorY += 32f
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("NeliPlay • Tap to Watch in HD", textStartX, height - 54f, footerPaint)

        return out
    }

    private fun wrapNotificationLines(
        text: String,
        paint: Paint,
        maxWidth: Float,
        maxLines: Int
    ): List<String> {
        val clean = text.replace("\n", " ").trim()
        if (clean.isBlank()) return emptyList()
        val words = clean.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current)
                    if (lines.size >= maxLines) break
                }
                current = word
            }
        }
        if (lines.size < maxLines && current.isNotEmpty()) {
            lines.add(current)
        }
        if (lines.isNotEmpty() && lines.size == maxLines) {
            var last = lines.last()
            while (last.length > 3 && paint.measureText(last) > maxWidth) {
                last = last.dropLast(2).trimEnd() + "…"
            }
            lines[lines.lastIndex] = last
        }
        return lines
    }

    private fun computeCenterFitRect(
        srcW: Int,
        srcH: Int,
        boxLeft: Int,
        boxTop: Int,
        boxRight: Int,
        boxBottom: Int,
        crop: Boolean
    ): Rect {
        val boxW = (boxRight - boxLeft).coerceAtLeast(1)
        val boxH = (boxBottom - boxTop).coerceAtLeast(1)
        if (srcW <= 0 || srcH <= 0) return Rect(boxLeft, boxTop, boxRight, boxBottom)

        val scale = if (crop) {
            maxOf(boxW.toFloat() / srcW.toFloat(), boxH.toFloat() / srcH.toFloat())
        } else {
            minOf(boxW.toFloat() / srcW.toFloat(), boxH.toFloat() / srcH.toFloat())
        }
        val drawW = (srcW * scale).toInt().coerceAtMost(boxW)
        val drawH = (srcH * scale).toInt().coerceAtMost(boxH)
        val left = boxLeft + (boxW - drawW) / 2
        val top = boxTop + (boxH - drawH) / 2
        return Rect(left, top, left + drawW, top + drawH)
    }

    /**
     * Ensures a dedicated high-priority Alarm notification channel with alarm sound + vibration
     * so user-requested match reminders ring loudly and open straight into the match channel.
     */
    private fun ensureMatchAlarmNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(MATCH_ALARM_CHANNEL_ID) != null) return
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(
            MATCH_ALARM_CHANNEL_ID,
            MATCH_ALARM_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Rings at exact kickoff date & time for matches you set reminders on"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 450, 200, 450, 200, 600)
            setSound(alarmSound, audioAttrs)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * Schedules a 1-time exact date & time kickoff alarm (East Africa Time) for the match.
     * Because it uses the exact kickoff epoch timestamp, it NEVER repeats on another day.
     */
    fun scheduleMatchReminderAlert(
        context: Context,
        matchItem: com.example.data.LiveMatchScheduleItem
    ) {
        val appContext = context.applicationContext
        runCatching {
            val nowMs = System.currentTimeMillis()
            if (nowMs >= matchItem.endEpochMs) return
            val triggerAtMs = maxOf(matchItem.kickoffEpochMs, nowMs + 1_500L)
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val requestCode = buildMatchAlertRequestCode(matchItem.id)
            val intent = Intent(appContext, DailyNotificationReceiver::class.java).apply {
                action = ACTION_LIVE_MATCH_ALERT
                putExtra(EXTRA_MATCH_ID, matchItem.id)
                putExtra(EXTRA_MATCH_TITLE, matchItem.matchTitle)
                putExtra(EXTRA_MATCH_LEAGUE, matchItem.leagueLabel)
                putExtra(EXTRA_MATCH_CHANNEL_NAME, matchItem.channelName)
                putExtra(EXTRA_MATCH_CHANNEL_ID, matchItem.channelId.ifBlank { matchItem.channelName })
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val launchChannelKey = matchItem.channelId.ifBlank { matchItem.channelName }
            val showIntent = PendingIntent.getActivity(
                appContext,
                requestCode + 30_000,
                Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_LAUNCH_CHANNEL_ID, launchChannelKey)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAtMs, showIntent),
                    pendingIntent
                )
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMs,
                    pendingIntent
                )
            }
        }
    }

    /**
     * Cancels a previously scheduled match kickoff alarm.
     */
    fun cancelMatchReminderAlert(context: Context, matchId: String) {
        val appContext = context.applicationContext
        runCatching {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val requestCode = buildMatchAlertRequestCode(matchId)
            val intent = Intent(appContext, DailyNotificationReceiver::class.java).apply {
                action = ACTION_LIVE_MATCH_ALERT
            }
            val pendingIntent = PendingIntent.getBroadcast(
                appContext,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
    }

    /**
     * Fires the exact-time Live Match Kickoff Alarm: plays alarm ringtone + vibration,
     * posts a full-screen high-priority alert, and opens the specific channel in NeliPlay.
     */
    fun dispatchLiveMatchAlertNotification(
        context: Context,
        matchId: String,
        matchTitle: String,
        leagueLabel: String,
        channelName: String,
        channelId: String,
        onComplete: () -> Unit = {}
    ) {
        val appContext = context.applicationContext
        notificationScope.launch {
            try {
                ensureMatchAlarmNotificationChannel(appContext)
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val notifId = buildMatchAlertRequestCode(matchId)
                val cleanTitle = matchTitle.ifBlank { "Live Match Starting Now" }
                val cleanChannel = channelName.ifBlank { "Live Sports" }
                val launchKey = channelId.ifBlank { cleanChannel }

                val openIntent = Intent(appContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_LAUNCH_CHANNEL_ID, launchKey)
                }
                val openPendingIntent = PendingIntent.getActivity(
                    appContext,
                    notifId,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

                val builder = NotificationCompat.Builder(appContext, MATCH_ALARM_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_neli_notification)
                    .setColor(0xFFFF2A85.toInt())
                    .setContentTitle("KICKOFF NOW: $cleanTitle")
                    .setContentText("Live on $cleanChannel • Tap to watch now")
                    .setStyle(
                        NotificationCompat.BigTextStyle()
                            .bigText("$cleanTitle is LIVE NOW on $cleanChannel (${leagueLabel.ifBlank { "LIVE MATCH" }}). Tap Watch to open the channel immediately.")
                    )
                    .setSubText(leagueLabel.ifBlank { "LIVE MATCH" })
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setSound(alarmSound)
                    .setVibrate(longArrayOf(0, 450, 200, 450, 200, 600))
                    .setAutoCancel(true)
                    .setContentIntent(openPendingIntent)
                    .setFullScreenIntent(openPendingIntent, true)
                    .addAction(android.R.drawable.ic_media_play, "Watch $cleanChannel", openPendingIntent)

                nm?.notify(notifId, builder.build())

                // Automatically open the specific channel when Android permits activity launch
                runCatching {
                    appContext.startActivity(openIntent)
                }
            } catch (_: Exception) {
            } finally {
                onComplete()
            }
        }
    }

    private fun ensureLiveMatchBarChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(LIVE_MATCH_BAR_CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            LIVE_MATCH_BAR_CHANNEL_ID,
            LIVE_MATCH_BAR_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Dedicated live & upcoming sports match panel in the notification bar"
            enableVibration(false)
            setSound(null, null)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * Special dedicated Live & Upcoming Match Notification Bar Panel in the Android status/notification shade.
     * Shows the highest-priority Live or Upcoming match for the user's country with 1-tap "Watch Live"
     * (exact channelId) and "All Matches" actions, and automatically clears when no matches are active.
     */
    fun showOrUpdateLiveMatchNotificationBar(
        context: Context,
        activeMatches: List<com.example.data.LiveMatchScheduleItem>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val appContext = context.applicationContext
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (activeMatches.isEmpty()) {
            runCatching { nm.cancel(NOTIFICATION_ID_LIVE_MATCH_BAR) }
            return
        }
        if (!canPostNotifications(appContext)) return
        ensureLiveMatchBarChannel(appContext)

        val userCountry = runCatching { com.example.data.UserLocationManager.regionInfo.value.countryCode }.getOrDefault("")
        val allChannels = runCatching { com.example.data.ChannelRepository.getPrioritizedAllChannels() }.getOrDefault(emptyList())
        val ordered = com.example.data.NeliMatchAlertsManager.sortMatchesForUserCountry(
            matches = activeMatches,
            channels = allChannels,
            userCountryCode = userCountry,
            nowMs = nowMs
        )
        val topMatch = ordered.firstOrNull() ?: return
        val isLiveNow = com.example.data.NeliMatchAlertsManager.isMatchLiveNow(topMatch, nowMs)
        val statusText = com.example.data.NeliMatchAlertsManager.formatMatchStatusLabel(topMatch, nowMs)
        val extraCount = (ordered.size - 1).coerceAtLeast(0)
        val launchChannelKey = topMatch.channelId.ifBlank { topMatch.id }

        val watchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_LAUNCH_CHANNEL_ID, launchChannelKey)
        }
        val watchPendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID_LIVE_MATCH_BAR,
            watchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val allMatchesIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_LAUNCH_TAB, "Matches")
        }
        val allMatchesPendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID_LIVE_MATCH_BAR + 1,
            allMatchesIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isLiveNow) {
            "LIVE NOW • ${topMatch.matchTitle}"
        } else {
            "${topMatch.matchTitle} • ${topMatch.kickoffLabelEat}"
        }
        val body = buildString {
            append(topMatch.channelName)
            append(" • ")
            append(if (isLiveNow) "Watch Live Now" else statusText)
            if (extraCount > 0) append(" • +$extraCount more")
        }
        val expandedLines = ordered.take(3).joinToString("\n") { m ->
            val st = if (com.example.data.NeliMatchAlertsManager.isMatchLiveNow(m, nowMs)) "LIVE NOW" else m.kickoffLabelEat
            "• ${m.matchTitle} ($st) — ${m.channelName}"
        }

        val fallbackBmp = loadAppLogoBitmap(appContext)
        fun postBar(artBmp: Bitmap?) {
            val builder = NotificationCompat.Builder(appContext, LIVE_MATCH_BAR_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_neli_notification)
                .setColor(if (isLiveNow) 0xFFFF2A85.toInt() else 0xFFFF6D1A.toInt())
                .setContentTitle(title)
                .setContentText(body)
                .setSubText(topMatch.leagueLabel.ifBlank { "Live Matches" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedLines))
                .setLargeIcon(artBmp ?: fallbackBmp)
                .setOngoing(isLiveNow)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(if (isLiveNow) watchPendingIntent else allMatchesPendingIntent)
                .addAction(
                    android.R.drawable.ic_media_play,
                    if (isLiveNow) "Watch Live" else "Open Channel",
                    watchPendingIntent
                )
                .addAction(
                    0,
                    "All Matches (${ordered.size})",
                    allMatchesPendingIntent
                )
            runCatching {
                if (canPostNotifications(appContext)) {
                    nm.notify(NOTIFICATION_ID_LIVE_MATCH_BAR, builder.build())
                }
            }
        }

        val logoUrl = topMatch.channelLogo.ifBlank { topMatch.teamALogo }
        if (com.example.ads.NeliAdManager.isDeviceOnline(appContext) && logoUrl.startsWith("http", ignoreCase = true)) {
            notificationScope.launch {
                val bmp = runCatching { downloadBitmap(logoUrl) }.getOrNull()
                postBar(bmp)
            }
        } else {
            postBar(null)
        }
    }

    private fun buildMatchAlertRequestCode(matchId: String): Int {
        return 7000 + (matchId.hashCode() and 0x0FFF)
    }
}
