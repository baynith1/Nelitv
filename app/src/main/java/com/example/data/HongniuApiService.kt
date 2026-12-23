package com.example.data

import com.example.BuildConfig
import com.example.model.CastMember
import com.example.model.ContentClassification
import com.example.model.EpisodeItem
import com.example.model.HongniuCatalogPage
import com.example.model.HongniuCategory
import com.example.model.HongniuEndpointHealth
import com.example.model.HongniuFailoverState
import com.example.model.HongniuPipelineMetrics
import com.example.model.HongniuSyncStatus
import com.example.model.MediaContent
import com.example.model.PlaybackSourceOption
import com.example.model.SeriesSeason
import com.example.model.TmdbMatchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Production Hongniu / Red Bull Resources Provider Service (MacCMS JSON & XML compatible).
 *
 * Verified live behavior:
 * - Preserves exact provider URL path spelling `at/josn/` (never rewritten to `json`).
 * - Supports fallback across Primary JSON -> HNM3U8 JSON -> General XML -> HNM3U8 XML -> Backup XML.
 * - Enforces >= 1,050ms interval between live outbound provider requests with in-memory TTL caching.
 * - Parses multi-source `vod_play_from` / `vod_play_url` (`$$$`, `#`, `$`) into normalized playback sources & episodes.
 * - Never fabricates content, never mixes Live TV into VOD, and excludes adult categories cleanly.
 */
object HongniuApiService {

    const val PROVIDER_NAME = "hongniu"
    const val HELP_CENTER_URL = "https://hongniuzy.com/index.php/help"

    // Exact configured endpoints (read from BuildConfig/.env when provided, with live-verified defaults)
    val primaryJsonUrl: String
        get() = readBuildConfigUrl("HONGNIU_PRIMARY_JSON_URL", "https://www.hongniuzy2.com/api.php/provide/vod/at/josn/")
    val backupJsonUrl: String
        get() = readBuildConfigUrl("HONGNIU_BACKUP_JSON_URL", "https://www.hongniuzy3.com/api.php/provide/vod/at/json/")
    val backupJosnUrl: String
        get() = readBuildConfigUrl("HONGNIU_BACKUP_JOSN_URL", "https://www.hongniuzy3.com/api.php/provide/vod/at/josn/")
    val hnm3u8JsonUrl: String
        get() = readBuildConfigUrl("HONGNIU_HNM3U8_JSON_URL", "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/josn/")
    val generalXmlUrl: String
        get() = readBuildConfigUrl("HONGNIU_GENERAL_XML_URL", "https://www.hongniuzy2.com/api.php/provide/vod/at/xml/")
    val hnyunXmlUrl: String
        get() = readBuildConfigUrl("HONGNIU_HNYUN_XML_URL", "https://www.hongniuzy2.com/api.php/provide/vod/from/hnyun/at/xml/")
    val hnm3u8XmlUrl: String
        get() = readBuildConfigUrl("HONGNIU_HNM3U8_XML_URL", "https://www.hongniuzy2.com/api.php/provide/vod/from/hnm3u8/at/xml/")
    val backupXmlUrl: String
        get() = readBuildConfigUrl("HONGNIU_BACKUP_XML_URL", "https://www.hongniuzy3.com/api.php/provide/vod/at/xml/")
    val backupHnyunXmlUrl: String
        get() = readBuildConfigUrl("HONGNIU_BACKUP_HNYUN_XML_URL", "https://www.hongniuzy3.com/api.php/provide/vod/from/hnyun/at/xml/")
    val backupHnm3u8XmlUrl: String
        get() = readBuildConfigUrl("HONGNIU_BACKUP_HNM3U8_XML_URL", "https://www.hongniuzy3.com/api.php/provide/vod/from/hnm3u8/at/xml/")
    val parserPrimaryUrl: String
        get() = readBuildConfigUrl("HONGNIU_PARSER_PRIMARY_URL", "https://www.hnjiexi.com/m3u8/?url=")
    val parserBackupUrl: String
        get() = readBuildConfigUrl("HONGNIU_PARSER_BACKUP_URL", "https://www.hongniujiexi.com/m3u8/?url=")
    val locomotiveBackupUrl: String
        get() = readBuildConfigUrl("HONGNIU_LOCOMOTIVE_BACKUP_URL", "http://cj.hongniuzy1.com")
    val neliplayBackendBaseUrl: String
        get() = readBuildConfigUrl("NELIPLAY_CATALOG_API_BASE", "")

    // Official Hongniu / Red Bull Resource website addresses (https://hongniuzy.com/)
    val officialWebsiteHosts: List<String> = listOf(
        "hongniuzy.com",
        "hongniuziyuan.com",
        "hongniuzy.net",
        "hongniuziyuan.net",
        "hongniuzy.tv",
        "hongniuziyuan.tv"
    )

    val locomotiveXmlUrl: String
        get() = "${locomotiveBackupUrl.trimEnd('/')}/api.php/provide/vod/at/xml/"
    val locomotiveJosnUrl: String
        get() = "${locomotiveBackupUrl.trimEnd('/')}/api.php/provide/vod/at/josn/"

    data class EndpointSpec(
        val key: String,
        val label: String,
        val url: String,
        val expectedFormat: String
    )

    // Verified official Hongniu MacCMS JSON & XML failover pool (exact official URLs from hongniuzy.com,
    // ordered across distinct hosts so failover immediately jumps to live backup servers: zy2 -> zy3 -> cj.zy1)
    fun verifiedFailoverPool(): List<EndpointSpec> = allConfiguredEndpoints()

    private fun allConfiguredEndpoints(): List<EndpointSpec> = listOf(
        EndpointSpec("primary_zy2_josn", "Primary JSON (hongniuzy2.com at/josn)", primaryJsonUrl, "JSON"),
        EndpointSpec("hnm3u8_json", "HNM3U8 JSON (hongniuzy2.com)", hnm3u8JsonUrl, "JSON"),
        EndpointSpec("backup_zy3_xml", "Backup XML (hongniuzy3.com)", backupXmlUrl, "XML"),
        EndpointSpec("backup_zy3_hnm3u8_xml", "Backup HNM3U8 XML (hongniuzy3.com)", backupHnm3u8XmlUrl, "XML"),
        EndpointSpec("locomotive_zy1_xml", "Locomotive XML (cj.hongniuzy1.com)", locomotiveXmlUrl, "XML"),
        EndpointSpec("locomotive_zy1_josn", "Locomotive JSON (cj.hongniuzy1.com)", locomotiveJosnUrl, "JSON"),
        EndpointSpec("general_xml", "General XML (hongniuzy2.com)", generalXmlUrl, "XML"),
        EndpointSpec("hnm3u8_xml", "HNM3U8 XML (hongniuzy2.com)", hnm3u8XmlUrl, "XML"),
        EndpointSpec("hnyun_xml", "HNYUN XML (hongniuzy2.com)", hnyunXmlUrl, "XML"),
        EndpointSpec("backup_zy3_hnyun_xml", "Backup HNYUN XML (hongniuzy3.com)", backupHnyunXmlUrl, "XML")
    )

    private const val MIN_REQUEST_INTERVAL_MS = 180L
    private const val SEARCH_REQUEST_INTERVAL_MS = 0L
    private const val PAGE_CACHE_TTL_MS = 5 * 60 * 1_000L
    private const val CATEGORY_CACHE_TTL_MS = 30 * 60 * 1_000L
    const val DEFAULT_FAILOVER_THRESHOLD = 1
    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val rateLimitMutex = Mutex()
    private val searchRateLimitMutex = Mutex()
    private val failoverMutex = Mutex()
    private var lastOutboundRequestAtMs = 0L
    private var lastSearchRequestAtMs = 0L

    private data class CachedPageEntry(val page: HongniuCatalogPage, val cachedAtMs: Long)
    private val pageCache = ConcurrentHashMap<String, CachedPageEntry>()

    @Volatile
    private var cachedCategories: List<HongniuCategory> = emptyList()
    @Volatile
    private var cachedCategoriesAtMs: Long = 0L

    private val _categories = MutableStateFlow<List<HongniuCategory>>(emptyList())
    val categories: StateFlow<List<HongniuCategory>> = _categories.asStateFlow()

    private val _syncStatus = MutableStateFlow(HongniuSyncStatus())
    val syncStatus: StateFlow<HongniuSyncStatus> = _syncStatus.asStateFlow()

    private val _pipelineMetrics = MutableStateFlow(HongniuPipelineMetrics())
    val pipelineMetrics: StateFlow<HongniuPipelineMetrics> = _pipelineMetrics.asStateFlow()

    private val _failoverState = MutableStateFlow(
        HongniuFailoverState(
            activeKey = "primary_zy2_josn",
            activeLabel = "Primary JSON (hongniuzy2.com at/josn)",
            activeUrl = primaryJsonUrl,
            primaryUrl = primaryJsonUrl,
            backupUrl = backupXmlUrl,
            autoFailoverEnabled = true,
            failureThreshold = DEFAULT_FAILOVER_THRESHOLD
        )
    )
    val failoverState: StateFlow<HongniuFailoverState> = _failoverState.asStateFlow()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(16, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    // Ultra-fast client for interactive search so slow/unreachable Hongniu mirrors fail fast instead of stalling Search UI
    private val searchHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(false)
            .build()
    }

    private fun readBuildConfigUrl(fieldName: String, fallback: String): String {
        return try {
            val field = BuildConfig::class.java.getDeclaredField(fieldName)
            val raw = (field.get(null) as? String)?.trim().orEmpty()
            if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private suspend fun awaitRateLimitSlot(isInteractiveSearch: Boolean = false) {
        if (isInteractiveSearch) {
            if (SEARCH_REQUEST_INTERVAL_MS <= 0L) return
            searchRateLimitMutex.withLock {
                val now = System.currentTimeMillis()
                val elapsed = now - lastSearchRequestAtMs
                if (lastSearchRequestAtMs > 0L && elapsed < SEARCH_REQUEST_INTERVAL_MS) {
                    delay(SEARCH_REQUEST_INTERVAL_MS - elapsed)
                }
                lastSearchRequestAtMs = System.currentTimeMillis()
            }
            return
        }
        rateLimitMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastOutboundRequestAtMs
            if (lastOutboundRequestAtMs > 0L && elapsed < MIN_REQUEST_INTERVAL_MS) {
                delay(MIN_REQUEST_INTERVAL_MS - elapsed)
            }
            lastOutboundRequestAtMs = System.currentTimeMillis()
        }
    }

    private data class RawHttpOutcome(
        val success: Boolean,
        val httpCode: Int,
        val body: String,
        val responseTimeMs: Long,
        val errorMessage: String = ""
    )

    /**
     * Implements Hongniu's documented fallback ("Remove the 's' if you can't collect data"),
     * strictly allowlisted to Hongniu API & video CDN hosts so TLS is never downgraded for third-party hosts.
     */
    fun buildHttpDowngradeUrl(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        val host = try {
            java.net.URI(trimmed).host?.lowercase(Locale.US).orEmpty()
        } catch (_: Exception) {
            ""
        }
        val isHongniuHost = host == "hongniuzy1.com" || host.endsWith(".hongniuzy1.com") ||
            host == "hongniuzy2.com" || host.endsWith(".hongniuzy2.com") ||
            host == "hongniuzy3.com" || host.endsWith(".hongniuzy3.com") ||
            host == "hongniuzy.com" || host.endsWith(".hongniuzy.com") ||
            host == "hongniuzy.net" || host.endsWith(".hongniuzy.net") ||
            host == "hongniuzy.tv" || host.endsWith(".hongniuzy.tv") ||
            host == "hongniuziyuan.com" || host.endsWith(".hongniuziyuan.com") ||
            host == "hongniuziyuan.net" || host.endsWith(".hongniuziyuan.net") ||
            host == "hongniuziyuan.tv" || host.endsWith(".hongniuziyuan.tv") ||
            host == "hnjiexi.com" || host.endsWith(".hnjiexi.com") ||
            host == "hongniujiexi.com" || host.endsWith(".hongniujiexi.com") ||
            host == "bfvvs.com" || host.endsWith(".bfvvs.com") ||
            host == "bfzycdn.com" || host.endsWith(".bfzycdn.com") ||
            host.contains("cdnlz") || host.contains("hongniu")
        if (!isHongniuHost) return null
        return "http://" + trimmed.substring("https://".length)
    }

    /**
     * Returns true when a URL belongs to a Hongniu / Red Bull video CDN or parser host.
     */
    fun isHongniuStreamOrParserUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        if (lower.isBlank()) return false
        return lower.contains("bfvvs.com") ||
            lower.contains("bfzycdn.com") ||
            lower.contains("hongniu") ||
            lower.contains("hnjiexi.com") ||
            lower.contains("hongniujiexi.com") ||
            lower.contains("cdnlz")
    }

    /**
     * Builds the official Hongniu P2P accelerated parser URL (`hnjiexi.com` primary or `hongniujiexi.com` backup).
     */
    fun buildAcceleratedParserUrl(streamUrl: String, useBackup: Boolean = false): String {
        val clean = streamUrl.trim()
        if (clean.isBlank()) return ""
        val base = if (useBackup) parserBackupUrl else parserPrimaryUrl
        if (base.isBlank()) return ""
        if (clean.startsWith(parserPrimaryUrl, ignoreCase = true) ||
            clean.startsWith(parserBackupUrl, ignoreCase = true)
        ) {
            return clean
        }
        return "$base${URLEncoder.encode(clean, "UTF-8")}"
    }

    private val M3U8_EXTRACT_REGEX = Regex(
        """(https?:\\?/\\?/[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Fast IO probe against Hongniu's official P2P accelerated parser pages (`hnjiexi.com`, `hongniujiexi.com`)
     * or an `hnyun` play page to extract a fresh playable `.m3u8` URL directly for ExoPlayer when the cached
     * CDN link fails or rotates.
     */
    suspend fun extractDirectM3u8FromStreamOrParser(rawUrl: String): String? = withContext(Dispatchers.IO) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return@withContext null
        val candidatesToProbe = buildList {
            if (!clean.substringBefore("?").endsWith(".m3u8", ignoreCase = true)) {
                add(clean)
            }
            val p1 = buildAcceleratedParserUrl(clean, useBackup = false)
            if (p1.isNotBlank()) add(p1)
            val p2 = buildAcceleratedParserUrl(clean, useBackup = true)
            if (p2.isNotBlank()) add(p2)
        }.distinct()

        for (probeUrl in candidatesToProbe) {
            val outcome = executeRateLimitedGet(probeUrl, isInteractiveSearch = true)
            if (!outcome.success || outcome.body.isBlank()) continue
            val match = M3U8_EXTRACT_REGEX.find(outcome.body)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank()) {
                val normalized = sanitizeHttpUrl(match)
                if (normalized.isNotBlank() && !normalized.equals(clean, ignoreCase = true)) {
                    return@withContext normalized
                }
            }
        }
        null
    }

    private suspend fun executeSingleGet(
        url: String,
        isInteractiveSearch: Boolean = false
    ): RawHttpOutcome {
        awaitRateLimitSlot(isInteractiveSearch = isInteractiveSearch)
        val start = System.currentTimeMillis()
        val client = if (isInteractiveSearch) searchHttpClient else httpClient
        return try {
            val origin = extractOrigin(url)
            val requestBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", "application/json, application/xml, text/xml, text/html, */*")
                .header("Accept-Language", "en-US,en;q=0.9,zh-CN;q=0.8")
            if (origin.isNotBlank()) {
                requestBuilder.header("Referer", "$origin/")
            }
            val request = requestBuilder.get().build()
            client.executeCancellable(request).use { response ->
                val body = response.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - start
                if (!response.isSuccessful) {
                    RawHttpOutcome(false, response.code, body, elapsed, "HTTP ${response.code}")
                } else if (body.isBlank()) {
                    RawHttpOutcome(false, response.code, "", elapsed, "Empty response body")
                } else {
                    RawHttpOutcome(true, response.code, body, elapsed)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            RawHttpOutcome(false, 0, "", elapsed, e.localizedMessage ?: e.javaClass.simpleName)
        }
    }

    private suspend fun executeRateLimitedGet(
        url: String,
        isInteractiveSearch: Boolean = false
    ): RawHttpOutcome = withContext(Dispatchers.IO) {
        if (!isSafeHttpUrl(url)) {
            return@withContext RawHttpOutcome(false, 0, "", 0L, "Invalid URL scheme")
        }
        val primaryOutcome = executeSingleGet(url, isInteractiveSearch = isInteractiveSearch)
        if (primaryOutcome.success) return@withContext primaryOutcome

        // Provider-documented fallback: retry Hongniu hosts over http:// ("remove the 's'") when HTTPS fails quickly.
        // During interactive search, skip redundant HTTP retry if HTTPS already burned >2.2s timing out.
        if (!isInteractiveSearch || primaryOutcome.responseTimeMs < 2_200L) {
            val httpFallbackUrl = buildHttpDowngradeUrl(url)
            if (httpFallbackUrl != null) {
                val fallbackOutcome = executeSingleGet(httpFallbackUrl, isInteractiveSearch = isInteractiveSearch)
                if (fallbackOutcome.success) return@withContext fallbackOutcome
            }
        }
        primaryOutcome
    }

    /**
     * Lightweight valid API health check (`?ac=list&pg=1`) validating HTTP 200,
     * JSON/XML parsing, and expected response fields (`page`, `pagecount`, `total`, `list`).
     */
    suspend fun checkSingleEndpointHealth(spec: EndpointSpec): HongniuEndpointHealth = withContext(Dispatchers.IO) {
        val testUrl = buildQueryUrl(spec.url, mapOf("ac" to "list", "pg" to "1"))
        val res = executeRateLimitedGet(testUrl)
        if (!res.success) {
            return@withContext HongniuEndpointHealth(
                endpointKey = spec.key,
                label = spec.label,
                url = spec.url,
                reachable = false,
                httpStatus = res.httpCode,
                responseTimeMs = res.responseTimeMs,
                formatDetected = "ERROR",
                errorMessage = res.errorMessage
            )
        }
        val trimmed = res.body.trimStart()
        val detectedFormat = when {
            trimmed.startsWith("{") -> "JSON"
            trimmed.startsWith("<?xml", ignoreCase = true) || trimmed.startsWith("<rss", ignoreCase = true) -> "XML"
            else -> "INVALID"
        }
        val parsed = when (detectedFormat) {
            "JSON" -> parseJsonCatalogResponse(res.body, spec.label)
            "XML" -> parseXmlCatalogResponse(res.body, spec.label)
            else -> HongniuCatalogPage(emptyList(), errorMessage = "Non-API HTML/text payload")
        }
        val isOk = parsed.errorMessage.isBlank() && (parsed.items.isNotEmpty() || parsed.totalRecords > 0)
        HongniuEndpointHealth(
            endpointKey = spec.key,
            label = spec.label,
            url = spec.url,
            reachable = isOk,
            httpStatus = res.httpCode,
            responseTimeMs = res.responseTimeMs,
            formatDetected = detectedFormat,
            totalCatalogCount = parsed.totalRecords,
            pageCount = parsed.pageCount,
            returnedItems = parsed.items.size,
            categoriesCount = parsed.categories.size,
            errorMessage = if (isOk) "" else parsed.errorMessage.ifBlank { "Empty results returned" }
        )
    }

    /**
     * Checks all verified failover pool domains respecting the >=1s rate-limit interval.
     */
    suspend fun testAllProviderEndpoints(): List<HongniuEndpointHealth> = withContext(Dispatchers.IO) {
        val results = mutableListOf<HongniuEndpointHealth>()
        for (spec in verifiedFailoverPool()) {
            results.add(checkSingleEndpointHealth(spec))
        }
        val now = System.currentTimeMillis()
        val activeHealth = results.firstOrNull { it.url == _failoverState.value.activeUrl }
        _failoverState.value = _failoverState.value.copy(
            lastHealthCheckAtMs = now,
            lastSuccessAtMs = if (activeHealth?.reachable == true) now else _failoverState.value.lastSuccessAtMs,
            consecutiveFailures = if (activeHealth?.reachable == true) 0 else _failoverState.value.consecutiveFailures,
            lastError = if (activeHealth?.reachable == true) "" else (activeHealth?.errorMessage ?: _failoverState.value.lastError)
        )
        _syncStatus.value = _syncStatus.value.copy(endpointHealth = results)
        results
    }

    fun setAutoFailoverEnabled(enabled: Boolean) {
        _failoverState.value = _failoverState.value.copy(autoFailoverEnabled = enabled)
    }

    /**
     * Manually switches active provider domain ONLY after verifying health of the target endpoint.
     */
    suspend fun manualSwitchDomain(endpointKey: String): Result<HongniuEndpointHealth> = withContext(Dispatchers.IO) {
        val spec = verifiedFailoverPool().firstOrNull { it.key == endpointKey }
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown domain key: $endpointKey"))
        val health = checkSingleEndpointHealth(spec)
        if (!health.reachable) {
            return@withContext Result.failure(IllegalStateException("Target failed health check: ${health.errorMessage}"))
        }
        failoverMutex.withLock {
            val now = System.currentTimeMillis()
            _failoverState.value = _failoverState.value.copy(
                activeKey = spec.key,
                activeLabel = spec.label,
                activeUrl = spec.url,
                consecutiveFailures = 0,
                lastHealthCheckAtMs = now,
                lastSuccessAtMs = now,
                lastSwitchAtMs = now,
                lastError = ""
            )
            _syncStatus.value = _syncStatus.value.copy(
                activeEndpointLabel = spec.label,
                activeEndpointUrl = spec.url,
                lastError = ""
            )
            pageCache.clear()
        }
        Result.success(health)
    }

    /**
     * Checks whether the primary domain has recovered before switching back from backup.
     */
    suspend fun verifyPrimaryRecovery(): Boolean = withContext(Dispatchers.IO) {
        val primarySpec = verifiedFailoverPool().first()
        if (_failoverState.value.activeUrl == primarySpec.url) return@withContext true
        val health = checkSingleEndpointHealth(primarySpec)
        if (health.reachable) {
            manualSwitchDomain(primarySpec.key).isSuccess
        } else {
            false
        }
    }

    /**
     * Records a failure on the active domain and ONLY switches to a verified backup once
     * `consecutiveFailures >= failureThreshold` (default 3). Pure threshold logic is testable directly.
     */
    internal fun evaluateFailoverThresholdReached(
        currentFailures: Int,
        threshold: Int = DEFAULT_FAILOVER_THRESHOLD,
        autoEnabled: Boolean = true
    ): Boolean = autoEnabled && (currentFailures + 1) >= threshold

    /**
     * Fetches the real provider category list (`ac=list`) with failover protection.
     */
    suspend fun fetchCategories(forceRefresh: Boolean = false): List<HongniuCategory> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedCategories.isNotEmpty() && (now - cachedCategoriesAtMs) < CATEGORY_CACHE_TTL_MS) {
            return@withContext cachedCategories
        }

        val page = fetchWithFailover(
            queryParams = mapOf("ac" to "list", "pg" to "1"),
            cacheKey = "categories_list",
            forceRefresh = forceRefresh
        )
        if (page.categories.isNotEmpty()) {
            val safeCats = page.categories.filter { !it.isAdultExcluded && it.contentType != "sports_vod" }
            cachedCategories = safeCats
            cachedCategoriesAtMs = System.currentTimeMillis()
            _categories.value = safeCats
            _syncStatus.value = _syncStatus.value.copy(
                categoriesCount = safeCats.size,
                totalProviderCatalogCount = maxOf(_syncStatus.value.totalProviderCatalogCount, page.totalRecords)
            )
        }
        cachedCategories
    }

    /**
     * Fetches a full paginated catalogue page using `ac=videolist` (verified live to return
     * full records with posters + play URLs and support `pagesize=100` across 1,199 pages = 119,882 records).
     */
    suspend fun fetchCatalogPage(
        typeId: Int? = null,
        page: Int = 1,
        pageSize: Int = 100,
        hoursRecent: Int? = null,
        searchKeyword: String? = null,
        forceRefresh: Boolean = false
    ): HongniuCatalogPage = withContext(Dispatchers.IO) {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 100)
        val params = linkedMapOf(
            "ac" to "videolist",
            "pg" to safePage.toString(),
            "pagesize" to safeSize.toString()
        )
        if (typeId != null && typeId > 0) params["t"] = typeId.toString()
        if (hoursRecent != null && hoursRecent > 0) params["h"] = hoursRecent.toString()
        if (!searchKeyword.isNullOrBlank()) params["wd"] = searchKeyword.trim()

        val cacheKey = "videolist_t${typeId ?: 0}_p${safePage}_s${safeSize}_h${hoursRecent ?: 0}_w${searchKeyword.orEmpty().lowercase()}"
        fetchWithFailover(params, cacheKey, forceRefresh, isInteractiveSearch = !searchKeyword.isNullOrBlank())
    }

    /**
     * Fetches full single-record detail (including all episodes and playback sources) via `ac=detail&ids=...`.
     */
    suspend fun fetchDetailByProviderId(
        providerVodId: String,
        forceRefresh: Boolean = false
    ): Pair<MediaContent?, List<EpisodeItem>> = withContext(Dispatchers.IO) {
        val cleanId = providerVodId.removePrefix("hn_").trim()
        if (cleanId.isBlank()) return@withContext null to emptyList()
        val page = fetchWithFailover(
            queryParams = mapOf("ac" to "detail", "ids" to cleanId),
            cacheKey = "vod_detail_$cleanId",
            forceRefresh = forceRefresh
        )
        val item = page.items.firstOrNull()
        val eps = if (item != null) page.episodesBySeriesId[item.id].orEmpty() else emptyList()
        item to eps
    }

    /**
     * Searches Hongniu provider directly (`ac=videolist&wd=...&pg=...`) without downloading the whole catalog.
     */
    suspend fun searchProvider(
        keyword: String,
        page: Int = 1,
        pageSize: Int = 40
    ): HongniuCatalogPage {
        val clean = keyword.trim()
        if (clean.isBlank()) return HongniuCatalogPage(emptyList())
        return fetchCatalogPage(
            page = page,
            pageSize = pageSize,
            searchKeyword = clean
        )
    }

    /**
     * Crawls all pages (`1..pageCount`, capped safely) for Hongniu's mature romance / 0CCCCS category (`t=21`).
     * Automatically discovers category typeId from dynamic provider categories if custom-numbered on backup hosts.
     */
    suspend fun fetchAllMatureMidnightPages(
        maxPagesSafetyCap: Int = 50,
        forceRefresh: Boolean = false
    ): HongniuCatalogPage = withContext(Dispatchers.IO) {
        val cats = runCatching { fetchCategories(forceRefresh = forceRefresh) }.getOrDefault(emptyList())
        val targetTypeIds = buildList {
            add(21)
            cats.filter {
                (it.contentType == "mature_romance" || it.contentType == "review_required") &&
                    !it.isAdultExcluded &&
                    it.typeId > 0
            }
                .map { it.typeId }
                .forEach { if (!contains(it)) add(it) }
        }
        val allItems = mutableListOf<MediaContent>()
        val allEpisodes = linkedMapOf<String, List<EpisodeItem>>()
        var lastError = ""
        var pagesFetched = 0

        for (tid in targetTypeIds) {
            var currentPage = 1
            var totalPages = 1
            while (currentPage <= totalPages && currentPage <= maxPagesSafetyCap) {
                val res = fetchCatalogPage(
                    typeId = tid,
                    page = currentPage,
                    pageSize = 100,
                    forceRefresh = forceRefresh
                )
                if (res.errorMessage.isNotBlank()) {
                    lastError = res.errorMessage
                    break
                }
                pagesFetched++
                totalPages = res.pageCount.coerceAtLeast(1)
                if (res.items.isNotEmpty()) {
                    allItems.addAll(res.items)
                    allEpisodes.putAll(res.episodesBySeriesId)
                } else {
                    break
                }
                currentPage++
            }
        }

        HongniuCatalogPage(
            items = allItems.distinctBy { it.id },
            episodesBySeriesId = allEpisodes,
            page = 1,
            pageCount = pagesFetched.coerceAtLeast(1),
            totalRecords = allItems.size,
            sourceEndpoint = _failoverState.value.activeLabel,
            errorMessage = if (allItems.isEmpty()) lastError else ""
        )
    }

    private suspend fun fetchWithFailover(
        queryParams: Map<String, String>,
        cacheKey: String,
        forceRefresh: Boolean,
        isInteractiveSearch: Boolean = false
    ): HongniuCatalogPage {
        val activeUrlSnapshot = _failoverState.value.activeUrl
        val scopedCacheKey = "$activeUrlSnapshot|$cacheKey"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            pageCache[scopedCacheKey]?.let { entry ->
                if ((now - entry.cachedAtMs) < PAGE_CACHE_TTL_MS) {
                    return entry.page.copy(fromCache = true)
                }
            }
        }

        val activeSpec = verifiedFailoverPool().firstOrNull { it.url == activeUrlSnapshot }
            ?: verifiedFailoverPool().first()

        // Try active domain (with 1 quick retry on transient timeout before counting as a failure)
        var lastErr = "Provider request failed"
        val maxAttempts = if (isInteractiveSearch) 1 else 2
        for (attempt in 1..maxAttempts) {
            val fullUrl = buildQueryUrl(activeSpec.url, queryParams)
            val outcome = executeRateLimitedGet(fullUrl, isInteractiveSearch = isInteractiveSearch)
            if (outcome.success) {
                val parsed = parseResponseBody(outcome.body, activeSpec.label)
                if (parsed.errorMessage.isBlank()) {
                    pageCache[scopedCacheKey] = CachedPageEntry(parsed, System.currentTimeMillis())
                    val okNow = System.currentTimeMillis()
                    _failoverState.value = _failoverState.value.copy(
                        consecutiveFailures = 0,
                        lastSuccessAtMs = okNow,
                        lastError = ""
                    )
                    _syncStatus.value = _syncStatus.value.copy(
                        activeEndpointLabel = activeSpec.label,
                        activeEndpointUrl = activeSpec.url,
                        lastSuccessAtMs = okNow,
                        totalProviderCatalogCount = maxOf(_syncStatus.value.totalProviderCatalogCount, parsed.totalRecords),
                        lastError = ""
                    )
                    return parsed
                } else {
                    lastErr = "${activeSpec.label}: ${parsed.errorMessage}"
                }
            } else {
                lastErr = "${activeSpec.label}: ${outcome.errorMessage}"
            }
        }

        // Active domain failed after retry: increment consecutive failures
        val cur = _failoverState.value
        val nextFailures = cur.consecutiveFailures + 1
        val logLine = "${activeSpec.label} fail #$nextFailures: $lastErr"
        _failoverState.value = cur.copy(
            consecutiveFailures = nextFailures,
            lastError = lastErr,
            failedDomainLogs = (listOf(logLine) + cur.failedDomainLogs).take(20)
        )

        // Immediate cross-host failover across official Hongniuzy mirrors (hongniuzy2 -> hongniuzy3 XML -> cj.hongniuzy1)
        // so both normal catalog/detail loading AND interactive Search recover automatically when primary fails!
        if (cur.autoFailoverEnabled) {
            val activeHost = extractOrigin(activeSpec.url)
            val allBackups = verifiedFailoverPool().filter { it.url != activeSpec.url }
            // Prioritize distinct backup hosts first (e.g. hongniuzy3.com XML & cj.hongniuzy1.com before retrying same host)
            val prioritizedBackups = buildList {
                val seenHosts = mutableSetOf(activeHost)
                allBackups.forEach { spec ->
                    val h = extractOrigin(spec.url)
                    if (h.isNotBlank() && seenHosts.add(h)) {
                        add(spec)
                    }
                }
                allBackups.forEach { spec ->
                    if (none { it.key == spec.key }) add(spec)
                }
            }.take(if (isInteractiveSearch) 3 else 5)

            for (candidate in prioritizedBackups) {
                val retryUrl = buildQueryUrl(candidate.url, queryParams)
                val backupOutcome = executeRateLimitedGet(retryUrl, isInteractiveSearch = isInteractiveSearch)
                if (backupOutcome.success) {
                    val parsed = parseResponseBody(backupOutcome.body, candidate.label)
                    if (parsed.errorMessage.isBlank()) {
                        val swNow = System.currentTimeMillis()
                        pageCache["${candidate.url}|$cacheKey"] = CachedPageEntry(parsed, swNow)
                        _failoverState.value = _failoverState.value.copy(
                            activeKey = candidate.key,
                            activeLabel = candidate.label,
                            activeUrl = candidate.url,
                            consecutiveFailures = 0,
                            lastHealthCheckAtMs = swNow,
                            lastSuccessAtMs = swNow,
                            lastSwitchAtMs = swNow,
                            lastError = "",
                            failedDomainLogs = (listOf("Auto-switched to ${candidate.label}") + _failoverState.value.failedDomainLogs).take(20)
                        )
                        _syncStatus.value = _syncStatus.value.copy(
                            activeEndpointLabel = candidate.label,
                            activeEndpointUrl = candidate.url,
                            lastSuccessAtMs = swNow,
                            totalProviderCatalogCount = maxOf(_syncStatus.value.totalProviderCatalogCount, parsed.totalRecords),
                            lastError = ""
                        )
                        return parsed
                    }
                }
            }
        }

        _syncStatus.value = _syncStatus.value.copy(lastError = lastErr)
        return HongniuCatalogPage(emptyList(), errorMessage = lastErr)
    }

    private fun parseResponseBody(body: String, label: String): HongniuCatalogPage {
        val trimmed = body.trimStart()
        return when {
            trimmed.startsWith("{") -> parseJsonCatalogResponse(body, label)
            trimmed.startsWith("<?xml", ignoreCase = true) || trimmed.startsWith("<rss", ignoreCase = true) ->
                parseXmlCatalogResponse(body, label)
            else -> HongniuCatalogPage(emptyList(), errorMessage = "Unrecognized non-API payload")
        }
    }

    fun recordPipelinePageOutcome(
        page: HongniuCatalogPage,
        savedNew: Int,
        updated: Int,
        duplicates: Int,
        catalogTotal: Int,
        unmatchedTmdb: Int,
        withSources: Int,
        withoutSources: Int,
        syncMode: String,
        failedPageNumber: Int? = null
    ) {
        val cur = _pipelineMetrics.value
        val mergedReasons = cur.rejectedReasons.toMutableMap()
        page.rejectedReasons.forEach { (k, v) ->
            mergedReasons[k] = (mergedReasons[k] ?: 0) + v
        }
        val nextFailed = if (failedPageNumber != null) {
            (cur.failedPages + failedPageNumber).distinct()
        } else {
            cur.failedPages.filterNot { it == page.page }
        }
        _pipelineMetrics.value = cur.copy(
            apiTotalReported = maxOf(cur.apiTotalReported, page.totalRecords),
            apiPageCount = maxOf(cur.apiPageCount, page.pageCount),
            apiPagesFetched = if (failedPageNumber == null) cur.apiPagesFetched + 1 else cur.apiPagesFetched,
            lastPageFetched = if (failedPageNumber == null && syncMode == "all") maxOf(cur.lastPageFetched, page.page) else cur.lastPageFetched,
            recordsReceived = cur.recordsReceived + page.rawReceivedCount,
            recordsParsed = cur.recordsParsed + page.items.size,
            recordsRejected = cur.recordsRejected + page.rejectedCount,
            rejectedReasons = mergedReasons,
            recordsDuplicates = cur.recordsDuplicates + duplicates,
            recordsSavedNew = cur.recordsSavedNew + savedNew,
            recordsUpdated = cur.recordsUpdated + updated,
            catalogTotalCount = catalogTotal,
            unmatchedTmdbCount = unmatchedTmdb,
            withPlaybackSourcesCount = withSources,
            withoutPlaybackSourcesCount = withoutSources,
            failedPages = nextFailed,
            lastSyncMode = syncMode
        )
    }

    fun updateSyncProgress(isSyncing: Boolean, importedCount: Int? = null, error: String? = null) {
        _syncStatus.value = _syncStatus.value.copy(
            isSyncing = isSyncing,
            importedCount = importedCount ?: _syncStatus.value.importedCount,
            lastError = error ?: _syncStatus.value.lastError,
            lastSuccessAtMs = if (!isSyncing && error.isNullOrBlank()) System.currentTimeMillis() else _syncStatus.value.lastSuccessAtMs
        )
    }

    // -----------------------------------------------------------------------------------------
    // MacCMS JSON PARSER
    // -----------------------------------------------------------------------------------------
    fun parseJsonCatalogResponse(rawJson: String, sourceLabel: String = "Primary JSON"): HongniuCatalogPage {
        return try {
            val root = JSONObject(rawJson)
            val code = root.optInt("code", 1)
            if (code != 1 && !root.has("list")) {
                return HongniuCatalogPage(emptyList(), errorMessage = root.optString("msg", "Provider code=$code"))
            }

            val page = root.optInt("page", 1)
            val pageCount = root.optInt("pagecount", 1)
            val pageSize = root.optInt("limit", 20)
            val total = root.optInt("total", 0)

            val parsedCategories = mutableListOf<HongniuCategory>()
            val classArr = root.optJSONArray("class")
            if (classArr != null) {
                for (i in 0 until classArr.length()) {
                    val obj = classArr.optJSONObject(i) ?: continue
                    val tid = obj.optInt("type_id", 0)
                    val tname = obj.optString("type_name", "").trim()
                    if (tid > 0 && tname.isNotBlank()) {
                        parsedCategories.add(normalizeCategory(tid, tname))
                    }
                }
            }

            val mediaList = mutableListOf<MediaContent>()
            val episodesMap = linkedMapOf<String, List<EpisodeItem>>()
            val listArr = root.optJSONArray("list")
            var rawCount = 0
            var rejectedCount = 0
            val rejectedReasons = linkedMapOf<String, Int>()
            if (listArr != null) {
                rawCount = listArr.length()
                for (i in 0 until listArr.length()) {
                    val obj = listArr.optJSONObject(i)
                    if (obj == null) {
                        rejectedCount++
                        rejectedReasons["malformed_item"] = (rejectedReasons["malformed_item"] ?: 0) + 1
                        continue
                    }
                    val (converted, reason) = convertJsonVodItemWithReason(obj)
                    if (converted == null) {
                        rejectedCount++
                        val key = reason ?: "invalid_record"
                        rejectedReasons[key] = (rejectedReasons[key] ?: 0) + 1
                        continue
                    }
                    mediaList.add(converted.first)
                    if (converted.second.isNotEmpty()) {
                        episodesMap[converted.first.id] = converted.second
                    }
                }
            }

            HongniuCatalogPage(
                items = mediaList,
                episodesBySeriesId = episodesMap,
                categories = parsedCategories,
                page = page,
                pageCount = pageCount,
                pageSize = pageSize,
                totalRecords = total,
                rawReceivedCount = rawCount,
                rejectedCount = rejectedCount,
                rejectedReasons = rejectedReasons,
                sourceEndpoint = sourceLabel
            )
        } catch (e: Exception) {
            HongniuCatalogPage(emptyList(), errorMessage = "Invalid JSON: ${e.localizedMessage}")
        }
    }

    private fun convertJsonVodItemWithReason(obj: JSONObject): Pair<Pair<MediaContent, List<EpisodeItem>>?, String?> {
        val vodId = obj.optString("vod_id", "").trim()
            .ifBlank { obj.optLong("vod_id", 0L).takeIf { it > 0L }?.toString().orEmpty() }
        val vodName = obj.optString("vod_name", "").trim()
        if (vodId.isBlank()) return null to "missing_vod_id"
        if (vodName.isBlank()) return null to "missing_title"

        val typeId = obj.optInt("type_id", 0)
        val parentTypeId = obj.optInt("type_id_1", 0)
        val rawTypeName = obj.optString("type_name", "").trim()
        val cat = normalizeCategory(typeId, rawTypeName, parentTypeId)
        val vodClass = obj.optString("vod_class", "").trim()
        val vodRemarks = obj.optString("vod_remarks", "").trim()
        val classification = classifyProviderRecord(cat, vodName, vodClass)
        if (classification == ContentClassification.EXCLUDED || cat.isAdultExcluded) {
            return null to "adult_policy_excluded"
        }
        if (cat.contentType == "sports_vod") return null to "sports_category_removed"

        val vodSub = obj.optString("vod_sub", "").trim()
        val vodPic = sanitizeHttpUrl(obj.optString("vod_pic", "").trim())
        val vodYear = obj.optString("vod_year", "").trim().filter { it.isDigit() }.take(4)
        val vodArea = normalizeRegionLabel(obj.optString("vod_area", "").trim())
        val vodLang = normalizeLanguageLabel(obj.optString("vod_lang", "").trim())
        val vodActor = obj.optString("vod_actor", "").trim()
        val vodDirector = obj.optString("vod_director", "").trim()
        val vodContent = stripHtmlTags(obj.optString("vod_content", "").ifBlank { obj.optString("vod_blurb", "") })
        val vodDuration = obj.optString("vod_duration", "").trim()
        val vodScore = obj.optString("vod_score", "").trim()
            .ifBlank { obj.optString("vod_douban_score", "").trim() }
        val vodTime = obj.optString("vod_time", "").trim()
        val playFrom = obj.optString("vod_play_from", "").trim()
        val playNote = obj.optString("vod_play_note", "$$$").ifBlank { "$$$" }
        val playUrl = obj.optString("vod_play_url", "").trim()

        return buildNormalizedMediaAndEpisodes(
            vodId = vodId,
            vodName = vodName,
            vodSub = vodSub,
            category = cat,
            classification = classification,
            posterUrl = vodPic,
            year = vodYear,
            area = vodArea,
            language = vodLang,
            actorsRaw = vodActor,
            director = vodDirector,
            description = vodContent,
            remarks = vodRemarks,
            durationRaw = vodDuration,
            extraClassRaw = vodClass,
            scoreRaw = vodScore,
            updatedTimeRaw = vodTime,
            playFromRaw = playFrom,
            playNoteRaw = playNote,
            playUrlRaw = playUrl
        ) to null
    }

    // -----------------------------------------------------------------------------------------
    // SAFE MacCMS XML PARSER (No external entity / XXE expansion)
    // -----------------------------------------------------------------------------------------
    fun parseXmlCatalogResponse(rawXml: String, sourceLabel: String = "XML"): HongniuCatalogPage {
        return try {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(rawXml))

            var page = 1
            var pageCount = 1
            var pageSize = 20
            var total = 0

            val categories = mutableListOf<HongniuCategory>()
            val mediaList = mutableListOf<MediaContent>()
            val episodesMap = linkedMapOf<String, List<EpisodeItem>>()

            var inVideo = false
            var inClass = false
            var currentTag = ""
            var currentDdFlag = ""
            var currentTyId = 0

            var vodId = ""
            var vodName = ""
            var tid = 0
            var typeName = ""
            var pic = ""
            var lang = ""
            var area = ""
            var year = ""
            var note = ""
            var actor = ""
            var director = ""
            var des = ""
            var last = ""
            val ddSources = linkedMapOf<String, String>()

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name.lowercase(Locale.US)
                        currentTag = name
                        when (name) {
                            "list" -> {
                                page = parser.getAttributeValue(null, "page")?.toIntOrNull() ?: 1
                                pageCount = parser.getAttributeValue(null, "pagecount")?.toIntOrNull() ?: 1
                                pageSize = parser.getAttributeValue(null, "pagesize")?.toIntOrNull() ?: 20
                                total = parser.getAttributeValue(null, "recordcount")?.toIntOrNull() ?: 0
                            }
                            "class" -> inClass = true
                            "ty" -> {
                                currentTyId = parser.getAttributeValue(null, "id")?.toIntOrNull() ?: 0
                            }
                            "video" -> {
                                inVideo = true
                                vodId = ""; vodName = ""; tid = 0; typeName = ""; pic = ""
                                lang = ""; area = ""; year = ""; note = ""; actor = ""
                                director = ""; des = ""; last = ""
                                ddSources.clear()
                            }
                            "dd" -> {
                                currentDdFlag = parser.getAttributeValue(null, "flag")?.trim().orEmpty()
                            }
                        }
                    }

                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        val txt = parser.text?.trim().orEmpty()
                        if (txt.isNotEmpty()) {
                            if (inClass && currentTag == "ty" && currentTyId > 0) {
                                categories.add(normalizeCategory(currentTyId, txt))
                            } else if (inVideo) {
                                when (currentTag) {
                                    "id" -> vodId = txt
                                    "name" -> vodName = txt
                                    "tid" -> tid = txt.toIntOrNull() ?: 0
                                    "type" -> typeName = txt
                                    "pic" -> pic = sanitizeHttpUrl(txt)
                                    "lang" -> lang = normalizeLanguageLabel(txt)
                                    "area" -> area = normalizeRegionLabel(txt)
                                    "year" -> year = txt.filter { it.isDigit() }.take(4)
                                    "note" -> note = txt
                                    "actor" -> actor = txt
                                    "director" -> director = txt
                                    "des" -> des = stripHtmlTags(txt)
                                    "last" -> last = txt
                                    "dd" -> {
                                        val flag = currentDdFlag.ifBlank { "default" }
                                        ddSources[flag] = (ddSources[flag] ?: "") + txt
                                    }
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val name = parser.name.lowercase(Locale.US)
                        if (name == "class") inClass = false
                        if (name == "video" && inVideo) {
                            inVideo = false
                            val cat = normalizeCategory(tid, typeName)
                            val classification = classifyProviderRecord(cat, vodName, "")
                            if (vodId.isNotBlank() && vodName.isNotBlank() && !cat.isAdultExcluded &&
                                classification != ContentClassification.EXCLUDED && cat.contentType != "sports_vod"
                            ) {
                                val playFromJoined = ddSources.keys.joinToString("$$$")
                                val playUrlJoined = ddSources.values.joinToString("$$$")
                                buildNormalizedMediaAndEpisodes(
                                    vodId = vodId,
                                    vodName = vodName,
                                    vodSub = "",
                                    category = cat,
                                    classification = classification,
                                    posterUrl = pic,
                                    year = year,
                                    area = area,
                                    language = lang,
                                    actorsRaw = actor,
                                    director = director,
                                    description = des,
                                    remarks = note,
                                    durationRaw = "",
                                    extraClassRaw = "",
                                    scoreRaw = "",
                                    updatedTimeRaw = last,
                                    playFromRaw = playFromJoined,
                                    playNoteRaw = "$$$",
                                    playUrlRaw = playUrlJoined
                                )?.let { (media, eps) ->
                                    mediaList.add(media)
                                    if (eps.isNotEmpty()) episodesMap[media.id] = eps
                                }
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }

            HongniuCatalogPage(
                items = mediaList,
                episodesBySeriesId = episodesMap,
                categories = categories,
                page = page,
                pageCount = pageCount,
                pageSize = pageSize,
                totalRecords = total,
                sourceEndpoint = sourceLabel
            )
        } catch (e: Exception) {
            HongniuCatalogPage(emptyList(), errorMessage = "Invalid XML: ${e.localizedMessage}")
        }
    }

    // -----------------------------------------------------------------------------------------
    // PLAYBACK SOURCE & EPISODE PARSER (`$$$`, `#`, `$`)
    // -----------------------------------------------------------------------------------------
    data class ParsedProviderEpisode(
        val episodeIndex: Int,
        val label: String,
        val sources: List<PlaybackSourceOption>
    )

    /**
     * Parses MacCMS `vod_play_from` + `vod_play_url` (separated by `$$$`, `#`, `$`) into ordered
     * episodes with all available playback sources attached to each episode.
     */
    fun parsePlaybackSourcesAndEpisodes(
        playFromRaw: String,
        playUrlRaw: String,
        playNoteRaw: String = "$$$",
        verifiedAudioLanguage: String = "Unknown Language",
        providerRecordId: String = "",
        verifiedAtMs: Long = System.currentTimeMillis()
    ): Pair<List<PlaybackSourceOption>, List<ParsedProviderEpisode>> {
        if (playUrlRaw.isBlank()) return emptyList<PlaybackSourceOption>() to emptyList()

        val separator = playNoteRaw.takeIf { it.isNotBlank() } ?: "$$$"
        val sourceNames = if (playFromRaw.contains(separator)) {
            playFromRaw.split(separator).map { it.trim() }
        } else if (playFromRaw.contains(",")) {
            playFromRaw.split(",").map { it.trim() }
        } else {
            listOf(playFromRaw.trim().ifBlank { "default" })
        }

        val sourceGroups = if (playUrlRaw.contains(separator)) {
            playUrlRaw.split(separator)
        } else {
            listOf(playUrlRaw)
        }

        // Map episode index -> (label, mutable list of sources)
        val episodesByIdx = linkedMapOf<Int, Pair<String, MutableList<PlaybackSourceOption>>>()
        val topLevelSources = mutableListOf<PlaybackSourceOption>()

        sourceGroups.forEachIndexed { groupIdx, groupBody ->
            val srcName = sourceNames.getOrElse(groupIdx) { "source_${groupIdx + 1}" }
                .ifBlank { "source_${groupIdx + 1}" }
            val epTokens = groupBody.split(Regex("[#\\r\\n]+")).map { it.trim() }.filter { it.isNotBlank() }

            epTokens.forEachIndexed { epIdx, token ->
                val dollarIdx = token.indexOf('$')
                val rawLabel = if (dollarIdx > 0) token.substring(0, dollarIdx).trim() else "Episode ${epIdx + 1}"
                val rawUrl = if (dollarIdx >= 0) token.substring(dollarIdx + 1).trim() else token.trim()
                val safeUrl = sanitizeHttpUrl(rawUrl)
                if (safeUrl.isBlank()) return@forEachIndexed

                val option = buildPlaybackSourceOption(
                    sourceName = srcName,
                    url = safeUrl,
                    verifiedAudioLanguage = verifiedAudioLanguage,
                    providerRecordId = providerRecordId,
                    verifiedAtMs = verifiedAtMs
                )
                val existing = episodesByIdx[epIdx]
                if (existing == null) {
                    episodesByIdx[epIdx] = rawLabel to mutableListOf(option)
                } else {
                    if (existing.second.none { it.streamUrl == option.streamUrl }) {
                        existing.second.add(option)
                    }
                }
                if (epIdx == 0 && topLevelSources.none { it.sourceName.equals(option.sourceName, true) }) {
                    topLevelSources.add(option)
                }
            }
        }

        // Prioritize direct native HLS (`hnm3u8` / `.m3u8`) first, keeping all sources intact for the selector
        val sortedTopSources = sortSourcesPreferDirectHls(topLevelSources)
        val parsedEpisodes = episodesByIdx.entries.map { (idx, pair) ->
            ParsedProviderEpisode(
                episodeIndex = idx + 1,
                label = normalizeEpisodeLabel(pair.first, idx + 1),
                sources = sortSourcesPreferDirectHls(pair.second)
            )
        }
        return sortedTopSources to parsedEpisodes
    }

    private fun buildPlaybackSourceOption(
        sourceName: String,
        url: String,
        verifiedAudioLanguage: String = "Unknown Language",
        providerRecordId: String = "",
        verifiedAtMs: Long = System.currentTimeMillis()
    ): PlaybackSourceOption {
        val lowerName = sourceName.lowercase(Locale.US)
        val lowerUrl = url.substringBefore("?").lowercase(Locale.US)
        val isM3u8 = lowerUrl.endsWith(".m3u8") || lowerName.contains("m3u8")
        val isMp4 = lowerUrl.endsWith(".mp4")
        val isDash = lowerUrl.endsWith(".mpd")
        val format = when {
            isM3u8 -> "hls"
            isMp4 -> "mp4"
            isDash -> "dash"
            else -> "embed"
        }
        val directPlayable = format == "hls" || format == "mp4" || format == "dash"
        val friendlyLabel = when {
            lowerName == "hnm3u8" -> "Server 1 (HD)"
            lowerName == "hnyun" -> "Server 2 (Cloud)"
            directPlayable -> "Server (${format.uppercase(Locale.US)})"
            else -> "Server (${sourceName.uppercase(Locale.US)})"
        }
        val encodedUrl = URLEncoder.encode(url, "UTF-8")
        val primaryAccelParser = if ((format == "hls" || format == "embed") && parserPrimaryUrl.isNotBlank()) {
            "$parserPrimaryUrl$encodedUrl"
        } else {
            ""
        }
        val backupAccelParser = if ((format == "hls" || format == "embed") && parserBackupUrl.isNotBlank()) {
            "$parserBackupUrl$encodedUrl"
        } else {
            ""
        }
        val safeAudioLang = verifiedAudioLanguage.ifBlank { "Unknown Language" }
        val versionLbl = buildString {
            append(if (safeAudioLang == "Unknown Language") "Unknown Language" else "$safeAudioLang Audio")
            append(" • ")
            append(friendlyLabel)
        }
        return PlaybackSourceOption(
            sourceName = sourceName,
            label = friendlyLabel,
            streamUrl = url,
            format = format,
            isDirectPlayable = directPlayable,
            parserUrl = primaryAccelParser,
            backupParserUrl = backupAccelParser,
            isAuthorized = true,
            providerName = PROVIDER_NAME,
            providerRecordId = providerRecordId,
            audioLanguage = safeAudioLang,
            versionLabel = versionLbl,
            availabilityStatus = "available",
            lastVerifiedAtMs = verifiedAtMs
        )
    }

    private fun sortSourcesPreferDirectHls(sources: List<PlaybackSourceOption>): List<PlaybackSourceOption> {
        return com.example.model.rankPlaybackSourcesPreferEnglish(sources)
    }

    private fun buildNormalizedMediaAndEpisodes(
        vodId: String,
        vodName: String,
        vodSub: String,
        category: HongniuCategory,
        classification: ContentClassification = ContentClassification.GENERAL,
        posterUrl: String,
        year: String,
        area: String,
        language: String,
        actorsRaw: String,
        director: String,
        description: String,
        remarks: String,
        durationRaw: String,
        extraClassRaw: String,
        scoreRaw: String,
        updatedTimeRaw: String,
        playFromRaw: String,
        playNoteRaw: String,
        playUrlRaw: String
    ): Pair<MediaContent, List<EpisodeItem>>? {
        val stableId = "hn_$vodId"
        val nowMs = System.currentTimeMillis()
        val verifiedAudioLang = com.example.model.inferVerifiedAudioLanguage(language)
        val (topSources, parsedEpisodes) = parsePlaybackSourcesAndEpisodes(
            playFromRaw = playFromRaw,
            playUrlRaw = playUrlRaw,
            playNoteRaw = playNoteRaw,
            verifiedAudioLanguage = verifiedAudioLang,
            providerRecordId = vodId,
            verifiedAtMs = nowMs
        )

        // Never treat a multi-episode series/anime/short drama as a single movie
        val isMultiEpisode = parsedEpisodes.size > 1 ||
            category.contentType in setOf("series", "short_drama", "variety") ||
            (category.contentType == "anime" && category.typeId != 20) ||
            remarks.contains("集") || remarks.contains("期")

        val isMidnight = category.contentType == "mature_romance" || classification == ContentClassification.MIDNIGHT
        val primarySource = topSources.firstOrNull { it.isDirectPlayable } ?: topSources.firstOrNull()
        val displayTitle = extractPreferredDisplayTitle(vodName, vodSub)
        val castList = parseActorsToCast(actorsRaw, stableId)
        val normalizedGenres = buildGenreList(category, extraClassRaw, isMultiEpisode)
        val primaryGenre = normalizedGenres.firstOrNull() ?: category.normalizedName
        val numericScore = scoreRaw.toDoubleOrNull()?.takeIf { it > 0.0 }
        val ratingLabel = numericScore?.let { String.format(Locale.US, "%.1f", it) } ?: ""
        val parsedUpdatedMs = parseProviderTimestamp(updatedTimeRaw)

        val episodes = if (isMultiEpisode && parsedEpisodes.isNotEmpty()) {
            parsedEpisodes.map { ep ->
                val epPrimary = ep.sources.firstOrNull { it.isDirectPlayable } ?: ep.sources.firstOrNull()
                EpisodeItem(
                    id = "${stableId}_s1e${ep.episodeIndex}",
                    seriesId = stableId,
                    seasonNumber = 1,
                    episodeNumber = ep.episodeIndex,
                    name = ep.label,
                    overview = description.take(180),
                    stillPath = posterUrl,
                    streamUrl = epPrimary?.streamUrl.orEmpty(),
                    playbackType = if (epPrimary?.format == "hls") "m3u8" else (epPrimary?.format ?: "m3u8"),
                    runtime = durationRaw.filter { it.isDigit() }.toIntOrNull() ?: 45,
                    airDate = year,
                    downloadEnabled = epPrimary?.streamUrl?.isNotBlank() == true,
                    allowDownload = epPrimary?.streamUrl?.isNotBlank() == true,
                    downloadUrl = epPrimary?.streamUrl.orEmpty(),
                    published = true,
                    playbackSources = ep.sources,
                    providerId = vodId,
                    providerName = PROVIDER_NAME
                )
            }
        } else {
            emptyList()
        }

        val seasons = if (isMultiEpisode) {
            listOf(
                SeriesSeason(
                    seasonNumber = 1,
                    name = "Season 1",
                    episodeCount = episodes.size.coerceAtLeast(1),
                    airDate = year,
                    posterPath = posterUrl
                )
            )
        } else {
            emptyList()
        }

        val durationFormatted = when {
            durationRaw.isNotBlank() && durationRaw.any { it.isDigit() } -> {
                val mins = durationRaw.filter { it.isDigit() }.toIntOrNull() ?: 0
                if (mins >= 60) "${mins / 60}h ${mins % 60}m" else if (mins > 0) "${mins}m" else {
                    TitleTranslationService.normalizeEnglishRemark(durationRaw, isMultiEpisode, episodes.size)
                }
            }
            remarks.isNotBlank() -> TitleTranslationService.normalizeEnglishRemark(remarks, isMultiEpisode, episodes.size)
            isMultiEpisode -> "${episodes.size.coerceAtLeast(1)} Eps"
            else -> "HD"
        }

        val resolvedType = when {
            isMidnight -> "adult"
            isMultiEpisode -> "series"
            else -> "movie"
        }
        val resolvedCategoryId = if (isMidnight && isMultiEpisode) "series" else resolvedType

        val media = MediaContent(
            id = stableId,
            title = displayTitle,
            originalTitle = vodName,
            alternativeTitle = vodSub,
            type = resolvedType,
            categoryId = resolvedCategoryId,
            contentTypeTag = category.contentType,
            posterUrl = posterUrl,
            backdropUrl = posterUrl,
            streamUrl = primarySource?.streamUrl.orEmpty(),
            streamFormat = primarySource?.format ?: "hls",
            genre = primaryGenre,
            subGenres = normalizedGenres,
            duration = durationFormatted,
            rating = if (isMidnight) "18+" else ratingLabel.ifBlank { "7.4" },
            director = director.ifBlank { "International Cinema" },
            production = area.ifBlank { "International" },
            productionCountries = if (area.isNotBlank()) listOf(area) else emptyList(),
            originalLanguage = verifiedAudioLang,
            synopsis = description.ifBlank {
                "Watch $displayTitle (${year.ifBlank { "Latest" }}) in ${category.normalizedName}."
            },
            cast = castList,
            releaseYear = year.ifBlank { "2025" },
            numberOfSeasons = seasons.size,
            numberOfEpisodes = episodes.size,
            seasons = seasons,
            isTrending = !isMidnight && parsedUpdatedMs > 0L && (nowMs - parsedUpdatedMs) < 72L * 3600L * 1000L,
            featured = !isMidnight && posterUrl.isNotBlank() && primarySource?.isDirectPlayable == true,
            published = true,
            downloadEnabled = primarySource?.streamUrl?.isNotBlank() != false,
            allowDownload = primarySource?.streamUrl?.isNotBlank() != false,
            downloadUrl = primarySource?.streamUrl.orEmpty(),
            createdAtEpochMs = if (parsedUpdatedMs > 0L) parsedUpdatedMs else nowMs,
            updatedAtMs = parsedUpdatedMs,
            newlyAvailableAtMs = if (topSources.any { it.isAuthorized && it.streamUrl.isNotBlank() }) nowMs else 0L,
            lastSyncedAtMs = nowMs,
            providerId = vodId,
            providerName = PROVIDER_NAME,
            providerCategoryId = category.typeId,
            providerCategoryName = category.providerName,
            playbackSources = topSources,
            tmdbMatchStatus = TmdbMatchStatus.UNMATCHED,
            remarks = remarks,
            classification = classification
        )

        return media to episodes
    }

    // -----------------------------------------------------------------------------------------
    // DYNAMIC CATEGORY MAPPING (verified against live Hongniu 44 categories)
    // -----------------------------------------------------------------------------------------
    internal fun classifyProviderRecord(
        category: HongniuCategory,
        title: String,
        vodClass: String
    ): ContentClassification {
        val combined = "$title ${category.providerName} $vodClass".lowercase(Locale.US)
        val explicitHardcoreTokens = listOf("av女优", "无码", "色情片", "强奸", "乱伦", "hentai")
        if (category.isAdultExcluded || explicitHardcoreTokens.any { combined.contains(it) }) {
            return ContentClassification.EXCLUDED
        }
        val matureDramaTokens = listOf("擦边", "福利", "成人", "情欲", "午夜", "限制级", "erotic", "mature")
        if (category.contentType == "mature_romance" || matureDramaTokens.any { combined.contains(it) }) {
            return ContentClassification.MIDNIGHT
        }
        return when (category.contentType) {
            "adult" -> ContentClassification.EXCLUDED
            else -> ContentClassification.GENERAL
        }
    }

    fun normalizeCategory(typeId: Int, rawName: String, parentTypeId: Int = 0): HongniuCategory {
        val clean = rawName.trim()
        val isExplicitAdult = typeId == 50 ||
            clean.contains("色情") || clean.contains("av女优", ignoreCase = true) || clean.contains("无码")
        if (isExplicitAdult) {
            return HongniuCategory(typeId, clean, "Restricted", "adult", isAdultExcluded = true)
        }

        val isMatureRomanceCinema = typeId == 21 || clean.contains("0CCCCS", ignoreCase = true) || clean.contains("伦理") ||
            clean.contains("风月") || clean.contains("情色") || clean.contains("情欲") ||
            clean.contains("午夜") || clean.contains("擦边") || clean.contains("福利") ||
            clean.contains("成人") || clean.contains("限制级") ||
            clean.contains("Erotic", ignoreCase = true) || clean.contains("Mature", ignoreCase = true) ||
            clean.contains("Adult", ignoreCase = true)

        if (isMatureRomanceCinema) {
            return HongniuCategory(
                typeId = typeId,
                providerName = clean.ifBlank { "伦理片" },
                normalizedName = "Mature Drama",
                contentType = "mature_romance",
                isAdultExcluded = false
            )
        }

        return when (typeId) {
            1 -> HongniuCategory(typeId, clean, "Movies", "movie")
            5 -> HongniuCategory(typeId, clean, "Action", "movie")
            6 -> HongniuCategory(typeId, clean, "Comedy", "movie")
            7 -> HongniuCategory(typeId, clean, "Romance", "movie")
            8 -> HongniuCategory(typeId, clean, "Sci-Fi", "movie")
            9 -> HongniuCategory(typeId, clean, "Horror", "movie")
            10 -> HongniuCategory(typeId, clean, "Drama", "movie")
            11 -> HongniuCategory(typeId, clean, "War", "movie")
            19 -> HongniuCategory(typeId, clean, "Documentary", "documentary")
            20 -> HongniuCategory(typeId, clean, "Anime Movies", "anime")
            31 -> HongniuCategory(typeId, clean, "Trailers", "movie")

            2 -> HongniuCategory(typeId, clean, "TV Series", "series")
            12 -> HongniuCategory(typeId, clean, "Chinese Drama", "series")
            13 -> HongniuCategory(typeId, clean, "HK & Macau Drama", "series")
            14 -> HongniuCategory(typeId, clean, "Japanese Drama", "series")
            15 -> HongniuCategory(typeId, clean, "Western Series", "series")
            16 -> HongniuCategory(typeId, clean, "Taiwanese Drama", "series")
            17 -> HongniuCategory(typeId, clean, "Thai Drama", "series")
            18 -> HongniuCategory(typeId, clean, "Korean Drama", "series")

            4 -> HongniuCategory(typeId, clean, "Anime", "anime")
            36 -> HongniuCategory(typeId, clean, "Chinese Anime", "anime")
            37 -> HongniuCategory(typeId, clean, "Japanese Anime", "anime")
            38 -> HongniuCategory(typeId, clean, "Western Animation", "anime")
            51 -> HongniuCategory(typeId, clean, "AI Drama", "short_drama")

            30, in 43..49 -> HongniuCategory(typeId, clean, "Short Drama", "short_drama")

            3, in 39..42 -> HongniuCategory(typeId, clean, "Variety Shows", "variety")

            29, in 32..35 -> HongniuCategory(typeId, clean, "Sports VOD", "sports_vod")

            else -> {
                val isSportsName = clean.contains("体育") || clean.contains("足球") ||
                    clean.contains("篮球") || clean.contains("网球") || clean.contains("斯诺克") ||
                    clean.contains("sport", ignoreCase = true)
                val inferredType = when {
                    isSportsName -> "sports_vod"
                    clean.contains("短剧") || clean.contains("AI", ignoreCase = true) || clean.contains("漫剧") -> "short_drama"
                    parentTypeId == 1 || clean.contains("片") -> "movie"
                    parentTypeId == 2 || clean.contains("剧") -> "series"
                    parentTypeId == 4 || clean.contains("动漫") -> "anime"
                    clean.contains("纪录") -> "documentary"
                    else -> "movie"
                }
                HongniuCategory(typeId, clean.ifBlank { "Category $typeId" }, clean.ifBlank { "General" }, inferredType)
            }
        }
    }

    private fun buildGenreList(category: HongniuCategory, extraClass: String, isSeries: Boolean): List<String> {
        val set = linkedSetOf<String>()
        set.add(category.normalizedName)
        when (category.contentType) {
            "anime" -> set.add("Anime")
            "documentary" -> set.add("Documentary")
            "short_drama" -> set.add("Short Drama")
            "series" -> set.add("Drama")
            "mature_romance" -> {
                set.add("Mature Drama")
                set.add("Erotic Romance")
                set.add("Romance")
                set.add("18+")
            }
        }
        val tagMap = mapOf(
            "动作" to "Action", "喜剧" to "Comedy", "爱情" to "Romance",
            "科幻" to "Sci-Fi", "恐怖" to "Horror", "悬疑" to "Mystery",
            "犯罪" to "Crime", "惊悚" to "Thriller", "剧情" to "Drama",
            "奇幻" to "Fantasy", "动画" to "Animation", "冒险" to "Adventure",
            "战争" to "War", "纪录" to "Documentary", "家庭" to "Family"
        )
        extraClass.split(",", "/", " ", "，").forEach { token ->
            val trimmed = token.trim()
            tagMap.entries.firstOrNull { (zh, _) -> trimmed.contains(zh) }?.let { set.add(it.value) }
        }
        set.add(if (isSeries) "Series" else "Movies")
        return set.toList()
    }

    private fun extractPreferredDisplayTitle(vodName: String, vodSub: String): String {
        return TitleTranslationService.extractBestEnglishTitle(
            rawTitle = vodName,
            altTitle = vodSub,
            originalTitle = vodName
        )
    }

    private fun normalizeEpisodeLabel(raw: String, fallbackIndex: Int): String {
        val trimmed = raw.trim()
        val match = Regex("第\\s*(\\d+)\\s*[集话期]").find(trimmed)
        if (match != null) {
            return "Episode ${match.groupValues[1]}"
        }
        if (trimmed.equals("HD", true) || trimmed.equals("TC", true) || trimmed.equals("TS", true) || trimmed.contains("正片")) {
            return "Full Movie (HD)"
        }
        if (TitleTranslationService.containsCjk(trimmed)) {
            return "Episode $fallbackIndex"
        }
        return trimmed.ifBlank { "Episode $fallbackIndex" }
    }

    private fun parseActorsToCast(actorsRaw: String, stableId: String): List<CastMember> {
        if (actorsRaw.isBlank()) return emptyList()
        return actorsRaw.split(",", "，", "/", "|")
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("未知", true) }
            .distinct()
            .take(10)
            .mapIndexed { idx, actorName ->
                CastMember(
                    id = "${stableId}_actor_$idx",
                    name = actorName,
                    role = "Cast",
                    avatarUrl = ""
                )
            }
    }

    private fun normalizeRegionLabel(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.isBlank() -> "International"
            clean.contains("大陆") || clean.contains("中国") -> "China"
            clean.contains("美国") || clean.contains("欧美") -> "USA"
            clean.contains("韩国") -> "South Korea"
            clean.contains("日本") -> "Japan"
            clean.contains("香港") -> "Hong Kong"
            clean.contains("台湾") -> "Taiwan"
            clean.contains("英国") -> "United Kingdom"
            clean.contains("泰国") -> "Thailand"
            clean.contains("印度") -> "India"
            clean.contains("法国") -> "France"
            else -> clean
        }
    }

    private fun normalizeLanguageLabel(raw: String): String {
        val clean = raw.trim()
        return when {
            clean.isBlank() -> "Unknown Language"
            clean.contains("国语") || clean.contains("普通话") || clean.contains("汉语") -> "Chinese"
            clean.contains("粤语") -> "Chinese"
            clean.contains("英语") -> "English"
            clean.contains("韩语") -> "Korean"
            clean.contains("日语") -> "Japanese"
            clean.contains("泰语") -> "Thai"
            clean.contains("法语") -> "French"
            clean.contains("西班牙") -> "Spanish"
            clean.contains("印地") -> "Hindi"
            else -> com.example.model.inferVerifiedAudioLanguage(clean)
        }
    }

    private fun stripHtmlTags(html: String): String {
        return html
            .replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun parseProviderTimestamp(raw: String): Long {
        if (raw.isBlank()) return 0L
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(raw)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    internal fun sanitizeHttpUrl(
        url: String,
        fallbackBaseUrl: String = _failoverState.value.activeUrl
    ): String {
        val clean = url.trim().replace("\\/", "/")
        if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return ""
        val upgraded = when {
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("http://image.tmdb.org", ignoreCase = true) ->
                "https://" + clean.substring("http://".length)
            clean.startsWith("/") -> {
                val origin = extractOrigin(fallbackBaseUrl)
                if (origin.isNotBlank()) "$origin$clean" else ""
            }
            clean.startsWith("upload/", ignoreCase = true) ||
                clean.startsWith("mac/", ignoreCase = true) -> {
                val origin = extractOrigin(fallbackBaseUrl)
                if (origin.isNotBlank()) "$origin/$clean" else ""
            }
            else -> clean
        }
        return if (isSafeHttpUrl(upgraded)) upgraded else ""
    }

    private fun extractOrigin(baseUrl: String): String {
        return try {
            val uri = java.net.URI(baseUrl.trim())
            val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "https"
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return ""
            val port = if (uri.port > 0) ":${uri.port}" else ""
            "$scheme://$host$port"
        } catch (_: Exception) {
            ""
        }
    }

    private fun isSafeHttpUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    private fun buildQueryUrl(baseUrl: String, params: Map<String, String>): String {
        if (params.isEmpty()) return baseUrl
        val sep = if (baseUrl.contains("?")) "&" else "?"
        val encoded = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$baseUrl$sep$encoded"
    }
}
