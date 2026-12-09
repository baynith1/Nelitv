package com.example.data

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Clean backend client for the official NeliTv web backend hosted at `https://nelitv.web.app`.
 *
 * Syncs standard app-level backend configuration without any DRM bypass or third-party proxy:
 * - In-app announcements / notice banners (`announcement` / `notice`)
 * - Official HTTPS app update metadata (`appUpdate.latestVersion`, `appUpdate.apkUrl`, `notes`, `mandatory`)
 * - Feature flags (`features`)
 * - Optional standard HTTPS catalog metadata (`catalogUrl`)
 */
object NeliWebBackendClient {

    private const val TAG = "NeliWebBackendClient"

    const val BASE_URL = "https://nelitv.web.app"
    const val APP_CONFIG_API_URL = "$BASE_URL/api/app-config.json"
    const val APP_CONFIG_STATIC_URL = "$BASE_URL/app-config.json"
    const val CATALOG_API_URL = "$BASE_URL/api/catalog.json"

    private const val PREFS_NAME = "neli_web_backend_cache_v1"
    private const val KEY_CACHED_JSON = "cached_app_config_json"
    private const val KEY_CACHED_AT_MS = "cached_app_config_at_ms"
    private const val MIN_SYNC_COOLDOWN_MS = 60_000L

    data class NeliWebBackendConfig(
        val baseUrl: String = BASE_URL,
        val isConnected: Boolean = false,
        val lastSyncedAtMs: Long = 0L,
        val announcementId: String = "",
        val announcementMessage: String = "",
        val latestVersion: String = "",
        val apkDownloadUrl: String = "",
        val updateNotes: String = "",
        val mandatoryUpdate: Boolean = false,
        val featureFlags: Set<String> = emptySet(),
        val catalogUrl: String = CATALOG_API_URL
    )

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 3, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastAttemptMs: Long = 0L

    private val _configFlow = MutableStateFlow(NeliWebBackendConfig())
    val configFlow: StateFlow<NeliWebBackendConfig> = _configFlow.asStateFlow()

    /**
     * Loads any cached `nelitv.web.app` config immediately and fetches fresh config in the background.
     */
    suspend fun initializeAndSync(
        context: Context,
        forceRefresh: Boolean = false
    ): NeliWebBackendConfig = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        appContext = appCtx

        if (_configFlow.value.lastSyncedAtMs == 0L) {
            restoreFromCache(appCtx)
        }

        val now = System.currentTimeMillis()
        if (!forceRefresh && lastAttemptMs > 0L && (now - lastAttemptMs) < MIN_SYNC_COOLDOWN_MS) {
            return@withContext _configFlow.value
        }
        lastAttemptMs = now

        val candidateUrls = listOf(APP_CONFIG_API_URL, APP_CONFIG_STATIC_URL)
        for (url in candidateUrls) {
            val rawJson = fetchJsonOrNull(url) ?: continue
            val parsed = parseConfigPayload(rawJson, now) ?: continue
            _configFlow.value = parsed
            persistCache(appCtx, rawJson, now)
            applyBackendConfig(appCtx, parsed)
            return@withContext parsed
        }

        _configFlow.value
    }

    private fun fetchJsonOrNull(url: String): String? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .header("X-Neli-Client", "nelitv-app")

            val apiKey = runCatching { BuildConfig.NELITV_API_KEY.trim() }.getOrDefault("")
            if (apiKey.isNotEmpty() && !apiKey.startsWith("YOUR_", ignoreCase = true)) {
                reqBuilder.header("X-Neli-Api-Key", apiKey)
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()?.trim().orEmpty()
                if (body.startsWith("{")) body else null
            }
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "Backend sync skipped for $url: ${t.message}") }
            null
        }
    }

    fun parseConfigPayload(
        rawJson: String,
        syncedAtMs: Long = System.currentTimeMillis()
    ): NeliWebBackendConfig? {
        return try {
            val root = JSONObject(rawJson.trim())

            // Parse optional announcement / notice banner
            var announcementId = ""
            var announcementMessage = ""
            val announcementObj = root.optJSONObject("announcement") ?: root.optJSONObject("notice")
            if (announcementObj != null) {
                val enabled = announcementObj.optBoolean("enabled", true) &&
                    announcementObj.optBoolean("active", true)
                if (enabled) {
                    announcementMessage = optCleanString(announcementObj, "message")
                        .ifBlank { optCleanString(announcementObj, "text") }
                        .ifBlank { optCleanString(announcementObj, "title") }
                    announcementId = optCleanString(announcementObj, "id")
                        .ifBlank { "neli_web_${announcementMessage.hashCode()}" }
                }
            } else {
                announcementMessage = optCleanString(root, "announcement")
                    .ifBlank { optCleanString(root, "notice") }
                if (announcementMessage.isNotBlank()) {
                    announcementId = "neli_web_${announcementMessage.hashCode()}"
                }
            }

            // Parse optional app update info (strictly HTTPS URLs only)
            val updateObj = root.optJSONObject("appUpdate")
                ?: root.optJSONObject("update")
                ?: root.optJSONObject("app_update")
            val latestVersion = optCleanString(updateObj, "latestVersion")
                .ifBlank { optCleanString(updateObj, "version") }
                .ifBlank { optCleanString(root, "latestVersion") }
            val rawApkUrl = optCleanString(updateObj, "apkUrl")
                .ifBlank { optCleanString(updateObj, "downloadUrl") }
                .ifBlank { optCleanString(root, "apkUrl") }
            val safeApkUrl = normalizeHttpsUrl(rawApkUrl)
            val updateNotes = optCleanString(updateObj, "notes")
                .ifBlank { optCleanString(updateObj, "whatsNew") }
                .ifBlank { optCleanString(updateObj, "changelog") }
            val mandatoryUpdate = updateObj?.optBoolean("mandatory", false)
                ?: updateObj?.optBoolean("forceUpdate", false)
                ?: false

            // Parse optional feature flags
            val flags = linkedSetOf<String>()
            val featuresArr: JSONArray? = root.optJSONArray("features") ?: root.optJSONArray("featureFlags")
            if (featuresArr != null) {
                for (i in 0 until featuresArr.length()) {
                    val flag = featuresArr.optString(i, "").trim()
                    if (flag.isNotEmpty()) flags.add(flag)
                }
            } else {
                val featuresObj = root.optJSONObject("features") ?: root.optJSONObject("featureFlags")
                if (featuresObj != null) {
                    val keys = featuresObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next().trim()
                        if (k.isNotEmpty() && featuresObj.optBoolean(k, false)) {
                            flags.add(k)
                        }
                    }
                }
            }

            val rawCatalogUrl = optCleanString(root, "catalogUrl")
            val safeCatalogUrl = normalizeHttpsUrl(rawCatalogUrl).ifBlank { CATALOG_API_URL }

            NeliWebBackendConfig(
                baseUrl = BASE_URL,
                isConnected = true,
                lastSyncedAtMs = syncedAtMs,
                announcementId = announcementId,
                announcementMessage = announcementMessage,
                latestVersion = latestVersion,
                apkDownloadUrl = safeApkUrl,
                updateNotes = updateNotes,
                mandatoryUpdate = mandatoryUpdate,
                featureFlags = flags,
                catalogUrl = safeCatalogUrl
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyBackendConfig(context: Context, config: NeliWebBackendConfig) {
        runCatching {
            if (config.announcementMessage.isNotBlank()) {
                NeliAdminManager.applyCloudAdminNotification(
                    context = context,
                    id = config.announcementId.ifBlank { "neli_web_${config.announcementMessage.hashCode()}" },
                    message = config.announcementMessage,
                    placement = AdminBannerPlacement.BELOW_SLIDER,
                    sendPushNotification = false,
                    createdAtMs = config.lastSyncedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            }
            if (config.latestVersion.isNotBlank() && config.apkDownloadUrl.startsWith("https://", ignoreCase = true)) {
                NeliAppUpdateManager.applyCloudUpdateInfo(
                    latestVersion = config.latestVersion,
                    apkUrl = config.apkDownloadUrl,
                    whatsNewNotes = config.updateNotes,
                    isMandatory = config.mandatoryUpdate
                )
            }
        }
    }

    private fun restoreFromCache(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cachedJson = prefs.getString(KEY_CACHED_JSON, "").orEmpty().trim()
            val cachedAt = prefs.getLong(KEY_CACHED_AT_MS, 0L)
            if (cachedJson.isNotEmpty()) {
                val parsed = parseConfigPayload(cachedJson, cachedAt)
                if (parsed != null) {
                    _configFlow.value = parsed
                    applyBackendConfig(context, parsed)
                }
            }
        }
    }

    private fun persistCache(context: Context, rawJson: String, syncedAtMs: Long) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_JSON, rawJson)
                .putLong(KEY_CACHED_AT_MS, syncedAtMs)
                .apply()
        }
    }

    private fun normalizeHttpsUrl(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        return when {
            clean.startsWith("https://", ignoreCase = true) -> clean
            clean.startsWith("/") -> "$BASE_URL$clean"
            else -> ""
        }
    }

    private fun optCleanString(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return ""
        val value = obj.optString(key, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }
}
