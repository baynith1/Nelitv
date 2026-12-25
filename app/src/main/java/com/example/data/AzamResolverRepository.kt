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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Managed Azam-Only Resolver Repository for app.nelitv.com.
 *
 * Connects to NeliTv Server Base URL:
 * https://your-max-tv-tanzania-live-tv-sports.ai.studio/baynithalex/api/azam-resolver
 *
 * Architecture Rules:
 * 1. Keeps ALL existing local hardcoded channels intact so they play instantly/offline.
 * 2. ONLY overlays the 15 Managed Azam Channels returned by `/baynithalex/api/azam-resolver`:
 *    - Azam Sports 1 HD, Azam Sports 2 HD, Azam Sports 3 HD, Azam Sports 4 HD, Azam Sports 5 HD
 *    - Azam One, Azam Two, Sinema Zetu, UTV, KIX Movies, Wasafi TV, Crown TV, MBC 2, ZBC, ZBC 2
 * 3. Non-matching local channels stay 100% untouched.
 * 4. Automatic live link, token & clearKeys sync on cold start, onResume (>60s), channel click, and error recovery.
 */
object AzamResolverRepository {

    private const val TAG = "AzamResolverRepo"

    const val BASE_URL = "https://your-max-tv-tanzania-live-tv-sports.ai.studio"
    const val ENDPOINT_AZAM_RESOLVER = "$BASE_URL/baynithalex/api/azam-resolver"
    const val ALIAS_AZAM_RESOLVER = "$BASE_URL/api/v1/apps/nelitv/azam-resolver"

    const val HEADER_CLIENT = "X-Neli-Client"
    const val HEADER_CLIENT_VALUE = "nelitv-app"
    const val HEADER_API_KEY = "X-Neli-Api-Key"
    const val HEADER_API_KEY_VALUE = "neli_sec_9971ab4f7831d8e0e5c9429b9f71c"
    const val USER_AGENT_VALUE = "NeliTv-Android/2.0 (app.nelitv.com)"

    private const val PREFS_NAME = "nelitv_azam_resolver_prefs_v1"
    private const val KEY_RESOLVER_JSON = "azam_resolver_json"
    private const val KEY_LAST_SYNC_MS = "azam_resolver_last_sync_ms"
    private const val KEY_VERSION_HASH = "azam_resolver_version_hash"

    private const val SYNC_COOLDOWN_MS = 60_000L // 60 seconds

    data class ResolverChannelItem(
        val id: String = "",
        val slug: String = "",
        val name: String = "",
        val aliases: List<String> = emptyList(),
        val directUrl: String = "",
        val streamUrl: String = "",
        val proxyStreamUrl: String = "",
        val proxyFallbackUrl: String = "",
        val streamFormat: String = "dash",
        val preferProxy: Boolean = false,
        val clearKeys: Map<String, String> = emptyMap(),
        val headers: Map<String, String> = emptyMap()
    )

    data class ResolverResponseState(
        val versionHash: String = "",
        val cdnHost: String = "",
        val token: String = "",
        val channels: List<ResolverChannelItem> = emptyList(),
        val lastSyncedAtMs: Long = 0L,
        val isFromCache: Boolean = true
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isSyncing = AtomicBoolean(false)

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _resolverState = MutableStateFlow(ResolverResponseState())
    val resolverState: StateFlow<ResolverResponseState> = _resolverState.asStateFlow()

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun init(context: Context) {
        if (prefs != null) return
        val appContext = context.applicationContext
        val sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp

        val cachedJson = sp.getString(KEY_RESOLVER_JSON, "") ?: ""
        val savedSyncMs = sp.getLong(KEY_LAST_SYNC_MS, 0L)
        if (cachedJson.isNotBlank()) {
            try {
                val parsed = parseResolverResponse(
                    jsonStr = cachedJson,
                    fromCache = true,
                    syncedAtMs = savedSyncMs
                )
                _resolverState.value = parsed
                if (parsed.channels.isNotEmpty()) {
                    ChannelRepository.refreshLiveChannels()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed parsing cached azam-resolver JSON: ${e.message}")
            }
        }

        syncResolverAsync()
    }

    fun syncResolverAsync(forceRefresh: Boolean = false) {
        scope.launch {
            syncResolver(forceRefresh)
        }
    }

    suspend fun syncResolver(forceRefresh: Boolean = false): ResolverResponseState = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val current = _resolverState.value
        if (!forceRefresh &&
            current.lastSyncedAtMs > 0L &&
            (now - current.lastSyncedAtMs < SYNC_COOLDOWN_MS) &&
            current.channels.isNotEmpty()
        ) {
            return@withContext current
        }

        if (!isSyncing.compareAndSet(false, true)) {
            return@withContext current
        }

        try {
            val candidateEndpoints = listOf(ENDPOINT_AZAM_RESOLVER, ALIAS_AZAM_RESOLVER)
            for (endpoint in candidateEndpoints) {
                val url = if (forceRefresh) "$endpoint?refresh=true" else endpoint
                val req = Request.Builder()
                    .url(url)
                    .header(HEADER_CLIENT, HEADER_CLIENT_VALUE)
                    .header(HEADER_API_KEY, HEADER_API_KEY_VALUE)
                    .header("User-Agent", USER_AGENT_VALUE)
                    .build()

                try {
                    httpClient.newCall(req).execute().use { response ->
                        val body = response.body?.string().orEmpty()
                        if (response.isSuccessful && body.isNotBlank()) {
                            val syncedAt = System.currentTimeMillis()
                            val parsed = parseResolverResponse(
                                jsonStr = body,
                                fromCache = false,
                                syncedAtMs = syncedAt
                            )
                            if (parsed.channels.isNotEmpty()) {
                                _resolverState.value = parsed

                                prefs?.edit()
                                    ?.putString(KEY_RESOLVER_JSON, body)
                                    ?.putLong(KEY_LAST_SYNC_MS, syncedAt)
                                    ?.putString(KEY_VERSION_HASH, parsed.versionHash)
                                    ?.apply()

                                ChannelRepository.refreshLiveChannels()
                                Log.i(TAG, "Successfully synced azam-resolver ($endpoint): ${parsed.channels.size} channels, versionHash=${parsed.versionHash}")
                                return@withContext parsed
                            } else {
                                Log.w(TAG, "azam-resolver returned 0 channels from $endpoint")
                            }
                        } else {
                            Log.w(TAG, "azam-resolver HTTP ${response.code} from $endpoint: ${body.take(200)}")
                        }
                    }
                } catch (endpointEx: Exception) {
                    Log.w(TAG, "Error calling $endpoint: ${endpointEx.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing azam-resolver: ${e.message}", e)
        } finally {
            isSyncing.set(false)
        }

        return@withContext _resolverState.value
    }

    fun parseResolverResponse(
        jsonStr: String,
        fromCache: Boolean,
        syncedAtMs: Long = System.currentTimeMillis()
    ): ResolverResponseState {
        val root = JSONObject(jsonStr)
        val nestedData = root.optJSONObject("data")
        val versionHash = root.optString("versionHash", root.optString("version", ""))
            .ifBlank { nestedData?.optString("versionHash", nestedData.optString("version", "")) ?: "" }
        val cdnHost = root.optString("cdnHost", "")
            .ifBlank { nestedData?.optString("cdnHost", "") ?: "" }
        val token = root.optString("token", "")
            .ifBlank { nestedData?.optString("token", "") ?: "" }
        val channelsArray = root.optJSONArray("channels")
            ?: root.optJSONArray("data")
            ?: nestedData?.optJSONArray("channels")
            ?: nestedData?.optJSONArray("data")
            ?: JSONArray()

        val items = mutableListOf<ResolverChannelItem>()
        for (i in 0 until channelsArray.length()) {
            val obj = channelsArray.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val slug = obj.optString("slug", "").trim()
            val name = obj.optString("name", obj.optString("title", "")).trim()

            val aliasesList = mutableListOf<String>()
            val aliasesArray = obj.optJSONArray("aliases")
            if (aliasesArray != null) {
                for (j in 0 until aliasesArray.length()) {
                    val a = aliasesArray.optString(j, "").trim()
                    if (a.isNotBlank()) aliasesList.add(a)
                }
            }

            val directUrl = obj.optString("directUrl", obj.optString("streamUrl", "")).trim()
            val streamUrl = obj.optString("streamUrl", directUrl).trim()
            val proxyStreamUrl = obj.optString("proxyStreamUrl", obj.optString("proxyFallbackUrl", "")).trim()
            val proxyFallbackUrl = obj.optString("proxyFallbackUrl", proxyStreamUrl).trim()
            val streamFormat = obj.optString("streamFormat", "dash").trim()
            val preferProxy = obj.optBoolean("preferProxy", false)

            val clearKeysMap = LinkedHashMap<String, String>()
            val clearKeysObj = obj.optJSONObject("clearKeys") ?: obj.optJSONObject("clear_keys")
            if (clearKeysObj != null) {
                val keys = clearKeysObj.keys()
                while (keys.hasNext()) {
                    val rawKid = keys.next()
                    val rawVal = clearKeysObj.optString(rawKid, "")
                    val cleanKid = rawKid.trim().replace("-", "").replace(" ", "").lowercase()
                    val cleanVal = rawVal.trim().replace("-", "").replace(" ", "").lowercase()
                    if (cleanKid.isNotBlank() && cleanVal.isNotBlank()) {
                        clearKeysMap[cleanKid] = cleanVal
                    }
                }
            }

            val headersMap = LinkedHashMap<String, String>()
            val headersObj = obj.optJSONObject("headers")
            if (headersObj != null) {
                val keys = headersObj.keys()
                while (keys.hasNext()) {
                    val rawKey = keys.next()
                    val k = rawKey.trim()
                    val v = headersObj.optString(rawKey, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) {
                        headersMap[k] = v
                    }
                }
            }

            if (headersMap.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                headersMap["User-Agent"] = USER_AGENT_VALUE
            }
            if (headersMap.keys.none { it.equals(HEADER_CLIENT, ignoreCase = true) }) {
                headersMap[HEADER_CLIENT] = HEADER_CLIENT_VALUE
            }
            if (headersMap.keys.none { it.equals(HEADER_API_KEY, ignoreCase = true) }) {
                headersMap[HEADER_API_KEY] = HEADER_API_KEY_VALUE
            }

            items.add(
                ResolverChannelItem(
                    id = id,
                    slug = slug,
                    name = name,
                    aliases = aliasesList,
                    directUrl = directUrl,
                    streamUrl = streamUrl,
                    proxyStreamUrl = proxyStreamUrl,
                    proxyFallbackUrl = proxyFallbackUrl,
                    streamFormat = streamFormat,
                    preferProxy = preferProxy,
                    clearKeys = clearKeysMap,
                    headers = headersMap
                )
            )
        }

        return ResolverResponseState(
            versionHash = versionHash,
            cdnHost = cdnHost,
            token = token,
            channels = items,
            lastSyncedAtMs = syncedAtMs,
            isFromCache = fromCache
        )
    }

    /**
     * Managed 15 Azam channel overlay algorithm.
     * Overlays matched local channels with resolver properties while leaving non-matching local channels 100% untouched.
     */
    fun overlayManagedAzamChannels(localChannels: List<LiveChannel>): List<LiveChannel> {
        if (ChannelRepository.USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM) {
            return localChannels
        }
        val resolverChannels = _resolverState.value.channels
        if (resolverChannels.isEmpty()) return localChannels

        return localChannels.map { local ->
            val matched = resolverChannels.firstOrNull { resItem ->
                matchesChannel(local, resItem)
            }

            if (matched != null) {
                val activeDirect = matched.directUrl.ifBlank { matched.streamUrl }
                val activeProxy = matched.proxyStreamUrl.ifBlank { matched.proxyFallbackUrl }
                val resolvedPrimaryUrl = if (matched.preferProxy && activeProxy.isNotBlank()) {
                    activeProxy
                } else {
                    activeDirect.ifBlank { activeProxy }
                }
                val resolvedBackupUrl = if (matched.preferProxy) {
                    activeDirect.ifBlank { local.backupStreamUrl }
                } else {
                    activeProxy.ifBlank { local.backupStreamUrl }
                }
                val effectiveClearKeys = if (matched.clearKeys.isNotEmpty()) {
                    matched.clearKeys
                } else {
                    local.clearKeys
                }

                local.copy(
                    slug = matched.slug.ifBlank { local.slug },
                    streamUrl = resolvedPrimaryUrl.ifBlank { local.streamUrl },
                    backupStreamUrl = resolvedBackupUrl.ifBlank { local.backupStreamUrl },
                    proxyStreamUrl = activeProxy.ifBlank { local.proxyStreamUrl },
                    streamFormat = matched.streamFormat.ifBlank { local.streamFormat },
                    clearKeys = effectiveClearKeys,
                    encryptionType = if (effectiveClearKeys.isNotEmpty()) "clearkey" else local.encryptionType,
                    isAzam = true,
                    isFromNeliTvServer = true
                )
            } else {
                local
            }
        }
    }

    /**
     * Builds playback HTTP headers for a resolver-managed channel URL while protecting resolver API credentials
     * from being leaked to unrelated third-party hosts.
     */
    fun buildPlaybackHeadersForChannel(channel: LiveChannel, targetUrl: String): Map<String, String> {
        val item = findResolverItemForChannel(channel) ?: return emptyMap()
        val lower = targetUrl.trim().lowercase()
        val isResolverOrAzamHost = lower.contains("ai.studio") ||
            lower.contains("nelitv") ||
            lower.contains("azamtvltd.co.tz") ||
            lower.contains("cdn77.org") ||
            lower.contains("/live/eds/") ||
            (item.proxyStreamUrl.isNotBlank() && lower.startsWith(item.proxyStreamUrl.substringBefore("?").lowercase())) ||
            (item.directUrl.isNotBlank() && lower.startsWith(item.directUrl.substringBefore("?").lowercase()))

        if (!isResolverOrAzamHost) return emptyMap()
        return LinkedHashMap<String, String>().apply {
            putAll(item.headers)
            putIfAbsent("User-Agent", USER_AGENT_VALUE)
            putIfAbsent(HEADER_CLIENT, HEADER_CLIENT_VALUE)
            putIfAbsent(HEADER_API_KEY, HEADER_API_KEY_VALUE)
        }
    }

    fun matchesChannel(local: LiveChannel, res: ResolverChannelItem): Boolean {
        val localId = local.id.trim().lowercase()
        val localSlug = local.slug.trim().lowercase()
        val localName = local.name.trim().lowercase()
        val localProviderId = local.streamZoneProviderChannelId.trim().lowercase()

        val resId = res.id.trim().lowercase()
        val resSlug = res.slug.trim().lowercase()
        val resName = res.name.trim().lowercase()
        val resAliases = res.aliases.map { it.trim().lowercase() }

        if (localId.isNotEmpty() && (localId == resId || localId == resSlug)) return true
        if (localSlug.isNotEmpty() && (localSlug == resId || localSlug == resSlug)) return true
        if (localName.isNotEmpty() && (localName == resName || resAliases.contains(localName))) return true
        if (localProviderId.isNotEmpty() && (localProviderId == resId || resAliases.contains(localProviderId))) return true

        val normLocal = normalizeChannelName(localName)
        val normResName = normalizeChannelName(resName)
        if (normLocal.isNotEmpty() && normLocal == normResName) return true
        for (alias in resAliases) {
            if (normLocal.isNotEmpty() && normLocal == normalizeChannelName(alias)) return true
        }

        return false
    }

    private fun normalizeChannelName(name: String): String {
        return name.lowercase()
            .replace("hd", "")
            .replace("sports", "sport")
            .replace("tv", "")
            .replace("[^a-z0-9]".toRegex(), "")
    }

    fun findResolverItemForChannel(local: LiveChannel): ResolverChannelItem? {
        val resolverChannels = _resolverState.value.channels
        return resolverChannels.firstOrNull { matchesChannel(local, it) }
    }

    fun setResolverStateForTesting(state: ResolverResponseState) {
        _resolverState.value = state
    }

    fun resetForTesting() {
        _resolverState.value = ResolverResponseState()
        prefs = null
        isSyncing.set(false)
    }
}
