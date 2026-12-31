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
    private const val KEY_TMDB_STREAM_CACHE_JSON = "tmdb_to_resolved_stream_v1"
    private const val MAX_CACHED_STREAMS = 500
    private const val MAX_CONCURRENT_TMDB_SYNCS = 3
    private const val MAX_ITEMS_PER_SYNC_WAVE = 45

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val syncSemaphore = Semaphore(MAX_CONCURRENT_TMDB_SYNCS)
    private val attemptedInSession = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var prefs: SharedPreferences? = null

    private val mediaIdToTmdbId = ConcurrentHashMap<String, Long>()
    private val tmdbIdToPlayable = ConcurrentHashMap<String, MediaContent>()
    private val titleKeyToPlayable = ConcurrentHashMap<String, MediaContent>()
    private val persistedStreamCache = ConcurrentHashMap<String, CachedStreamRecord>()

    private data class CachedStreamRecord(
        val id: String,
        val streamUrl: String,
        val format: String,
        val providerId: String,
        val providerName: String,
        val title: String,
        val releaseYear: String,
        val isSeries: Boolean,
        val tmdbId: Long,
        val savedAtMs: Long
    )

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        if (prefs == null) {
            prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        if (!initialized.compareAndSet(false, true)) return

        loadPersistedLinks()
        scope.launch {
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
        if (raw.isNotBlank()) {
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
        val rawStreams = sp.getString(KEY_TMDB_STREAM_CACHE_JSON, "").orEmpty()
        if (rawStreams.isNotBlank()) {
            runCatching {
                val obj = JSONObject(rawStreams)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val cacheKey = keys.next()
                    val entry = obj.optJSONObject(cacheKey) ?: continue
                    val streamUrl = entry.optString("u", "").trim()
                    if (streamUrl.isBlank()) continue
                    val rec = CachedStreamRecord(
                        id = entry.optString("id", "").ifBlank { "cached_$cacheKey" },
                        streamUrl = streamUrl,
                        format = entry.optString("f", "hls").ifBlank { "hls" },
                        providerId = entry.optString("pid", ""),
                        providerName = entry.optString("pn", HongniuApiService.PROVIDER_NAME),
                        title = entry.optString("t", ""),
                        releaseYear = entry.optString("y", ""),
                        isSeries = entry.optBoolean("s", false),
                        tmdbId = entry.optLong("tid", 0L),
                        savedAtMs = entry.optLong("ts", 0L)
                    )
                    persistedStreamCache[cacheKey] = rec
                    val stub = cachedRecordToMediaContent(rec)
                    if (rec.tmdbId > 0L) {
                        tmdbIdToPlayable.putIfAbsent(tmdbCompositeKey(rec.isSeries, rec.tmdbId), stub)
                    }
                    if (rec.title.length >= 3) {
                        val canon = MediaContentRepository.canonicalAliasDedupKey(rec.title)
                        if (canon.length >= 3) {
                            titleKeyToPlayable.putIfAbsent("${if (rec.isSeries) "s" else "m"}:$canon", stub)
                        }
                    }
                }
            }
        }
    }

    private fun cachedRecordToMediaContent(rec: CachedStreamRecord): MediaContent {
        val isHongniu = rec.providerName.equals(HongniuApiService.PROVIDER_NAME, ignoreCase = true) ||
            rec.id.startsWith("hn_") ||
            HongniuApiService.isHongniuStreamOrParserUrl(rec.streamUrl)
        val lower = rec.streamUrl.substringBefore("?").lowercase()
        val isDirect = lower.endsWith(".m3u8") || lower.endsWith(".mp4") || lower.endsWith(".mpd")
        val src = com.example.model.PlaybackSourceOption(
            sourceName = if (isHongniu) "hnm3u8" else "primary",
            label = if (isDirect) "HD Server 1" else "Server 1 (Cloud)",
            streamUrl = rec.streamUrl,
            format = if (isDirect) rec.format else "embed",
            isDirectPlayable = isDirect,
            parserUrl = if (isHongniu) HongniuApiService.buildAcceleratedParserUrl(rec.streamUrl, useBackup = false) else "",
            backupParserUrl = if (isHongniu) HongniuApiService.buildAcceleratedParserUrl(rec.streamUrl, useBackup = true) else "",
            isAuthorized = true,
            providerName = rec.providerName,
            providerRecordId = rec.providerId,
            audioLanguage = "Original",
            versionLabel = "HD",
            availabilityStatus = "available"
        )
        return MediaContent(
            id = rec.id,
            title = rec.title,
            type = if (rec.isSeries) "series" else "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = rec.streamUrl,
            playbackUrl = rec.streamUrl,
            downloadUrl = rec.streamUrl,
            streamFormat = rec.format,
            genre = if (rec.isSeries) "Series" else "Movie",
            duration = "HD",
            rating = "",
            synopsis = "",
            releaseYear = rec.releaseYear,
            tmdbId = rec.tmdbId,
            tmdbMatchStatus = if (rec.tmdbId > 0L) TmdbMatchStatus.MATCHED else TmdbMatchStatus.UNMATCHED,
            providerId = rec.providerId,
            providerName = rec.providerName,
            playbackSources = listOf(src),
            isTmdbDiscoveryOnly = false,
            downloadEnabled = true,
            allowDownload = true,
            published = true,
            updatedAtMs = rec.savedAtMs
        )
    }

    private fun persistLinksToDisk() {
        val sp = prefs ?: return
        runCatching {
            val obj = JSONObject()
            mediaIdToTmdbId.forEach { (k, v) ->
                if (k.isNotBlank() && v > 0L) obj.put(k, v)
            }
            val streamObj = JSONObject()
            persistedStreamCache.entries
                .sortedByDescending { it.value.savedAtMs }
                .take(MAX_CACHED_STREAMS)
                .forEach { (k, rec) ->
                    if (rec.streamUrl.isNotBlank()) {
                        streamObj.put(
                            k,
                            JSONObject().apply {
                                put("id", rec.id)
                                put("u", rec.streamUrl)
                                put("f", rec.format)
                                if (rec.providerId.isNotBlank()) put("pid", rec.providerId)
                                if (rec.providerName.isNotBlank()) put("pn", rec.providerName)
                                if (rec.title.isNotBlank()) put("t", rec.title)
                                if (rec.releaseYear.isNotBlank()) put("y", rec.releaseYear)
                                if (rec.isSeries) put("s", true)
                                if (rec.tmdbId > 0L) put("tid", rec.tmdbId)
                                put("ts", rec.savedAtMs)
                            }
                        )
                    }
                }
            sp.edit()
                .putString(KEY_MEDIA_TO_TMDB_JSON, obj.toString())
                .putString(KEY_TMDB_STREAM_CACHE_JSON, streamObj.toString())
                .apply()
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
        val out = ArrayList<String>(8)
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
            val origCanon = MediaContentRepository.canonicalAliasDedupKey(media.originalTitle)
            if (origCanon.length >= 3) out.add("$typePrefix:$origCanon")
        }
        if (media.alternativeTitle.isNotBlank()) {
            media.alternativeTitle.split("/", ",").forEach { rawAlt ->
                val alt = rawAlt.trim()
                if (alt.length >= 2) {
                    val altCanon = MediaContentRepository.canonicalAliasDedupKey(alt)
                    if (altCanon.length >= 3) out.add("$typePrefix:$altCanon")
                    val altNorm = MediaContentRepository.normalizeDedupTitleKey(alt)
                    if (altNorm.length >= 3) out.add("$typePrefix:n:$altNorm")
                }
            }
        }
        return out.distinct()
    }

    private fun tmdbCompositeKey(isSeries: Boolean, tmdbId: Long): String {
        return "${if (isSeries) "s" else "m"}:$tmdbId"
    }

    private fun indexPlayableItem(item: MediaContent) {
        if (!item.hasPlayableStream || item.isTmdbDiscoveryOnly) return
        val resolvedTmdb = if (item.tmdbId > 0L) item.tmdbId else (mediaIdToTmdbId[item.id] ?: 0L)
        val indexed = if (resolvedTmdb > 0L && item.tmdbId <= 0L) {
            item.copy(tmdbId = resolvedTmdb, tmdbMatchStatus = TmdbMatchStatus.MATCHED)
        } else item

        if (resolvedTmdb > 0L) {
            mediaIdToTmdbId[indexed.id] = resolvedTmdb
            val tmdbKey = tmdbCompositeKey(indexed.isSeries, resolvedTmdb)
            val prev = tmdbIdToPlayable[tmdbKey]
            if (prev == null || (!prev.hasPlayableStream && indexed.hasPlayableStream) || indexed.updatedAtMs >= prev.updatedAtMs) {
                tmdbIdToPlayable[tmdbKey] = indexed
            }
        }
        buildTitleKeys(indexed).forEach { key ->
            val prev = titleKeyToPlayable[key]
            if (prev == null || (indexed.tmdbId > 0L && prev.tmdbId <= 0L) || (!prev.hasPlayableStream && indexed.hasPlayableStream)) {
                titleKeyToPlayable[key] = indexed
            }
        }
    }

    /**
     * Immediately indexes a batch of playable items returned from Cloudflare `/api/search`
     * so tapping any card opens with its stream ALREADY attached in 0ms.
     */
    fun registerPlayableBatch(items: List<MediaContent>) {
        if (items.isEmpty()) return
        var dirty = false
        val now = System.currentTimeMillis()
        for (item in items) {
            if (!item.hasPlayableStream || item.isTmdbDiscoveryOnly) continue
            indexPlayableItem(item)
            val stream = item.streamUrl.ifBlank { item.playbackUrl }
            if (stream.isNotBlank()) {
                val cacheKey = if (item.tmdbId > 0L) {
                    tmdbCompositeKey(item.isSeries, item.tmdbId)
                } else {
                    val canon = MediaContentRepository.canonicalAliasDedupKey(item.title)
                    if (canon.length >= 3) "${if (item.isSeries) "s" else "m"}:$canon" else ""
                }
                if (cacheKey.isNotBlank() && persistedStreamCache[cacheKey]?.streamUrl != stream) {
                    persistedStreamCache[cacheKey] = CachedStreamRecord(
                        id = item.id,
                        streamUrl = stream,
                        format = item.streamFormat.ifBlank { "hls" },
                        providerId = item.providerId,
                        providerName = item.providerName.ifBlank { HongniuApiService.PROVIDER_NAME },
                        title = item.title,
                        releaseYear = item.releaseYear,
                        isSeries = item.isSeries,
                        tmdbId = item.tmdbId,
                        savedAtMs = now
                    )
                    dirty = true
                }
            }
        }
        if (dirty) {
            scope.launch { persistLinksToDisk() }
        }
    }

    /**
     * Instantly records a verified `mediaId <-> tmdbId` AND `tmdbId -> streamUrl` link so future
     * searches and detail screens match in 0ms even after app restarts.
     */
    fun recordResolvedTmdbLink(media: MediaContent) {
        if (!media.hasPlayableStream) return
        indexPlayableItem(media)
        var dirty = false
        if (media.tmdbId > 0L) {
            val prev = mediaIdToTmdbId.put(media.id, media.tmdbId)
            if (prev != media.tmdbId) dirty = true
        }
        val stream = media.streamUrl.ifBlank { media.playbackUrl }
        if (stream.isNotBlank()) {
            val cacheKey = if (media.tmdbId > 0L) {
                tmdbCompositeKey(media.isSeries, media.tmdbId)
            } else {
                val canon = MediaContentRepository.canonicalAliasDedupKey(media.title)
                if (canon.length >= 3) "${if (media.isSeries) "s" else "m"}:$canon" else ""
            }
            if (cacheKey.isNotBlank() && persistedStreamCache[cacheKey]?.streamUrl != stream) {
                persistedStreamCache[cacheKey] = CachedStreamRecord(
                    id = media.id,
                    streamUrl = stream,
                    format = media.streamFormat.ifBlank { "hls" },
                    providerId = media.providerId,
                    providerName = media.providerName.ifBlank { HongniuApiService.PROVIDER_NAME },
                    title = media.title,
                    releaseYear = media.releaseYear,
                    isSeries = media.isSeries,
                    tmdbId = media.tmdbId,
                    savedAtMs = System.currentTimeMillis()
                )
                dirty = true
            }
        }
        if (dirty) {
            scope.launch { persistLinksToDisk() }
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
        if (NeliPosterExemptions.isSpiderManBrandNewDay(candidate)) {
            return NeliPosterExemptions.applyPosterExemption(
                if (candidate.hasPlayableStream) candidate else NeliPosterExemptions.buildSpiderManBrandNewDayMedia()
            )
        }
        if (candidate.hasPlayableStream && !candidate.isTmdbDiscoveryOnly) return null

        // 1. Exact O(1) TMDB ID lookup (fastest & 100% accurate!)
        if (candidate.tmdbId > 0L) {
            tmdbIdToPlayable[tmdbCompositeKey(candidate.isSeries, candidate.tmdbId)]?.let { match ->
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

        // 3. Direct in-memory catalog fallback (covers items loaded milliseconds ago before async index rebuild finished)
        val liveCatalog = MediaContentRepository.mediaCatalog.value
        if (liveCatalog.isNotEmpty()) {
            val candCanon = MediaContentRepository.canonicalAliasDedupKey(candidate.title)
            val directHit = liveCatalog.firstOrNull { item ->
                if (!isCompatibleMatch(candidate, item)) return@firstOrNull false
                if (candidate.tmdbId > 0L && item.tmdbId == candidate.tmdbId) return@firstOrNull true
                if (candCanon.length >= 4) {
                    if (MediaContentRepository.canonicalAliasDedupKey(item.title) == candCanon) return@firstOrNull true
                    if (item.alternativeTitle.isNotBlank() &&
                        item.alternativeTitle.split("/", ",").any { alt ->
                            MediaContentRepository.canonicalAliasDedupKey(alt) == candCanon
                        }
                    ) return@firstOrNull true
                }
                false
            }
            if (directHit != null) {
                indexPlayableItem(directHit)
                return directHit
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
