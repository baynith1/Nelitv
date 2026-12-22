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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * High-speed Foreground Service that keeps single and multi-downloads running at full speed
 * in the background and outside the app (holding CPU WakeLock + High-Perf WifiLock).
 *
 * Hardened against Android 12–16 ForegroundServiceDidNotStartInTimeException ANRs:
 * - Always enters foreground immediately on onStartCommand (even before stopSelf).
 * - Deduplicates rapid startForegroundService calls via startRequested flag.
 * - Throttles NotificationManager.notify() IPC updates to avoid Main-Thread / binder stalls.
 */
class NeliDownloadService : Service() {

    private var serviceWakeLock: PowerManager.WakeLock? = null
    private var serviceWifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        isRunning.set(true)
        startRequested.set(true)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1)?.coerceAtLeast(1) ?: 1
        val summaryTitle = intent?.getStringExtra(EXTRA_SUMMARY_TITLE)
            ?: if (activeCount > 1) "Downloading $activeCount videos in background" else "Background download active"
        val avgProgress = intent?.getIntExtra(EXTRA_AVG_PROGRESS, 1)?.coerceIn(0, 100) ?: 1

        // CRITICAL (Android 8–16): Whenever started via startForegroundService(), we MUST call
        // startForeground() immediately BEFORE any stopSelf() or lock acquisition, otherwise Android
        // triggers a fatal 5-second ForegroundServiceDidNotStartInTimeException ANR/crash.
        val notification = buildSummaryNotification(
            context = this,
            title = summaryTitle,
            activeCount = activeCount,
            avgProgress = avgProgress
        )
        enterForegroundSafely(notification)

        if (action == ACTION_STOP_FOREGROUND) {
            isRunning.set(false)
            startRequested.set(false)
            releaseLocks()
            stopForegroundSafely()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        isRunning.set(true)
        startRequested.set(true)
        acquireLocks()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning.set(false)
        startRequested.set(false)
        releaseLocks()
        super.onDestroy()
    }

    private fun enterForegroundSafely(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    SUMMARY_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(SUMMARY_NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
        }
    }

    private fun acquireLocks() {
        try {
            if (serviceWakeLock?.isHeld != true) {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                serviceWakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Nelitv:BackgroundDownloadServiceLock"
                )?.apply {
                    setReferenceCounted(false)
                    acquire(60 * 60 * 1000L)
                }
            }
        } catch (_: Throwable) {
        }

        try {
            if (serviceWifiLock?.isHeld != true) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                serviceWifiLock = wm?.createWifiLock(lockMode, "Nelitv:BackgroundWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseLocks() {
        try {
            if (serviceWakeLock?.isHeld == true) {
                serviceWakeLock?.release()
            }
        } catch (_: Throwable) {
        }
        serviceWakeLock = null

        try {
            if (serviceWifiLock?.isHeld == true) {
                serviceWifiLock?.release()
            }
        } catch (_: Throwable) {
        }
        serviceWifiLock = null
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
        private const val SUMMARY_CHANNEL_ID = "neli_multi_download_service_channel"
        private const val SUMMARY_CHANNEL_NAME = "Nelitv Background Downloads"
        private const val SUMMARY_NOTIFICATION_ID = 9901
        private const val MIN_NOTIFY_INTERVAL_MS = 1500L

        private val isRunning = AtomicBoolean(false)
        private val startRequested = AtomicBoolean(false)
        private val channelCreated = AtomicBoolean(false)
        private val lastNotificationUpdateMs = AtomicLong(0L)
        private val lastNotifiedCount = AtomicInteger(-1)

        const val ACTION_UPDATE_FOREGROUND = "com.example.data.ACTION_UPDATE_FOREGROUND"
        const val ACTION_STOP_FOREGROUND = "com.example.data.ACTION_STOP_FOREGROUND"
        const val EXTRA_ACTIVE_COUNT = "extra_active_count"
        const val EXTRA_SUMMARY_TITLE = "extra_summary_title"
        const val EXTRA_AVG_PROGRESS = "extra_avg_progress"

        fun startOrUpdate(
            context: Context,
            activeCount: Int,
            summaryTitle: String,
            avgProgress: Int
        ) {
            val appContext = context.applicationContext
            val now = System.currentTimeMillis()
            val countChanged = lastNotifiedCount.get() != activeCount

            try {
                if (isRunning.get() || !startRequested.compareAndSet(false, true)) {
                    // Service is already running or starting: throttle notification IPC updates
                    val elapsed = now - lastNotificationUpdateMs.get()
                    if (!countChanged && elapsed < MIN_NOTIFY_INTERVAL_MS && avgProgress < 99) {
                        return
                    }
                    lastNotificationUpdateMs.set(now)
                    lastNotifiedCount.set(activeCount)
                    val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val notification = buildSummaryNotification(
                        context = appContext,
                        title = summaryTitle,
                        activeCount = activeCount,
                        avgProgress = avgProgress
                    )
                    nm?.notify(SUMMARY_NOTIFICATION_ID, notification)
                    return
                }

                lastNotificationUpdateMs.set(now)
                lastNotifiedCount.set(activeCount)
                val intent = Intent(appContext, NeliDownloadService::class.java).apply {
                    action = ACTION_UPDATE_FOREGROUND
                    putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                    putExtra(EXTRA_SUMMARY_TITLE, summaryTitle)
                    putExtra(EXTRA_AVG_PROGRESS, avgProgress)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appContext.startForegroundService(intent)
                } else {
                    appContext.startService(intent)
                }
            } catch (_: Throwable) {
                startRequested.set(false)
                // Fallback: post notification directly if app is already in background on Android 12+
                try {
                    val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val notification = buildSummaryNotification(
                        context = appContext,
                        title = summaryTitle,
                        activeCount = activeCount,
                        avgProgress = avgProgress
                    )
                    nm?.notify(SUMMARY_NOTIFICATION_ID, notification)
                } catch (_: Throwable) {
                }
            }
        }

        fun stopIfIdle(context: Context) {
            try {
                val appContext = context.applicationContext
                val wasActive = isRunning.getAndSet(false) || startRequested.getAndSet(false)
                lastNotifiedCount.set(-1)
                lastNotificationUpdateMs.set(0L)
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(SUMMARY_NOTIFICATION_ID)
                if (wasActive) {
                    val intent = Intent(appContext, NeliDownloadService::class.java).apply {
                        action = ACTION_STOP_FOREGROUND
                    }
                    appContext.stopService(intent)
                }
            } catch (_: Throwable) {
            }
        }

        internal fun buildSummaryNotification(
            context: Context,
            title: String,
            activeCount: Int,
            avgProgress: Int
        ): Notification {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && channelCreated.compareAndSet(false, true)) {
                try {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    if (nm != null) {
                        val channel = NotificationChannel(
                            SUMMARY_CHANNEL_ID,
                            SUMMARY_CHANNEL_NAME,
                            NotificationManager.IMPORTANCE_LOW
                        ).apply {
                            description = "Keeps downloads running fast in the background and outside the app"
                        }
                        nm.createNotificationChannel(channel)
                    } else {
                        channelCreated.set(false)
                    }
                } catch (_: Throwable) {
                    channelCreated.set(false)
                }
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_LAUNCH_TAB, "DOWNLOAD")
            }
            val pi = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(
                    if (activeCount > 1) {
                        "$activeCount parallel downloads • $avgProgress% • Active in background"
                    } else {
                        "$avgProgress% • Downloading in background (Tap to view)"
                    }
                )
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(100, avgProgress.coerceIn(0, 100), false)
                .setContentIntent(pi)
                .build()
        }
    }
}
