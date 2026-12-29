package com.example.data

/**
 * Coordinates foreground resume syncs and background disk-snapshot persistence so quickly
 * switching away and returning to NeliPlay never triggers duplicate network storms, repeated
 * catalog serialization, or heavy main-thread work.
 */
object NeliLifecycleResumeGuard {

    const val DEFAULT_FOREGROUND_SYNC_TTL_MS = 180_000L
    const val DEFAULT_STOP_SNAPSHOT_TTL_MS = 300_000L

    @Volatile
    private var lastForegroundSyncRealtimeMs: Long = 0L

    @Volatile
    private var lastSnapshotPersistRealtimeMs: Long = 0L

    @Volatile
    private var lastPersistedCatalogCount: Int = -1

    /**
     * Returns true at most once per [ttlMs] window so rapid background/foreground switching
     * (e.g., answering a notification or checking messages) keeps app resume instantaneous.
     */
    @Synchronized
    fun shouldRunForegroundSync(
        nowRealtimeMs: Long,
        ttlMs: Long = DEFAULT_FOREGROUND_SYNC_TTL_MS
    ): Boolean {
        val elapsed = nowRealtimeMs - lastForegroundSyncRealtimeMs
        if (lastForegroundSyncRealtimeMs == 0L || elapsed >= ttlMs) {
            lastForegroundSyncRealtimeMs = nowRealtimeMs
            return true
        }
        return false
    }

    /**
     * Returns true when backgrounding should flush the catalog snapshot to disk:
     * only if the catalog size actually changed or [minIntervalMs] elapsed since the last write.
     */
    @Synchronized
    fun shouldPersistCatalogSnapshotOnStop(
        nowRealtimeMs: Long,
        catalogItemCount: Int,
        minIntervalMs: Long = DEFAULT_STOP_SNAPSHOT_TTL_MS
    ): Boolean {
        if (catalogItemCount <= 0) return false
        val countChanged = catalogItemCount != lastPersistedCatalogCount
        val intervalElapsed = lastSnapshotPersistRealtimeMs == 0L ||
            (nowRealtimeMs - lastSnapshotPersistRealtimeMs) >= minIntervalMs
        if (countChanged || intervalElapsed) {
            lastPersistedCatalogCount = catalogItemCount
            lastSnapshotPersistRealtimeMs = nowRealtimeMs
            return true
        }
        return false
    }

    @Synchronized
    fun resetForTest() {
        lastForegroundSyncRealtimeMs = 0L
        lastSnapshotPersistRealtimeMs = 0L
        lastPersistedCatalogCount = -1
    }
}
