package com.example.celebration

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.MediaContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL

/**
 * NELIPLAY LARGE LOCK-SCREEN CELEBRATION NOTIFICATION MANAGER (Android Mobile)
 *
 * Uses strictly supported Android APIs:
 * - High-importance NotificationChannel with VISIBILITY_PUBLIC (respects OS lock-screen privacy & DND)
 * - Checks Android 13+ POST_NOTIFICATIONS runtime permission cleanly (never bypasses OS security)
 * - Renders a high-resolution 1200x640 expanded celebration artwork card containing:
 *   * Exact official NeliPlay N logo (with seasonal holiday decorations)
 *   * "NeliPlay • Special Celebration" badge
 *   * Holiday-specific festive lighting & decorations (unique per occasion)
 *   * Personalized holiday greeting (e.g. "MERRY CHRISTMAS, BAYNITH!")
 *   * Real NeliPlay recommended movie poster + title + "FREE TODAY" badge when active
 * - Provides explicit WATCH NOW (opens Movie Details directly) and OPEN NELIPLAY action buttons
 * - Never uses unauthorized full-screen intents or claims to switch on a powered-off phone.
 */
object NeliCelebrationNotificationManager {

    const val CELEBRATION_CHANNEL_ID = "neliplay_celebration_alerts_v1"
    const val CELEBRATION_CHANNEL_NAME = "NeliPlay Global Celebrations & Free Specials"
    const val NOTIFICATION_ID_CELEBRATION = 9025

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureCelebrationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CELEBRATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CELEBRATION_CHANNEL_ID,
                    CELEBRATION_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Rich holiday greetings, seasonal movie picks and temporary free celebration announcements."
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                    enableVibration(true)
                    enableLights(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun showCelebrationNotification(
        context: Context,
        deliveryKey: String,
        holidayName: String,
        themeId: CelebrationThemeId,
        greetingTitle: String,
        greetingBody: String,
        recommendedMedia: MediaContent? = null,
        overrideMediaId: String = "",
        overrideMediaTitle: String = "",
        overridePosterUrl: String = "",
        isFreeToday: Boolean = false,
        ignoreDuplicateCheck: Boolean = false
    ) {
        val appCtx = context.applicationContext
        if (!hasNotificationPermission(appCtx)) return
        if (!ignoreDuplicateCheck && deliveryKey.isNotBlank() && NeliCelebrationEngine.hasDeliveredNotification(appCtx, deliveryKey)) {
            return
        }

        ioScope.launch {
            try {
                ensureCelebrationChannel(appCtx)

                val mediaId = recommendedMedia?.id?.ifBlank { overrideMediaId } ?: overrideMediaId
                val mediaTitle = recommendedMedia?.cleanDisplayTitle?.ifBlank { overrideMediaTitle } ?: overrideMediaTitle
                val posterUrl = recommendedMedia?.posterUrl?.ifBlank { overridePosterUrl } ?: overridePosterUrl

                val posterBitmap = if (posterUrl.startsWith("http", ignoreCase = true)) {
                    downloadSmallBitmap(posterUrl)
                } else null

                val largeIconBitmap = buildSeasonalBrandIconBitmap(appCtx, themeId, 192)
                val bigPictureBitmap = buildRichCelebrationCardBitmap(
                    context = appCtx,
                    themeId = themeId,
                    holidayName = holidayName,
                    greetingTitle = greetingTitle,
                    greetingBody = greetingBody,
                    recommendedTitle = mediaTitle,
                    posterBitmap = posterBitmap,
                    isFreeToday = isFreeToday
                )

                val openAppIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val openAppPending = PendingIntent.getActivity(
                    appCtx,
                    NOTIFICATION_ID_CELEBRATION,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val watchNowIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    if (mediaId.isNotBlank()) {
                        putExtra(MainActivity.EXTRA_LAUNCH_MEDIA_ID, mediaId)
                    }
                }
                val watchNowPending = PendingIntent.getActivity(
                    appCtx,
                    NOTIFICATION_ID_CELEBRATION + 1,
                    watchNowIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val subText = if (isFreeToday) "Special Celebration • FREE TODAY" else "Special Celebration"
                val contentText = buildString {
                    append(greetingBody)
                    if (mediaTitle.isNotBlank()) {
                        append(" • Watch: ")
                        append(mediaTitle)
                    }
                }

                val builder = NotificationCompat.Builder(appCtx, CELEBRATION_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setLargeIcon(largeIconBitmap)
                    .setContentTitle(greetingTitle)
                    .setContentText(contentText)
                    .setSubText(subText)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setContentIntent(if (mediaId.isNotBlank()) watchNowPending else openAppPending)
                    .setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(bigPictureBitmap)
                            .bigLargeIcon(largeIconBitmap)
                            .setBigContentTitle(greetingTitle)
                            .setSummaryText(
                                if (mediaTitle.isNotBlank()) {
                                    "${if (isFreeToday) "FREE TODAY • " else ""}$mediaTitle — NeliPlay"
                                } else {
                                    "Every Country. Every Celebration. One NeliPlay."
                                }
                            )
                    )

                if (mediaId.isNotBlank()) {
                    builder.addAction(
                        android.R.drawable.ic_media_play,
                        if (isFreeToday) "WATCH NOW • FREE" else "WATCH NOW",
                        watchNowPending
                    )
                }
                builder.addAction(
                    android.R.drawable.ic_menu_view,
                    "OPEN NELIPLAY",
                    openAppPending
                )

                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID_CELEBRATION, builder.build())
                if (!ignoreDuplicateCheck && deliveryKey.isNotBlank()) {
                    NeliCelebrationEngine.markNotificationDelivered(appCtx, deliveryKey)
                }
            } catch (_: Exception) {
                // Fail gracefully without crashing background worker
            }
        }
    }

    /**
     * Loads the exact official NeliPlay N logo (`R.drawable.neli_brand_logo_official`) and applies
     * clean holiday accents when a seasonal theme is active, or returns the untouched original logo for DEFAULT.
     */
    fun buildSeasonalBrandIconBitmap(context: Context, themeId: CelebrationThemeId, sizePx: Int = 192): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rawLogo = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.neli_brand_logo_official)
                ?: BitmapFactory.decodeResource(context.resources, R.drawable.neli_logo)
        }.getOrNull()

        val rect = RectF(sizePx * 0.06f, sizePx * 0.08f, sizePx * 0.94f, sizePx * 0.96f)
        val clipPath = Path().apply { addRoundRect(rect, sizePx * 0.22f, sizePx * 0.22f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        if (rawLogo != null) {
            canvas.drawBitmap(rawLogo, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawColor(Color.parseColor("#0B1126"))
        }
        canvas.restore()

        if (themeId == CelebrationThemeId.DEFAULT) return out

        // Seasonal halo ring
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.045f
            color = themeId.accentHex.toInt()
        }
        canvas.drawRoundRect(rect, sizePx * 0.22f, sizePx * 0.22f, borderPaint)

        // Holiday-specific lightweight emblem on top corner (preserving the N completely!)
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (themeId) {
            CelebrationThemeId.CHRISTMAS -> {
                // Festive Santa hat tilted on top-right corner
                val hatPath = Path().apply {
                    moveTo(sizePx * 0.56f, sizePx * 0.17f)
                    quadTo(sizePx * 0.78f, sizePx * 0.0f, sizePx * 0.95f, sizePx * 0.24f)
                    lineTo(sizePx * 0.84f, sizePx * 0.28f)
                    close()
                }
                accentPaint.color = Color.parseColor("#DC2626")
                canvas.drawPath(hatPath, accentPaint)
                accentPaint.color = Color.WHITE
                canvas.drawRoundRect(RectF(sizePx * 0.52f, sizePx * 0.14f, sizePx * 0.87f, sizePx * 0.25f), 10f, 10f, accentPaint)
                canvas.drawCircle(sizePx * 0.92f, sizePx * 0.25f, sizePx * 0.065f, accentPaint)
            }
            CelebrationThemeId.EID -> {
                // Golden crescent moon in upper-left corner
                accentPaint.color = Color.parseColor("#FBBF24")
                canvas.drawCircle(sizePx * 0.22f, sizePx * 0.20f, sizePx * 0.11f, accentPaint)
                accentPaint.color = Color.parseColor("#05241C")
                canvas.drawCircle(sizePx * 0.26f, sizePx * 0.18f, sizePx * 0.09f, accentPaint)
            }
            CelebrationThemeId.NEW_YEAR -> {
                // Golden crown sparkles
                accentPaint.color = Color.parseColor("#FDE047")
                canvas.drawCircle(sizePx * 0.82f, sizePx * 0.16f, sizePx * 0.07f, accentPaint)
                canvas.drawCircle(sizePx * 0.20f, sizePx * 0.18f, sizePx * 0.05f, accentPaint)
            }
            CelebrationThemeId.TANZANIA_INDEPENDENCE -> {
                // Tanzania green-gold-blue corner ribbon
                accentPaint.color = Color.parseColor("#1EB53A")
                canvas.drawRect(sizePx * 0.08f, sizePx * 0.86f, sizePx * 0.36f, sizePx * 0.94f, accentPaint)
                accentPaint.color = Color.parseColor("#FCD116")
                canvas.drawRect(sizePx * 0.36f, sizePx * 0.86f, sizePx * 0.64f, sizePx * 0.94f, accentPaint)
                accentPaint.color = Color.parseColor("#00A3DD")
                canvas.drawRect(sizePx * 0.64f, sizePx * 0.86f, sizePx * 0.92f, sizePx * 0.94f, accentPaint)
            }
            else -> {
                accentPaint.color = themeId.secondaryHex.toInt()
                canvas.drawCircle(sizePx * 0.84f, sizePx * 0.16f, sizePx * 0.06f, accentPaint)
            }
        }
        return out
    }

    /**
     * Renders a crisp 1200x640 expanded celebration banner card for BigPictureStyle lock-screen notifications.
     */
    private fun buildRichCelebrationCardBitmap(
        context: Context,
        themeId: CelebrationThemeId,
        holidayName: String,
        greetingTitle: String,
        greetingBody: String,
        recommendedTitle: String,
        posterBitmap: Bitmap?,
        isFreeToday: Boolean
    ): Bitmap {
        val w = 1200
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // 1. Rich holiday-specific gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                themeId.bannerStartHex.toInt(),
                themeId.bannerEndHex.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // 2. Decorative glow & holiday-specific motifs (never mixing Christmas motifs into other holidays!)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = themeId.accentHex.toInt()
            alpha = 55
        }
        canvas.drawCircle(w * 0.15f, h * 0.2f, 220f, glowPaint)
        glowPaint.color = themeId.secondaryHex.toInt()
        glowPaint.alpha = 48
        canvas.drawCircle(w * 0.88f, h * 0.78f, 250f, glowPaint)

        // Subtle festive dots / snowflakes / sparkles
        val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (themeId) {
                CelebrationThemeId.CHRISTMAS -> Color.WHITE
                CelebrationThemeId.EID, CelebrationThemeId.NEW_YEAR, CelebrationThemeId.DIWALI -> Color.parseColor("#FDE047")
                else -> Color.WHITE
            }
            alpha = 110
        }
        val coords = listOf(
            80f to 60f, 260f to 90f, 480f to 50f, 700f to 85f, 920f to 55f, 1110f to 95f,
            140f to 560f, 410f to 590f, 650f to 540f, 1080f to 570f
        )
        coords.forEachIndexed { idx, (px, py) ->
            canvas.drawCircle(px, py, if (idx % 2 == 0) 6f else 3.5f, particlePaint)
        }

        // 3. Top row: Seasonal NeliPlay Logo + Brand Name + Special Celebration Pill
        val logoBmp = buildSeasonalBrandIconBitmap(context, themeId, 96)
        canvas.drawBitmap(logoBmp, 48f, 40f, Paint(Paint.ANTI_ALIAS_FLAG))

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("NeliPlay", 162f, 84f, brandPaint)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = themeId.secondaryHex.toInt()
        }
        val pillRect = RectF(162f, 98f, 470f, 134f)
        canvas.drawRoundRect(pillRect, 18f, 18f, pillPaint)
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B0F1A")
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("★  ${holidayName.uppercase()}", 180f, 124f, pillTextPaint)

        // 4. Greeting Headline & Appreciation Body (Left column if poster exists, else full width)
        val textMaxRight = if (recommendedTitle.isNotBlank()) 790f else 1140f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE047")
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        drawWrappedText(canvas, greetingTitle, 48f, 224f, textMaxRight - 48f, titlePaint, 2, 62f)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EEF2FF")
            textSize = 29f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        drawWrappedText(canvas, greetingBody, 48f, 355f, textMaxRight - 48f, bodyPaint, 3, 38f)

        // 5. Bottom CTA pill & brand tagline
        val ctaRect = RectF(48f, 505f, 410f, 578f)
        val ctaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                ctaRect.left, ctaRect.top, ctaRect.right, ctaRect.bottom,
                Color.parseColor("#FBBF24"), Color.parseColor("#F97316"), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(ctaRect, 36f, 36f, ctaPaint)
        val ctaTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B0F1A")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val ctaLabel = if (isFreeToday) "▶  WATCH FREE TODAY" else "▶  WATCH NOW"
        canvas.drawText(ctaLabel, ctaRect.centerX(), ctaRect.centerY() + 10f, ctaTextPaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 21f
        }
        canvas.drawText("Every Country. Every Celebration. One NeliPlay.", 48f, 616f, footerPaint)

        // 6. Right Movie Recommendation Card (Actual NeliPlay title + poster + FREE badge)
        if (recommendedTitle.isNotBlank()) {
            val cardRect = RectF(825f, 46f, 1152f, 596f)
            val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B30B1226")
            }
            canvas.drawRoundRect(cardRect, 26f, 26f, cardBg)
            val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = themeId.secondaryHex.toInt()
            }
            canvas.drawRoundRect(cardRect, 26f, 26f, cardBorder)

            val posterRect = RectF(848f, 68f, 1129f, 444f)
            val posterClip = Path().apply { addRoundRect(posterRect, 18f, 18f, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(posterClip)
            if (posterBitmap != null) {
                canvas.drawBitmap(posterBitmap, null, posterRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                val ph = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B") }
                canvas.drawRect(posterRect, ph)
                canvas.drawBitmap(logoBmp, posterRect.centerX() - 48f, posterRect.centerY() - 48f, Paint(Paint.ANTI_ALIAS_FLAG))
            }
            canvas.restore()

            if (isFreeToday) {
                val freeRect = RectF(862f, 82f, 1054f, 122f)
                val freeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E11D48") }
                canvas.drawRoundRect(freeRect, 14f, 14f, freeBg)
                val freeTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 22f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("FREE TODAY", freeRect.centerX(), freeRect.centerY() + 8f, freeTxt)
            }

            val recLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("SPECIAL PICK FOR YOU", 848f, 476f, recLabelPaint)

            val recTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 27f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            drawWrappedText(canvas, recommendedTitle, 848f, 514f, 282f, recTitlePaint, 2, 34f)
        }

        return bmp
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        x: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        maxLines: Int,
        lineHeight: Float
    ) {
        val words = text.trim().split(Regex("\\s+"))
        var line = ""
        var y = startY
        var lineCount = 0
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line = candidate
            } else {
                lineCount++
                if (lineCount >= maxLines) {
                    val ellipsized = if (line.length > 3) "${line.dropLast(2)}…" else line
                    canvas.drawText(ellipsized, x, y, paint)
                    return
                }
                canvas.drawText(line, x, y, paint)
                y += lineHeight
                line = word
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line, x, y, paint)
        }
    }

    private fun downloadSmallBitmap(urlStr: String): Bitmap? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "NeliPlay-Android/5.7")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { BitmapFactory.decodeStream(it) }
            } else null
        } catch (_: Exception) {
            null
        }
    }
}
