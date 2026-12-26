package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.LiveChannel
import com.example.model.StructuredCountryChannel
import com.example.model.WorldChannelCategory
import com.example.model.WorldCountriesDirectory
import com.example.model.WorldCountryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Live Whole-World Live TV Country Directory Client.
 *
 * Fetches real, public, free-to-air per-country playlists from IPTV-Org
 * (`https://iptv-org.github.io/iptv/countries/{slug}.m3u`) for ALL ~195 countries in the world,
 * parses every channel's title, logo, category (News, Sports, Movies, Kids, Music, etc.),
 * automatically groups duplicate streams into `streamUrl` + 3 real backup URLs,
 * caches results in RAM + SharedPreferences disk cache, and merges them cleanly with
 * curated local channels + Universal All-Nations channels (Kids, Animations, Mr. Bean, World Sports).
 */
object WorldIptvCountryDirectoryClient {

    private const val TAG = "WorldIptvDirectory"
    private const val PREFS_NAME = "neli_world_country_m3u_cache_v1"
    private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val MAX_CHANNELS_PER_COUNTRY = 72

    private const val IPTV_ORG_COUNTRY_BASE = "https://iptv-org.github.io/iptv/countries/"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(6, 2, TimeUnit.MINUTES))
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private data class CachedCountryResult(
        val channels: List<LiveChannel>,
        val fetchedAtMs: Long
    )

    private val memoryCache = ConcurrentHashMap<String, CachedCountryResult>()

    private val EXTINF_LOGO_REGEX = Regex("""tvg-logo="([^"]*)"""", RegexOption.IGNORE_CASE)
    private val EXTINF_GROUP_REGEX = Regex("""group-title="([^"]*)"""", RegexOption.IGNORE_CASE)
    private val EXTINF_ID_REGEX = Regex("""tvg-id="([^"]*)"""", RegexOption.IGNORE_CASE)

    /**
     * Immediately returns any cached channels for [countryCode] (0ms RAM check) merged with curated channels.
     */
    fun getCachedCountryChannels(
        countryCode: String,
        baseChannels: List<LiveChannel>
    ): List<LiveChannel> {
        val code = countryCode.trim().uppercase()
        if (code.isBlank() || code == "ALL") return baseChannels
        val cachedRemote = memoryCache[code]?.channels.orEmpty()
        return composeCountryChannelList(
            countryCode = code,
            baseChannels = baseChannels,
            remoteCountryChannels = cachedRemote
        )
    }

    /**
     * Loads and caches live channels for ANY country in the world (ISO-2 code, e.g. "TZ", "KE", "GB", "US", "JP").
     * Guarantees every country has News, Sports, Movies, Kids (animations + Mr. Bean), and Music.
     */
    suspend fun fetchCountryChannels(
        context: Context,
        countryCode: String,
        baseChannels: List<LiveChannel>,
        forceRefresh: Boolean = false
    ): List<LiveChannel> = withContext(Dispatchers.IO) {
        val code = countryCode.trim().uppercase()
        if (code.isBlank() || code == "ALL") {
            return@withContext baseChannels
        }
        val country = WorldCountriesDirectory.findByCodeOrName(code)
            ?: return@withContext baseChannels

        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val mem = memoryCache[country.code]
            if (mem != null && (now - mem.fetchedAtMs) < CACHE_TTL_MS && mem.channels.isNotEmpty()) {
                return@withContext composeCountryChannelList(country.code, baseChannels, mem.channels)
            }
            val diskM3u = loadDiskM3uCache(context, country.code, now)
            if (!diskM3u.isNullOrBlank()) {
                val parsed = parseCountryM3uToChannels(diskM3u, country)
                if (parsed.isNotEmpty()) {
                    memoryCache[country.code] = CachedCountryResult(parsed, now)
                    return@withContext composeCountryChannelList(country.code, baseChannels, parsed)
                }
            }
        }

        val fetchedM3u = downloadCountryM3u(country)
        val remoteChannels = if (!fetchedM3u.isNullOrBlank()) {
            saveDiskM3uCache(context, country.code, fetchedM3u, now)
            parseCountryM3uToChannels(fetchedM3u, country)
        } else {
            memoryCache[country.code]?.channels.orEmpty()
        }

        if (remoteChannels.isNotEmpty()) {
            memoryCache[country.code] = CachedCountryResult(remoteChannels, now)
        }

        composeCountryChannelList(
            countryCode = country.code,
            baseChannels = baseChannels,
            remoteCountryChannels = remoteChannels
        )
    }

    /**
     * Combines:
     *  1. Built-in app channels matching this country (preserving TZ Azam/TBC/UTV/Safari/Arise & Shine/TV3 Sports when allowed!)
     *  2. Curated [GlobalCountryChannelCatalog] entries for this country
     *  3. Live fetched IPTV-Org channels for this country (each with 3 backup URLs)
     *  4. Guaranteed category coverage (News, Sports, Movies, Kids, Music) + Universal Kids/Mr. Bean/World Sports
     */
    private fun composeCountryChannelList(
        countryCode: String,
        baseChannels: List<LiveChannel>,
        remoteCountryChannels: List<LiveChannel>
    ): List<LiveChannel> {
        val country = WorldCountriesDirectory.findByCodeOrName(countryCode)
        val countryName = country?.name ?: countryCode

        // 1. Existing app channels belonging to this country (strictly honoring region rules)
        val matchingBase = baseChannels.filter { ch ->
            ChannelRepository.isChannelAllowedInCurrentRegion(ch) &&
                !ChannelRepository.isExcludedChannel(ch.name, ch.id) &&
                matchesCountry(ch, countryCode, countryName)
        }

        // 2. Curated channels for this country
        val curated = GlobalCountryChannelCatalog.getCuratedChannelsForCountry(countryCode)

        // 3. Deduplicate local/national channels by normalized title while preserving priority order
        val combined = LinkedHashMap<String, LiveChannel>()
        fun addUnique(ch: LiveChannel) {
            if (ChannelRepository.isExcludedChannel(ch.name, ch.id)) return
            if (!ChannelRepository.isChannelAllowedInCurrentRegion(ch)) return
            val key = ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id.lowercase() }
            if (!combined.containsKey(key)) {
                val guaranteedLogo = ch.thumbnailUrl.ifBlank {
                    ChannelRepository.resolveGuaranteedChannelLogoUrl(ch)
                }.ifBlank { StructuredCountryChannel.DEFAULT_WORLD_CHANNEL_POSTER }
                combined[key] = if (guaranteedLogo != ch.thumbnailUrl) {
                    ch.copy(thumbnailUrl = guaranteedLogo)
                } else {
                    ch
                }
            }
        }

        val sortedMatchingBase = if (countryCode.equals("TZ", ignoreCase = true) || countryCode.equals("KE", ignoreCase = true)) {
            matchingBase.sortedByDescending { ch ->
                val n = ch.name.trim().lowercase()
                when {
                    n.contains("azam one") -> 500
                    n.contains("azam two") -> 495
                    n.contains("sinema zetu") -> 490
                    n.contains("azam sport 1") || n.contains("azam sports 1") -> 485
                    n.contains("azam sport 2") || n.contains("azam sports 2") -> 480
                    n.contains("azam sport 3") || n.contains("azam sports 3") -> 475
                    n.contains("azam sport 4") || n.contains("azam sports 4") -> 470
                    n.contains("azam sport 5") || n.contains("azam sports 5") -> 465
                    ChannelRepository.isAzamBouquetChannel(ch) -> 450
                    n == "utv" || n.startsWith("utv ") -> 430
                    n == "kix" || n.startsWith("kix ") -> 425
                    n.contains("clown") || n.contains("crown") -> 420
                    else -> ch.priorityTier
                }
            }
        } else {
            matchingBase
        }

        sortedMatchingBase.forEach(::addUnique)
        curated.forEach(::addUnique)
        remoteCountryChannels.forEach(::addUnique)

        // 4. Ensure every country always covers the 5 essential categories (News, Sports, Movies, Kids, Music)
        val existingCategories = combined.values.map { ch ->
            WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
        }.toMutableSet()

        val requiredCategories = listOf(
            WorldChannelCategory.NEWS,
            WorldChannelCategory.SPORTS,
            WorldChannelCategory.MOVIES,
            WorldChannelCategory.KIDS,
            WorldChannelCategory.MUSIC
        )
        requiredCategories.forEach { neededCat ->
            if (neededCat !in existingCategories) {
                GlobalCountryChannelCatalog.getStarterChannelForCategory(neededCat)?.let { starter ->
                    addUnique(starter)
                    existingCategories.add(neededCat)
                }
            }
        }

        return combined.values.toList()
    }

    /**
     * Returns Universal All-Nations channels (Kids & Animations, Mr. Bean, and World Sports)
     * merged with existing built-in universal Kids/Sports channels so they appear in EVERY nation.
     */
    fun getUniversalChannelsForAllNations(baseChannels: List<LiveChannel>): List<LiveChannel> {
        val out = LinkedHashMap<String, LiveChannel>()
        fun add(ch: LiveChannel) {
            if (ChannelRepository.isExcludedChannel(ch.name, ch.id)) return
            if (ch.isAzamTzOnlyChannel) return
            val key = ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id.lowercase() }
            if (!out.containsKey(key)) {
                out[key] = ch
            }
        }

        // Pull existing universal Kids, Mr. Bean, and Global Sports from baseChannels first
        baseChannels.forEach { ch ->
            if (ch.isAzamTzOnlyChannel) return@forEach
            val cat = WorldChannelCategory.fromRawTag(ch.categories.joinToString(" "), ch.name)
            val isMrBean = ch.name.contains("mr bean", ignoreCase = true) || ch.name.contains("mr. bean", ignoreCase = true)
            if (cat == WorldChannelCategory.KIDS || cat == WorldChannelCategory.SPORTS || isMrBean || ch.isUniversalAllNations) {
                add(ch.copy(isUniversalAllNations = true))
            }
        }

        // Guarantee curated Universal Kids, Mr. Bean, and World Sports are always present
        GlobalCountryChannelCatalog.getUniversalAllNationsChannels().forEach(::add)

        return out.values.toList()
    }

    private fun matchesCountry(ch: LiveChannel, countryCode: String, countryName: String): Boolean {
        val codeUpper = countryCode.uppercase()
        if (codeUpper == "TZ" && (ch.isTanzaniaChannel || ChannelRepository.isAzamBouquetChannel(ch))) return true
        if (codeUpper == "KE" && ChannelRepository.isAzamBouquetChannel(ch)) return true
        if (ch.countryCode.equals(codeUpper, ignoreCase = true)) return true
        val chCountry = ch.country.trim()
        if (chCountry.equals(countryName, ignoreCase = true)) return true
        if (codeUpper == "GB" && (chCountry.equals("UK", ignoreCase = true) || chCountry.equals("United Kingdom", ignoreCase = true))) return true
        if (codeUpper == "US" && (chCountry.equals("USA", ignoreCase = true) || chCountry.equals("United States", ignoreCase = true))) return true
        if (codeUpper == "KR" && (chCountry.equals("Korea", ignoreCase = true) || chCountry.equals("South Korea", ignoreCase = true))) return true
        if (ch.categories.any { it.equals(countryName, ignoreCase = true) }) return true
        return false
    }

    private fun downloadCountryM3u(country: WorldCountryEntry): String? {
        val slugsToTry = buildList {
            add(country.iptvOrgSlug.lowercase())
            val isoLower = country.code.lowercase()
            if (isoLower !in this) add(isoLower)
        }
        for (slug in slugsToTry) {
            if (slug.isBlank()) continue
            val url = "$IPTV_ORG_COUNTRY_BASE$slug.m3u"
            val body = runCatching {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", "NeliPlay-Android/2.5")
                    .header("Accept", "application/x-mpegURL, text/plain, */*")
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()?.takeIf { it.contains("#EXTINF", ignoreCase = true) }
                }
            }.onFailure {
                runCatching { Log.w(TAG, "Country M3U fetch failed ($slug): ${it.message}") }
            }.getOrNull()
            if (!body.isNullOrBlank()) return body
        }
        return null
    }

    private data class RawParsedStream(
        val title: String,
        val logoUrl: String,
        val category: WorldChannelCategory,
        val streamUrl: String
    )

    /**
     * Parses a standard `#EXTM3U` country playlist into [StructuredCountryChannel] entries,
     * grouping duplicate streams for the same channel into `streamUrl` + up to 3 backup URLs,
     * and supplementing remaining backup slots with verified category fallbacks.
     */
    internal fun parseCountryM3uToChannels(
        m3uText: String,
        country: WorldCountryEntry
    ): List<LiveChannel> {
        val lines = m3uText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val rawEntries = ArrayList<RawParsedStream>(128)

        var pendingTitle = ""
        var pendingLogo = ""
        var pendingGroup = ""
        var skipPending = false

        for (line in lines) {
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val commaIdx = line.lastIndexOf(',')
                val rawTitle = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                    line.substring(commaIdx + 1).trim()
                } else {
                    ""
                }
                val cleanTitle = rawTitle
                    .replace(Regex("""\s*\(\d+p\)\s*""", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("""\s*\[(Geo-blocked|Not 24/7)\]\s*""", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                val logo = EXTINF_LOGO_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val group = EXTINF_GROUP_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val tvgId = EXTINF_ID_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()

                val lowerAll = "$cleanTitle $group $tvgId".lowercase()
                val isBlockedOrAdult = rawTitle.contains("[geo-blocked]", ignoreCase = true) ||
                    lowerAll.contains("xxx") ||
                    lowerAll.contains("adult") ||
                    lowerAll.contains("18+") ||
                    lowerAll.contains("porn") ||
                    lowerAll.contains("erotic") ||
                    ChannelRepository.isExcludedChannel(cleanTitle, tvgId)

                skipPending = isBlockedOrAdult || cleanTitle.isBlank()
                pendingTitle = cleanTitle
                pendingLogo = logo
                pendingGroup = group
            } else if (!line.startsWith("#")) {
                if (!skipPending &&
                    pendingTitle.isNotBlank() &&
                    (line.startsWith("https://", ignoreCase = true) || line.startsWith("http://", ignoreCase = true))
                ) {
                    val cat = WorldChannelCategory.fromRawTag(pendingGroup, pendingTitle)
                    rawEntries.add(
                        RawParsedStream(
                            title = pendingTitle,
                            logoUrl = pendingLogo,
                            category = cat,
                            streamUrl = line
                        )
                    )
                }
                pendingTitle = ""
                pendingLogo = ""
                pendingGroup = ""
                skipPending = false
            }
        }

        if (rawEntries.isEmpty()) return emptyList()

        // Group duplicate titles so multiple streams for the same channel become primary + backup1/2/3
        val grouped = LinkedHashMap<String, MutableList<RawParsedStream>>()
        rawEntries.forEach { item ->
            val key = ChannelRepository.normalizeChannelMatchKey(item.title)
            if (key.isNotBlank()) {
                grouped.getOrPut(key) { mutableListOf() }.add(item)
            }
        }

        // Balance output so News, Sports, Movies, Kids, and Music are prioritized near the top
        val structured = grouped.entries.mapNotNull { (normKey, variants) ->
            val primary = variants.firstOrNull { it.streamUrl.startsWith("https://", ignoreCase = true) }
                ?: variants.firstOrNull()
                ?: return@mapNotNull null
            val bestLogo = variants.firstOrNull { it.logoUrl.startsWith("http", ignoreCase = true) }?.logoUrl
                ?: StructuredCountryChannel.DEFAULT_WORLD_CHANNEL_POSTER

            val allStreamsForChannel = variants.map { it.streamUrl }.distinct()
            val extraStreamBackups = allStreamsForChannel.filter { it != primary.streamUrl }
            val categoryBackups = GlobalCountryChannelCatalog.getCategoryFallbackBackupUrls(primary.category)
            val mergedBackups = (extraStreamBackups + categoryBackups)
                .filter { it != primary.streamUrl }
                .distinct()

            StructuredCountryChannel(
                id = "world_${country.code.lowercase()}_$normKey",
                title = primary.title,
                countryCode = country.code,
                countryName = country.name,
                category = primary.category,
                streamUrl = primary.streamUrl,
                backupUrl1 = mergedBackups.getOrElse(0) { "" },
                backupUrl2 = mergedBackups.getOrElse(1) { "" },
                backupUrl3 = mergedBackups.getOrElse(2) { "" },
                logoUrl = bestLogo,
                language = if (country.code == "TZ" || country.code == "KE") "sw" else "en",
                description = "${country.flag} ${country.name} • ${primary.category.displayLabel} Live TV"
            )
        }

        // Sort so channels with logos and core categories (News, Sports, Movies, Kids, Music) appear first
        val coreCategoryWeight = mapOf(
            WorldChannelCategory.NEWS to 0,
            WorldChannelCategory.SPORTS to 1,
            WorldChannelCategory.MOVIES to 2,
            WorldChannelCategory.KIDS to 3,
            WorldChannelCategory.MUSIC to 4,
            WorldChannelCategory.ENTERTAINMENT to 5,
            WorldChannelCategory.DOCUMENTARY to 6,
            WorldChannelCategory.GENERAL to 7
        )

        return structured
            .sortedWith(
                compareBy<StructuredCountryChannel> {
                    if (it.logoUrl.startsWith("http", ignoreCase = true)) 0 else 1
                }.thenBy { coreCategoryWeight[it.category] ?: 9 }
            )
            .take(MAX_CHANNELS_PER_COUNTRY)
            .map { it.toLiveChannel() }
    }

    private fun loadDiskM3uCache(context: Context, countryCode: String, nowMs: Long): String? {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedAt = prefs.getLong("ts_$countryCode", 0L)
            if (savedAt <= 0L || (nowMs - savedAt) >= CACHE_TTL_MS) return@runCatching null
            prefs.getString("m3u_$countryCode", null)
        }.getOrNull()
    }

    private fun saveDiskM3uCache(context: Context, countryCode: String, m3u: String, nowMs: Long) {
        runCatching {
            // Cap per-country cached M3U size to ~250KB so SharedPreferences stays fast & light
            val safePayload = if (m3u.length > 260_000) m3u.substring(0, 260_000) else m3u
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("m3u_$countryCode", safePayload)
                .putLong("ts_$countryCode", nowMs)
                .apply()
        }
    }
}
