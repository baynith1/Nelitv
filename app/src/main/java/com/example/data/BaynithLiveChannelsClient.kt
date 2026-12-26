package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.model.LiveChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Trusted Baynith Live TV Backend Client (`https://baynith-tv.base44.app/functions/serverApi?path=/123/channels`):
 * - Caches all 117+ server channels in RAM + SharedPreferences disk cache so leaving & returning
 *   to Live TV or Homepage renders in 0ms without re-downloading.
 * - Automatically syncs newly added admin channels in the background without duplicating existing
 *   built-in channels and without changing existing channel names or logos.
 */
object BaynithLiveChannelsClient {

    private const val TAG = "BaynithLiveClient"
    const val SERVER_CHANNELS_URL = "https://baynith-tv.base44.app/functions/serverApi?path=/123/channels"
    private const val PREFS_NAME = "neli_baynith_live_channels_cache_v1"
    private const val KEY_RAW_JSON = "baynith_channels_json"
    private const val KEY_LAST_SYNC_MS = "baynith_channels_last_sync_ms"
    private const val REFRESH_INTERVAL_MS = 10L * 60L * 1000L // 10 minutes background cache TTL

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val isSyncing = AtomicBoolean(false)

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var lastSyncedAtMs: Long = 0L

    private val _serverChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val serverChannels: StateFlow<List<LiveChannel>> = _serverChannels.asStateFlow()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Exact curated Baynith `/embed-live/...` mappings provided by the channel owner.
     * Existing channel names and logos are strictly preserved (except Nickelodeon's updated logo).
     */
    data class ExactBaynithOverride(
        val matchKeys: Set<String>,
        val embedUrl: String,
        val logoOverride: String? = null
    )

    val EXACT_EMBED_OVERRIDES: List<ExactBaynithOverride> = listOf(
        ExactBaynithOverride(
            matchKeys = setOf("azamone", "azamonehd", "azam1"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120051"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamtwo", "azamtwohd", "azam2"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120052"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("sinemazetu", "sinemazetuhd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd0"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("utv", "utvhd", "azamutv"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5f0"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("kix", "kixmovies", "kixhd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ef"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("crowntv", "clowntv", "crown", "clown"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ee"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("nickelodeon", "nickelodeonhd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd4",
            logoOverride = "https://i.scdn.co/image/ab6761610000e5eb48c209065ea0afd328c8d43e"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport1", "azamsports1", "azamsports1hd", "azamsport1hd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120053"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport2", "azamsports2", "azamsports2hd", "azamsport2hd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120054"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport3", "azamsports3", "azamsports3hd", "azamsport3hd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120055"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport4", "azamsports4", "azamsports4hd", "azamsport4hd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120056"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport5", "azamsports5", "azamsports5hd", "azamsport5hd"),
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120057"
        )
    )

    fun buildStandardEmbedHtml(embedUrl: String, title: String): String {
        val safeUrl = embedUrl.trim()
        val safeTitle = title.replace("\"", "&quot;")
        return """<iframe src="$safeUrl" title="$safeTitle" width="100%" height="100%" style="aspect-ratio:16/9;border:0;" allow="autoplay; fullscreen; encrypted-media; picture-in-picture" allowfullscreen></iframe>"""
    }

    fun normalizeMatchKey(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace("live", "")
            .replace("channel", "")
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
    }

    fun findExactOverrideForChannel(name: String, slug: String = ""): ExactBaynithOverride? {
        val k1 = normalizeMatchKey(name)
        val k2 = normalizeMatchKey(slug)
        return EXACT_EMBED_OVERRIDES.firstOrNull { ov ->
            (k1.isNotBlank() && k1 in ov.matchKeys) || (k2.isNotBlank() && k2 in ov.matchKeys)
        }
    }

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        if (prefs == null) {
            prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        if (initialized.compareAndSet(false, true)) {
            loadFromDiskCacheSync()
        }
        syncAsync(forceRefresh = false)
    }

    private fun loadFromDiskCacheSync() {
        val sp = prefs ?: return
        val cachedJson = sp.getString(KEY_RAW_JSON, "").orEmpty()
        lastSyncedAtMs = sp.getLong(KEY_LAST_SYNC_MS, 0L)
        if (cachedJson.isNotBlank()) {
            val parsed = runCatching { parseChannelsJson(cachedJson) }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) {
                _serverChannels.value = parsed
                ChannelRepository.refreshLiveChannels()
            }
        }
    }

    fun syncAsync(forceRefresh: Boolean = false) {
        scope.launch {
            syncNow(forceRefresh = forceRefresh)
        }
    }

    suspend fun syncNow(forceRefresh: Boolean = false): List<LiveChannel> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = _serverChannels.value
        if (!forceRefresh && cached.isNotEmpty() && lastSyncedAtMs > 0L && (now - lastSyncedAtMs) < REFRESH_INTERVAL_MS) {
            return@withContext cached
        }
        if (!isSyncing.compareAndSet(false, true)) {
            return@withContext cached
        }
        try {
            val req = Request.Builder()
                .url(SERVER_CHANNELS_URL)
                .header("Accept", "application/json")
                .header("User-Agent", "NeliPlay-Android/2.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.isNotBlank()) {
                    val parsed = parseChannelsJson(body)
                    if (parsed.isNotEmpty()) {
                        _serverChannels.value = parsed
                        lastSyncedAtMs = System.currentTimeMillis()
                        prefs?.edit()
                            ?.putString(KEY_RAW_JSON, body)
                            ?.putLong(KEY_LAST_SYNC_MS, lastSyncedAtMs)
                            ?.apply()
                        ChannelRepository.refreshLiveChannels()
                        Log.i(TAG, "Synced ${parsed.size} live channels from Baynith backend.")
                        return@withContext parsed
                    }
                } else {
                    Log.w(TAG, "Baynith server HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Baynith server sync skipped: ${e.message}")
        } finally {
            isSyncing.set(false)
        }
        return@withContext _serverChannels.value
    }

    fun parseChannelsJson(rawJson: String): List<LiveChannel> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return emptyList()
        val array: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("channels")
                    ?: obj.optJSONArray("data")
                    ?: obj.optJSONObject("data")?.optJSONArray("channels")
                    ?: obj.optJSONArray("items")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }

        val out = ArrayList<LiveChannel>(array.length())
        val seenIds = HashSet<String>(array.length() * 2)
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val rawId = item.optString("id", "").trim()
            val rawName = item.optString("name", "").trim()
                .ifBlank { item.optString("title", "").trim() }
            if (rawName.isBlank()) continue

            val embedUrl = item.optString("embed_url", "").trim()
            val watchUrl = item.optString("watch_url", "").trim()
            val playbackEndpoint = item.optString("playback_endpoint", "").trim()
            val directStream = item.optString("stream_url", item.optString("streamUrl", "")).trim()
            val embedCode = item.optString("embed_code", "").trim()
            val embedCodeSrcUrl = if (embedCode.contains("<iframe", ignoreCase = true)) {
                Regex("""src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(embedCode)
                    ?.groupValues?.getOrNull(1)
                    .orEmpty()
                    .trim()
            } else {
                ""
            }

            val primaryUrl = when {
                embedUrl.isNotBlank() -> embedUrl
                embedCodeSrcUrl.isNotBlank() -> embedCodeSrcUrl
                watchUrl.isNotBlank() -> watchUrl
                directStream.isNotBlank() -> directStream
                else -> continue
            }

            val id = if (rawId.isNotBlank()) "baynith_$rawId" else "baynith_${normalizeMatchKey(rawName)}"
            if (!seenIds.add(id)) continue

            val logo = item.optString("logo", item.optString("thumbnailUrl", "")).trim()
            val rawCategory = item.optString("category", "").trim()
            val rawGroup = item.optString("group", "").trim()
            val rawCountry = item.optString("country", "").trim()
            val language = item.optString("language", "sw").trim().ifBlank { "sw" }
            val description = item.optString("description", "").trim()
                .ifBlank { "$rawName Live HD • ${rawCategory.ifBlank { "Live TV" }}" }

            val (resolvedCountryCode, resolvedCountryName) = resolveCountry(rawCountry, rawName)
            val categories = buildList {
                if (rawCategory.isNotBlank()) add(rawCategory.lowercase(Locale.US))
                if (rawGroup.isNotBlank() && !rawGroup.equals("other", true)) add(rawGroup.lowercase(Locale.US))
                if (resolvedCountryCode == "TZ") add("tanzania")
                if (resolvedCountryCode == "KE") add("kenya")
                if (isEmpty()) add("entertainment")
            }.distinct()

            val isEmbedChannel = embedUrl.isNotBlank() ||
                embedCode.isNotBlank() ||
                primaryUrl.contains("/embed-live/", ignoreCase = true) ||
                primaryUrl.contains("/embed/", ignoreCase = true)

            val nameLower = rawName.lowercase(Locale.US)
            val isAzamChannel = nameLower.contains("azam") || nameLower.contains("sinema zetu")

            out.add(
                LiveChannel(
                    id = id,
                    slug = rawId.ifBlank { normalizeMatchKey(rawName) },
                    name = rawName,
                    description = description,
                    streamUrl = primaryUrl,
                    backupStreamUrl = playbackEndpoint.ifBlank { watchUrl },
                    backupStreamUrls = listOfNotNull(
                        playbackEndpoint.takeIf { it.isNotBlank() },
                        watchUrl.takeIf { it.isNotBlank() && it != primaryUrl }
                    ),
                    streamFormat = if (isEmbedChannel) "embedded" else "hls",
                    thumbnailUrl = logo,
                    categories = categories,
                    language = language,
                    encryptionType = "none",
                    country = resolvedCountryName,
                    countryCode = resolvedCountryCode,
                    featured = isAzamChannel || rawCategory.equals("Sports", true) || rawCategory.equals("Movies", true),
                    isLiveBroadcast = true,
                    isAzam = isAzamChannel,
                    embedUrl = embedUrl.ifBlank { if (isEmbedChannel) primaryUrl else "" },
                    embeddedHtml = embedCode.ifBlank {
                        if (isEmbedChannel) buildStandardEmbedHtml(primaryUrl, rawName) else ""
                    },
                    isFromNeliTvServer = true
                )
            )
        }
        return out
    }

    private fun resolveCountry(rawCountry: String, channelName: String): Pair<String, String> {
        val clean = rawCountry.trim().uppercase(Locale.US)
        val entry = if (clean.isNotBlank()) {
            com.example.model.WorldCountriesDirectory.findByCodeOrName(clean)
        } else {
            null
        }
        if (entry != null && entry.code != "ALL") {
            return entry.code to entry.name
        }
        val lowerName = channelName.lowercase(Locale.US)
        if (lowerName.contains("azam") || lowerName.contains("sinema zetu") || lowerName.contains("tbc") ||
            lowerName.contains("zbc") || lowerName.contains("wasafi") || lowerName.contains("utv") ||
            lowerName.contains("tanzania") || lowerName.contains("eatv") || lowerName.contains("star tv")
        ) {
            return "TZ" to "Tanzania"
        }
        if (clean.length == 2) return clean to clean
        return "TZ" to "Tanzania"
    }

    private data class CachedDirectResolution(
        val resolvedChannel: LiveChannel?,
        val fetchedAtMs: Long
    )

    private val directResolutionCache = java.util.concurrent.ConcurrentHashMap<String, CachedDirectResolution>()
    private const val DIRECT_RESOLUTION_TTL_MS = 90_000L

    private val directResolveClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Attempts to resolve a Baynith Live TV channel's `playback_endpoint` into a native playable
     * HLS / MP4 / ClearKey-DASH [LiveChannel] so playback runs in native ExoPlayer (+ in-process
     * software [com.example.player.Mp4CencDecryptor] for ClearKey) without invoking WebView EME /
     * Android `DrmHalHidl`. Returns `null` cleanly if the channel is embed-only or unreachable.
     */
    suspend fun resolveDirectPlayback(channel: LiveChannel): LiveChannel? = withContext(Dispatchers.IO) {
        val endpoint = extractPlaybackEndpoint(channel) ?: return@withContext null
        val now = System.currentTimeMillis()
        val cached = directResolutionCache[endpoint]
        if (cached != null && (now - cached.fetchedAtMs) < DIRECT_RESOLUTION_TTL_MS) {
            return@withContext cached.resolvedChannel
        }

        val resolved: LiveChannel? = runCatching {
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .header("Referer", "https://baynith-tv.base44.app/")
                .header("Origin", "https://baynith-tv.base44.app")
                .header("User-Agent", "NeliPlay-Android/2.0")
                .build()
            directResolveClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty().trim()
                if (body.isBlank() || !body.startsWith("{")) return@use null
                parseDirectPlaybackResponse(channel, body)
            }
        }.getOrNull()

        directResolutionCache[endpoint] = CachedDirectResolution(resolved, now)
        resolved
    }

    private fun extractPlaybackEndpoint(channel: LiveChannel): String? {
        val candidates = listOf(channel.backupStreamUrl) + channel.backupStreamUrls
        val explicit = candidates.firstOrNull { url ->
            url.contains("baynith-tv.base44.app", ignoreCase = true) &&
                (url.contains("/live/play", ignoreCase = true) || url.contains("playback", ignoreCase = true))
        }
        if (!explicit.isNullOrBlank()) return explicit.trim()

        val rawEmbed = channel.embedUrl.ifBlank { channel.streamUrl }.trim()
        val match = Regex("""baynith-tv\.base44\.app/embed-live/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(rawEmbed)
        val embedChannelId = match?.groupValues?.getOrNull(1).orEmpty().trim()
        if (embedChannelId.isBlank()) return null
        return "https://baynith-tv.base44.app/functions/serverApi?path=/api/v1/live/play&channel=$embedChannelId"
    }

    private fun parseDirectPlaybackResponse(channel: LiveChannel, rawJson: String): LiveChannel? {
        val root = JSONObject(rawJson)
        val nested = root.optJSONObject("data")
            ?: root.optJSONObject("playback")
            ?: root.optJSONObject("stream")
            ?: root

        val urlKeys = listOf(
            "hls_url", "m3u8_url", "stream_url", "streamUrl", "playback_url", "playbackUrl",
            "dash_url", "mpd_url", "manifest_url", "manifestUrl", "url", "src"
        )
        var directUrl = ""
        for (obj in listOf(nested, root)) {
            for (key in urlKeys) {
                val candidate = obj.optString(key, "").trim()
                if (candidate.startsWith("http", ignoreCase = true) &&
                    !candidate.contains("/embed-live/", ignoreCase = true) &&
                    !candidate.contains("/embed/", ignoreCase = true) &&
                    !candidate.contains("/watch", ignoreCase = true)
                ) {
                    directUrl = candidate
                    break
                }
            }
            if (directUrl.isNotBlank()) break
        }
        if (directUrl.isBlank()) return null

        val clearKeys = linkedMapOf<String, String>()
        fun collectKeysFrom(obj: JSONObject?) {
            if (obj == null) return
            val singleKid = obj.optString("kid", obj.optString("keyId", "")).trim()
            val singleKey = obj.optString("key", "").trim()
            if (singleKid.isNotBlank() && singleKey.isNotBlank()) {
                clearKeys[singleKid] = singleKey
            }
            listOf("clearKeys", "clearkeys", "keys").forEach { k ->
                val mapObj = obj.optJSONObject(k)
                if (mapObj != null) {
                    val it = mapObj.keys()
                    while (it.hasNext()) {
                        val kid = it.next().trim()
                        val keyVal = mapObj.optString(kid, "").trim()
                        if (kid.isNotBlank() && keyVal.isNotBlank()) {
                            clearKeys[kid] = keyVal
                        }
                    }
                }
            }
        }
        collectKeysFrom(nested)
        collectKeysFrom(nested.optJSONObject("drm"))
        collectKeysFrom(nested.optJSONObject("drm")?.optJSONObject("clearkey"))
        collectKeysFrom(root)
        collectKeysFrom(root.optJSONObject("drm"))

        val lowerUrl = directUrl.lowercase(Locale.US)
        val isDash = lowerUrl.contains(".mpd") || lowerUrl.contains("/dash/")
        val isWidevineOnly = (nested.optString("drm_type", "").equals("widevine", true) ||
            nested.optJSONObject("drm")?.optString("type", "").equals("widevine", true)) && clearKeys.isEmpty()
        if (isWidevineOnly) return null

        val format = when {
            isDash -> "dash"
            lowerUrl.contains(".mp4") -> "mp4"
            else -> "hls"
        }

        return channel.copy(
            streamUrl = directUrl,
            streamFormat = format,
            encryptionType = if (clearKeys.isNotEmpty()) "clearkey" else "none",
            clearKeys = channel.clearKeys + clearKeys,
            embedUrl = "",
            embeddedHtml = "",
            widevineLicenseUrl = "",
            widevineAuthToken = ""
        )
    }
}
