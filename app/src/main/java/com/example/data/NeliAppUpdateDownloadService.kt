package com.example.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Foreground `dataSync` service that keeps NeliPlay app update APK downloads running smoothly
 * even when the user leaves the app, and posts a high-priority install prompt notification
 * ("Install / Sanikisha") immediately once the verified APK finishes downloading.
 */
class NeliAppUpdateDownloadService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        isRunning.set(true)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val versionTag = intent?.getStringExtra(EXTRA_VERSION_TAG).orEmpty().ifBlank { "Update" }
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 1)?.coerceIn(0, 100) ?: 1
        val detail = intent?.getStringExtra(EXTRA_DETAIL_TEXT).orEmpty()

        // Always enter foreground immediately to satisfy Android 8–16 5-second FGS contract
        val notification = buildProgressNotification(
            context = this,
            versionTag = versionTag,
            progressPercent = progress,
            detailText = detail
        )
        enterForegroundSafely(notification)

        if (action == ACTION_STOP_UPDATE_DOWNLOAD) {
            isRunning.set(false)
            releaseLocks()
            stopForegroundSafely()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        isRunning.set(true)
        acquireLocks()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning.set(false)
        releaseLocks()
        super.onDestroy()
    }

    private fun enterForegroundSafely(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PROGRESS_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(PROGRESS_NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock?.isHeld != true) {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Nelitv:AppUpdateDownloadLock"
                )?.apply {
                    setReferenceCounted(false)
                    acquire(15 * 60 * 1000L)
                }
            }
        } catch (_: Throwable) {
        }
        try {
            if (wifiLock?.isHeld != true) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "Nelitv:AppUpdateWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun stopForegroundSafely() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val CHANNEL_PROGRESS = "neli_app_update_progress"
        const val CHANNEL_READY = "neli_app_update_ready"
        const val PROGRESS_NOTIFICATION_ID = 7901
        const val READY_NOTIFICATION_ID = 7902

        const val ACTION_START_UPDATE_DOWNLOAD = "com.nelitv.app.ACTION_START_UPDATE_DOWNLOAD"
        const val ACTION_STOP_UPDATE_DOWNLOAD = "com.nelitv.app.ACTION_STOP_UPDATE_DOWNLOAD"
        const val EXTRA_VERSION_TAG = "extra_update_version_tag"
        const val EXTRA_PROGRESS = "extra_update_progress"
        const val EXTRA_DETAIL_TEXT = "extra_update_detail_text"

        private val isRunning = AtomicBoolean(false)
        private val lastNotificationUpdateMs = AtomicLong(0L)

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                val progressChannel = NotificationChannel(
                    CHANNEL_PROGRESS,
                    "App Update Download",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows background download progress for NeliPlay updates"
                    setShowBadge(false)
                }
                val readyChannel = NotificationChannel(
                    CHANNEL_READY,
                    "App Update Ready to Install",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Prompts you to install NeliPlay as soon as a new update finishes downloading"
                    enableVibration(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(progressChannel)
                nm.createNotificationChannel(readyChannel)
            } catch (_: Throwable) {
            }
        }

        fun startDownloading(
            context: Context,
            versionTag: String,
            progressPercent: Int = 1,
            detailText: String = "Downloading in background..."
        ) {
            val appCtx = context.applicationContext ?: context
            ensureChannels(appCtx)
            cancelReadyNotification(appCtx)
            lastNotificationUpdateMs.set(System.currentTimeMillis())

            val intent = Intent(appCtx, NeliAppUpdateDownloadService::class.java).apply {
                action = ACTION_START_UPDATE_DOWNLOAD
                putExtra(EXTRA_VERSION_TAG, versionTag)
                putExtra(EXTRA_PROGRESS, progressPercent.coerceIn(0, 100))
                putExtra(EXTRA_DETAIL_TEXT, detailText)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            } catch (_: Throwable) {
                // Fallback to regular notification if Android restricts FGS launch in edge states
                notifyProgressDirectly(appCtx, versionTag, progressPercent, detailText)
            }
        }

        fun updateProgress(
            context: Context,
            versionTag: String,
            progressPercent: Int,
            detailText: String
        ) {
            val now = System.currentTimeMillis()
            val prev = lastNotificationUpdateMs.get()
            if (progressPercent < 100 && now - prev < 600L) return
            if (!lastNotificationUpdateMs.compareAndSet(prev, now)) return

            val appCtx = context.applicationContext ?: context
            notifyProgressDirectly(appCtx, versionTag, progressPercent, detailText)
        }

        private fun notifyProgressDirectly(
            context: Context,
            versionTag: String,
            progressPercent: Int,
            detailText: String
        ) {
            try {
                ensureChannels(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                nm.notify(
                    PROGRESS_NOTIFICATION_ID,
                    buildProgressNotification(context, versionTag, progressPercent, detailText)
                )
            } catch (_: Throwable) {
            }
        }

        fun stopDownloading(context: Context) {
            val appCtx = context.applicationContext ?: context
            try {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(PROGRESS_NOTIFICATION_ID)
            } catch (_: Throwable) {
            }
            if (!isRunning.get()) return
            try {
                val stopIntent = Intent(appCtx, NeliAppUpdateDownloadService::class.java).apply {
                    action = ACTION_STOP_UPDATE_DOWNLOAD
                }
                appCtx.startService(stopIntent)
            } catch (_: Throwable) {
                try {
                    appCtx.stopService(Intent(appCtx, NeliAppUpdateDownloadService::class.java))
                } catch (_: Throwable) {
                }
            }
        }

        /**
         * Posts a high-priority heads-up notification whenever the APK finishes downloading
         * while the user is outside NeliPlay, so they are immediately prompted to install
         * ("Sanikisha") with a single tap.
         */
        fun showInstallReadyNotification(context: Context, versionTag: String) {
            val appCtx = context.applicationContext ?: context
            ensureChannels(appCtx)
            try {
                val installLaunchIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(MainActivity.EXTRA_INSTALL_DOWNLOADED_UPDATE, true)
                    putExtra(EXTRA_VERSION_TAG, versionTag)
                }
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                val contentPendingIntent = PendingIntent.getActivity(
                    appCtx,
                    READY_NOTIFICATION_ID,
                    installLaunchIntent,
                    pendingFlags
                )

                val cleanTag = versionTag.trim().ifBlank { "New Version" }
                val notification = NotificationCompat.Builder(appCtx, CHANNEL_READY)
                    .setSmallIcon(com.example.R.drawable.ic_neli_notification)
                    .setContentTitle("NeliPlay $cleanTag Ready to Install")
                    .setContentText("Download complete! Tap to install (Sanikisha) and continue using NeliPlay.")
                    .setStyle(
                        NotificationCompat.BigTextStyle().bigText(
                            "NeliPlay $cleanTag has finished downloading. Tap Install (Sanikisha) now to update the app. The APK file will be deleted automatically after installation to save storage."
                        )
                    )
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .setOngoing(false)
                    .setContentIntent(contentPendingIntent)
                    .setFullScreenIntent(contentPendingIntent, true)
                    .addAction(
                        com.example.R.drawable.ic_neli_notification,
                        "Install / Sanikisha",
                        contentPendingIntent
                    )
                    .build()

                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(READY_NOTIFICATION_ID, notification)
            } catch (_: Throwable) {
            }
        }

        fun cancelReadyNotification(context: Context) {
            try {
                val nm = context.applicationContext?.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(READY_NOTIFICATION_ID)
            } catch (_: Throwable) {
            }
        }

        fun cancelAllUpdateNotifications(context: Context) {
            try {
                val nm = context.applicationContext?.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(PROGRESS_NOTIFICATION_ID)
                nm?.cancel(READY_NOTIFICATION_ID)
            } catch (_: Throwable) {
            }
        }

        private fun buildProgressNotification(
            context: Context,
            versionTag: String,
            progressPercent: Int,
            detailText: String
        ): Notification {
            ensureChannels(context)
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val contentIntent = PendingIntent.getActivity(
                context,
                PROGRESS_NOTIFICATION_ID,
                openAppIntent,
                pendingFlags
            )
            val cleanTag = versionTag.trim().ifBlank { "Update" }
            val body = detailText.ifBlank { "Downloading in background ($progressPercent%)..." }
            return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(com.example.R.drawable.ic_neli_notification)
                .setContentTitle("Downloading NeliPlay $cleanTag ($progressPercent%)")
                .setContentText(body)
                .setProgress(100, progressPercent.coerceIn(0, 100), progressPercent <= 1)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(contentIntent)
                .build()
        }
    }
}
