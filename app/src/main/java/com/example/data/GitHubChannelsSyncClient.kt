package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.LiveChannel
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Live remote JSON sync client powered by the user's public GitHub `channels.json` Raw URL.
 *
 * Allows updating any channel stream URL, backup URL, logo, ClearKey, or adding brand-new
 * channels directly from GitHub with ZERO Firebase usage and ZERO APK updates for users.
 */
object GitHubChannelsSyncClient {

    private const val TAG = "GitHubChannelsSync"

    const val GITHUB_CHANNELS_RAW_URL =
        "https://raw.githubusercontent.com/baynith1/Nelitv/refs/heads/main/channels.json"
    const val GITHUB_CDN_TOKEN_RAW_URL =
        "https://raw.githubusercontent.com/baynith1/Nelitv/refs/heads/main/cdn-token.json"

    private const val PREFS_NAME = "neli_github_channels_cache_v1"
    private const val KEY_CACHED_JSON = "cached_channels_json"
    private const val KEY_CACHED_AT_MS = "cached_at_ms"

    data class RemoteChannelOverride(
        val id: String = "",
        val slug: String = "",
        val name: String = "",
        val description: String = "",
        val streamUrl: String = "",
        val backupStreamUrl: String = "",
        val streamFormat: String = "",
        val thumbnailUrl: String = "",
        val clearKeys: Map<String, String> = emptyMap(),
        val categories: List<String> = emptyList(),
        val language: String = "",
        val widevineLicenseUrl: String = "",
        val widevineAuthToken: String = ""
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var latestOverrides: List<RemoteChannelOverride> = emptyList()
        private set

    @Volatile
    var lastSyncedAtMs: Long = 0L
        private set

    private val authoritativeGitHubUrls = ConcurrentHashMap.newKeySet<String>()

    fun isAuthoritativeGitHubUrl(url: String): Boolean {
        val clean = url.trim()
        return clean.isNotEmpty() && authoritativeGitHubUrls.contains(clean)
    }

    /**
     * Loads the last synced GitHub `channels.json` from local disk cache in 0ms on app startup.
     */
    fun initializeFromCache(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        runCatching {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cachedJson = prefs.getString(KEY_CACHED_JSON, "").orEmpty().trim()
            val cachedAt = prefs.getLong(KEY_CACHED_AT_MS, 0L)
            if (cachedJson.isNotEmpty()) {
                val parsed = parseGitHubChannelsPayload(cachedJson)
                if (parsed.isNotEmpty()) {
                    recordOverrides(parsed, cachedAt)
                }
            }
        }
    }

    /**
     * Fetches the latest `channels.json` directly from GitHub Raw URL (cache-busted so edits
     * on GitHub appear on user devices immediately without requiring an APK update).
     */
    fun fetchRemoteOverridesSync(forceFresh: Boolean = false): List<RemoteChannelOverride> {
        val now = System.currentTimeMillis()
        if (!forceFresh && latestOverrides.isNotEmpty() && (now - lastSyncedAtMs) < 25_000L) {
            return latestOverrides
        }
        val cacheBucket = if (forceFresh) now else (now / 30_000L)
        val targetUrl = "$GITHUB_CHANNELS_RAW_URL?t=$cacheBucket"

        return try {
            val request = Request.Builder()
                .url(targetUrl)
                .get()
                .header("User-Agent", "NeliTv-Android/1.0")
                .header("Accept", "application/json, text/plain, */*")
                .header("Cache-Control", "no-cache")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use latestOverrides
                }
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isBlank()) return@use latestOverrides

                val parsed = parseGitHubChannelsPayload(body)
                if (parsed.isNotEmpty()) {
                    recordOverrides(parsed, now)
                    persistCache(body, now)
                }
                parsed.ifEmpty { latestOverrides }
            }
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "GitHub channels.json sync failed: ${t.message}") }
            latestOverrides
        }
    }

    /**
     * Fetches `cdn-token.json` directly from GitHub Raw URL. Updates active CDN host, token,
     * and Nagra Widevine DRM license link dynamically when edited on GitHub.
     */
    fun fetchRemoteCdnTokenSync(forceFresh: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val cacheBucket = if (forceFresh) now else (now / 30_000L)
        val targetUrl = "$GITHUB_CDN_TOKEN_RAW_URL?t=$cacheBucket"

        return try {
            val request = Request.Builder()
                .url(targetUrl)
                .get()
                .header("User-Agent", "NeliTv-Android/1.0")
                .header("Accept", "application/json, text/plain, */*")
                .header("Cache-Control", "no-cache")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.isBlank() || !body.startsWith("{")) return@use false

                TokenManager.parseAndApplyTokenPayload(body, isAuthoritative = true)
            }
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "GitHub cdn-token.json sync failed: ${t.message}") }
            false
        }
    }

    /**
     * Parses either `{"channels": [...]}` or a top-level JSON array `[...]` from GitHub `channels.json`.
     */
    fun parseGitHubChannelsPayload(rawJson: String): List<RemoteChannelOverride> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val arr: JSONArray? = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    root.optJSONArray("channels")
                        ?: root.optJSONArray("liveChannels")
                        ?: root.optJSONArray("items")
                }
                else -> null
            }
            if (arr == null) return@runCatching emptyList()

            val result = ArrayList<RemoteChannelOverride>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val slug = obj.optString("slug", "").trim()
                val name = obj.optString("name", "").trim()
                val streamUrl = obj.optString("streamUrl", "")
                    .ifBlank { obj.optString("stream_url", "") }
                    .ifBlank { obj.optString("url", "") }
                    .trim()
                if (name.isBlank() && id.isBlank()) continue
                // Support both metadata-only channels.json (resolved via Base44 /api/channels/:id/playback)
                // and legacy direct stream URL entries.
                val hasValidDirectUrl = streamUrl.startsWith("http", ignoreCase = true)
                val drmType = obj.optString("drmType", obj.optString("drm_type", "")).trim().lowercase()
                if (!hasValidDirectUrl && id.isBlank()) continue

                val backupUrl = obj.optString("backupStreamUrl", "")
                    .ifBlank { obj.optString("backup_url", "") }
                    .trim()
                val fmt = obj.optString("streamFormat", "")
                    .ifBlank { obj.optString("format", "") }
                    .trim()
                    .lowercase()
                val thumb = obj.optString("thumbnailUrl", "")
                    .ifBlank { obj.optString("logo", "") }
                    .ifBlank { obj.optString("logoUrl", "") }
                    .trim()
                val desc = obj.optString("description", "").trim()
                val lang = obj.optString("language", "").trim()
                val widevineUrl = obj.optString("widevineLicenseUrl", obj.optString("licenseUrl", "")).trim()
                val widevineTok = obj.optString("widevineAuthToken", obj.optString("authToken", "")).trim()

                val clearKeys = LinkedHashMap<String, String>()
                val ckObj = obj.optJSONObject("clearKeys") ?: obj.optJSONObject("clear_keys")
                if (ckObj != null) {
                    val keysIter = ckObj.keys()
                    while (keysIter.hasNext()) {
                        val kid = keysIter.next().trim()
                        val keyVal = ckObj.optString(kid, "").trim()
                        if (kid.isNotEmpty() && keyVal.isNotEmpty()) {
                            clearKeys[kid] = keyVal
                        }
                    }
                }

                val categories = mutableListOf<String>()
                val catArr = obj.optJSONArray("categories")
                if (catArr != null) {
                    for (cIdx in 0 until catArr.length()) {
                        val c = catArr.optString(cIdx, "").trim()
                        if (c.isNotEmpty()) categories.add(c)
                    }
                } else {
                    val singleCat = obj.optString("category", "").trim()
                    if (singleCat.isNotEmpty()) categories.add(singleCat)
                }

                result.add(
                    RemoteChannelOverride(
                        id = id,
                        slug = slug,
                        name = name,
                        description = desc,
                        streamUrl = streamUrl,
                        backupStreamUrl = backupUrl,
                        streamFormat = fmt,
                        thumbnailUrl = thumb,
                        clearKeys = clearKeys,
                        categories = categories,
                        language = lang,
                        widevineLicenseUrl = widevineUrl,
                        widevineAuthToken = widevineTok
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    /**
     * Merges GitHub `channels.json` entries on top of the app's built-in channels:
     * - Updates matching channels' `streamUrl`, `backupStreamUrl`, `streamFormat`, `thumbnailUrl`,
     *   `clearKeys`, and `widevineLicenseUrl` immediately (GitHub values always win).
     * - Appends any brand-new channels added to GitHub `channels.json` automatically.
     */
    fun applyGitHubOverrides(
        baseChannels: List<LiveChannel>,
        overrides: List<RemoteChannelOverride> = latestOverrides
    ): List<LiveChannel> {
        if (overrides.isEmpty()) return baseChannels

        val matchedOverrideIndices = HashSet<Int>()
        val updatedBase = baseChannels.map { channel ->
            val chNameKey = ChannelRepository.normalizeChannelMatchKey(channel.name)
            val matchIdx = overrides.indexOfFirst { ov ->
                (ov.id.isNotBlank() && ov.id.equals(channel.id, ignoreCase = true)) ||
                    (ov.slug.isNotBlank() && channel.slug.isNotBlank() && ov.slug.equals(channel.slug, ignoreCase = true)) ||
                    (ov.name.isNotBlank() && ChannelRepository.normalizeChannelMatchKey(ov.name) == chNameKey)
            }
            if (matchIdx < 0) {
                channel
            } else {
                matchedOverrideIndices.add(matchIdx)
                val ov = overrides[matchIdx]
                val resolvedFormat = ov.streamFormat.ifBlank {
                    when {
                        ov.streamUrl.contains(".mpd", ignoreCase = true) -> "dash"
                        ov.streamUrl.contains(".m3u8", ignoreCase = true) -> "hls"
                        else -> channel.streamFormat
                    }
                }
                val mergedKeys = if (ov.clearKeys.isNotEmpty()) {
                    channel.clearKeys + ov.clearKeys
                } else {
                    channel.clearKeys
                }
                val resolvedEnc = when {
                    ov.widevineLicenseUrl.isNotBlank() -> "widevine"
                    mergedKeys.isNotEmpty() -> "clearkey"
                    resolvedFormat == "hls" -> "none"
                    else -> channel.encryptionType
                }
                val resolvedStreamUrl = ov.streamUrl.ifBlank { channel.streamUrl }
                val resolvedSlug = ov.id.ifBlank { ov.slug }.ifBlank { channel.slug }
                channel.copy(
                    slug = resolvedSlug,
                    streamUrl = resolvedStreamUrl,
                    backupStreamUrl = ov.backupStreamUrl.ifBlank { channel.backupStreamUrl },
                    streamFormat = resolvedFormat,
                    thumbnailUrl = ov.thumbnailUrl.ifBlank { channel.thumbnailUrl },
                    description = ov.description.ifBlank { channel.description },
                    categories = ov.categories.ifEmpty { channel.categories },
                    language = ov.language.ifBlank { channel.language },
                    clearKeys = mergedKeys,
                    encryptionType = resolvedEnc,
                    widevineLicenseUrl = ov.widevineLicenseUrl.ifBlank { channel.widevineLicenseUrl },
                    widevineAuthToken = ov.widevineAuthToken.ifBlank { channel.widevineAuthToken },
                    isFromNeliTvServer = true
                )
            }
        }

        // Also append any brand-new channels added by the user on GitHub
        val brandNewChannels = overrides.mapIndexedNotNull { idx, ov ->
            if (idx in matchedOverrideIndices) return@mapIndexedNotNull null
            val displayName = ov.name.ifBlank { ov.slug }.ifBlank { ov.id }
            if (displayName.isBlank()) return@mapIndexedNotNull null
            val resolvedId = ov.id.ifBlank {
                "gh_${ChannelRepository.normalizeChannelMatchKey(displayName)}"
            }
            val resolvedFormat = ov.streamFormat.ifBlank {
                if (ov.streamUrl.contains(".mpd", ignoreCase = true)) "dash" else "hls"
            }
            val playbackFallback = ov.backupStreamUrl.ifBlank {
                if (ov.id.isNotBlank()) {
                    "${BaynithLiveChannelsClient.BASE44_API_ORIGIN}/api/channels/${ov.id}/playback"
                } else {
                    ov.streamUrl
                }
            }
            LiveChannel(
                id = resolvedId,
                slug = ov.id.ifBlank { ov.slug.ifBlank { displayName.replace(" ", "") } },
                name = displayName,
                description = ov.description.ifBlank { "Live TV HD" },
                streamUrl = ov.streamUrl,
                backupStreamUrl = playbackFallback,
                streamFormat = resolvedFormat,
                thumbnailUrl = ov.thumbnailUrl,
                categories = ov.categories.ifEmpty { listOf("entertainment") },
                language = ov.language.ifBlank { "sw" },
                encryptionType = if (ov.widevineLicenseUrl.isNotBlank()) "widevine" else if (ov.clearKeys.isNotEmpty()) "clearkey" else "none",
                clearKeys = ov.clearKeys,
                widevineLicenseUrl = ov.widevineLicenseUrl,
                widevineAuthToken = ov.widevineAuthToken,
                featured = true,
                isLockedDefault = false,
                isAzam = displayName.contains("azam", ignoreCase = true),
                isFromNeliTvServer = true
            )
        }

        return updatedBase + brandNewChannels
    }

    private fun recordOverrides(parsed: List<RemoteChannelOverride>, syncedAtMs: Long) {
        latestOverrides = parsed
        lastSyncedAtMs = syncedAtMs
        parsed.forEach { ov ->
            if (ov.streamUrl.startsWith("http", ignoreCase = true)) {
                authoritativeGitHubUrls.add(ov.streamUrl)
            }
            if (ov.backupStreamUrl.startsWith("http", ignoreCase = true)) {
                authoritativeGitHubUrls.add(ov.backupStreamUrl)
            }
        }
    }

    private fun persistCache(rawJson: String, syncedAtMs: Long) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_JSON, rawJson)
                .putLong(KEY_CACHED_AT_MS, syncedAtMs)
                .apply()
        }
    }
}
