package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.LiveChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Live backend client for `https://streamzone.fun` powering Azam TV & East-African Live TV channels.
 *
 * Supports BOTH backend delivery modes served by `streamzone.fun`:
 * 1. `afrozstream` mode (`GET /api/channel-source` == `"afrozstream"`):
 *    - Discovers channels & `providerChannelId` via `GET https://streamzone.fun/api/channels`.
 *    - Mints live Widevine DASH sessions via `POST https://streamzone.fun/api/channel-playback/mint`
 *      returning `{mpdUrl, widevineLicenseServer, authXmlToken, exp}`.
 * 2. `legacy` mode (`GET /api/cdn-token` + `GET /api/channels`):
 *    - Fetches active `cdnHost` (`https://cdnedgch2.azamtvltd.co.tz`), JWT `token`, and channel ClearKeys.
 *    - Handles `fresh=1` / `excludeProvider` HTTP 503 gracefully by falling back to plain `/api/cdn-token`.
 */
object StreamZoneBackendClient {

    private const val TAG = "StreamZoneBackend"

    const val BASE_URL = "https://streamzone.fun"
    const val ENDPOINT_CHANNEL_SOURCE = "$BASE_URL/api/channel-source"
    const val ENDPOINT_CHANNELS = "$BASE_URL/api/channels"
    const val ENDPOINT_CDN_TOKEN = "$BASE_URL/api/cdn-token"
    const val ENDPOINT_PLAYBACK_MINT = "$BASE_URL/api/channel-playback/mint"
    const val ENDPOINT_SPORTS_STREAM_PROXY = "$BASE_URL/api/sports/stream-proxy"
    const val DEFAULT_AZAM_CDN_HOST = "https://cdnedgch2.azamtvltd.co.tz"

    private const val PREFS_NAME = "neli_streamzone_backend_v1"
    private const val KEY_VIEWER_ID = "streamzone_viewer_id"
    private const val KEY_SESSION_COOKIE = "streamzone_session_cookie"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    data class StreamZoneTokenInfo(
        val token: String = StreamZoneEmbeddedCatalog.EMBEDDED_CDN_TOKEN,
        val cdnHost: String = StreamZoneEmbeddedCatalog.EMBEDDED_CDN_HOST,
        val exp: Long = 0L,
        val source: String = StreamZoneEmbeddedCatalog.EMBEDDED_CDN_SOURCE,
        val provider: String = StreamZoneEmbeddedCatalog.EMBEDDED_CDN_PROVIDER,
        val fetchedAtMs: Long = 0L
    )

    data class StreamZoneChannelEntry(
        val id: String,
        val provider: String,
        val providerChannelId: String,
        val name: String,
        val streamUrl: String,
        val streamFormat: String,
        val thumbnailUrl: String,
        val clearKeys: Map<String, String> = emptyMap(),
        val categories: List<String> = emptyList(),
        val language: String = "sw"
    )

    data class MintedWidevinePlayback(
        val channelId: String,
        val mpdUrl: String,
        val widevineLicenseServer: String,
        val authXmlToken: String,
        val expEpochSec: Long,
        val mintedAtMs: Long = System.currentTimeMillis()
    ) {
        fun isStillFresh(nowMs: Long = System.currentTimeMillis()): Boolean {
            if (mpdUrl.isBlank() || widevineLicenseServer.isBlank() || authXmlToken.isBlank()) return false
            if (expEpochSec <= 0L) return (nowMs - mintedAtMs) < 90_000L
            return (expEpochSec * 1_000L - nowMs) > 25_000L
        }

        fun renewalDelayMs(nowMs: Long = System.currentTimeMillis()): Long {
            if (expEpochSec <= 0L) return 90_000L
            val remainingMs = expEpochSec * 1_000L - nowMs
            return when {
                remainingMs <= 10_000L -> 5_000L
                remainingMs <= 120_000L -> (remainingMs / 2L).coerceAtLeast(5_000L)
                else -> (remainingMs - 120_000L).coerceAtLeast(5_000L)
            }
        }
    }

    sealed class MintResult {
        data class Success(val playback: MintedWidevinePlayback) : MintResult()
        data class AuthRequired(val code: String, val message: String) : MintResult()
        data class SourceChanged(val message: String) : MintResult()
        data class Error(val statusCode: Int, val code: String, val message: String) : MintResult()
    }

    data class BackendSnapshot(
        val channelSource: String = "legacy",
        val tokenInfo: StreamZoneTokenInfo = StreamZoneTokenInfo(),
        val channels: List<StreamZoneChannelEntry> = emptyList(),
        val lastSyncedAtMs: Long = 0L
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(8, 3, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var configuredViewerId: String = ""
        private set

    @Volatile
    var configuredSessionCookie: String = ""
        private set

    private val _snapshot = MutableStateFlow(BackendSnapshot())
    val snapshot: StateFlow<BackendSnapshot> = _snapshot.asStateFlow()

    private val mintedCache = ConcurrentHashMap<String, MintedWidevinePlayback>()
    private val providerChannelIdByNormalizedName = ConcurrentHashMap<String, String>()

    /**
     * Built-in authoritative mapping from normalized channel names / slugs to
     * `streamzone.fun` `afrozstream` `providerChannelId` values.
     */
    private val BUILTIN_PROVIDER_CHANNEL_IDS: Map<String, String> = mapOf(
        "azamone" to "AzamOne",
        "azam1" to "AzamOne",
        "azamtwo" to "AzamTwo",
        "azam2" to "AzamTwo",
        "sinemazetu" to "SinemaZetu",
        "azamsport1" to "AzamSports1HD",
        "azamsports1" to "AzamSports1HD",
        "azamsports1hd" to "AzamSports1HD",
        "azamsport1hd" to "AzamSports1HD",
        "azamsport2" to "AzamSport2",
        "azamsports2" to "AzamSport2",
        "azamsports2hd" to "AzamSport2",
        "azamsport2hd" to "AzamSport2",
        "azamsport3" to "AzamSport3",
        "azamsports3" to "AzamSport3",
        "azamsports3hd" to "AzamSport3",
        "azamsport3hd" to "AzamSport3",
        "azamsport4" to "AzamSport4",
        "azamsports4" to "AzamSport4",
        "azamsports4hd" to "AzamSport4",
        "azamsport4hd" to "AzamSport4",
        "azamsport5" to "AzamSport5",
        "azamsports5" to "AzamSport5",
        "utv" to "UTV",
        "zbc" to "ZBCTV",
        "zbctv" to "ZBCTV",
        "zbc2" to "ZBC2",
        "wasafi" to "WasafiTV",
        "wasafitv" to "WasafiTV",
        "crown" to "CrownTV",
        "crowntv" to "CrownTV",
        "aljazeera" to "AlJazeera",
        "africanews" to "AfricaNews",
        "cgtn" to "CGTN",
        "bbcnews" to "BBCNews",
        "mbc2" to "MBC2",
        "mbc3" to "MBC3",
        "mbc4" to "MBC4",
        "mbcaction" to "MBCAction",
        "fixfoxi" to "FixFoxi",
        "fixandfoxi" to "FixFoxi",
        "cbeebies" to "Cbeebies",
        "musicboxdance" to "MusicBoxDance",
        "foodies" to "Foodies",
        "colorsmena" to "ColorsMena",
        "ninatv" to "NinaTV",
        "bcn" to "BCN",
        "ariseandshine" to "AriseAndShine",
        "ntvkenya" to "NTVKenya",
        "tv47" to "TV47",
        "lfctv" to "LFCTV",
        "mutv" to "MUTV",
        "tv3sports" to "TV3Sports",
        "kix" to "KIXMovies",
        "kixmovies" to "KIXMovies",
        "natgeowild" to "NatGeoWild"
    )

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        runCatching {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedViewer = prefs.getString(KEY_VIEWER_ID, "").orEmpty().trim()
            val savedCookie = prefs.getString(KEY_SESSION_COOKIE, "").orEmpty().trim()
            if (savedViewer.isNotEmpty() && configuredViewerId.isEmpty()) {
                configuredViewerId = savedViewer
            }
            if (savedCookie.isNotEmpty() && configuredSessionCookie.isEmpty()) {
                configuredSessionCookie = savedCookie
            }
        }
    }

    /**
     * Configures an authorized StreamZone viewer UID (synced from Firebase RTDB
     * `config/streamzone_viewer_id` or user session) for `afrozstream` Widevine minting.
     */
    fun updateViewerSession(viewerId: String, sessionCookie: String? = null) {
        val cleanUid = viewerId.trim()
        if (cleanUid.isNotEmpty()) {
            configuredViewerId = cleanUid
            mintedCache.clear()
        }
        if (!sessionCookie.isNullOrBlank()) {
            configuredSessionCookie = sessionCookie.trim()
        }
        appContext?.let { ctx ->
            runCatching {
                val editor = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                if (cleanUid.isNotEmpty()) editor.putString(KEY_VIEWER_ID, cleanUid)
                if (!sessionCookie.isNullOrBlank()) editor.putString(KEY_SESSION_COOKIE, sessionCookie.trim())
                editor.apply()
            }
        }
    }

    fun buildDefaultHeaders(): Map<String, String> {
        val map = linkedMapOf(
            "User-Agent" to NeliTvRepository.DEFAULT_USER_AGENT,
            "Accept" to "application/json, */*",
            "Referer" to "$BASE_URL/",
            "Origin" to BASE_URL
        )
        if (configuredSessionCookie.isNotBlank()) {
            map["Cookie"] = configuredSessionCookie
        }
        return map
    }

    fun isAfrozstreamActive(): Boolean =
        _snapshot.value.channelSource.equals("afrozstream", ignoreCase = true)

    /**
     * Resolves the StreamZone `providerChannelId` (e.g., `"AzamSports1HD"`, `"AzamOne"`)
     * for any [LiveChannel], matching live `/api/channels` first and then the built-in map.
     */
    fun resolveProviderChannelId(channel: LiveChannel): String? {
        if (channel.streamZoneProviderChannelId.isNotBlank()) {
            return channel.streamZoneProviderChannelId.trim()
        }
        val candidates = listOf(
            channel.slug,
            channel.name,
            channel.id.removePrefix("afrozstream:")
        ).map { normalizeKey(it) }.filter { it.isNotEmpty() }

        for (key in candidates) {
            providerChannelIdByNormalizedName[key]?.let { return it }
            BUILTIN_PROVIDER_CHANNEL_IDS[key]?.let { return it }
        }
        return null
    }

    /**
     * Synchronizes channel source (`/api/channel-source`), channels (`/api/channels`),
     * and CDN token (`/api/cdn-token`) from `https://streamzone.fun` in parallel.
     */
    suspend fun syncBackendState(
        forceFreshToken: Boolean = false,
        excludeProvider: String? = null
    ): BackendSnapshot = withContext(Dispatchers.IO) {
        val current = _snapshot.value
        val (source, channels, tokenInfo) = coroutineScope {
            val sourceJob = async { fetchChannelSourceSync() }
            val channelsJob = async { fetchChannelsSync() }
            val tokenJob = async { fetchCdnTokenSync(forceFresh = forceFreshToken, excludeProvider = excludeProvider) }
            Triple(sourceJob.await(), channelsJob.await(), tokenJob.await())
        }

        val resolvedSource = source.ifBlank { current.channelSource }
        val resolvedChannels = if (channels.isNotEmpty()) channels else current.channels
        val resolvedToken = tokenInfo ?: current.tokenInfo

        resolvedChannels.forEach { entry ->
            if (entry.providerChannelId.isNotBlank()) {
                val nName = normalizeKey(entry.name)
                val nId = normalizeKey(entry.providerChannelId)
                if (nName.isNotEmpty()) providerChannelIdByNormalizedName[nName] = entry.providerChannelId
                if (nId.isNotEmpty()) providerChannelIdByNormalizedName[nId] = entry.providerChannelId
            }
        }

        val updated = BackendSnapshot(
            channelSource = resolvedSource,
            tokenInfo = resolvedToken,
            channels = resolvedChannels,
            lastSyncedAtMs = System.currentTimeMillis()
        )
        _snapshot.value = updated
        applyTokenToChannelRepository(resolvedToken)
        updated
    }

    /**
     * Fetches `GET https://streamzone.fun/api/channel-source` (`"afrozstream"` or `"legacy"`).
     */
    fun fetchChannelSourceSync(): String {
        val body = executeGet(ENDPOINT_CHANNEL_SOURCE) ?: return ""
        return runCatching {
            JSONObject(body).optString("source", "").trim().lowercase()
        }.getOrDefault("")
    }

    /**
     * Fetches `GET https://streamzone.fun/api/cdn-token`.
     * If a `fresh=1` or `excludeProvider` call returns HTTP 503 (upstream provider temporarily down),
     * automatically falls back to plain `GET https://streamzone.fun/api/cdn-token` so the latest
     * valid `cdnHost` + `token` are still returned cleanly.
     */
    fun fetchCdnTokenSync(
        forceFresh: Boolean = false,
        excludeProvider: String? = null
    ): StreamZoneTokenInfo? {
        val now = System.currentTimeMillis()
        val candidateUrls = buildList {
            val cleanExclude = excludeProvider?.trim()?.lowercase()?.takeIf { it == "aztv" || it == "mpingo" }
            if (forceFresh || cleanExclude != null) {
                val params = mutableListOf("t=$now")
                if (cleanExclude != null) params.add("excludeProvider=$cleanExclude")
                if (forceFresh) params.add("fresh=1")
                add("$ENDPOINT_CDN_TOKEN?${params.joinToString("&")}")
            }
            // Plain DB-cached endpoint always returns 200 even when live upstream token generators return 503
            add(ENDPOINT_CDN_TOKEN)
        }.distinct()

        for (url in candidateUrls) {
            val raw = executeGet(url) ?: continue
            val parsed = parseTokenInfo(raw, now)
            if (parsed != null && (parsed.token.isNotBlank() || parsed.cdnHost.isNotBlank())) {
                return parsed
            }
        }
        return null
    }

    /**
     * Fetches `GET https://streamzone.fun/api/channels` and parses both `afrozstream` and `legacy` entries.
     */
    fun fetchChannelsSync(): List<StreamZoneChannelEntry> {
        val body = executeGet(ENDPOINT_CHANNELS) ?: return emptyList()
        return parseChannelsPayload(body)
    }

    /**
     * Calls `POST https://streamzone.fun/api/channel-playback/mint` on `https://streamzone.fun`
     * to obtain a live signed Widevine DASH session (`mpdUrl`, `widevineLicenseServer`, `authXmlToken`, `exp`).
     */
    fun mintAfrozstreamPlaybackSync(
        channel: LiveChannel,
        forceRefresh: Boolean = false,
        preview: Boolean = false
    ): MintResult {
        val providerChannelId = resolveProviderChannelId(channel)
            ?: return MintResult.Error(400, "invalid_channel", "No StreamZone providerChannelId for ${channel.name}")

        if (!forceRefresh) {
            val cached = mintedCache[providerChannelId]
            if (cached != null && cached.isStillFresh()) {
                return MintResult.Success(cached)
            }
        }

        val viewerId = configuredViewerId.trim()
        val payload = JSONObject().apply {
            put("channel", providerChannelId)
            if (viewerId.isNotEmpty()) {
                put("viewerId", viewerId)
            }
            put("preview", preview)
        }.toString()

        val reqBuilder = Request.Builder()
            .url(ENDPOINT_PLAYBACK_MINT)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        buildDefaultHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }

        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                val text = resp.body?.string()?.trim().orEmpty()
                if (resp.isSuccessful && text.startsWith("{")) {
                    val obj = JSONObject(text)
                    val mpdUrl = obj.optString("mpdUrl", "").trim()
                    val licenseUrl = obj.optString("widevineLicenseServer", "").trim()
                    val authXml = obj.optString("authXmlToken", "").trim()
                    val exp = obj.optLong("exp", 0L)
                    if (mpdUrl.startsWith("http", ignoreCase = true) &&
                        licenseUrl.startsWith("http", ignoreCase = true) &&
                        authXml.isNotBlank()
                    ) {
                        val playback = MintedWidevinePlayback(
                            channelId = providerChannelId,
                            mpdUrl = mpdUrl,
                            widevineLicenseServer = licenseUrl,
                            authXmlToken = authXml,
                            expEpochSec = exp
                        )
                        mintedCache[providerChannelId] = playback
                        return@use MintResult.Success(playback)
                    }
                    return@use MintResult.Error(code, "incomplete_mint_payload", "StreamZone returned incomplete Widevine payload.")
                }

                val errCode = runCatching {
                    val obj = JSONObject(text)
                    obj.optString("code").ifBlank { obj.optString("error") }
                }.getOrDefault("http_$code").trim()

                when {
                    errCode == "channel_source_changed" -> MintResult.SourceChanged("StreamZone switched channel source.")
                    errCode == "viewer_sign_in_required" || errCode == "live_tv_subscription_required" || code == 401 ->
                        MintResult.AuthRequired(
                            code = errCode.ifBlank { "viewer_sign_in_required" },
                            message = "StreamZone Widevine mint requires an active viewer session ($errCode)."
                        )
                    else -> MintResult.Error(code, errCode, text.take(240))
                }
            }
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "StreamZone mint failed for $providerChannelId: ${t.message}") }
            MintResult.Error(-1, "network_error", t.message ?: "Network error contacting streamzone.fun")
        }
    }

    /**
     * Converts StreamZone channel entries into [LiveChannel] records suitable for merging into
     * [NeliTvRepository] and [ChannelRepository] without ever blanking working built-in URLs.
     */
    fun toLiveChannels(entries: List<StreamZoneChannelEntry>, tokenInfo: StreamZoneTokenInfo): List<LiveChannel> {
        val activeHost = tokenInfo.cdnHost.trim().removeSuffix("/").ifBlank { DEFAULT_AZAM_CDN_HOST }
        val activeToken = tokenInfo.token.trim()
        return entries.mapNotNull { entry ->
            val slug = entry.providerChannelId.ifBlank { entry.id.removePrefix("afrozstream:") }
            val resolvedUrl = when {
                entry.streamUrl.startsWith("http", ignoreCase = true) -> entry.streamUrl
                slug.isNotBlank() -> NeliTvRepository.buildDynamicAzamUrl(
                    slug = mapProviderIdToEdsSlug(slug),
                    cdnHost = activeHost,
                    token = activeToken
                )
                else -> ""
            }
            if (resolvedUrl.isBlank()) return@mapNotNull null
            val isDash = entry.streamFormat.equals("dash", ignoreCase = true) ||
                resolvedUrl.contains(".mpd", ignoreCase = true) ||
                resolvedUrl.contains("/live/eds/", ignoreCase = true)
            LiveChannel(
                id = entry.id,
                slug = mapProviderIdToEdsSlug(slug),
                name = entry.name,
                description = "Live TV • StreamZone",
                streamUrl = resolvedUrl,
                backupStreamUrl = resolvedUrl,
                proxyStreamUrl = NeliInAppLocalServer.buildLocalProxyUrl(resolvedUrl),
                streamFormat = if (isDash) "dash" else entry.streamFormat.ifBlank { "hls" },
                thumbnailUrl = entry.thumbnailUrl,
                categories = entry.categories.ifEmpty { listOf("Entertainment") },
                language = entry.language.ifBlank { "sw" },
                encryptionType = if (entry.clearKeys.isNotEmpty()) "clearkey" else "none",
                clearKeys = entry.clearKeys,
                isAzam = isAzamEntry(entry.name, slug),
                isFromNeliTvServer = true,
                streamZoneProvider = entry.provider,
                streamZoneProviderChannelId = entry.providerChannelId
            )
        }
    }

    internal fun parseTokenInfo(rawJson: String, nowMs: Long = System.currentTimeMillis()): StreamZoneTokenInfo? {
        return runCatching {
            val root = JSONObject(rawJson)
            val data = root.optJSONObject("data") ?: root
            val token = data.optString("token", root.optString("token", "")).trim()
                .takeUnless { it.equals("null", ignoreCase = true) }
                .orEmpty()
            val cdnHost = data.optString("cdnHost", root.optString("cdnHost", ""))
                .trim()
                .removeSuffix("/")
                .takeIf { it.startsWith("http", ignoreCase = true) }
                ?: DEFAULT_AZAM_CDN_HOST
            val exp = data.optLong("exp", root.optLong("exp", 0L))
            val source = data.optString("source", root.optString("source", "")).trim()
            val provider = data.optString("provider", root.optString("provider", "aztv"))
                .trim()
                .takeUnless { it.equals("null", ignoreCase = true) }
                .orEmpty()
                .ifBlank { "aztv" }
            if (token.isBlank() && cdnHost.isBlank()) null
            else StreamZoneTokenInfo(
                token = token,
                cdnHost = cdnHost,
                exp = exp,
                source = source,
                provider = provider,
                fetchedAtMs = nowMs
            )
        }.getOrNull()
    }

    internal fun parseChannelsPayload(rawJson: String): List<StreamZoneChannelEntry> {
        return runCatching {
            val trimmed = rawJson.trim()
            val arr: JSONArray = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("data") ?: root.optJSONArray("channels") ?: JSONArray()
            }
            val list = ArrayList<StreamZoneChannelEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (!obj.optBoolean("isActive", true)) continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val id = obj.optString("id", "").trim().ifBlank { "sz_$i" }
                val provider = obj.optString("provider", "").trim()
                val providerChannelId = obj.optString("providerChannelId", "")
                    .trim()
                    .ifBlank { if (id.startsWith("afrozstream:")) id.removePrefix("afrozstream:") else "" }
                val streamUrl = obj.optString("streamUrl", "")
                    .trim()
                    .takeUnless { it.equals("null", ignoreCase = true) }
                    .orEmpty()
                val format = obj.optString("streamFormat", "dash").trim().lowercase()
                val thumb = obj.optString("thumbnailUrl", "").trim()
                val lang = obj.optString("language", "sw").trim()

                val cats = mutableListOf<String>()
                val catArr = obj.optJSONArray("category") ?: obj.optJSONArray("categories")
                if (catArr != null) {
                    for (j in 0 until catArr.length()) {
                        val c = catArr.optString(j, "").trim()
                        if (c.isNotEmpty()) cats.add(c)
                    }
                }

                val clearKeys = LinkedHashMap<String, String>()
                val ckObj = obj.optJSONObject("clearKeys") ?: obj.optJSONObject("clear_keys")
                if (ckObj != null) {
                    val keys = ckObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next().trim().replace("-", "").lowercase()
                        val v = ckObj.optString(k, "").trim().replace("-", "").lowercase()
                        if (k.length == 32 && v.length == 32) {
                            clearKeys[k] = v
                        }
                    }
                }

                list.add(
                    StreamZoneChannelEntry(
                        id = id,
                        provider = provider,
                        providerChannelId = providerChannelId,
                        name = name,
                        streamUrl = streamUrl,
                        streamFormat = format,
                        thumbnailUrl = thumb,
                        clearKeys = clearKeys,
                        categories = cats,
                        language = lang
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun applyTokenToChannelRepository(info: StreamZoneTokenInfo) {
        if (info.token.isNotBlank() || info.cdnHost.startsWith("http", ignoreCase = true)) {
            val payload = JSONObject().apply {
                if (info.token.isNotBlank()) put("token", info.token)
                if (info.cdnHost.startsWith("http", ignoreCase = true)) put("cdnHost", info.cdnHost)
                if (info.exp > 0L) put("exp", info.exp)
                put("source", info.source.ifBlank { "streamzone" })
                put("provider", info.provider.ifBlank { "aztv" })
            }.toString()
            runCatching {
                com.example.player.TokenManager.parseAndApplyTokenPayload(
                    payload = payload,
                    isAuthoritative = info.token.isNotBlank() && !ChannelRepository.isJwtTokenExpired(info.token)
                )
            }
        }
    }

    private fun executeGet(url: String): String? {
        val reqBuilder = Request.Builder().url(url).get()
        buildDefaultHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }
        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.trim()?.takeIf { it.isNotEmpty() }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun mapProviderIdToEdsSlug(providerId: String): String = when (providerId.trim().lowercase()) {
        "azamsports1hd", "azamsport1" -> "AzamSport1"
        "azamsport2", "azamsports2hd" -> "AzamSport2"
        "azamsport3", "azamsports3hd" -> "AzamSport3"
        "azamsport4", "azamsports4hd" -> "AzamSport4"
        "azamone" -> "AzamOne"
        "azamtwo" -> "AzamTwo"
        "sinemazetu" -> "SinemaZetu"
        "zbctv", "zbc" -> "ZBC"
        "zbc2" -> "ZBC2"
        "utv" -> "UTV"
        "crowntv" -> "CrownTv"
        "wasafitv" -> "WasafiTV"
        else -> providerId.trim()
    }

    private fun isAzamEntry(name: String, slug: String): Boolean {
        val cleanName = name.trim().lowercase()
        val cleanSlug = slug.trim().lowercase()
        if (cleanName == "mutv" || cleanSlug == "mutv") return false
        val lower = "$cleanName $cleanSlug"
        return lower.contains("azam") ||
            lower.contains("sinema zetu") ||
            cleanName == "utv" || cleanName.startsWith("utv ") || cleanSlug == "utv" ||
            lower.contains("zbc") ||
            lower.contains("wasafi") ||
            lower.contains("crown")
    }

    internal fun resetForTest() {
        providerChannelIdByNormalizedName.clear()
        _snapshot.value = BackendSnapshot()
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("[^a-z0-9]+"), "")
}
