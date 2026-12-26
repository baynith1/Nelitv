package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.model.MediaContent
import com.example.model.TmdbMatchStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * First-Entry TMDB ID Auto-Sync & O(1) Instant Playable Stream Linker:
 * - Every movie/series that enters the catalog syncs its official TMDB ID ONCE in the background
 *   and saves `mediaId -> tmdbId` permanently to disk.
 * - Maintains lock-free O(1) lookup tables (`tmdbId -> playable MediaContent` and `canonicalTitle -> playable MediaContent`)
 *   so tapping ANY TMDB Search result (e.g., "Spider-Man: Brand New Day") opens with its real stream in 0ms
 *   instead of waiting on "Finding stream...".
 */
object NeliTmdbCatalogLinker {

    private const val TAG = "NeliTmdbLinker"
    private const val PREFS_NAME = "neli_tmdb_catalog_linker_v2"
    private const val KEY_MEDIA_TO_TMDB_JSON = "media_id_to_tmdb_id_map"
    private const val MAX_CONCURRENT_TMDB_SYNCS = 3
    private const val MAX_ITEMS_PER_SYNC_WAVE = 45

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val syncSemaphore = Semaphore(MAX_CONCURRENT_TMDB_SYNCS)
    private val attemptedInSession = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var prefs: SharedPreferences? = null

    private val mediaIdToTmdbId = ConcurrentHashMap<String, Long>()
    private val tmdbIdToPlayable = ConcurrentHashMap<Long, MediaContent>()
    private val titleKeyToPlayable = ConcurrentHashMap<String, MediaContent>()

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        if (prefs == null) {
            prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        if (!initialized.compareAndSet(false, true)) return

        scope.launch {
            loadPersistedLinks()
            MediaContentRepository.mediaCatalog.collectLatest { catalog ->
                if (catalog.isNotEmpty()) {
                    rebuildFastIndexAndScheduleFirstEntrySync(catalog)
                }
            }
        }
    }

    private fun loadPersistedLinks() {
        val sp = prefs ?: return
        val raw = sp.getString(KEY_MEDIA_TO_TMDB_JSON, "").orEmpty()
        if (raw.isBlank()) return
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val mediaId = keys.next()
                val tmdbId = obj.optLong(mediaId, 0L)
                if (mediaId.isNotBlank() && tmdbId > 0L) {
                    mediaIdToTmdbId[mediaId] = tmdbId
                }
            }
        }
    }

    private fun persistLinksToDisk() {
        val sp = prefs ?: return
        runCatching {
            val obj = JSONObject()
            mediaIdToTmdbId.forEach { (k, v) ->
                if (k.isNotBlank() && v > 0L) obj.put(k, v)
            }
            sp.edit().putString(KEY_MEDIA_TO_TMDB_JSON, obj.toString()).apply()
        }
    }

    private val TITLE_SUFFIX_NOISE_REGEX = Regex(
        """(?i)(?:\(\s*(?:19|20)\d{2}\s*\)|\[\s*[^\]]+\s*]|\b(?:hd|cam|hdcam|ts|tc|4k|1080p|720p|swahili|english|dubbed|subbed|full movie|official|dj afro)\b)"""
    )

    private fun stripTitleNoise(raw: String): String {
        return raw.replace(TITLE_SUFFIX_NOISE_REGEX, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun buildTitleKeys(media: MediaContent): List<String> {
        val out = ArrayList<String>(6)
        val typePrefix = if (media.isSeries) "s" else "m"
        val canon = MediaContentRepository.canonicalAliasDedupKey(media.title)
        if (canon.length >= 3) out.add("$typePrefix:$canon")
        val norm = MediaContentRepository.normalizeDedupTitleKey(media.title)
        if (norm.length >= 3) out.add("$typePrefix:n:$norm")
        val stripped = MediaContentRepository.normalizeDedupTitleKey(stripTitleNoise(media.title))
        if (stripped.length >= 3 && stripped != norm) {
            out.add("$typePrefix:c:$stripped")
            out.add("any:c:$stripped")
        }
        if (norm.length >= 3) {
            out.add("any:n:$norm")
        }
        if (media.originalTitle.isNotBlank()) {
            val origNorm = MediaContentRepository.normalizeDedupTitleKey(media.originalTitle)
            if (origNorm.length >= 2) out.add("$typePrefix:o:$origNorm")
        }
        return out
    }

    private fun indexPlayableItem(item: MediaContent) {
        if (!item.hasPlayableStream || item.isTmdbDiscoveryOnly) return
        val resolvedTmdb = if (item.tmdbId > 0L) item.tmdbId else (mediaIdToTmdbId[item.id] ?: 0L)
        val indexed = if (resolvedTmdb > 0L && item.tmdbId <= 0L) {
            item.copy(tmdbId = resolvedTmdb, tmdbMatchStatus = TmdbMatchStatus.MATCHED)
        } else item

        if (resolvedTmdb > 0L) {
            mediaIdToTmdbId[indexed.id] = resolvedTmdb
            val prev = tmdbIdToPlayable[resolvedTmdb]
            if (prev == null || (!prev.hasPlayableStream && indexed.hasPlayableStream) || indexed.updatedAtMs >= prev.updatedAtMs) {
                tmdbIdToPlayable[resolvedTmdb] = indexed
            }
        }
        buildTitleKeys(indexed).forEach { key ->
            val prev = titleKeyToPlayable[key]
            if (prev == null || indexed.tmdbId > 0L && prev.tmdbId <= 0L) {
                titleKeyToPlayable[key] = indexed
            }
        }
    }

    /**
     * Instantly records a verified `mediaId <-> tmdbId` link so future searches and detail screens match in 0ms.
     */
    fun recordResolvedTmdbLink(media: MediaContent) {
        if (!media.hasPlayableStream) return
        indexPlayableItem(media)
        if (media.tmdbId > 0L) {
            val prev = mediaIdToTmdbId.put(media.id, media.tmdbId)
            if (prev != media.tmdbId) {
                scope.launch { persistLinksToDisk() }
            }
        }
    }

    private fun isCompatibleMatch(candidate: MediaContent, match: MediaContent): Boolean {
        if (!match.hasPlayableStream || match.isTmdbDiscoveryOnly) return false
        if (match.isAdult != candidate.isAdult) return false
        if (match.isSeries != candidate.isSeries) return false
        if (candidate.tmdbId > 0L && match.tmdbId > 0L && candidate.tmdbId != match.tmdbId) return false
        val candYear = candidate.releaseYear.trim().take(4).toIntOrNull() ?: 0
        val matchYear = match.releaseYear.trim().take(4).toIntOrNull() ?: 0
        if (candYear > 1900 && matchYear > 1900 &&
            kotlin.math.abs(candYear - matchYear) > 1
        ) {
            return false
        }
        return true
    }

    /**
     * O(1) synchronous 0ms lookup: given any TMDB discovery card or unlinked MediaContent,
     * returns the already-playable catalog item (if present) ONLY on exact TMDB ID or exact
     * canonical/cleaned title match with matching Movie/Series type and compatible release year.
     */
    fun findInstantPlayableMatch(candidate: MediaContent): MediaContent? {
        if (candidate.hasPlayableStream && !candidate.isTmdbDiscoveryOnly) return null

        // 1. Exact O(1) TMDB ID lookup (fastest & 100% accurate!)
        if (candidate.tmdbId > 0L) {
            tmdbIdToPlayable[candidate.tmdbId]?.let { match ->
                if (isCompatibleMatch(candidate, match)) {
                    return match
                }
            }
        }

        // 2. Exact O(1) canonical alias / normalized / suffix-cleaned title lookup (strict same type & year)
        for (key in buildTitleKeys(candidate)) {
            if (key.startsWith("any:")) continue
            titleKeyToPlayable[key]?.let { match ->
                if (isCompatibleMatch(candidate, match)) {
                    return match
                }
            }
        }

        return null
    }

    private fun rebuildFastIndexAndScheduleFirstEntrySync(catalog: List<MediaContent>) {
        val pendingFirstSync = ArrayList<MediaContent>()
        var restoredCachedCount = 0

        for (item in catalog) {
            if (!item.published || item.isSportsCategory) continue
            if (!item.hasPlayableStream || item.isTmdbDiscoveryOnly) continue

            val cachedTmdb = mediaIdToTmdbId[item.id] ?: 0L
            if (item.tmdbId > 0L) {
                indexPlayableItem(item)
            } else if (cachedTmdb > 0L) {
                val restored = item.copy(tmdbId = cachedTmdb, tmdbMatchStatus = TmdbMatchStatus.MATCHED)
                indexPlayableItem(restored)
                restoredCachedCount++
            } else {
                indexPlayableItem(item)
                if (!item.isAdult && !item.isVerticalShortDrama &&
                    item.title.length >= 2 &&
                    attemptedInSession.add(item.id)
                ) {
                    pendingFirstSync.add(item)
                }
            }
        }

        if (pendingFirstSync.isEmpty()) return

        // Prioritize newest / trending playable items first, throttled cleanly in the background
        val wave = pendingFirstSync
            .sortedWith(
                compareByDescending<MediaContent> { if (it.isTrending || it.featured) 1 else 0 }
                    .thenByDescending { it.releaseYear.toIntOrNull() ?: 0 }
            )
            .take(MAX_ITEMS_PER_SYNC_WAVE)

        scope.launch {
            var newlyLinked = 0
            wave.forEach { item ->
                launch {
                    syncSemaphore.withPermit {
                        val cleanTitle = item.title
                            .replace(Regex("""\s*\(\d{4}\)\s*$"""), "")
                            .replace(Regex("""\s*-\s*(HD|CAM|TS|4K|Swahili|Dubbed).*$""", RegexOption.IGNORE_CASE), "")
                            .trim()
                        if (cleanTitle.length < 2) return@withPermit

                        val bridge = withTimeoutOrNull(2_400L) {
                            runCatching { TmdbRepository.searchTmdbAliasesAndIds(cleanTitle) }.getOrNull()
                        } ?: return@withPermit

                        val bestStub = bridge.discoveryItems.firstOrNull { stub ->
                            stub.tmdbId > 0L && stub.isSeries == item.isSeries
                        } ?: bridge.discoveryItems.firstOrNull { it.tmdbId > 0L }

                        val matchedTmdbId = bestStub?.tmdbId ?: bridge.tmdbIds.firstOrNull() ?: 0L
                        if (matchedTmdbId > 0L) {
                            mediaIdToTmdbId[item.id] = matchedTmdbId
                            val linked = if (bestStub != null) {
                                MediaContentRepository.mergeDiscoveryIntoPlayable(item, bestStub)
                            } else {
                                item.copy(tmdbId = matchedTmdbId, tmdbMatchStatus = TmdbMatchStatus.MATCHED)
                            }
                            indexPlayableItem(linked)
                            MediaContentRepository.updateSingleEnrichedMedia(linked)
                            newlyLinked++
                        }
                    }
                }
            }.also {
                // Persist discovered IDs cleanly after short settle
                kotlinx.coroutines.delay(4_500L)
                if (newlyLinked > 0) {
                    persistLinksToDisk()
                    Log.i(TAG, "First-entry TMDB ID sync linked $newlyLinked catalog titles (total cached=${mediaIdToTmdbId.size}).")
                }
            }
        }
    }
}
