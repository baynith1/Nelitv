package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.model.LiveChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Live TV Streaming Client for Base44 AI Server (`https://baynith-tv.base44.app/functions/serverApi`):
 *
 * 1. Channel list (session-only RAM cache — NEVER persists resolved URLs or keys to disk):
 *    `GET https://baynith-tv.base44.app/functions/serverApi?path=/123/channels`
 *
 * 2. Playback resolution (always resolved at runtime so server source changes need zero app updates):
 *    `GET https://baynith-tv.base44.app/functions/serverApi?path=/api/v1/live/play&channel=<CHANNEL_ID>`
 *    (appends `&fresh=1` on forced retry/recovery)
 *    Returns: `{ stream_url, stream_type, kid, clear_key, expires_in, renew_after, manifest_url, relay }`
 *
 * 3. Exact Playback Rules:
 *    - `stream_type == "dash"` AND `kid` + `clear_key` present:
 *        MUST load `"https://baynith-tv.base44.app" + manifest_url` (NOT `stream_url`) with ClearKey `{ kid: clear_key }`.
 *    - `stream_type == "hls"`:
 *        Play `stream_url` directly with ExoPlayer HLS.
 *    - `stream_type == "dash"` with NO `kid`:
 *        Play `stream_url` directly with ExoPlayer DASH (no DRM).
 *
 * 4. Silent Renewal (every `renew_after` seconds):
 *    - Re-resolves ticket into RAM in the background ONLY for the active channel WITHOUT interrupting playback.
 *    - Active player only swaps manifest if playback actually breaks (error, stall > 6s, or HTTP 4xx/5xx).
 *    - On failed swap or Retry button, calls the endpoint with `&fresh=1`.
 */
object BaynithLiveChannelsClient {

    private const val TAG = "BaynithLiveClient"

    /**
     * Kill-switch for the external Baynith / Base44 server (`baynith-tv.base44.app`).
     * While `false`, ALL requests to `baynith-tv.base44.app` are blocked and `channels.json`
     * via [ChannelsJsonStreamResolver] acts as the main live TV server.
     */
    const val BAYNITH_SERVER_ENABLED: Boolean = false

    const val BASE44_API_ORIGIN = "https://baynith-tv.base44.app"
    const val SERVER_API_BASE = "$BASE44_API_ORIGIN/functions/serverApi"
    const val SERVER_CHANNELS_URL = "$SERVER_API_BASE?path=/123/channels"
    const val TICKET_SAFETY_MARGIN_MS = 120_000L
    private const val DEFAULT_EXPIRES_IN_SEC = 3600L
    private const val DEFAULT_RENEW_AFTER_SEC = 3240L
    private const val SESSION_CHANNEL_LIST_TTL_MS = 15L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val isSyncing = AtomicBoolean(false)

    // Session-only in-memory timestamp (NEVER persisted to SharedPreferences/localStorage)
    @Volatile
    private var lastSyncedAtMs: Long = 0L

    private val _serverChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val serverChannels: StateFlow<List<LiveChannel>> = _serverChannels.asStateFlow()

    private val sharedConnectionPool
        get() = com.example.player.NeliLocalStreamEngine.sharedConnectionPool

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dns(com.example.player.NeliLocalStreamEngine.NeliCachingDns)
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val directResolveClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .dns(com.example.player.NeliLocalStreamEngine.NeliCachingDns)
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Exact curated Base44 channel ID mappings (ID stays stable even when server changes stream source).
     * Never stores hardcoded stream URLs or ClearKeys.
     */
    data class ExactBaynithOverride(
        val matchKeys: Set<String>,
        val base44ChannelId: String,
        val alternateBase44ChannelIds: List<String> = emptyList(),
        val streamFormat: String = "dash",
        val drmType: String = "clearkey",
        val logoOverride: String? = null
    ) {
        val embedUrl: String
            get() = "$BASE44_API_ORIGIN/embed-live/$base44ChannelId"

        val playbackEndpointUrl: String
            get() = buildLivePlayEndpoint(base44ChannelId, fresh = false)
    }

    fun buildLivePlayEndpoint(channelId: String, fresh: Boolean = false): String {
        val cleanId = Uri.encode(channelId.trim())
        val base = "$SERVER_API_BASE?path=/api/v1/live/play&channel=$cleanId"
        return if (fresh) "$base&fresh=1" else base
    }

    fun toAbsoluteBase44Url(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        return if (trimmed.startsWith("/")) {
            "$BASE44_API_ORIGIN$trimmed"
        } else {
            "$BASE44_API_ORIGIN/$trimmed"
        }
    }

    val EXACT_EMBED_OVERRIDES: List<ExactBaynithOverride> = listOf(
        ExactBaynithOverride(
            matchKeys = setOf("azamone", "azamonehd", "azam1"),
            base44ChannelId = "6b2f1f250e11253066120051",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamtwo", "azamtwohd", "azam2"),
            base44ChannelId = "6b2f1f250e11253066120052",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport1", "azamsports1", "azamsports1hd", "azamsport1hd"),
            base44ChannelId = "6b2f1f250e11253066120053",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport2", "azamsports2", "azamsports2hd", "azamsport2hd"),
            base44ChannelId = "6b2f1f250e11253066120054",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport3", "azamsports3", "azamsports3hd", "azamsport3hd"),
            base44ChannelId = "6b2f1f250e11253066120055",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport4", "azamsports4", "azamsports4hd", "azamsport4hd"),
            base44ChannelId = "6b2f1f250e11253066120056",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("azamsport5", "azamsports5", "azamsports5hd", "azamsport5hd"),
            base44ChannelId = "6b2f1f250e11253066120057",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("sinemazetu", "sinemazetuhd"),
            base44ChannelId = "6b2f215e19088d6c3f28acd0",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("crowntv", "clowntv", "crown", "clown"),
            base44ChannelId = "6b2f215e19088d6c3f28acd1",
            alternateBase44ChannelIds = listOf("6b2f2f3e3875a5e0e2acc5ee"),
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("utv", "utvhd", "azamutv"),
            base44ChannelId = "6b2f215e19088d6c3f28acd2",
            alternateBase44ChannelIds = listOf("6b2f2f3e3875a5e0e2acc5f0"),
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("kix", "kixmovies", "kixhd"),
            base44ChannelId = "6b2f2f3e3875a5e0e2acc5ef",
            streamFormat = "dash",
            drmType = "clearkey"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("nickelodeon", "nickelodeonhd"),
            base44ChannelId = "6b2f215e19088d6c3f28acd4",
            streamFormat = "dash",
            drmType = "clearkey",
            logoOverride = "https://i.scdn.co/image/ab6761610000e5eb48c209065ea0afd328c8d43e"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("babysharktv", "babyshark"),
            base44ChannelId = "6b2f26af9a76aa2080abb3c5",
            streamFormat = "hls",
            drmType = "none"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("popanimationnetwork", "popanimation", "popkids"),
            base44ChannelId = "6a5c847f5f426877ab84428e",
            streamFormat = "hls",
            drmType = "none"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("tinypop"),
            base44ChannelId = "6a5c84416754cf3355e678af",
            streamFormat = "hls",
            drmType = "none"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("catholictv"),
            base44ChannelId = "6a5c84241473ab37053aede5",
            streamFormat = "hls",
            drmType = "none"
        ),
        ExactBaynithOverride(
            matchKeys = setOf("tomandjerry"),
            base44ChannelId = "6a5c83b92923102bc1be6243",
            streamFormat = "hls",
            drmType = "none"
        )
    )

    /**
     * In-RAM-only playback ticket resolved from Base44 `/functions/serverApi?path=/api/v1/live/play&channel=<ID>`.
     * Never persisted to SharedPreferences or disk.
     */
    data class Base44PlaybackTicket(
        val channelId: String,
        val streamUrl: String, // Effective playable URL (absolute manifest_url for ClearKey DASH, stream_url for HLS / plain DASH)
        val rawStreamUrl: String = streamUrl,
        val manifestUrl: String = "",
        val streamFormat: String, // "dash" | "hls"
        val clearKeys: Map<String, String> = emptyMap(),
        val licenseUrl: String? = null,
        val authToken: String? = null,
        val relay: Boolean = false,
        val expiresInSec: Long = DEFAULT_EXPIRES_IN_SEC,
        val renewAfterSec: Long = DEFAULT_RENEW_AFTER_SEC,
        val expiresAtMs: Long,
        val fetchedAtMs: Long = System.currentTimeMillis(),
        val httpStatusCode: Int = 200,
        val isBackupServer: Boolean = false
    ) {
        val hasClearKeyDrm: Boolean
            get() = clearKeys.isNotEmpty()

        val renewDelayMs: Long
            get() {
                val configured = renewAfterSec.takeIf { it >= 30L }?.times(1000L)
                if (configured != null) return configured
                val remaining = (expiresAtMs - System.currentTimeMillis()) - TICKET_SAFETY_MARGIN_MS
                return remaining.coerceAtLeast(30_000L)
            }

        fun isStillValid(nowMs: Long = System.currentTimeMillis()): Boolean {
            return streamUrl.isNotBlank() && (expiresAtMs <= 0L || nowMs < expiresAtMs)
        }

        fun isExpiringSoon(nowMs: Long = System.currentTimeMillis()): Boolean {
            if (expiresAtMs <= 0L) return false
            val renewDeadlineMs = fetchedAtMs + (renewAfterSec.coerceAtLeast(30L) * 1000L)
            return nowMs >= renewDeadlineMs || (expiresAtMs - nowMs) < TICKET_SAFETY_MARGIN_MS
        }

        fun isFreshAndUsable(nowMs: Long = System.currentTimeMillis()): Boolean {
            return isStillValid(nowMs) && !isExpiringSoon(nowMs)
        }

        fun applyTo(channel: LiveChannel): LiveChannel {
            val resolvedFormat = streamFormat.ifBlank {
                if (streamUrl.contains("/api/v1/manifest", ignoreCase = true) ||
                    streamUrl.contains(".mpd", ignoreCase = true) ||
                    streamUrl.contains("/dash/", ignoreCase = true)
                ) {
                    "dash"
                } else {
                    "hls"
                }
            }
            val resolvedEnc = when {
                clearKeys.isNotEmpty() -> "clearkey"
                !licenseUrl.isNullOrBlank() -> "widevine"
                else -> "none"
            }
            return channel.copy(
                slug = channelId.ifBlank { channel.slug },
                streamUrl = streamUrl,
                streamFormat = resolvedFormat,
                encryptionType = resolvedEnc,
                clearKeys = if (clearKeys.isNotEmpty()) clearKeys else emptyMap(),
                widevineLicenseUrl = if (resolvedEnc == "widevine") licenseUrl.orEmpty() else "",
                widevineAuthToken = if (resolvedEnc == "widevine") authToken.orEmpty() else "",
                embedUrl = "",
                embeddedHtml = "",
                isFromNeliTvServer = true
            )
        }
    }

    data class TicketResolveResult(
        val ticket: Base44PlaybackTicket?,
        val lastHttpCode: Int = 0,
        val errorMessage: String? = null
    )

    // Session-only in-memory ticket cache (NEVER written to SharedPreferences or disk)
    private val ticketCache = ConcurrentHashMap<String, Base44PlaybackTicket>()

    private data class PrefetchedManifestEntry(
        val xml: String,
        val fetchedAtMs: Long
    )

    // Short-lived (8s TTL) session-only RAM manifest prefetch cache for < 1s first frame
    private val prefetchedManifestCache = ConcurrentHashMap<String, PrefetchedManifestEntry>()
    private const val PREFETCH_MANIFEST_TTL_MS = 8_000L

    @Volatile
    private var lastPriorityPrewarmMs: Long = 0L

    @Volatile
    private var activeRenewalJob: Job? = null

    @Volatile
    private var activeRenewalChannelKey: String = ""

    private data class BackupJsonChannel(
        val id: String,
        val name: String,
        val streamFormat: String,
        val streamUrl: String,
        val clearKeys: Map<String, String>
    )

    private val backupChannelsById = ConcurrentHashMap<String, BackupJsonChannel>()
    private val backupChannelsByNormName = ConcurrentHashMap<String, BackupJsonChannel>()
    private val backupCatalogLoaded = AtomicBoolean(false)

    @Volatile
    private var appContextRef: Context? = null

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
        val rawSlug = slug.trim()
        return EXACT_EMBED_OVERRIDES.firstOrNull { ov ->
            (k1.isNotBlank() && k1 in ov.matchKeys) ||
                (k2.isNotBlank() && k2 in ov.matchKeys) ||
                (rawSlug.isNotBlank() && (rawSlug.equals(ov.base44ChannelId, ignoreCase = true) ||
                    ov.alternateBase44ChannelIds.any { it.equals(rawSlug, ignoreCase = true) }))
        }
    }

    fun isManagedNativeBase44Channel(channel: LiveChannel): Boolean {
        return resolveBase44ChannelIds(channel).isNotEmpty()
    }

    fun resolveBase44ChannelId(channel: LiveChannel): String? {
        return resolveBase44ChannelIds(channel).firstOrNull()
    }

    fun resolveBase44ChannelIds(channel: LiveChannel): List<String> {
        val out = LinkedHashSet<String>()
        val ov = findExactOverrideForChannel(channel.name, channel.slug)
        if (ov != null) {
            out.add(ov.base44ChannelId)
            out.addAll(ov.alternateBase44ChannelIds)
        }
        val cleanId = channel.id.trim()
        if (cleanId.startsWith("baynith_", ignoreCase = true)) {
            val raw = cleanId.removePrefix("baynith_").trim()
            if (raw.matches(Regex("^[A-Za-z0-9_-]{8,48}$"))) out.add(raw)
        } else if (cleanId.matches(Regex("^[a-fA-F0-9]{24}$"))) {
            out.add(cleanId)
        }
        val cleanSlug = channel.slug.trim()
        if (cleanSlug.matches(Regex("^[a-fA-F0-9]{24}$"))) {
            out.add(cleanSlug)
        }
        val urlsToInspect = listOf(channel.embedUrl, channel.streamUrl, channel.backupStreamUrl) + channel.backupStreamUrls
        urlsToInspect.forEach { rawUrl ->
            if (rawUrl.isBlank()) return@forEach
            Regex("""baynith-tv\.base44\.app/(?:embed-live|api/channels)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
                .find(rawUrl)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
            Regex("""[?&]channel=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
                .find(rawUrl)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        }
        return out.toList()
    }

    fun initialize(context: Context) {
        val appCtx = context.applicationContext ?: context
        appContextRef = appCtx
        ensureBackupChannelsJsonLoaded(appCtx)
        ChannelsJsonStreamResolver.initialize(appCtx)
        if (!BAYNITH_SERVER_ENABLED) {
            val primaryFromJson = ChannelsJsonStreamResolver.catalogChannels.value
            if (primaryFromJson.isNotEmpty()) {
                _serverChannels.value = primaryFromJson
                lastSyncedAtMs = System.currentTimeMillis()
                ChannelRepository.refreshLiveChannels()
            }
            return
        }
        if (initialized.compareAndSet(false, true)) {
            // Clear any legacy persisted stream URLs/keys from older app versions (never persist URLs/keys)
            runCatching {
                appCtx
                    .getSharedPreferences("neli_baynith_live_channels_cache_v1", Context.MODE_PRIVATE)
                    ?.edit()?.clear()?.apply()
            }
            preconnectToStreamHosts()
            prewarmPriorityChannelsAsync()
        }
        syncAsync(forceRefresh = false)
    }

    private fun ensureBackupChannelsJsonLoaded(context: Context? = appContextRef) {
        if (backupCatalogLoaded.get()) return
        val ctx = context ?: return
        if (!backupCatalogLoaded.compareAndSet(false, true)) return
        runCatching {
            val raw = ctx.assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(raw)
            val arr = root.optJSONArray("channels") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                val streamUrl = obj.optString("streamUrl", obj.optString("stream_url", "")).trim()
                if (streamUrl.isBlank()) continue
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
                        val kid = it.next().trim()
                        val kVal = ckObj.optString(kid, "").trim()
                        if (kid.isNotBlank() && kVal.isNotBlank()) {
                            keysMap[kid] = kVal
                        }
                    }
                }
                val entry = BackupJsonChannel(
                    id = id,
                    name = name,
                    streamFormat = format,
                    streamUrl = streamUrl,
                    clearKeys = keysMap
                )
                if (id.isNotBlank()) {
                    backupChannelsById[id.lowercase(Locale.US)] = entry
                }
                val norm = normalizeMatchKey(name)
                if (norm.isNotBlank()) {
                    backupChannelsByNormName[norm] = entry
                }
                findExactOverrideForChannel(name, id)?.let { ov ->
                    backupChannelsById[ov.base44ChannelId.lowercase(Locale.US)] = entry
                    ov.alternateBase44ChannelIds.forEach { alt ->
                        backupChannelsById[alt.lowercase(Locale.US)] = entry
                    }
                    ov.matchKeys.forEach { mk ->
                        backupChannelsByNormName[mk] = entry
                    }
                }
            }
            Log.i(TAG, "Loaded ${backupChannelsById.size} backup entries from bundled channels.json")
        }.onFailure {
            backupCatalogLoaded.set(false)
            Log.w(TAG, "Could not load backup channels.json: ${it.message}")
        }
    }

    /**
     * Returns the backup server ticket from bundled `channels.json` if Baynith TV (Base44)
     * fails to resolve or fails/stalls with a black screen after testing.
     */
    fun getChannelsJsonBackupTicket(channel: LiveChannel): Base44PlaybackTicket? {
        ensureBackupChannelsJsonLoaded()
        val candidateIds = buildList {
            addAll(resolveBase44ChannelIds(channel))
            val cleanId = channel.id.removePrefix("baynith_").trim()
            if (cleanId.isNotBlank()) add(cleanId)
            if (channel.slug.isNotBlank()) add(channel.slug.trim())
        }
        var matched: BackupJsonChannel? = null
        for (cid in candidateIds) {
            matched = backupChannelsById[cid.lowercase(Locale.US)]
            if (matched != null) break
        }
        if (matched == null) {
            val normName = normalizeMatchKey(channel.name)
            if (normName.isNotBlank()) {
                matched = backupChannelsByNormName[normName]
            }
        }
        val entry = matched ?: return null
        if (entry.streamUrl.isBlank()) return null

        val now = System.currentTimeMillis()
        val parsedExp = parseExpiresAtMs(null, entry.streamUrl)
        val expiresAtMs = if (parsedExp > now) parsedExp else now + (6L * 3600L * 1000L)
        preconnectToStreamHosts(listOf(entry.streamUrl))
        return Base44PlaybackTicket(
            channelId = entry.id.ifBlank { resolveBase44ChannelId(channel).orEmpty() },
            streamUrl = entry.streamUrl,
            rawStreamUrl = entry.streamUrl,
            manifestUrl = "",
            streamFormat = entry.streamFormat,
            clearKeys = entry.clearKeys,
            licenseUrl = null,
            authToken = null,
            relay = false,
            expiresInSec = ((expiresAtMs - now) / 1000L).coerceAtLeast(300L),
            renewAfterSec = DEFAULT_RENEW_AFTER_SEC,
            expiresAtMs = expiresAtMs,
            fetchedAtMs = now,
            httpStatusCode = 200,
            isBackupServer = true
        )
    }

    /**
     * Pre-warms DNS and HTTP/2 TLS connections in PARALLEL on ExoPlayer's shared ConnectionPool
     * for `https://baynith-tv.base44.app` AND `https://clver.store` (plus any extra CDN hosts)
     * so clicking a channel reaches first frame in under 1 second.
     */
    fun preconnectToStreamHosts(extraHostUrls: List<String> = emptyList()) {
        if (!BAYNITH_SERVER_ENABLED) {
            ChannelsJsonStreamResolver.preconnectToPrimaryHosts()
            return
        }
        val targets = buildList {
            add("$BASE44_API_ORIGIN/")
            add("https://clver.store/")
            extraHostUrls.forEach { u ->
                val parsed = runCatching { Uri.parse(u) }.getOrNull()
                val scheme = parsed?.scheme
                val host = parsed?.host
                if (!scheme.isNullOrBlank() && !host.isNullOrBlank()) {
                    add("$scheme://$host/")
                }
            }
        }.distinct()
        targets.forEach { originUrl ->
            scope.launch {
                runCatching {
                    val req = Request.Builder()
                        .url(originUrl)
                        .head()
                        .header("User-Agent", com.example.player.TokenManager.USER_AGENT)
                        .header("Accept", "*/*")
                        .build()
                    com.example.player.NeliLocalStreamEngine.liveStreamHttpClient
                        .newCall(req)
                        .execute()
                        .close()
                }
            }
        }
    }

    /**
     * Pre-warms top priority Azam / Live TV tickets in session-only RAM (never persisted to disk)
     * in parallel at app start so opening Azam One / Two / Sport 1-5 starts in < 1 second.
     */
    fun prewarmPriorityChannelsAsync(force: Boolean = false) {
        if (!BAYNITH_SERVER_ENABLED) {
            ChannelsJsonStreamResolver.prewarmPriorityChannelsAsync()
            return
        }
        val now = System.currentTimeMillis()
        if (!force && lastPriorityPrewarmMs > 0L && (now - lastPriorityPrewarmMs) < 90_000L) {
            return
        }
        lastPriorityPrewarmMs = now
        val priorityIds = listOf(
            "6b2f1f250e11253066120053", // Azam Sport 1
            "6b2f1f250e11253066120051", // Azam One
            "6b2f1f250e11253066120054", // Azam Sport 2
            "6b2f1f250e11253066120052", // Azam Two
            "6b2f1f250e11253066120055", // Azam Sport 3
            "6b2f215e19088d6c3f28acd0"  // Sinema Zetu
        )
        priorityIds.forEach { cid ->
            scope.launch {
                val existing = ticketCache[cid]
                if (!force && existing != null && existing.isFreshAndUsable()) {
                    return@launch
                }
                val endpoint = buildLivePlayEndpoint(cid, fresh = false)
                val (fetched, _, _) = fetchTicketFromEndpoint(cid, endpoint)
                if (fetched != null && fetched.isStillValid()) {
                    ticketCache[cid] = fetched
                    preconnectToStreamHosts(listOf(fetched.rawStreamUrl))
                }
            }
        }
    }

    /**
     * Consumes a fresh (<= 8s old) prefetched Base44 MPD manifest from session RAM for 0ms ExoPlayer startup.
     * Single-use consumption guarantees subsequent DASH live-edge reloads always hit the live server.
     */
    fun consumeFreshPrefetchedManifest(manifestUrl: String): String? {
        val entry = prefetchedManifestCache.remove(manifestUrl) ?: return null
        val ageMs = System.currentTimeMillis() - entry.fetchedAtMs
        return if (ageMs in 0..PREFETCH_MANIFEST_TTL_MS && entry.xml.isNotBlank()) entry.xml else null
    }

    fun prefetchManifestAsync(manifestUrl: String) {
        if (!BAYNITH_SERVER_ENABLED) return
        if (!manifestUrl.contains("baynith-tv.base44.app", ignoreCase = true) ||
            !manifestUrl.contains("/api/v1/manifest", ignoreCase = true)
        ) {
            return
        }
        scope.launch {
            runCatching {
                val req = Request.Builder()
                    .url(manifestUrl)
                    .header("User-Agent", com.example.player.TokenManager.USER_AGENT)
                    .header("Accept", "*/*")
                    .build()
                com.example.player.NeliLocalStreamEngine.liveStreamHttpClient
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            if (body.contains("<MPD", ignoreCase = true)) {
                                if (prefetchedManifestCache.size >= 12) {
                                    prefetchedManifestCache.clear()
                                }
                                prefetchedManifestCache[manifestUrl] = PrefetchedManifestEntry(
                                    xml = body,
                                    fetchedAtMs = System.currentTimeMillis()
                                )
                            }
                        }
                    }
            }
        }
    }

    fun syncAsync(forceRefresh: Boolean = false) {
        if (!BAYNITH_SERVER_ENABLED) {
            scope.launch {
                ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = forceRefresh)
                val fromJson = ChannelsJsonStreamResolver.catalogChannels.value
                if (fromJson.isNotEmpty()) {
                    _serverChannels.value = fromJson
                    ChannelRepository.refreshLiveChannels()
                }
            }
            return
        }
        scope.launch {
            syncNow(forceRefresh = forceRefresh)
        }
    }

    /**
     * Fetches the live channel catalog from `GET BASE?path=/123/channels` and caches it in RAM
     * for the current session only (never persists resolved stream URLs or keys to disk).
     */
    suspend fun syncNow(forceRefresh: Boolean = false): List<LiveChannel> = withContext(Dispatchers.IO) {
        if (!BAYNITH_SERVER_ENABLED) {
            ChannelsJsonStreamResolver.ensureLoaded()
            ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = forceRefresh)
            val primary = ChannelsJsonStreamResolver.catalogChannels.value
            if (primary.isNotEmpty()) {
                _serverChannels.value = primary
            }
            return@withContext primary
        }
        val now = System.currentTimeMillis()
        val cached = _serverChannels.value
        if (!forceRefresh && cached.isNotEmpty() && lastSyncedAtMs > 0L && (now - lastSyncedAtMs) < SESSION_CHANNEL_LIST_TTL_MS) {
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
                        ChannelRepository.refreshLiveChannels()
                        Log.i(TAG, "Synced ${parsed.size} live channels from Base44 /123/channels (session cache).")
                        return@withContext parsed
                    }
                } else {
                    Log.w(TAG, "Base44 /123/channels HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Base44 /123/channels sync skipped: ${e.message}")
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
            val rawName = item.optString("title", "").trim()
                .ifBlank { item.optString("name", "").trim() }
            if (rawName.isBlank()) continue

            val rawPlaybackEndpoint = item.optString("playback_endpoint", "").trim()
            val rawStreamType = item.optString("stream_type", item.optString("streamFormat", "")).trim().lowercase(Locale.US)
            val exactOverride = findExactOverrideForChannel(rawName, rawId)
            val resolvedBase44Id = exactOverride?.base44ChannelId
                ?: rawId.takeIf { it.matches(Regex("^[A-Za-z0-9_-]{8,48}$")) }
                ?: Regex("""[?&]channel=([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
                    .find(rawPlaybackEndpoint)
                    ?.groupValues?.getOrNull(1)
                    .orEmpty()

            if (resolvedBase44Id.isBlank()) continue

            val effectivePlaybackEndpoint = if (rawPlaybackEndpoint.isNotBlank()) {
                toAbsoluteBase44Url(rawPlaybackEndpoint)
            } else {
                buildLivePlayEndpoint(resolvedBase44Id, fresh = false)
            }

            val id = "baynith_$resolvedBase44Id"
            if (!seenIds.add(id)) continue

            val logo = exactOverride?.logoOverride?.takeIf { it.isNotBlank() }
                ?: item.optString("logo", item.optString("thumbnailUrl", "")).trim()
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

            val nameLower = rawName.lowercase(Locale.US)
            val isAzamChannel = nameLower.contains("azam") || nameLower.contains("sinema zetu")
            val resolvedFormat = when {
                rawStreamType == "dash" || rawStreamType == "hls" -> rawStreamType
                exactOverride != null -> exactOverride.streamFormat
                isAzamChannel -> "dash"
                else -> "hls"
            }

            // Never hardcode or cache direct stream URLs from /123/channels; always resolve at playback time.
            out.add(
                LiveChannel(
                    id = id,
                    slug = resolvedBase44Id,
                    name = rawName,
                    description = description,
                    streamUrl = effectivePlaybackEndpoint,
                    backupStreamUrl = effectivePlaybackEndpoint,
                    backupStreamUrls = listOf(effectivePlaybackEndpoint),
                    streamFormat = resolvedFormat,
                    thumbnailUrl = logo,
                    categories = categories,
                    language = language,
                    encryptionType = exactOverride?.drmType ?: if (resolvedFormat == "dash") "clearkey" else "none",
                    country = resolvedCountryName,
                    countryCode = resolvedCountryCode,
                    featured = isAzamChannel || rawCategory.equals("Sports", true) || rawCategory.equals("Movies", true),
                    isLiveBroadcast = true,
                    isAzam = isAzamChannel,
                    embedUrl = "",
                    embeddedHtml = "",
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

    /**
     * Returns an in-RAM non-expiring ticket if available (never read from disk).
     */
    fun getCachedFreshTicket(channel: LiveChannel): Base44PlaybackTicket? {
        if (!BAYNITH_SERVER_ENABLED) {
            return ChannelsJsonStreamResolver.getInstantTicket(channel)
                ?: getChannelsJsonBackupTicket(channel)
        }
        val ids = resolveBase44ChannelIds(channel)
        val now = System.currentTimeMillis()
        for (cid in ids) {
            val cached = ticketCache[cid]
            if (cached != null && cached.isFreshAndUsable(now)) {
                return cached
            }
        }
        return null
    }

    fun getLatestCachedTicket(channel: LiveChannel): Base44PlaybackTicket? {
        if (!BAYNITH_SERVER_ENABLED) {
            return ChannelsJsonStreamResolver.getInstantTicket(channel)
                ?: getChannelsJsonBackupTicket(channel)
        }
        val ids = resolveBase44ChannelIds(channel)
        val now = System.currentTimeMillis()
        for (cid in ids) {
            val cached = ticketCache[cid]
            if (cached != null && cached.isStillValid(now)) {
                return cached
            }
        }
        return null
    }

    /**
     * Resolves a live playback ticket.
     * When [BAYNITH_SERVER_ENABLED] is `false`, resolves directly through [ChannelsJsonStreamResolver]
     * (primary `channels.json` server) with zero network traffic to `baynith-tv.base44.app`.
     */
    suspend fun resolvePlaybackTicketDetailed(
        channel: LiveChannel,
        forceRefresh: Boolean = true,
        freshTicket: Boolean = false
    ): TicketResolveResult = withContext(Dispatchers.IO) {
        if (!BAYNITH_SERVER_ENABLED) {
            val resolved = ChannelsJsonStreamResolver.resolveStream(channel, forceReprobe = freshTicket)
            if (resolved != null && resolved.resolvedUrl.isNotBlank()) {
                val ticket = resolved.toPlaybackTicket()
                if (resolved.isHealthy200) {
                    return@withContext TicketResolveResult(ticket, resolved.httpCode, null)
                }
                // Even if probe got a transient error, still allow instant channels.json playback if URL exists
                return@withContext TicketResolveResult(ticket, resolved.httpCode, resolved.errorMessage)
            }
            val instant = ChannelsJsonStreamResolver.getInstantTicket(channel)
                ?: getChannelsJsonBackupTicket(channel)
            if (instant != null) {
                return@withContext TicketResolveResult(instant, 200, null)
            }
            return@withContext TicketResolveResult(null, 404, "Channel stream unavailable in channels.json")
        }

        val base44Ids = resolveBase44ChannelIds(channel)
        val explicitEndpoints = extractExplicitPlaybackEndpoints(channel)
        if (base44Ids.isEmpty() && explicitEndpoints.isEmpty()) {
            return@withContext TicketResolveResult(null, 0, "Unknown Base44 channel ID")
        }

        val primaryKey = base44Ids.firstOrNull() ?: explicitEndpoints.first()
        val now = System.currentTimeMillis()
        val cached = ticketCache[primaryKey]

        if (!forceRefresh && !freshTicket && cached != null && cached.isFreshAndUsable(now)) {
            return@withContext TicketResolveResult(cached, 200, null)
        }

        val candidateEndpoints = buildList {
            // Primary exact Base44 AI Server endpoint: /functions/serverApi?path=/api/v1/live/play&channel=<ID>[&fresh=1]
            base44Ids.forEach { cid ->
                add(buildLivePlayEndpoint(cid, fresh = freshTicket))
            }
            // Any explicit playback_endpoint returned by /123/channels
            explicitEndpoints.forEach { rawEp ->
                val abs = toAbsoluteBase44Url(rawEp)
                val withFresh = if (freshTicket && !abs.contains("fresh=1", ignoreCase = true)) {
                    if (abs.contains("?")) "$abs&fresh=1" else "$abs?fresh=1"
                } else {
                    abs
                }
                add(withFresh)
            }
        }.distinct()

        var lastHttpCode = 0
        var lastError: String? = null

        for (endpoint in candidateEndpoints) {
            val (fetched, code, errMsg) = fetchTicketFromEndpoint(primaryKey, endpoint)
            if (code > 0) lastHttpCode = code
            if (!errMsg.isNullOrBlank()) lastError = errMsg
            if (fetched != null && fetched.isStillValid(System.currentTimeMillis())) {
                ticketCache[primaryKey] = fetched
                base44Ids.forEach { ticketCache[it] = fetched }
                preconnectToStreamHosts(listOf(fetched.streamUrl, fetched.rawStreamUrl))
                if (fetched.streamFormat.equals("dash", ignoreCase = true) && fetched.hasClearKeyDrm) {
                    prefetchManifestAsync(fetched.streamUrl)
                }
                return@withContext TicketResolveResult(fetched, code, null)
            }
        }

        // If network hiccupped on non-forced refresh, serve last still-valid RAM ticket
        if (!freshTicket) {
            val stillValidFallback = cached?.takeIf { it.isStillValid(System.currentTimeMillis()) }
            if (stillValidFallback != null) {
                Log.w(TAG, "Base44 refresh failed for ${channel.name} (HTTP $lastHttpCode); keeping last still-valid RAM ticket.")
                return@withContext TicketResolveResult(stillValidFallback, lastHttpCode, lastError)
            }
        }

        return@withContext TicketResolveResult(null, lastHttpCode, lastError)
    }

    suspend fun resolvePlaybackTicket(
        channel: LiveChannel,
        forceRefresh: Boolean = true,
        freshTicket: Boolean = false
    ): Base44PlaybackTicket? {
        return resolvePlaybackTicketDetailed(channel, forceRefresh = forceRefresh, freshTicket = freshTicket).ticket
    }

    suspend fun resolveDirectPlayback(
        channel: LiveChannel,
        forceRefresh: Boolean = true,
        freshTicket: Boolean = false
    ): LiveChannel? {
        val ticket = resolvePlaybackTicket(channel, forceRefresh = forceRefresh, freshTicket = freshTicket) ?: return null
        return ticket.applyTo(channel)
    }

    /**
     * Re-calls `/api/v1/live/play&channel=<ID>` every `renew_after` seconds in the background
     * ONLY for the channel currently being watched.
     *
     * IMPORTANT: Does NOT interrupt active playback — stores the fresh ticket in RAM and notifies
     * [onTicketRenewedInBackground] so the player can keep playing smoothly and ONLY swap if playback breaks.
     */
    fun startActiveChannelAutoRenewal(
        channel: LiveChannel,
        onTicketRenewedInBackground: (Base44PlaybackTicket) -> Unit = {}
    ) {
        if (!BAYNITH_SERVER_ENABLED) {
            stopActiveChannelAutoRenewal()
            return
        }
        val key = resolveBase44ChannelId(channel) ?: return
        if (activeRenewalChannelKey == key && activeRenewalJob?.isActive == true) {
            return
        }
        stopActiveChannelAutoRenewal()
        activeRenewalChannelKey = key
        activeRenewalJob = scope.launch {
            while (isActive && activeRenewalChannelKey == key) {
                val current = ticketCache[key]
                val sleepMs = (current?.renewDelayMs ?: (DEFAULT_RENEW_AFTER_SEC * 1000L))
                    .coerceAtLeast(30_000L)
                delay(sleepMs)
                if (!isActive || activeRenewalChannelKey != key) break
                val renewed = resolvePlaybackTicket(channel, forceRefresh = true, freshTicket = false)
                if (renewed != null && renewed.isStillValid()) {
                    Log.i(TAG, "Silently renewed Base44 ticket in RAM for ${channel.name} (next renew in ${renewed.renewAfterSec}s).")
                    onTicketRenewedInBackground(renewed)
                }
            }
        }
    }

    fun stopActiveChannelAutoRenewal(channelId: String? = null) {
        if (channelId != null && activeRenewalChannelKey.isNotBlank() && activeRenewalChannelKey != channelId) {
            return
        }
        activeRenewalJob?.cancel()
        activeRenewalJob = null
        activeRenewalChannelKey = ""
    }

    private fun extractExplicitPlaybackEndpoints(channel: LiveChannel): List<String> {
        val candidates = listOf(channel.backupStreamUrl) + channel.backupStreamUrls + listOf(channel.streamUrl)
        return candidates
            .map { it.trim() }
            .filter { url ->
                url.contains("baynith-tv.base44.app", ignoreCase = true) &&
                    url.contains("/api/v1/live/play", ignoreCase = true)
            }
            .distinct()
    }

    private fun fetchTicketFromEndpoint(channelId: String, endpoint: String): Triple<Base44PlaybackTicket?, Int, String?> {
        return try {
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .header("User-Agent", "NeliPlay-Android/2.0")
                .build()
            directResolveClient.newCall(req).execute().use { resp ->
                val code = resp.code
                val body = resp.body?.string().orEmpty().trim()
                if (!resp.isSuccessful) {
                    return Triple(null, code, "Server returned HTTP $code")
                }
                if (body.isBlank() || !body.startsWith("{")) {
                    return Triple(null, code, "Invalid playback response")
                }
                val parsed = parsePlaybackTicketResponse(channelId, body, code)
                if (parsed == null) {
                    Triple(null, code, "Playback response missing stream URL")
                } else {
                    Triple(parsed, code, null)
                }
            }
        } catch (e: Exception) {
            Triple(null, 0, e.message ?: "Network error")
        }
    }

    fun parsePlaybackTicketResponse(
        channelId: String,
        rawJson: String,
        httpCode: Int = 200
    ): Base44PlaybackTicket? {
        val root = JSONObject(rawJson)
        val nested = root.optJSONObject("data")
            ?: root.optJSONObject("playback")
            ?: root.optJSONObject("stream")
            ?: root

        val rawStreamUrl = listOf(
            nested.optString("stream_url", ""),
            nested.optString("streamUrl", ""),
            nested.optString("hls_url", ""),
            nested.optString("dash_url", ""),
            nested.optString("url", ""),
            root.optString("stream_url", ""),
            root.optString("streamUrl", "")
        ).map { it.trim() }.firstOrNull {
            it.startsWith("http", ignoreCase = true) &&
                !it.contains("/embed-live/", ignoreCase = true) &&
                !it.contains("/embed/", ignoreCase = true)
        }.orEmpty()

        val rawManifestPath = listOf(
            nested.optString("manifest_url", ""),
            nested.optString("manifestUrl", ""),
            root.optString("manifest_url", ""),
            root.optString("manifestUrl", "")
        ).map { it.trim() }.firstOrNull { it.isNotBlank() }.orEmpty()

        val absoluteManifestUrl = if (rawManifestPath.isNotBlank()) {
            toAbsoluteBase44Url(rawManifestPath)
        } else {
            ""
        }

        // Collect ClearKey pairs: Base44 returns top-level `kid` + `clear_key` (and optionally `clearKeys` map)
        val clearKeys = linkedMapOf<String, String>()
        fun collectKeysFrom(obj: JSONObject?) {
            if (obj == null) return
            val singleKid = obj.optString("kid", obj.optString("keyId", obj.optString("key_id", ""))).trim()
            val singleKey = obj.optString("clear_key", obj.optString("clearKey", obj.optString("key", ""))).trim()
            if (singleKid.isNotBlank() && singleKey.isNotBlank()) {
                clearKeys[singleKid] = singleKey
            }
            listOf("clearKeys", "clear_keys", "clearkeys", "keys").forEach { k ->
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

        val rawStreamType = nested.optString(
            "stream_type",
            nested.optString("streamFormat", nested.optString("stream_format", root.optString("stream_type", "")))
        ).trim().lowercase(Locale.US)

        val format = when {
            rawStreamType == "dash" -> "dash"
            rawStreamType == "hls" -> "hls"
            rawStreamUrl.contains(".mpd", ignoreCase = true) || rawStreamUrl.contains("/dash/", ignoreCase = true) -> "dash"
            rawStreamUrl.contains(".m3u8", ignoreCase = true) -> "hls"
            clearKeys.isNotEmpty() || absoluteManifestUrl.isNotBlank() -> "dash"
            else -> "hls"
        }

        // STRICT BASE44 PLAYBACK RULE:
        // - stream_type "dash" AND kid + clear_key present -> MUST load BASE44_ORIGIN + manifest_url (NEVER stream_url directly!)
        // - stream_type "hls" -> load stream_url
        // - stream_type "dash" with NO kid -> load stream_url (no DRM)
        val effectivePlayableUrl = when {
            format == "dash" && clearKeys.isNotEmpty() -> {
                if (absoluteManifestUrl.isNotBlank()) {
                    absoluteManifestUrl
                } else {
                    // Fallback to standard ClearKey rewritten manifest path if server omitted manifest_url
                    "$SERVER_API_BASE?path=/api/v1/manifest&channel=${Uri.encode(channelId)}&mode=clearkey"
                }
            }
            rawStreamUrl.isNotBlank() -> rawStreamUrl
            absoluteManifestUrl.isNotBlank() -> absoluteManifestUrl
            else -> return null
        }

        val licenseUrl = listOf(
            nested.optString("licenseUrl", ""),
            nested.optString("license_url", ""),
            nested.optString("widevineLicenseUrl", ""),
            root.optString("licenseUrl", "")
        ).firstOrNull { it.startsWith("http", ignoreCase = true) }

        val authToken = listOf(
            nested.optString("authToken", ""),
            nested.optString("widevineAuthToken", ""),
            root.optString("authToken", "")
        ).firstOrNull { it.isNotBlank() }

        val now = System.currentTimeMillis()
        val expiresInSec = nested.optLong("expires_in", root.optLong("expires_in", 0L))
        val renewAfterSec = nested.optLong("renew_after", root.optLong("renew_after", 0L))
        val relay = nested.optBoolean("relay", root.optBoolean("relay", false))

        val expiresAtMs = when {
            expiresInSec > 0L -> now + (expiresInSec * 1000L)
            else -> {
                val expiresAtIso = nested.optString("expiresAt", nested.optString("expires_at", root.optString("expiresAt", ""))).trim()
                parseExpiresAtMs(expiresAtIso, rawStreamUrl.ifBlank { effectivePlayableUrl })
            }
        }
        val effectiveRenewAfterSec = when {
            renewAfterSec >= 30L -> renewAfterSec
            expiresInSec > 180L -> (expiresInSec - 120L).coerceAtLeast(30L)
            else -> ((expiresAtMs - now - TICKET_SAFETY_MARGIN_MS) / 1000L).coerceIn(30L, DEFAULT_RENEW_AFTER_SEC)
        }

        return Base44PlaybackTicket(
            channelId = channelId,
            streamUrl = effectivePlayableUrl,
            rawStreamUrl = rawStreamUrl.ifBlank { effectivePlayableUrl },
            manifestUrl = absoluteManifestUrl,
            streamFormat = format,
            clearKeys = clearKeys,
            licenseUrl = licenseUrl,
            authToken = authToken,
            relay = relay,
            expiresInSec = if (expiresInSec > 0L) expiresInSec else ((expiresAtMs - now) / 1000L).coerceAtLeast(60L),
            renewAfterSec = effectiveRenewAfterSec,
            expiresAtMs = expiresAtMs,
            fetchedAtMs = now,
            httpStatusCode = httpCode
        )
    }

    fun parseExpiresAtMs(expiresAtIso: String?, streamUrl: String): Long {
        val now = System.currentTimeMillis()
        if (!expiresAtIso.isNullOrBlank()) {
            val numeric = expiresAtIso.toLongOrNull()
            if (numeric != null) {
                val ms = if (numeric < 10_000_000_000L) numeric * 1000L else numeric
                if (ms > now) return ms
            }
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(expiresAtIso)?.time
                }.getOrNull()
                if (parsed != null && parsed > now) {
                    return parsed
                }
            }
        }

        val jwtExpMs = runCatching {
            val uri = Uri.parse(streamUrl)
            val jwt = uri.getQueryParameter("cdntoken") ?: uri.getQueryParameter("token")
            if (!jwt.isNullOrBlank() && jwt.count { it == '.' } >= 2) {
                val payloadSegment = jwt.split(".")[1]
                val decoded = String(Base64.decode(payloadSegment, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
                val expSec = JSONObject(decoded).optLong("exp", 0L)
                if (expSec > 1_700_000_000L) expSec * 1000L else 0L
            } else {
                0L
            }
        }.getOrDefault(0L)
        if (jwtExpMs > 0L) return jwtExpMs

        val pathEpochSec = Regex("""/s\.[^/]+\.(\d{10})(?:/|$)""")
            .find(streamUrl)
            ?.groupValues?.getOrNull(1)
            ?.toLongOrNull()
            ?: 0L
        if (pathEpochSec > 1_700_000_000L) {
            return pathEpochSec * 1000L
        }

        return now + (DEFAULT_EXPIRES_IN_SEC * 1000L)
    }
}
