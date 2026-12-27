package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.model.LiveChannel
import com.example.player.NeliLocalStreamEngine
import com.example.player.TokenManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Primary Live TV Stream Resolver backed by `channels.json`.
 *
 * Responsibilities:
 * 1. Loads all channels (`id`, `name`, `logo`, `category`, `streamFormat`, `drmType`, `streamUrl`, `clearKeys`)
 *    from bundled `channels.json` into memory.
 * 2. Probes and resolves stream URLs at runtime:
 *    - Follows redirects to the final canonical URL
 *    - Verifies HTTP 200 OK reachability
 *    - Inspects DASH `.mpd` manifests (extracts `default_KID`, checks `<MPD`, caches fresh MPD in RAM for 0ms ExoPlayer startup)
 *    - Inspects HLS `.m3u8` playlists (checks `#EXTM3U`)
 *    - Normalizes and validates ClearKey hex pairs
 * 3. Preconnects to `https://clver.store/` and other stream CDN hosts on ExoPlayer's shared HTTP/2 connection pool.
 */
object ChannelsJsonStreamResolver {

    private const val TAG = "ChannelsJsonResolver"
    private const val PREFETCHED_MPD_TTL_MS = 8_000L
    private const val PROBE_CACHE_TTL_MS = 120_000L

    data class JsonChannelEntry(
        val id: String,
        val name: String,
        val logo: String,
        val category: String,
        val streamFormat: String,
        val drmType: String,
        val streamUrl: String,
        val clearKeys: Map<String, String>
    )

    data class ResolvedStreamResult(
        val channelId: String,
        val channelName: String,
        val originalUrl: String,
        val resolvedUrl: String,
        val streamFormat: String, // "dash" | "hls"
        val clearKeys: Map<String, String>,
        val httpCode: Int,
        val isHealthy200: Boolean,
        val detectedMpdKids: List<String> = emptyList(),
        val latencyMs: Long = 0L,
        val resolvedAtMs: Long = System.currentTimeMillis(),
        val errorMessage: String? = null
    ) {
        fun toPlaybackTicket(): BaynithLiveChannelsClient.Base44PlaybackTicket {
            val now = System.currentTimeMillis()
            val parsedExp = BaynithLiveChannelsClient.parseExpiresAtMs(null, resolvedUrl)
            val expiresAtMs = if (parsedExp > now) parsedExp else now + (12L * 3600L * 1000L)
            return BaynithLiveChannelsClient.Base44PlaybackTicket(
                channelId = channelId,
                streamUrl = resolvedUrl,
                rawStreamUrl = resolvedUrl,
                manifestUrl = "",
                streamFormat = streamFormat,
                clearKeys = clearKeys,
                licenseUrl = null,
                authToken = null,
                relay = false,
                expiresInSec = ((expiresAtMs - now) / 1000L).coerceAtLeast(300L),
                renewAfterSec = 3240L,
                expiresAtMs = expiresAtMs,
                fetchedAtMs = resolvedAtMs,
                httpStatusCode = if (httpCode > 0) httpCode else 200,
                isBackupServer = false
            )
        }
    }

    private data class PrefetchedMpd(
        val xml: String,
        val fetchedAtMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loaded = AtomicBoolean(false)

    @Volatile
    private var appContextRef: Context? = null

    private val entriesList = mutableListOf<JsonChannelEntry>()
    private val entriesById = ConcurrentHashMap<String, JsonChannelEntry>()
    private val entriesByNormName = ConcurrentHashMap<String, JsonChannelEntry>()
    private val resolvedCache = ConcurrentHashMap<String, ResolvedStreamResult>()
    private val prefetchedMpdCache = ConcurrentHashMap<String, PrefetchedMpd>()

    private val _catalogChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val catalogChannels: StateFlow<List<LiveChannel>> = _catalogChannels.asStateFlow()

    private val _healthReports = MutableStateFlow<Map<String, ResolvedStreamResult>>(emptyMap())
    val healthReports: StateFlow<Map<String, ResolvedStreamResult>> = _healthReports.asStateFlow()

    private val resolverClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(NeliLocalStreamEngine.sharedConnectionPool)
            .dns(NeliLocalStreamEngine.NeliCachingDns)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val MPD_DEFAULT_KID_REGEX = Regex(
        """default_KID\s*=\s*["']([0-9a-fA-F-]+)["']""",
        RegexOption.IGNORE_CASE
    )

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContextRef = appCtx
        ensureLoaded(appCtx)
        preconnectToPrimaryHosts()
        prewarmPriorityChannelsAsync()
    }

    fun ensureLoaded(context: Context? = appContextRef) {
        if (loaded.get()) return
        val ctx = context ?: return
        if (!loaded.compareAndSet(false, true)) return
        runCatching {
            val rawJson = ctx.assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            loadFromRawJson(rawJson)
            Log.i(TAG, "Loaded ${entriesList.size} primary live channels from bundled channels.json")
        }.onFailure {
            loaded.set(false)
            Log.w(TAG, "Failed to load channels.json from assets: ${it.message}")
        }
    }

    /**
     * Parses raw `channels.json` text into memory (also usable in JVM unit tests without Android assets).
     */
    fun loadFromRawJson(rawJson: String): List<JsonChannelEntry> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("channels") ?: return emptyList()
        val parsed = ArrayList<JsonChannelEntry>(arr.length())
        entriesById.clear()
        entriesByNormName.clear()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim()
            if (name.isBlank()) continue
            val logo = obj.optString("logo", "").trim()
            val category = obj.optString("category", "").trim()
            val streamUrl = obj.optString("streamUrl", obj.optString("stream_url", "")).trim()
            val format = obj.optString("streamFormat", obj.optString("stream_type", ""))
                .trim()
                .lowercase(Locale.US)
                .ifBlank {
                    if (streamUrl.contains(".mpd", ignoreCase = true) || streamUrl.contains("/dash/", ignoreCase = true)) {
                        "dash"
                    } else {
                        "hls"
                    }
                }
            val keysMap = linkedMapOf<String, String>()
            val ckObj = obj.optJSONObject("clearKeys")
            if (ckObj != null) {
                val it = ckObj.keys()
                while (it.hasNext()) {
                    val rawKid = it.next().trim()
                    val rawKey = ckObj.optString(rawKid, "").trim()
                    val normKid = normalizeHex(rawKid)
                    val normKey = normalizeHex(rawKey)
                    if (normKid.length == 32 && normKey.length == 32) {
                        keysMap[normKid] = normKey
                    }
                }
            }
            val drmType = obj.optString("drmType", "").trim().lowercase(Locale.US).ifBlank {
                if (keysMap.isNotEmpty()) "clearkey" else "none"
            }
            val entry = JsonChannelEntry(
                id = id,
                name = name,
                logo = logo,
                category = category,
                streamFormat = format,
                drmType = drmType,
                streamUrl = streamUrl,
                clearKeys = keysMap
            )
            parsed.add(entry)
            if (id.isNotBlank()) {
                entriesById[id.lowercase(Locale.US)] = entry
            }
            val normName = BaynithLiveChannelsClient.normalizeMatchKey(name)
            if (normName.isNotBlank()) {
                entriesByNormName[normName] = entry
            }
            BaynithLiveChannelsClient.findExactOverrideForChannel(name, id)?.let { ov ->
                entriesById[ov.base44ChannelId.lowercase(Locale.US)] = entry
                ov.alternateBase44ChannelIds.forEach { alt ->
                    entriesById[alt.lowercase(Locale.US)] = entry
                }
                ov.matchKeys.forEach { mk ->
                    entriesByNormName[mk] = entry
                }
            }
        }

        synchronized(entriesList) {
            entriesList.clear()
            entriesList.addAll(parsed)
        }
        _catalogChannels.value = parsed.mapNotNull { toLiveChannel(it) }
        loaded.set(true)
        return parsed
    }

    fun getAllEntries(): List<JsonChannelEntry> {
        ensureLoaded()
        return synchronized(entriesList) { entriesList.toList() }
    }

    fun findEntryForChannel(channel: LiveChannel): JsonChannelEntry? {
        ensureLoaded()
        val candidateIds = buildList {
            addAll(BaynithLiveChannelsClient.resolveBase44ChannelIds(channel))
            val cleanId = channel.id.removePrefix("baynith_").removePrefix("chjson_").trim()
            if (cleanId.isNotBlank()) add(cleanId)
            if (channel.slug.isNotBlank()) add(channel.slug.trim())
        }
        for (cid in candidateIds) {
            entriesById[cid.lowercase(Locale.US)]?.let { return it }
        }
        val normName = BaynithLiveChannelsClient.normalizeMatchKey(channel.name)
        if (normName.isNotBlank()) {
            entriesByNormName[normName]?.let { return it }
        }
        return null
    }

    fun findEntryByNameOrSlug(name: String, slug: String = ""): JsonChannelEntry? {
        ensureLoaded()
        val cleanSlug = slug.trim()
        if (cleanSlug.isNotBlank()) {
            entriesById[cleanSlug.lowercase(Locale.US)]?.let { return it }
        }
        val normName = BaynithLiveChannelsClient.normalizeMatchKey(name)
        if (normName.isNotBlank()) {
            entriesByNormName[normName]?.let { return it }
        }
        val normSlug = BaynithLiveChannelsClient.normalizeMatchKey(slug)
        if (normSlug.isNotBlank()) {
            entriesByNormName[normSlug]?.let { return it }
        }
        return null
    }

    fun hasPlayableEntry(channel: LiveChannel): Boolean {
        val entry = findEntryForChannel(channel) ?: return false
        return entry.streamUrl.startsWith("http", ignoreCase = true)
    }

    /**
     * Returns an instant 0ms playable ticket directly from `channels.json` (preferring any
     * already-probed resolved canonical URL from RAM).
     */
    fun getInstantTicket(channel: LiveChannel): BaynithLiveChannelsClient.Base44PlaybackTicket? {
        val entry = findEntryForChannel(channel) ?: return null
        if (!entry.streamUrl.startsWith("http", ignoreCase = true)) return null
        val cached = resolvedCache[entry.id]
        if (cached != null && cached.isHealthy200 && cached.resolvedUrl.isNotBlank()) {
            return cached.toPlaybackTicket()
        }
        val now = System.currentTimeMillis()
        val parsedExp = BaynithLiveChannelsClient.parseExpiresAtMs(null, entry.streamUrl)
        val expiresAtMs = if (parsedExp > now) parsedExp else now + (12L * 3600L * 1000L)
        return BaynithLiveChannelsClient.Base44PlaybackTicket(
            channelId = entry.id,
            streamUrl = entry.streamUrl,
            rawStreamUrl = entry.streamUrl,
            manifestUrl = "",
            streamFormat = entry.streamFormat,
            clearKeys = entry.clearKeys,
            licenseUrl = null,
            authToken = null,
            relay = false,
            expiresInSec = ((expiresAtMs - now) / 1000L).coerceAtLeast(300L),
            renewAfterSec = 3240L,
            expiresAtMs = expiresAtMs,
            fetchedAtMs = now,
            httpStatusCode = 200,
            isBackupServer = false
        )
    }

    /**
     * Resolves and validates a channel's stream from `channels.json`:
     * - Checks HTTP 200 OK via pooled HTTP/2 OkHttp client with clean browser headers
     * - Follows redirects to final URL
     * - Parses DASH MPD (caches MPD XML for 0ms ExoPlayer open + verifies KID) or HLS `#EXTM3U`
     */
    suspend fun resolveStream(
        channel: LiveChannel,
        forceReprobe: Boolean = false
    ): ResolvedStreamResult? = withContext(Dispatchers.IO) {
        val entry = findEntryForChannel(channel) ?: return@withContext null
        return@withContext resolveEntry(entry, forceReprobe = forceReprobe)
    }

    suspend fun resolveEntry(
        entry: JsonChannelEntry,
        forceReprobe: Boolean = false
    ): ResolvedStreamResult = withContext(Dispatchers.IO) {
        if (entry.streamUrl.isBlank()) {
            return@withContext ResolvedStreamResult(
                channelId = entry.id,
                channelName = entry.name,
                originalUrl = "",
                resolvedUrl = "",
                streamFormat = entry.streamFormat,
                clearKeys = entry.clearKeys,
                httpCode = 0,
                isHealthy200 = false,
                errorMessage = "No streamUrl configured in channels.json"
            )
        }

        val now = System.currentTimeMillis()
        val cached = resolvedCache[entry.id]
        if (!forceReprobe && cached != null && cached.isHealthy200 && (now - cached.resolvedAtMs) < PROBE_CACHE_TTL_MS) {
            return@withContext cached
        }

        val startedMs = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url(entry.streamUrl)
                .get()
                .header("User-Agent", TokenManager.USER_AGENT)
                .header("Accept", "*/*")
                .build()

            resolverClient.newCall(req).execute().use { resp ->
                val code = resp.code
                val finalUrl = resp.request.url.toString()
                val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                val isDash = entry.streamFormat.equals("dash", ignoreCase = true) ||
                    finalUrl.contains(".mpd", ignoreCase = true) ||
                    body.contains("<MPD", ignoreCase = true)
                val isHls = !isDash && (
                    entry.streamFormat.equals("hls", ignoreCase = true) ||
                        finalUrl.contains(".m3u8", ignoreCase = true) ||
                        body.contains("#EXTM3U", ignoreCase = true)
                    )
                val validManifest = if (isDash) {
                    body.contains("<MPD", ignoreCase = true)
                } else if (isHls) {
                    body.contains("#EXTM3U", ignoreCase = true)
                } else {
                    resp.isSuccessful
                }

                val detectedKids = if (isDash && body.isNotBlank()) {
                    MPD_DEFAULT_KID_REGEX.findAll(body)
                        .map { normalizeHex(it.groupValues[1]) }
                        .filter { it.length == 32 }
                        .distinct()
                        .toList()
                } else {
                    emptyList()
                }

                if (resp.isSuccessful && isDash && validManifest) {
                    putPrefetchedMpd(entry.streamUrl, body)
                    if (finalUrl != entry.streamUrl) {
                        putPrefetchedMpd(finalUrl, body)
                    }
                }

                // Preserve original clearKeys and also map any detected MPD default_KID if only 1 key exists
                val effectiveClearKeys = LinkedHashMap<String, String>(entry.clearKeys)
                if (effectiveClearKeys.size == 1 && detectedKids.isNotEmpty()) {
                    val singleKeyVal = effectiveClearKeys.values.first()
                    detectedKids.forEach { mpdKid ->
                        if (!effectiveClearKeys.containsKey(mpdKid)) {
                            effectiveClearKeys[mpdKid] = singleKeyVal
                        }
                    }
                }

                val result = ResolvedStreamResult(
                    channelId = entry.id,
                    channelName = entry.name,
                    originalUrl = entry.streamUrl,
                    resolvedUrl = finalUrl,
                    streamFormat = if (isDash) "dash" else "hls",
                    clearKeys = effectiveClearKeys,
                    httpCode = code,
                    isHealthy200 = code == 200 && validManifest,
                    detectedMpdKids = detectedKids,
                    latencyMs = latency,
                    resolvedAtMs = System.currentTimeMillis(),
                    errorMessage = when {
                        code != 200 -> "HTTP $code"
                        !validManifest -> "Invalid manifest body"
                        else -> null
                    }
                )
                resolvedCache[entry.id] = result
                _healthReports.value = resolvedCache.toMap()
                return@withContext result
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val failed = ResolvedStreamResult(
                channelId = entry.id,
                channelName = entry.name,
                originalUrl = entry.streamUrl,
                resolvedUrl = entry.streamUrl,
                streamFormat = entry.streamFormat,
                clearKeys = entry.clearKeys,
                httpCode = 0,
                isHealthy200 = false,
                latencyMs = latency,
                resolvedAtMs = System.currentTimeMillis(),
                errorMessage = e.message ?: "Network error"
            )
            resolvedCache[entry.id] = failed
            _healthReports.value = resolvedCache.toMap()
            return@withContext failed
        }
    }

    /**
     * Probes every stream in `channels.json` concurrently and returns HTTP 200 OK status reports.
     */
    suspend fun probeAllChannels(forceReprobe: Boolean = true): List<ResolvedStreamResult> = withContext(Dispatchers.IO) {
        val all = getAllEntries()
        all.map { entry ->
            async { resolveEntry(entry, forceReprobe = forceReprobe) }
        }.awaitAll()
    }

    fun consumeFreshPrefetchedMpd(url: String): String? {
        val entry = prefetchedMpdCache.remove(url) ?: return null
        val ageMs = System.currentTimeMillis() - entry.fetchedAtMs
        return if (ageMs in 0..PREFETCHED_MPD_TTL_MS && entry.xml.isNotBlank()) entry.xml else null
    }

    private fun putPrefetchedMpd(url: String, xml: String) {
        if (prefetchedMpdCache.size >= 24) {
            prefetchedMpdCache.clear()
        }
        prefetchedMpdCache[url] = PrefetchedMpd(xml = xml, fetchedAtMs = System.currentTimeMillis())
    }

    fun preconnectToPrimaryHosts() {
        val origins = buildList {
            add("https://clver.store/")
            getAllEntries().forEach { entry ->
                if (entry.streamUrl.startsWith("http", ignoreCase = true)) {
                    runCatching {
                        val u = Uri.parse(entry.streamUrl)
                        if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) {
                            add("${u.scheme}://${u.host}/")
                        }
                    }
                }
            }
        }.distinct().take(6)

        origins.forEach { originUrl ->
            scope.launch {
                runCatching {
                    val req = Request.Builder()
                        .url(originUrl)
                        .head()
                        .header("User-Agent", TokenManager.USER_AGENT)
                        .header("Accept", "*/*")
                        .build()
                    NeliLocalStreamEngine.liveStreamHttpClient.newCall(req).execute().close()
                }
            }
        }
    }

    fun prewarmPriorityChannelsAsync() {
        val priorityIds = setOf(
            "6b2f1f250e11253066120053", // Azam Sport 1
            "6b2f1f250e11253066120051", // Azam One
            "6b2f1f250e11253066120054", // Azam Sport 2
            "6b2f1f250e11253066120052", // Azam Two
            "6b2f1f250e11253066120055", // Azam Sport 3
            "6b2f215e19088d6c3f28acd0"  // Sinema Zetu
        )
        getAllEntries()
            .filter { it.id in priorityIds && it.streamUrl.isNotBlank() }
            .forEach { entry ->
                scope.launch {
                    runCatching { resolveEntry(entry, forceReprobe = false) }
                }
            }
    }

    private fun toLiveChannel(entry: JsonChannelEntry): LiveChannel? {
        if (entry.streamUrl.isBlank()) return null
        val nameLower = entry.name.lowercase(Locale.US)
        val isAzamChannel = nameLower.contains("azam") || nameLower.contains("sinema zetu")
        val resolvedEnc = if (entry.clearKeys.isNotEmpty()) "clearkey" else "none"
        val cats = buildList {
            if (entry.category.isNotBlank()) add(entry.category.lowercase(Locale.US))
            if (isAzamChannel || nameLower.contains("utv") || nameLower.contains("crown")) add("tanzania")
            if (isEmpty()) add("entertainment")
        }.distinct()
        return LiveChannel(
            id = "chjson_${entry.id.ifBlank { BaynithLiveChannelsClient.normalizeMatchKey(entry.name) }}",
            slug = entry.id,
            name = entry.name,
            description = "${entry.name} Live HD • ${entry.category.ifBlank { "Live TV" }}",
            streamUrl = entry.streamUrl,
            backupStreamUrl = entry.streamUrl,
            backupStreamUrls = listOf(entry.streamUrl),
            streamFormat = entry.streamFormat,
            thumbnailUrl = entry.logo,
            categories = cats,
            language = if (isAzamChannel || nameLower.contains("utv") || nameLower.contains("crown")) "sw" else "en",
            encryptionType = resolvedEnc,
            clearKeys = entry.clearKeys,
            country = if (isAzamChannel || nameLower.contains("utv") || nameLower.contains("crown")) "Tanzania" else "International",
            countryCode = if (isAzamChannel || nameLower.contains("utv") || nameLower.contains("crown")) "TZ" else "US",
            featured = isAzamChannel || entry.category.equals("Sports", true) || entry.category.equals("Movies", true),
            isLiveBroadcast = true,
            isAzam = isAzamChannel,
            embedUrl = "",
            embeddedHtml = "",
            isFromNeliTvServer = true
        )
    }

    private fun normalizeHex(raw: String): String =
        raw.trim().replace("-", "").replace(" ", "").lowercase(Locale.US)
}
