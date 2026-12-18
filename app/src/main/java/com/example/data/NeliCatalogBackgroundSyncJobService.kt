package com.example.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Battery-friendly periodic background JobService that silently refreshes NeliPlay's movie/series
 * catalog snapshot and prefetches top Home/Hero posters into Coil's persistent disk cache whenever
 * the device is online, so opening NeliPlay (even completely offline) always shows fresh movies
 * immediately waiting on screen with zero spinner or pop-in delay.
 */
class NeliCatalogBackgroundSyncJobService : JobService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeSyncJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        if (!OfflineDownloadManager.isDeviceOnline(appCtx)) {
            jobFinished(params, false)
            return false
        }

        activeSyncJob?.cancel()
        activeSyncJob = serviceScope.launch {
            try {
                withTimeoutOrNull(35_000L) {
                    MediaContentRepository.initializeAndPrewarmFromCache(appCtx)
                    MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                        context = appCtx,
                        forceRefresh = false
                    )
                    MediaContentRepository.saveDiskCatalogSnapshot(appCtx, force = true)
                    MediaContentRepository.prefetchTopCatalogPostersToDisk(
                        context = appCtx,
                        maxPosters = 56,
                        force = true
                    )
                }
            } catch (_: Throwable) {
                // Non-fatal background refresh error; keep existing disk snapshot intact
            } finally {
                runCatching { jobFinished(params, false) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeSyncJob?.cancel()
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val JOB_ID_CATALOG_BG_SYNC = 49_204
        private const val SYNC_INTERVAL_MS = 4L * 60L * 60L * 1000L // Every 4 hours

        fun schedulePeriodicSync(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                    ?: return
                val existing = scheduler.getPendingJob(JOB_ID_CATALOG_BG_SYNC)
                if (existing != null) return

                val component = ComponentName(appCtx, NeliCatalogBackgroundSyncJobService::class.java)
                val builder = JobInfo.Builder(JOB_ID_CATALOG_BG_SYNC, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(SYNC_INTERVAL_MS)
                    .setPersisted(false)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setRequiresBatteryNotLow(true)
                }
                scheduler.schedule(builder.build())
            }
        }
    }
}
